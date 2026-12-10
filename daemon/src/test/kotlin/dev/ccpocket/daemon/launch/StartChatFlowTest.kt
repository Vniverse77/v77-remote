package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.rc.RcAgentManager
import dev.ccpocket.daemon.rc.RcEnv
import dev.ccpocket.daemon.rc.RcExec
import dev.ccpocket.daemon.rc.RcExecResult
import dev.ccpocket.daemon.tmux.TmuxService
import dev.ccpocket.protocol.SendTmux
import dev.ccpocket.protocol.SessionStart
import dev.ccpocket.protocol.ThreadListGet
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 0.4.4 release gate: "start a session from the app and chat". A fake `claude` behaves like the real CLI on disk:
 * it is a SCRIPT (so the process is `bash .../claude`, exactly like an npm install is `node .../claude`), it is
 * started with `--session-id <uuid>`, and it writes `<projects>/<cwd-dashed>/<uuid>.jsonl` only after the FIRST
 * user message. Everything runs on a private TMUX_TMPDIR and a temp HOME.
 */
class StartChatFlowTest {
    private val tmp = Files.createTempDirectory("chatflow").toFile().canonicalFile
    private val bin = File(tmp, "bin").apply { mkdirs() }
    private val home = File(tmp, "home").apply { mkdirs() }
    private val proj = File(home, "demo").apply { mkdirs() }
    private val tmuxTmp = File(tmp, "t").apply { mkdirs() }.path
    private val claudeDir = File(home, ".claude")
    private val projects = File(claudeDir, "projects").toPath()

    private inner class IsolatedExec : RcExec {
        override fun run(argv: List<String>): RcExecResult = runCatching {
            val pb = ProcessBuilder(argv).redirectErrorStream(true)
            pb.environment()["TMUX_TMPDIR"] = tmuxTmp
            pb.environment()["HOME"] = home.path
            pb.environment()["CLAUDE_CONFIG_DIR"] = claudeDir.path
            val p = pb.start(); p.outputStream.close()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(20, TimeUnit.SECONDS); RcExecResult(p.exitValue(), out)
        }.getOrElse { RcExecResult(127, it.message ?: "") }
    }

    private val env = RcEnv(home = home.path, configHome = File(tmp, "cfg").path, path = "${bin.path}:/usr/bin:/bin", exec = IsolatedExec())
    private val uid = ProcessBuilder("id", "-u").start().inputStream.bufferedReader().readText().trim()
    private val hasTmux = runCatching { ProcessBuilder("tmux", "-V").start().waitFor() == 0 }.getOrDefault(false)
    private val tmux = TmuxService(
        socketDir = { Path.of(tmuxTmp, "tmux-$uid").takeIf { Files.isDirectory(it) } },
        claudeProjects = { projects },
        rcAgents = { RcAgentManager(env) { }.all() },
    )
    private val catalog = AgentCatalogService(path = { env.path }, home = home.path)
    private val holders = ThreadHolders(agentsDir = { env.agentsDir }, processes = { emptyList() })
    private val launcher = SessionLauncher(catalog, tmux, { env }, home.path, { false }, { false }, { "t001" }, 16, holders = holders)

    @AfterTest
    fun cleanup() {
        File(tmuxTmp, "tmux-$uid").listFiles().orEmpty().forEach { s -> IsolatedExec().run(listOf("tmux", "-L", s.name, "kill-server")) }
        tmp.deleteRecursively()
    }

    /** Real CLI behaviour: id from --session-id/--resume, transcript created by the first user message. */
    private fun installFakeClaude() {
        File(bin, "claude").apply {
            writeText(
                """#!/usr/bin/env bash
case "${'$'}1" in --version) echo 2.1.0; exit 0;; auth) echo '{"loggedIn":true}'; exit 0;; esac
sid=""
while [ ${'$'}# -gt 0 ]; do case "${'$'}1" in --session-id|--resume) sid="${'$'}2"; shift;; esac; shift; done
cwd=${'$'}(pwd -P)
dir="${'$'}CLAUDE_CONFIG_DIR/projects/${'$'}(printf '%s' "${'$'}cwd" | sed 's/[^A-Za-z0-9-]/-/g')"
f="${'$'}dir/${'$'}sid.jsonl"
echo "fake claude ready"
while IFS= read -r line; do
  [ -z "${'$'}line" ] && continue
  mkdir -p "${'$'}dir"
  printf '{"type":"user","uuid":"u%s","cwd":"%s","sessionId":"%s","timestamp":"2026-12-01T10:00:00Z","message":{"role":"user","content":"%s"}}\n' "${'$'}RANDOM" "${'$'}cwd" "${'$'}sid" "${'$'}line" >> "${'$'}f"
  printf '{"type":"assistant","timestamp":"2026-12-01T10:00:01Z","message":{"role":"assistant","model":"claude-sonnet-5-5","content":[{"type":"text","text":"Echo: %s"}],"usage":{"input_tokens":5,"output_tokens":3}}}\n' "${'$'}line" >> "${'$'}f"
  echo "Echo: ${'$'}line"
done
"""
            )
            setExecutable(true)
        }
    }

    private fun listNow() = runBlocking { tmux.list() }

