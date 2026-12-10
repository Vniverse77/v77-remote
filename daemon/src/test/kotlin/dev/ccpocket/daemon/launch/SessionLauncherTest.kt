package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.rc.RcAgentManager
import dev.ccpocket.daemon.rc.RcAgents
import dev.ccpocket.daemon.rc.RcEnv
import dev.ccpocket.daemon.rc.RcExec
import dev.ccpocket.daemon.rc.RcExecResult
import dev.ccpocket.daemon.tmux.TmuxService
import dev.ccpocket.protocol.SessionSetModel
import dev.ccpocket.protocol.SessionStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionLauncherTest {
    private val tmp = Files.createTempDirectory("launch-test").toFile()
    private val bin = File(tmp, "bin").apply { mkdirs() }
    private val home = File(tmp, "home").apply { mkdirs() }.canonicalFile
    private val proj = File(home, "proj").apply { mkdirs() }
    private val tmuxTmp = File(tmp, "t").apply { mkdirs() }.path
    private val sockets = mutableListOf<String>()

    /** Runs real commands but with a private TMUX_TMPDIR so the owner's tmux servers are never touched. */
    private inner class IsolatedExec : RcExec {
        override fun run(argv: List<String>): RcExecResult = runCatching {
            val pb = ProcessBuilder(argv).redirectErrorStream(true)
            pb.environment()["TMUX_TMPDIR"] = tmuxTmp
            val p = pb.start(); p.outputStream.close()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(20, TimeUnit.SECONDS); RcExecResult(p.exitValue(), out)
        }.getOrElse { RcExecResult(127, it.message ?: "") }
    }

    private fun fake(name: String, body: String) = File(bin, name).apply { writeText("#!/usr/bin/env bash\n$body\n"); setExecutable(true) }
    private val env = RcEnv(home = home.path, configHome = File(tmp, "cfg").path, path = "${bin.path}:/usr/bin:/bin", exec = IsolatedExec())
    private val catalog = AgentCatalogService(path = { env.path }, home = home.path)
    private val uid = ProcessBuilder("id", "-u").start().inputStream.bufferedReader().readText().trim()
    private val tmux = TmuxService(socketDir = { Path.of(tmuxTmp, "tmux-$uid").takeIf { Files.isDirectory(it) } })
    private fun launcher(root: Boolean = false, maxAgents: Int = 16, e: RcEnv = env) = SessionLauncher(catalog, tmux, { e }, home.path, { root }, { false }, { "t001" }, maxAgents)

    private fun req(agent: String = "claude", dir: String = proj.path) = SessionStart("r1", agent, dir)

    @AfterTest
    fun cleanup() {
        // only OUR private tmux servers (TMUX_TMPDIR points into the temp dir)
        File(tmuxTmp, "tmux-$uid").listFiles().orEmpty().forEach { s ->
            IsolatedExec().run(listOf("tmux", "-L", s.name, "kill-server"))
        }
        tmp.deleteRecursively()
    }

    @Test
    fun rejects_root_unknown_missing_agent_bad_dir_and_bad_model() {
        fake("claude", "sleep 300")
        assertEquals("refusing to run as root", launcher(root = true).startBlocking(req()).error)
        assertEquals("unknown agent", launcher().startBlocking(req("nope")).error)
        assertEquals("agent not installed", launcher().startBlocking(req("codex")).error)
        assertEquals("dir not found", launcher().startBlocking(req(dir = File(home, "missing").path)).error)
        assertEquals("dir not found", launcher().startBlocking(req(dir = "relative/dir")).error)
        val outside = File(tmp, "outside").apply { mkdirs() }
        assertEquals("dir not found", launcher().startBlocking(req(dir = outside.path)).error)
        assertEquals("dir not found", launcher().startBlocking(req(dir = "/")).error)
        // a symlink inside home that points outside must not smuggle the dir in
        val link = File(home, "link"); Files.createSymbolicLink(link.toPath(), outside.toPath())
        assertEquals("dir not found", launcher().startBlocking(req(dir = link.path)).error)
        assertEquals("model not supported", launcher().startBlocking(SessionStart("r", "claude", proj.path, model = "x; rm -rf /")).error)
        assertEquals("invalid name", launcher().startBlocking(SessionStart("r", "claude", proj.path, name = "Bad Name")).error)
        assertEquals("name is reserved", launcher().startBlocking(SessionStart("r", "claude", proj.path, name = "claude")).error)
    }

    @Test
    fun model_flags_per_agent() {
        assertEquals(listOf("claude", "--model", "opus", "--session-id", "I", "--remote-control", "n"), RcAgents.newArgv("claude", "claude", "I", "n", "opus"))
        assertEquals(listOf("codex", "-m", "gpt-5.6-sol", "resume", "abc"), RcAgents.resumeArgv("codex", "codex", "abc", "n", "gpt-5.6-sol"))
        assertEquals(listOf("agy", "--model", "m", "--conversation", "c"), RcAgents.resumeArgv("agy", "agy", "c", "n", "m"))
        assertEquals(listOf("claude", "--resume", "c", "--remote-control", "n"), RcAgents.resumeArgv("claude", "claude", "c", "n"))
    }

    @Test
    fun start_creates_a_tmux_session_listed_by_the_session_list_with_model_and_resume() {
        fake("claude", """case "${'$'}1" in --version) echo 2.1.0;; auth) echo '{"loggedIn":true}';; *) sleep 300;; esac""")
        val r = launcher().startBlocking(SessionStart("rid", "claude", proj.path, model = "opus", resume = "0b6b8a52-0000-4000-8000-000000000001", keepAlive = false))
        assertTrue(r.ok, r.error)
        assertEquals("rid", r.requestId)
        assertEquals("v77-claude-proj-t001:claude-proj-t001", r.sessionRef)
        val listed = runBlocking { tmux.list() }.map { it.id }
        assertTrue(r.sessionRef in listed, "$listed")
        val wrapper = File(env.agentsDir, "claude-proj-t001.sh").readText()
        assertTrue("'--model' 'opus'" in wrapper && "'--resume'" in wrapper, wrapper)
        assertTrue("0b6b8a52-0000-4000-8000-000000000001" in File(env.agentsDir, "claude-proj-t001.json").readText())
    }

    @Test
    fun resume_is_refused_while_a_pinned_rc_agent_or_live_process_holds_the_conversation() {
        fake("claude", """case "${'$'}1" in --version) echo 2.1.0;; auth) echo '{"loggedIn":true}';; *) sleep 300;; esac""")
        val id = "0b6b8a52-0000-4000-8000-000000000001"
        val running = ThreadHolders.Proc(4242, "/usr/bin/node", listOf("/x/bin/claude", "--resume", "cafe1234-0000-4000-8000-000000000009"))
        val holders = ThreadHolders(agentsDir = { env.agentsDir }, processes = { listOf(running) })
        fun l(suffix: String) = SessionLauncher(catalog, tmux, { env }, home.path, { false }, { false }, { suffix }, 16, holders = holders)
        // a free conversation resumes; the new agent then PINS it
        assertTrue(l("t001").startBlocking(SessionStart("r1", "claude", proj.path, name = "first", resume = id, keepAlive = false)).ok)
        // the holder is OUR OWN running RC agent: the second open is that same live session, never a second writer
        val second = l("t002").startBlocking(SessionStart("r2", "claude", proj.path, name = "second", resume = id, keepAlive = false))
        assertTrue(second.ok); assertEquals("v77-first:first", second.sessionRef)
        // a live `claude --resume <id>` process holds its conversation too
        val third = l("t003").startBlocking(SessionStart("r3", "claude", proj.path, name = "third", resume = "cafe1234-0000-4000-8000-000000000009", keepAlive = false))
        assertEquals("held by claude process 4242", third.error)
        // nothing was created for the refused starts
        assertNull(RcAgentManager(env) { }.load("second")); assertNull(RcAgentManager(env) { }.load("third"))
    }

    @Test
    fun parallel_starts_of_one_conversation_let_exactly_one_through() {
        fake("claude", """case "${'$'}1" in --version) echo 2.1.0;; auth) echo '{"loggedIn":true}';; *) sleep 300;; esac""")
        val id = "0b6b8a52-0000-4000-8000-0000000000aa"
        val l = SessionLauncher(catalog, tmux, { env }, home.path, { false }, { false }, { "t001" }, 16,
            holders = ThreadHolders(agentsDir = { env.agentsDir }, processes = { emptyList() }))
        val go = java.util.concurrent.CountDownLatch(1)
        val results = java.util.concurrent.ConcurrentLinkedQueue<Boolean>()
        val ts = listOf("pa", "pb").map { n ->
            Thread { go.await(); results += l.startBlocking(SessionStart("r-$n", "claude", proj.path, name = n, resume = id, keepAlive = false)).ok }.also { it.start() }
        }
        go.countDown(); ts.forEach { it.join() }
        assertEquals(2, results.count { it }, "both calls are answered, with the one session")
        assertEquals(1, RcAgentManager(env) { }.all().size, "two writers on one transcript")
    }

    @Test
    fun set_model_errors_and_agent_switch() {
        fake("claude", "sleep 300")
        val l = launcher()
        assertEquals("no such session", runBlocking { l.setModel(SessionSetModel("v77-x:nope", "opus")) }.error)
        val ref = l.startBlocking(SessionStart("r", "claude", proj.path, keepAlive = false)).sessionRef!!
        val sw = runBlocking { l.setModel(SessionSetModel(ref, "opus", agent = "codex")) }
        assertFalse(sw.ok); assertNotNull(sw.error)
        assertEquals("model not supported", runBlocking { l.setModel(SessionSetModel(ref, "a b")) }.error)
        // a pane that is not a recognised agent cannot be switched: clear error, not a crash
        assertFalse(runBlocking { l.setModel(SessionSetModel(ref, "opus")) }.ok)
    }

    @Test
    fun refuses_when_agent_cap_reached() {
        fake("claude", "sleep 300")
        assertTrue(launcher(maxAgents = 1).startBlocking(SessionStart("r", "claude", proj.path, name = "one")).ok)
        val r = launcher(maxAgents = 1).startBlocking(SessionStart("r", "claude", proj.path, name = "two"))
        assertFalse(r.ok); assertTrue(r.error!!.startsWith("too many agents"))
    }

    @Test
    fun duplicate_name_is_refused_and_first_agent_survives() {
        fake("claude", "sleep 300")
        assertTrue(launcher().startBlocking(SessionStart("r", "claude", proj.path, name = "dup")).ok)
        assertEquals("name already in use", launcher().startBlocking(SessionStart("r", "claude", proj.path, name = "dup")).error)
        assertNotNull(RcAgentManager(env) { }.load("dup"))
        assertTrue(env.exec.run(listOf("tmux", "-L", "v77-dup", "has-session", "-t", "=dup")).ok)
    }

    @Test
    fun dir_with_shell_or_unit_metacharacters_is_refused() {
        fake("claude", "sleep 300")
        val bad = File(home, "a\$(x)").apply { mkdirs() }
        assertEquals("dir has unsupported characters", launcher().startBlocking(req(dir = bad.path)).error)
    }

    @Test
    fun add_refuses_a_dir_that_resolves_outside_home() {
        fake("claude", "sleep 300")
        val outside = File(tmp, "out").apply { mkdirs() }
        val link = File(home, "swap"); Files.createSymbolicLink(link.toPath(), outside.toPath())
        val log = mutableListOf<String>()
        assertFalse(RcAgentManager(env) { log += it }.add("claude", "sw", link.path, RcAgentManager.Mode.Foreground))
        assertTrue(log.any { "not under home" in it })
        assertEquals(null, RcAgentManager(env) { }.load("sw"))
    }

    @Test
    fun timeout_rolls_back_the_unit_this_call_created() {
        fake("claude", "sleep 300")
        val slow = object : RcExec { // blocks (interruptibly) on the tmux start, after the files were written
            override fun run(argv: List<String>): RcExecResult {
                if ("new-session" in argv) { try { Thread.sleep(60_000) } catch (_: InterruptedException) { Thread.currentThread().interrupt(); return RcExecResult(130, "") } }
                return IsolatedExec().run(argv)
            }
        }
        val e = env.copy(exec = slow)
        val l = SessionLauncher(catalog, tmux, { e }, home.path, { false }, { false }, { "t001" }, 16)
        val r = runBlocking { kotlinx.coroutines.withTimeoutOrNull(3_000) { l.start(SessionStart("r", "claude", proj.path, name = "slow")) } }
        // start() itself times out at 20 s; here the outer cancel exercises the same rollback path
        assertEquals(null, r)
        assertEquals(null, RcAgentManager(env) { }.load("slow"))
        assertFalse(File(env.agentsDir, "slow.sh").exists())
    }

    @Test
    fun timeout_cleanup_runs_with_the_interrupt_cleared_and_keeps_the_claim() {
        fake("claude", "sleep 300")
        val seen = java.util.concurrent.CopyOnWriteArrayList<Pair<Boolean, List<String>>>()
        val slow = object : RcExec {
            override fun run(argv: List<String>): RcExecResult {
                if ("new-session" in argv) {
                    try {
                        Thread.sleep(60_000)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return RcExecResult(130, "")
                    }
                }
                seen += Thread.currentThread().isInterrupted to argv
                return IsolatedExec().run(argv)
            }
        }
        val e = env.copy(exec = slow)
        val l = SessionLauncher(catalog, tmux, { e }, home.path, { false }, { false }, { "t001" }, 16)
        val r = runBlocking { kotlinx.coroutines.withTimeoutOrNull(3_000) { l.start(SessionStart("r", "claude", proj.path, name = "slow")) } }
        assertEquals(null, r)
        val kills = seen.filter { (_, argv) -> "kill-session" in argv }
        assertTrue(kills.isNotEmpty(), "rollback must still kill the session this call claimed: $seen")
        assertTrue(kills.all { (interrupted, _) -> !interrupted }, "kill ran while the thread was still interrupted: $kills")
        assertEquals(null, RcAgentManager(env) { }.load("slow"))
        assertFalse(File(env.agentsDir, "slow.sh").exists())
    }

    @Test
    fun generateName_refuses_a_taken_fallback_instead_of_reusing_it() {
        fake("claude", "sleep 300")
        assertNull(launcher().generateName("claude", proj.path) { true })
        val l = SessionLauncher(
            catalog, tmux, { env }, home.path, { false }, { false }, { "t001" }, 16,
            fallbackId = { "t001" },
        )
        assertTrue(l.startBlocking(SessionStart("r", "claude", proj.path, name = "claude-proj-t001", keepAlive = false)).ok)
        assertTrue(l.startBlocking(SessionStart("r", "claude", proj.path, name = "claude-t001", keepAlive = false)).ok)
        val refused = l.startBlocking(SessionStart("r2", "claude", proj.path, keepAlive = false))
        assertEquals("could not allocate a name", refused.error)
        assertEquals(listOf("claude-proj-t001", "claude-t001"), RcAgentManager(env) { }.all().map { it.name }.sorted())
        assertTrue(env.exec.run(listOf("tmux", "-L", "v77-claude-proj-t001", "has-session", "-t", "=claude-proj-t001")).ok)
        assertTrue(env.exec.run(listOf("tmux", "-L", "v77-claude-t001", "has-session", "-t", "=claude-t001")).ok)
    }

    @Test
    fun at_most_two_starts_in_flight() {
        fake("claude", "sleep 300")
        val gate = java.util.concurrent.CountDownLatch(1)
        val blocking = object : RcExec {
            override fun run(argv: List<String>): RcExecResult {
                if ("new-session" in argv) gate.await(10, TimeUnit.SECONDS)
                return IsolatedExec().run(argv)
            }
        }
        val e = env.copy(exec = blocking)
        val l = launcher(e = e)
        val r = runBlocking {
            val a = this.async { l.start(SessionStart("a", "claude", proj.path, name = "ia")) }
            val b = this.async { l.start(SessionStart("b", "claude", proj.path, name = "ib")) }
            kotlinx.coroutines.delay(800)
            val third = l.start(SessionStart("c", "claude", proj.path, name = "ic"))
            gate.countDown(); a.await(); b.await()
            third
        }
        assertFalse(r.ok); assertTrue(r.error!!.startsWith("too many session starts"))
    }

    @Test
    fun root_check_is_by_uid_not_name() {
        assertEquals(uid == "0", SessionLauncher.effectiveUidIsRoot())
    }

    @Test
    fun an_open_of_a_pinned_session_needs_a_live_agent_process_in_the_pane() {
        fake("claude", """case "${'$'}1" in --version) echo 2.1.0;; auth) echo '{"loggedIn":true}';; *) sleep 300;; esac""")
        val id = "0b6b8a52-0000-4000-8000-0000000000bb"
        val holders = ThreadHolders(agentsDir = { env.agentsDir }, processes = { emptyList() })
        fun l(runs: Boolean) = SessionLauncher(catalog, tmux, { env }, home.path, { false }, { false }, { "t001" }, 16, holders = holders, paneRuns = { _, _, _ -> runs }, paneGraceMs = 0)
        assertTrue(l(true).startBlocking(SessionStart("r1", "claude", proj.path, name = "first", resume = id, keepAlive = false)).ok)
        // the tmux session and the pin exist, the agent process is gone: that is not a live session
        val dead = l(false).ownRunningSession("claude", id)
        assertNull(dead)
        assertEquals("v77-first:first", l(true).ownRunningSession("claude", id))
        // the real check: a pane whose tree has no claude on that id is not a hit
        assertFalse(SessionLauncher.paneRunsConversation(ProcessHandle.current().pid(), "claude", id))
    }
}
