package dev.ccpocket.daemon.git

import dev.ccpocket.daemon.rc.RcAgents
import dev.ccpocket.daemon.util.ChildOutput
import dev.ccpocket.daemon.util.ProcessTree
import dev.ccpocket.daemon.util.logger
import dev.ccpocket.protocol.GIT_FLOW_COMMIT
import dev.ccpocket.protocol.GIT_FLOW_OPS
import dev.ccpocket.protocol.GIT_FLOW_PR
import dev.ccpocket.protocol.GIT_FLOW_PUSH
import dev.ccpocket.protocol.GIT_FLOW_REMOVE_WORKTREE
import dev.ccpocket.protocol.GIT_FLOW_SUMMARY
import dev.ccpocket.protocol.GitFlowFile
import dev.ccpocket.protocol.GitFlowRequest
import dev.ccpocket.protocol.GitFlowResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Per-session git flow (phase 3A): the new-worktree option of SessionStart and the status / commit / push /
 * pull-request / remove-worktree steps for one session directory. Same hardening style as `daemon/launch/`:
 * argv-only ProcessBuilder (never a shell, never a client string as an option), every directory canonicalised
 * and kept under [home], a semaphore on concurrent calls, `runInterruptible` + a hard timeout, and rollback of
 * whatever one failed call created. Owner-only is enforced by RequestRouter, as for the other git frames.
 *
 * Tests inject [gitPath], [ghPath] and [home]; production resolves git via [GitBin] and gh from PATH.
 */