    private fun awaitTrue(ms: Long = 8_000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(50) }
        return cond()
    }

    @Test
    fun launch_first_message_transcript_then_live_not_imported_and_resume_allowed() = runBlocking {
        if (!hasTmux) return@runBlocking
        installFakeClaude()
        val r = launcher.startBlocking(SessionStart("rid", "claude", proj.path, name = "demo", keepAlive = false))
        assertTrue(r.ok, r.error)
        val ref = r.sessionRef!!
        assertEquals("v77-demo:demo", ref)
        val sid = RcAgentManager(env) { }.load("demo")!!.sessionId!!

        // before the first message: the pane is the app's, but there is no transcript yet -> still "waiting"
        assertTrue(awaitTrue { listNow().any { it.id == ref } })
        val waiting = listNow().single { it.id == ref }
        assertEquals("claude", waiting.agent)
        assertNull(waiting.sessionId, "no transcript yet: the app keeps the waiting screen")
        assertEquals(proj.canonicalPath, waiting.workdir)

        // first message typed through tmux (what the waiting screen does)
        assertTrue(awaitTrue { runBlocking { tmux.read(dev.ccpocket.protocol.ReadTmux(ref)) }.text.contains("fake claude ready") })
        assertNull(tmux.send(SendTmux(ref, text = "hello gate", enter = true)))
        val dir = projects.resolve(proj.canonicalPath.replace(Regex("[^A-Za-z0-9-]"), "-"))
        assertTrue(awaitTrue { Files.isRegularFile(dir.resolve("$sid.jsonl")) }, "fake claude writes the transcript after the first message")

        // the list now reports the conversation: the app switches from "waiting" to the live chat by itself
        assertTrue(awaitTrue { listNow().single { it.id == ref }.sessionId == sid }, "session id appears with the transcript")
        val live = listNow().single { it.id == ref }
        assertEquals(proj.canonicalPath, live.workdir)

        // the same conversation is in the thread list, held by OUR OWN RC agent (so the app must not show it as imported)
        val history = ThreadHistoryService(holders, { projects }, { tmp.toPath().resolve("no-codex") }, home = { home.path })
        val entry = history.listBlocking(ThreadListGet("l", proj.path)).threads.single { it.threadId == sid }
        assertEquals("demo", entry.heldBy)
        assertEquals("demo", holders.pinnedAgent("claude", sid))

        // resume of our own running session is allowed and points at that very tmux session (no second writer)
        val again = launcher.startBlocking(SessionStart("r2", "claude", proj.path, resume = sid, keepAlive = false))
        assertTrue(again.ok, again.error)
        assertEquals(ref, again.sessionRef)
        assertEquals(1, RcAgentManager(env) { }.all().size, "no second agent was created")

        // a conversation held by somebody else is still refused
        val foreign = ThreadHolders(agentsDir = { File(tmp, "none") }, processes = { listOf(ThreadHolders.Proc(4242, "/usr/bin/node", listOf("/x/bin/claude", "--resume", "cafe1234-0000-4000-8000-000000000009"))) })
        val l2 = SessionLauncher(catalog, tmux, { env }, home.path, { false }, { false }, { "t002" }, 16, holders = foreign)
        assertEquals("held by claude process 4242", l2.startBlocking(SessionStart("r3", "claude", proj.path, resume = "cafe1234-0000-4000-8000-000000000009", keepAlive = false)).error)
        assertNotNull(live.cwd)
    }

    @Test
    fun agentNameOf_sees_through_interpreters() {
        assertEquals("claude", TmuxService.agentNameOf(listOf("/home/u/.local/bin/claude", "--session-id", "x")))
        assertEquals("claude", TmuxService.agentNameOf(listOf("/usr/bin/env", "bash", "/x/bin/claude", "--resume", "i")))
        assertEquals("claude", TmuxService.agentNameOf(listOf("node", "/usr/lib/node_modules/@anthropic-ai/claude-code/cli.js")))
        assertEquals("codex", TmuxService.agentNameOf(listOf("node", "/x/bin/codex", "resume", "i")))
        assertNull(TmuxService.agentNameOf(listOf("bash", "/home/u/.config/v77-remote/agents/demo.sh")))
        assertNull(TmuxService.agentNameOf(listOf("vim", "claude")))
        // an arbitrary script that merely carries the name is NOT an agent
        assertNull(TmuxService.agentNameOf(listOf("node", "/tmp/claude.js", "--resume", "i")))
        assertNull(TmuxService.agentNameOf(listOf("node", "/tmp/claude", "--resume", "i")))
        assertNull(TmuxService.agentNameOf(listOf("python3", "/home/u/proj/codex.py")))
    }

    @Test
    fun resolveHosted_never_copies_the_config_id_onto_another_agent() {
        val cfg = dev.ccpocket.daemon.rc.RcAgentConfig("n", "claude", "/home/u/p", "v77-n", "n", sessionId = "cfgid1234", started = true)
        val svc = TmuxService(rcAgents = { listOf(cfg) })
        val probed = TmuxService.Hosted("codex", null, "/home/u/q")
        val h = svc.resolveHosted("v77-n", "n", "/home/u/z", probed)!!
        assertEquals("codex", h.agent); assertNull(h.sessionId); assertEquals("/home/u/q", h.workdir)
        // same agent still completes from the config (agy has no transcript check)
        val agyCfg = cfg.copy(agent = "agy")
        val h2 = TmuxService(rcAgents = { listOf(agyCfg) }).resolveHosted("v77-n", "n", null, TmuxService.Hosted("agy", null, null))!!
        assertEquals("cfgid1234", h2.sessionId)
    }
}
