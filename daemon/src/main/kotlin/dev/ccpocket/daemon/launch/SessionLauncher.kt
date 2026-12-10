package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.git.GitFlowService
import dev.ccpocket.daemon.rc.RcAgentManager
import dev.ccpocket.daemon.rc.RcAgents
import dev.ccpocket.daemon.rc.RcEnv
import dev.ccpocket.daemon.tmux.TmuxService
import dev.ccpocket.protocol.SessionSetModel
import dev.ccpocket.protocol.SessionSetModelResult
import dev.ccpocket.protocol.SessionStart
import dev.ccpocket.protocol.SessionStartResult
import dev.ccpocket.protocol.SetTmuxModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.locks.ReentrantLock

/**
 * Phone-driven session start / model switch (protocol 0.4). A started session is an "RC agent" from [RcAgentManager]
 * (own tmux socket `v77-<name>`, systemd user unit when keepAlive and systemd --user work, else a plain tmux
 * session), so it appears in the next `ListTmuxSessions` with no extra wiring. Every input is validated before
 * anything is written; argv and unit text never contain unquoted caller strings.
 */
class SessionLauncher(
    private val catalog: AgentCatalogService,
    private val tmux: TmuxService,
    private val envFactory: () -> RcEnv = { RcEnv() },
    private val home: String = System.getProperty("user.home"),
    private val isRoot: () -> Boolean = ::effectiveUidIsRoot,
    private val systemdAvailable: (RcEnv) -> Boolean = { it.exec.run(listOf("systemctl", "--user", "show-environment")).ok },
    private val suffix: () -> String = { UUID.randomUUID().toString().take(4) },
    private val maxAgents: Int = RcAgents.MAX_AGENTS,
    private val gitFlow: GitFlowService = GitFlowService(home),
    private val fallbackId: () -> String = { UUID.randomUUID().toString().take(8) },
    /** Resume guard (phase 3B): a conversation another process or RC agent holds is never resumed a second time. */
    private val holders: ThreadHolders = ThreadHolders(),
) {
    /** agent name -> the worktree its start created, so an undeliverable result can remove it again. */
    private val worktrees = java.util.concurrent.ConcurrentHashMap<String, GitFlowService.Created>()
    private val inflight = Semaphore(MAX_INFLIGHT_STARTS)
    private val addLock = ReentrantLock()

    /** What one start call created, so a failure/timeout rolls back only that (never another call's unit or tmux session). */
    internal class Claim {
        @Volatile var name: String? = null
        @Volatile var worktree: GitFlowService.Created? = null
    }

    suspend fun start(req: SessionStart): SessionStartResult {
        if (!inflight.tryAcquire()) return fail(req, "too many session starts in progress, try again shortly")
        val claim = Claim()
        try {
            return withTimeout(START_TIMEOUT_MS) { runInterruptible(Dispatchers.IO) { startBlocking(req, claim) } }
        } catch (_: TimeoutCancellationException) {
            rollbackClaim(claim)
            return fail(req, "timeout")
        } catch (e: CancellationException) {
            rollbackClaim(claim)
            throw e
        } catch (e: Exception) {
            rollbackClaim(claim)
            return fail(req, "launch failed")
        } finally {
            inflight.release()
        }
    }

    /**
     * Kill/disable must not run on an interrupted thread: [SystemExec] rethrows, and a swallowed interrupt
     * still leaves the flag set, so `waitFor` dies immediately and the unit or tmux session is left behind.
     * The claim name is kept so this still removes exactly the agent this call created.
     */
    private fun rollbackClaim(claim: Claim) {
        val task = Runnable {
            claim.name?.let { n -> runCatching { RcAgentManager(envFactory()) { }.remove(n) } }
            claim.worktree?.let { gitFlow.rollbackWorktree(it); claim.worktree = null }
        }
        if (Thread.interrupted()) {
            val worker = Thread(task, "v77-session-rollback")
            worker.start()
            worker.join()
        } else {
            task.run()
        }
    }

    /** Called when a successful result could not be delivered to the phone: removes the agent that call created. */
    fun rollbackDelivered(result: SessionStartResult) {
        if (!result.ok) return
        val n = result.sessionRef?.substringAfter(':')?.takeIf { RcAgents.validName(it) } ?: return
        runCatching { RcAgentManager(envFactory()) { }.remove(n) }
        worktrees.remove(n)?.let { gitFlow.rollbackWorktree(it) }
    }

    private fun fail(req: SessionStart, msg: String) = SessionStartResult(req.requestId, ok = false, error = msg)

    internal fun startBlocking(req: SessionStart, claim: Claim = Claim()): SessionStartResult {
        if (isRoot()) return fail(req, "refusing to run as root")
        if (!RcAgentManager.isLinux()) return fail(req, "Linux only for now")
        if (req.agent !in RcAgents.SUPPORTED) return fail(req, "unknown agent")
        if (catalog.binaryOf(req.agent) == null) return fail(req, "agent not installed")
        var dir = resolveDir(req.dir) ?: return fail(req, if (File(req.dir).isDirectory) "dir not under home" else "dir not found")
        if (!RcAgents.safeDir(dir)) return fail(req, "dir has unsupported characters")
        val model = req.model?.takeIf { it.isNotBlank() }
        if (model != null && !MODEL_RE.matches(model)) return fail(req, "model not supported")
        val resume = req.resume?.takeIf { it.isNotBlank() }
        if (resume != null && !ID_RE.matches(resume)) return fail(req, "invalid resume id")
        // two writers on one transcript corrupt it: refuse while a live process / pinned RC agent / this daemon holds it
        if (resume != null) holders.heldBy(req.agent, resume)?.let { return fail(req, "held by $it") }
        // the login row is cached for 30 s; null (unknown) is allowed through, only a definite "no" blocks
        if (catalog.get().agents.firstOrNull { it.id == req.agent }?.loggedIn == false) return fail(req, "not logged in")

        val env = envFactory()
        val log = StringBuilder()
        val mgr = RcAgentManager(env) { log.appendLine(it) }
        // one lock across "does it exist" and "create it", so two calls can never share a name
        addLock.lockInterruptibly()
        try {
            if (mgr.all().size >= maxAgents) return fail(req, "too many agents (limit $maxAgents), remove one first")
            fun taken(n: String) = mgr.load(n) != null || mgr.unitFile(n).exists() || mgr.cfgFile(n).exists()
            val name = req.name?.trim()?.takeIf { it.isNotEmpty() }?.also {
                if (!RcAgents.validName(it)) return fail(req, "invalid name")
                if (RcAgents.socketFor(it, req.agent) in RESERVED_SOCKETS) return fail(req, "name is reserved")
                if (taken(it)) return fail(req, "name already in use")
            } ?: generateName(req.agent, dir, ::taken) ?: return fail(req, "could not allocate a name")

            claim.name = name // from here on, a failure removes exactly this name
            if (req.newWorktree) {
                // a fresh checkout on branch v77/<name>; the session runs THERE. Rolled back with the agent.
                val wt = gitFlow.createSessionWorktree(dir, name).getOrElse { e ->
                    claim.name = null
                    return fail(req, e.message?.takeIf { it in WORKTREE_ERRORS || it.startsWith("worktree add failed") } ?: "worktree failed")
                }
                claim.worktree = wt
                dir = wt.path
                if (!RcAgents.safeDir(dir)) { gitFlow.rollbackWorktree(wt); claim.worktree = null; claim.name = null; return fail(req, "dir has unsupported characters") }
            }
            val systemd = req.keepAlive && systemdAvailable(env)
            val ok = mgr.add(req.agent, name, dir, if (systemd) RcAgentManager.Mode.Systemd else RcAgentManager.Mode.Foreground, model = model, resume = resume)
            val cfg = mgr.load(name)
            if (!ok || cfg == null) return failedLaunch(mgr, claim, name, req)
            val up = env.exec.run(listOf(RcAgents.which("tmux", env.path) ?: "tmux", "-L", cfg.socket, "has-session", "-t", "=${cfg.session}")).ok
            if (!up) return failedLaunch(mgr, claim, name, req)
            claim.worktree?.let { worktrees[name] = it }
            return SessionStartResult(
                req.requestId, ok = true, sessionRef = "${cfg.socket}:${cfg.session}",
                dir = claim.worktree?.path, branch = claim.worktree?.branch,
            )
        } finally {
            addLock.unlock()
        }
    }

    /** Canonical absolute dir that exists and lies in (or is) the user's home; null otherwise. */
    internal fun resolveDir(raw: String): String? {
        val expanded = if (raw == "~" || raw.startsWith("~/")) home + raw.removePrefix("~") else raw
        val f = File(expanded)
        if (!f.isAbsolute || !f.isDirectory) return null
        val canon = runCatching { f.canonicalPath }.getOrNull() ?: return null
        val h = runCatching { File(home).canonicalPath }.getOrNull() ?: return null
        return canon.takeIf { it == h || it.startsWith("$h/") }
    }

    /** Null when every candidate, including the fallback, is already taken. Never returns a name [taken] rejected. */
    internal fun generateName(agent: String, dir: String, taken: (String) -> Boolean): String? {
        val slug = File(dir).name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(12)
        repeat(20) {
            val n = listOf(agent, slug.ifEmpty { "home" }, suffix()).joinToString("-").take(32)
            if (RcAgents.validName(n) && !taken(n)) return n
        }
        val fallback = "$agent-${fallbackId()}".take(32)
        if (RcAgents.validName(fallback) && !taken(fallback)) return fallback
        return null
    }

    /** A real failure removes the agent here. An interrupt keeps [claim] so [rollbackClaim] can do it off this thread. */
    private fun failedLaunch(mgr: RcAgentManager, claim: Claim, name: String, req: SessionStart): SessionStartResult {
        if (Thread.currentThread().isInterrupted) throw InterruptedException("session start interrupted")
        val removed = runCatching { mgr.remove(name) }
        if (removed.exceptionOrNull() is InterruptedException || Thread.currentThread().isInterrupted) {
            Thread.currentThread().interrupt()
            throw InterruptedException("session start interrupted")
        }
        claim.name = null
        claim.worktree?.let { gitFlow.rollbackWorktree(it) }
        claim.worktree = null
        return fail(req, "launch failed")
    }

    suspend fun setModel(req: SessionSetModel): SessionSetModelResult = try {
        withTimeout(SET_MODEL_TIMEOUT_MS) { setModelInner(req) }
    } catch (_: TimeoutCancellationException) {
        SessionSetModelResult(false, "timeout")
    } catch (e: Exception) {
        SessionSetModelResult(false, "model switch failed")
    }

    private suspend fun setModelInner(req: SessionSetModel): SessionSetModelResult {
        val model = req.model.trim()
        if (!MODEL_RE.matches(model)) return SessionSetModelResult(false, "model not supported")
        val live = tmux.list().firstOrNull { it.id == req.sessionRef } ?: return SessionSetModelResult(false, "no such session")
        if (req.agent != null && req.agent != live.agent) return SessionSetModelResult(false, "agent switch unsupported")
        return when (live.agent) {
            // the existing tmux path drives `/model` through its picker and presses `s` (this session only), because
            // `/model <name>` typed directly would also overwrite the user's default model for new sessions
            "claude", "agy" -> {
                val r = tmux.setModel(SetTmuxModel(req.sessionRef, model = model))
                if (r.ok) SessionSetModelResult(true) else SessionSetModelResult(false, mapError(r.error))
            }
            "codex" -> SessionSetModelResult(false, "model switch not supported for codex")
            else -> SessionSetModelResult(false, "model switch not supported for this session")
        }
    }

    private fun mapError(e: String?): String = when {
        e == null -> "model switch failed"
        "not found" in e -> "no such session"
        "dialog" in e || "busy" in e -> "busy"
        "not in the picker" in e -> "model not supported"
        else -> e.take(120)
    }

    companion object {
        const val START_TIMEOUT_MS = 20_000L
        const val MAX_INFLIGHT_STARTS = 2

        /** Effective uid 0 (by uid, not by user name). Unknown uid counts as root: refuse. */
        fun effectiveUidIsRoot(): Boolean = runCatching {
            (java.nio.file.Files.getAttribute(java.nio.file.Path.of("/proc/self"), "unix:uid") as Int) == 0
        }.getOrElse {
            runCatching { ProcessBuilder("id", "-u").start().inputStream.bufferedReader().readText().trim() == "0" }.getOrDefault(true)
        }
        const val SET_MODEL_TIMEOUT_MS = 10_000L
        private val MODEL_RE = Regex("[A-Za-z0-9][A-Za-z0-9._:/\\[\\]-]{0,127}")
        private val ID_RE = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
        private val WORKTREE_ERRORS = setOf(
            "not a git repository", "dir not under home", "worktree would be outside home", "worktree folder already exists",
            "git is not installed on the computer", "repository folder name has unsupported characters", "invalid name",
            "dir has unsupported characters",
        )
        private val RESERVED_SOCKETS = setOf("claude", "agy", "default")
    }
}