class GitFlowService(
    private val home: String = System.getProperty("user.home"),
    private val gitPath: () -> String? = { GitBin.resolve()?.toString() },
    private val ghPath: () -> String? = { findOnPath("gh") },
    private val env: Map<String, String> = emptyMap(),
) {
    private val log = logger("GitFlowService")
    private val inflight = Semaphore(MAX_INFLIGHT)

    /** What one call created, so a failure removes exactly that. */
    class Created(val repoRoot: String, val path: String, val branch: String)

    // ------------------------------------------------------------------ new worktree for SessionStart

    /**
     * `git worktree add -b v77/<session> <repo>/../.v77-worktrees/<repo>-<session>` from the repo containing [dir].
     * Blocking (the caller is already inside runInterruptible). Returns the created worktree or an error text.
     */
    fun createSessionWorktree(dir: String, session: String): Result<Created> = runCatching {
        require(RcAgents.validName(session)) { "invalid name" }
        val git = gitPath() ?: error("git is not installed on the computer")
        val start = canonUnderHome(dir) ?: error("dir not under home")
        val top = run(git, start, listOf("rev-parse", "--show-toplevel"))
        if (top.code != 0) error("not a git repository")
        val root = canonUnderHome(top.out.trim()) ?: error("dir not under home")
        val repoName = File(root).name
        if (!GitPorcelain.isSafeLeaf(repoName)) error("repository folder name has unsupported characters")
        val branch = "v77/$session"
        if (!GitPorcelain.isValidBranchName(branch)) error("invalid name")
        val parent = File(root).parentFile ?: error("dir not under home")
        val bucket = File(parent, ".v77-worktrees")
        val target = File(bucket, "$repoName-$session")
        val h = File(home).canonicalPath
        // the bucket may not exist yet, so judge the canonical parent plus the leaf, never the raw string
        val parentCanon = parent.canonicalPath
        if (!(parentCanon == h || parentCanon.startsWith("$h/"))) error("worktree would be outside home")
        if (!RcAgents.safeDir(target.path)) error("dir has unsupported characters")
        if (target.exists()) error("worktree folder already exists")
        if (run(git, File(root).toPath().toString(), listOf("show-ref", "--verify", "--quiet", "refs/heads/$branch")).code == 0) {
            error("branch $branch already exists")
        }
        bucket.mkdirs()
        val add = run(git, root, listOf("worktree", "add", "-b", branch, target.path), NET_TIMEOUT_MS)
        if (add.code != 0) {
            val made = Created(root, target.path, branch)
            rollbackWorktree(made)
            error("worktree add failed: ${add.err.lineSequence().firstOrNull { it.isNotBlank() }?.take(160) ?: "git error"}")
        }
        Created(root, target.canonicalPath, branch)
    }

    /** Undo [createSessionWorktree]: remove the checkout and its branch. Never throws. */
    fun rollbackWorktree(c: Created) {
        val git = gitPath() ?: return
        runCatching { run(git, c.repoRoot, listOf("worktree", "remove", "--force", c.path)) }
        runCatching { File(c.path).takeIf { it.exists() && it.path.contains("/.v77-worktrees/") }?.deleteRecursively() }
        runCatching { run(git, c.repoRoot, listOf("worktree", "prune")) }
        runCatching { run(git, c.repoRoot, listOf("branch", "-D", c.branch)) }
    }

    // ------------------------------------------------------------------ gitflow frames

    suspend fun handle(req: GitFlowRequest): GitFlowResult {
        if (req.op !in GIT_FLOW_OPS) return bad(req, "unsupported git operation")
        if (!inflight.tryAcquire()) return bad(req, "too many git operations in progress, try again shortly")
        try {
            return withTimeout(OP_TIMEOUT_MS) { runInterruptible(Dispatchers.IO) { handleBlocking(req) } }
        } catch (_: TimeoutCancellationException) {
            return bad(req, "timeout")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn("git flow ${req.op} failed", e)
            return bad(req, "git operation failed")
        } finally {
            inflight.release()
        }
    }

    private fun bad(req: GitFlowRequest, msg: String) = GitFlowResult(req.requestId, req.op, ok = false, error = msg)

    internal fun handleBlocking(req: GitFlowRequest): GitFlowResult {
        val git = gitPath() ?: return bad(req, "git is not installed on the computer")
        val dir = canonUnderHome(req.dir)?.takeIf { RcAgents.safeDir(it) }
            ?: return bad(req, if (File(req.dir).isDirectory) "dir not under home" else "dir not found")
        val top = run(git, dir, listOf("rev-parse", "--show-toplevel"))
        if (top.code != 0) return GitFlowResult(req.requestId, req.op, ok = req.op == GIT_FLOW_SUMMARY, isRepo = false, error = if (req.op == GIT_FLOW_SUMMARY) null else "not a git repository")
        val root = top.out.trim()
        return when (req.op) {
            GIT_FLOW_SUMMARY -> state(req, git, root)
            GIT_FLOW_COMMIT -> commit(req, git, root)
            GIT_FLOW_PUSH -> push(req, git, root)
            GIT_FLOW_PR -> pr(req, git, root)
            GIT_FLOW_REMOVE_WORKTREE -> removeWorktree(req, git, root)
            else -> bad(req, "unsupported git operation")
        }
    }

    private fun commit(req: GitFlowRequest, git: String, root: String): GitFlowResult {
        val msg = req.message?.trim().orEmpty()
        if (msg.isEmpty()) return state(req, git, root, ok = false, error = "a commit needs a message")
        if (msg.length > MAX_MESSAGE) return state(req, git, root, ok = false, error = "commit message too long")
        val paths = req.paths
        if (paths.size > MAX_PATHS) return state(req, git, root, ok = false, error = "too many files selected")
        paths.firstOrNull { !safeRelPath(it) }?.let { return state(req, git, root, ok = false, error = "invalid file path") }
        val st = status(git, root)
        if (st.files.isEmpty()) return state(req, git, root, ok = false, error = "nothing to commit")
        if (st.files.any { it.code == "U" }) return state(req, git, root, ok = false, error = "resolve the conflicts before committing")
        val r: Exec = if (paths.isEmpty()) {
            val add = run(git, root, listOf("add", "-A"))
            if (add.code != 0) return state(req, git, root, ok = false, error = firstLine(add.err, "git add failed"))
            run(git, root, listOf("commit", "-m", msg))
        } else {
            val add = run(git, root, listOf("add", "--") + paths)
            if (add.code != 0) return state(req, git, root, ok = false, error = firstLine(add.err, "git add failed"))
            // `-- paths` = commit ONLY these files, whatever else is staged
            run(git, root, listOf("commit", "-m", msg, "--") + paths)
        }
        return state(req, git, root, ok = r.code == 0, error = if (r.code == 0) null else firstLine(r.err.ifBlank { r.out }, "git commit failed"), output = r.out)
    }

    private fun push(req: GitFlowRequest, git: String, root: String): GitFlowResult {
        val st = status(git, root)
        val branch = st.branch ?: return state(req, git, root, ok = false, error = "detached HEAD, check out a branch first")
        if (!GitPorcelain.isValidBranchName(branch)) return state(req, git, root, ok = false, error = "invalid branch name")
        val remotes = run(git, root, listOf("remote")).out.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (remotes.isEmpty()) return state(req, git, root, ok = false, error = "no remote configured")
        val argv = if (st.upstream != null) listOf("push") else {
            val remote = if ("origin" in remotes) "origin" else remotes.first()
            listOf("push", "--set-upstream", remote, branch)
        }
        val r = run(git, root, argv, NET_TIMEOUT_MS)
        val err = if (r.timedOut) "push timed out" else if (r.code == 0) null else firstLine(r.err.lines().lastOrNull { it.isNotBlank() && !it.startsWith("hint:") } ?: r.err, "git push failed")
        return state(req, git, root, ok = r.code == 0, error = err, output = r.err.ifBlank { r.out })
    }

    private fun pr(req: GitFlowRequest, git: String, root: String): GitFlowResult {
        val gh = ghPath() ?: return state(req, git, root, ok = false, error = "gh is not installed on the computer")
        if (run(gh, root, listOf("auth", "status"), 15_000L).code != 0) return state(req, git, root, ok = false, error = "gh is not signed in (run gh auth login)")
        val st = status(git, root)
        if (st.branch == null) return state(req, git, root, ok = false, error = "detached HEAD, check out a branch first")
        if (st.upstream == null || st.ahead > 0) return state(req, git, root, ok = false, error = "push the branch first")
        val r = run(gh, root, listOf("pr", "create", "--fill"), NET_TIMEOUT_MS)
        val text = r.out.ifBlank { r.err }
        val url = URL_RE.findAll(text).lastOrNull()?.value
        // "already exists" prints the existing PR URL on stderr: treat that as a success with the link
        if (r.code == 0 || (url != null && "already exists" in r.err)) {
            return state(req, git, root, ok = true, prUrl = url, output = text)
        }
        return state(req, git, root, ok = false, error = if (r.timedOut) "gh timed out" else firstLine(r.err.ifBlank { r.out }, "gh pr create failed"))
    }

    private fun removeWorktree(req: GitFlowRequest, git: String, root: String): GitFlowResult {
        val gitDir = run(git, root, listOf("rev-parse", "--path-format=absolute", "--git-dir")).out.trim()
        val common = run(git, root, listOf("rev-parse", "--path-format=absolute", "--git-common-dir")).out.trim()
        if (gitDir.isEmpty() || gitDir == common) return state(req, git, root, ok = false, error = "this is the main checkout, not a linked worktree")
        val st = status(git, root)
        if (st.files.isNotEmpty() && !req.force) {
            return state(req, git, root, ok = false, error = "uncommitted changes, commit them or force the removal")
        }
        val mainRoot = File(common).parentFile?.path ?: return state(req, git, root, ok = false, error = "cannot find the main repository")
        val argv = buildList { add("worktree"); add("remove"); if (st.files.isNotEmpty()) add("--force"); add(root) }
        val r = run(git, mainRoot, argv)
        if (r.code != 0) return state(req, git, root, ok = false, error = firstLine(r.err, "git worktree remove failed"))
        return GitFlowResult(req.requestId, req.op, ok = true, isRepo = false)
    }

    // ------------------------------------------------------------------ state

    private data class St(val branch: String?, val upstream: String?, val ahead: Int, val behind: Int, val files: List<GitFlowFile>, val worktree: Boolean)

    private fun status(git: String, root: String): St {
        val s = run(git, root, listOf("status", "--porcelain=v1", "-z", "--branch", "--untracked-files=all"))
        val recs = s.out.split('\u0000')
        var branch: String? = null
        var upstream: String? = null
        var ahead = 0
        var behind = 0
        val files = ArrayList<GitFlowFile>()
        var i = 0
        while (i < recs.size) {
            val rec = recs[i++]
            if (rec.isEmpty()) continue
            if (rec.startsWith("## ")) {
                val h = rec.removePrefix("## ")
                when {
                    h.startsWith("HEAD (no branch)") -> branch = null
                    h.startsWith("No commits yet on ") -> branch = h.removePrefix("No commits yet on ").trim()
                    h.startsWith("Initial commit on ") -> branch = h.removePrefix("Initial commit on ").trim()
                    else -> {
                        val names = h.substringBefore(" [")
                        branch = names.substringBefore("...")
                        if ("..." in names) upstream = names.substringAfter("...")
                        Regex("ahead (\\d+)").find(h)?.let { ahead = it.groupValues[1].toInt() }
                        Regex("behind (\\d+)").find(h)?.let { behind = it.groupValues[1].toInt() }
                    }
                }
                continue
            }
            if (rec.length < 4) continue
            val x = rec[0]
            val y = rec[1]
            val path = rec.substring(3)
            if (x == 'R' || x == 'C') i++ // the next record is the rename source
            val code = when {
                x == '?' -> "?"
                x == 'U' || y == 'U' || (x == 'A' && y == 'A') || (x == 'D' && y == 'D') -> "U"
                x != ' ' -> x.toString()
                else -> y.toString()
            }
            files.add(GitFlowFile(path, code, staged = x != ' ' && x != '?'))
            if (files.size >= MAX_FILES) break
        }
        val gitDir = run(git, root, listOf("rev-parse", "--path-format=absolute", "--git-dir")).out.trim()
        val common = run(git, root, listOf("rev-parse", "--path-format=absolute", "--git-common-dir")).out.trim()
        return St(branch, upstream, ahead, behind, files, gitDir.isNotEmpty() && gitDir != common)
    }

    private fun state(req: GitFlowRequest, git: String, root: String, ok: Boolean = true, error: String? = null, prUrl: String? = null, output: String? = null): GitFlowResult {
        val st = status(git, root)
        return GitFlowResult(
            req.requestId, req.op, ok = ok, error = error, isRepo = true, branch = st.branch, upstream = st.upstream,
            ahead = st.ahead, behind = st.behind, worktree = st.worktree, files = st.files, prUrl = prUrl,
            output = output?.take(MAX_OUT)?.takeIf { it.isNotBlank() },
        )
    }

    // ------------------------------------------------------------------ helpers

    private fun canonUnderHome(raw: String): String? {
        val expanded = if (raw == "~" || raw.startsWith("~/")) home + raw.removePrefix("~") else raw
        val f = File(expanded)
        if (!f.isAbsolute || !f.isDirectory) return null
        val canon = runCatching { f.canonicalPath }.getOrNull() ?: return null
        val h = runCatching { File(home).canonicalPath }.getOrNull() ?: return null
        return canon.takeIf { it == h || it.startsWith("$h/") }
    }

    private fun safeRelPath(p: String): Boolean =
        p.isNotEmpty() && p.length <= 1024 && !p.startsWith("/") && p.none { it == '\u0000' || it.isISOControl() } &&
            p.split('/').none { it == ".." }

    private fun firstLine(text: String, fallback: String): String =
        text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(200) ?: fallback

    private class Exec(val code: Int, val out: String, val err: String, val timedOut: Boolean = false)

    /** The ONLY place that spawns a process: argv list, no shell, no stdin, no prompts, bounded output + wait. */
    private fun run(exe: String, dir: String, args: List<String>, timeoutMs: Long = LOCAL_TIMEOUT_MS): Exec {
        val pb = ProcessBuilder(listOf(exe) + args).directory(File(dir))
        pb.environment().apply {
            putAll(env)
            put("GIT_TERMINAL_PROMPT", "0")
            put("GH_PROMPT_DISABLED", "1")
            remove("GIT_ASKPASS"); remove("SSH_ASKPASS")
            put("LC_ALL", "C"); put("LANG", "C")
            put("GIT_LITERAL_PATHSPECS", "1")
        }
        return try {
            val proc = pb.start()
            proc.outputStream.close()
            val out = ChildOutput(proc.inputStream, OUT_CAP)
            val err = ChildOutput(proc.errorStream, OUT_CAP)
            val finished = try {
                proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                ProcessTree.terminateInBackground(proc)
                throw e
            }
            if (!finished) ProcessTree.terminate(proc)
            val (o, e) = ChildOutput.both(out, err, 1_500)
            if (!finished) Exec(-1, o, e, timedOut = true) else Exec(proc.exitValue(), o, e)
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            Exec(-1, "", e.message ?: "could not run ${File(exe).name}")
        }
    }

    companion object {
        const val OP_TIMEOUT_MS = 150_000L
        const val LOCAL_TIMEOUT_MS = 30_000L
        const val NET_TIMEOUT_MS = 120_000L
        const val MAX_INFLIGHT = 2
        private const val OUT_CAP = 200_000
        private const val MAX_OUT = 4_000
        private const val MAX_FILES = 500
        private const val MAX_PATHS = 500
        private const val MAX_MESSAGE = 8_000
        private val URL_RE = Regex("https?://\\S+")

        fun findOnPath(bin: String): String? =
            System.getenv("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
                .map { File(it, bin) }.firstOrNull { it.isFile && it.canExecute() }?.path
    }
}
