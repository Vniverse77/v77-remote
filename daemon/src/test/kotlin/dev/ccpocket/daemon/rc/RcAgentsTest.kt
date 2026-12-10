package dev.ccpocket.daemon.rc

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RcAgentsTest {
    private val tmp = Files.createTempDirectory("rc-test").toFile()

    private fun fakeBin(dir: File, name: String, body: String = "exit 0"): File =
        File(dir, name).apply { writeText("#!/usr/bin/env bash\n$body\n"); setExecutable(true) }

    private class Recorder(val answers: (List<String>) -> RcExecResult = { RcExecResult(0, "") }) : RcExec {
        val calls = mutableListOf<List<String>>()
        override fun run(argv: List<String>): RcExecResult { calls += argv; return answers(argv) }
    }

    @Test
    fun detection_finds_only_agents_on_path_and_refuses_versioned_paths() {
        val bin = File(tmp, "bin").apply { mkdirs() }
        fakeBin(bin, "claude"); fakeBin(bin, "agy")
        val versions = File(tmp, "x/versions/1.0").apply { mkdirs() }
        fakeBin(versions, "grok")
        val d = RcAgents.detect("${bin.path}:${versions.path}")
        assertNotNull(d["claude"]); assertNotNull(d["agy"])
        assertNull(d["codex"]); assertNull(d["grok"])
    }

    @Test
    fun socket_names_reuse_the_daemon_labelled_ones_for_default_names() {
        assertEquals("claude", RcAgents.socketFor("claude", "claude"))
        assertEquals("agy", RcAgents.socketFor("agy", "agy"))
        assertEquals("v77-work", RcAgents.socketFor("work", "claude"))
        assertEquals("v77-codex", RcAgents.socketFor("codex", "codex"))
    }

    @Test
    fun resume_argv_per_agent() {
        assertEquals(listOf("/b/claude", "--session-id", "U", "--remote-control", "n"), RcAgents.newArgv("claude", "/b/claude", "U", "n"))
        assertEquals(listOf("/b/claude", "--resume", "U", "--remote-control", "n"), RcAgents.resumeArgv("claude", "/b/claude", "U", "n"))
        assertEquals(listOf("/b/codex", "resume", "U"), RcAgents.resumeArgv("codex", "/b/codex", "U", "n"))
        assertEquals(listOf("/b/codex", "resume", "--last"), RcAgents.fallbackArgv("codex", "/b/codex"))
        assertEquals(listOf("/b/agy", "--conversation", "U"), RcAgents.resumeArgv("agy", "/b/agy", "U", "n"))
        assertEquals(listOf("/b/agy", "--continue"), RcAgents.fallbackArgv("agy", "/b/agy"))
        assertEquals(listOf("/b/grok", "--session-id", "U"), RcAgents.newArgv("grok", "/b/grok", "U", "n"))
        assertEquals(listOf("/b/grok", "--resume", "U"), RcAgents.resumeArgv("grok", "/b/grok", "U", "n"))
        assertEquals(listOf("/b/codex"), RcAgents.newArgv("codex", "/b/codex", "U", "n"))
        assertTrue(RcAgents.pinsUpfront("claude") && RcAgents.pinsUpfront("grok"))
        assertFalse(RcAgents.pinsUpfront("codex") || RcAgents.pinsUpfront("agy"))
    }

    @Test
    fun unit_file_has_restart_policy_own_socket_and_no_login_dependency() {
        val cfg = RcAgents.newConfig("work", "claude", "/home/u/proj")
        val unit = RcAgents.renderUnit(cfg, "/usr/bin/tmux", "/home/u/.config/v77-remote/agents/work.sh", "/home/u/.local/bin:/usr/bin")
        assertTrue("Type=forking" in unit)
        assertTrue("Restart=always" in unit)
        assertTrue("-L \"v77-work\" new-session -d -s \"work\"" in unit)
        assertTrue("-c \"/home/u/proj\"" in unit)
        assertTrue("WantedBy=default.target" in unit)
        assertTrue("v77-rc-work.service" == RcAgents.unitName("work"))
    }

    @Test
    fun add_dry_run_writes_nothing_and_runs_nothing() {
        val rec = Recorder()
        val bin = File(tmp, "bin").apply { mkdirs() }; fakeBin(bin, "claude")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = bin.path, exec = rec)
        val lines = mutableListOf<String>()
        val ok = RcAgentManager(env, lines::add).add("claude", "claude", tmp.path, dryRun = true)
        assertTrue(ok)
        assertTrue(rec.calls.isEmpty())
        assertFalse(File(tmp, "cfg").exists())
        val text = lines.joinToString("\n")
        assertTrue("[Service]" in text && "systemctl --user enable --now v77-rc-claude.service" in text)
        assertTrue("--session-id" in text)
    }

    @Test
    fun add_pins_one_id_and_keeps_it_when_added_again() {
        val rec = Recorder()
        val bin = File(tmp, "bin").apply { mkdirs() }; fakeBin(bin, "claude")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = bin.path, exec = rec)
        val m = RcAgentManager(env) {}
        assertTrue(m.add("claude", "a", tmp.path))
        val id = m.load("a")!!.sessionId
        assertNotNull(id)
        assertTrue(m.unitFile("a").isFile)
        assertTrue(rec.calls.any { it.take(3) == listOf("systemctl", "--user", "enable") })
        assertTrue(m.add("claude", "a", tmp.path))
        assertEquals(id, m.load("a")!!.sessionId)
        assertTrue(m.remove("a"))
        assertNull(m.load("a")); assertFalse(m.unitFile("a").exists())
    }

    @Test
    fun add_rejects_missing_agent_bad_name_and_missing_dir() {
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = "", exec = Recorder())
        val m = RcAgentManager(env) {}
        assertFalse(m.add("claude", "x", tmp.path))
        assertFalse(m.add("nope", "x", tmp.path))
        val bin = File(tmp, "bin").apply { mkdirs() }; fakeBin(bin, "claude")
        val env2 = env.copy(path = bin.path)
        assertFalse(RcAgentManager(env2) {}.add("claude", "Bad Name", tmp.path))
        assertFalse(RcAgentManager(env2) {}.add("claude", "x", "/definitely/not/here"))
    }

    /** Runs the generated wrapper for real (no tmux, no systemd) with a fake agent that logs its argv. */
    private fun runWrapper(agent: String, setup: (File, File) -> Unit = { _, _ -> }): Triple<RcAgentManager, File, File> {
        val bin = File(tmp, "bin").apply { mkdirs() }
        val argvLog = File(tmp, "argv.log")
        fakeBin(bin, agent, """echo "${'$'}*" >> '${argvLog.path}'; ${if (agent == "claude") "mkdir -p \"${'$'}CLAUDE_CONFIG_DIR/projects/p\"; for a in \"${'$'}@\"; do prev=${'$'}cur; cur=${'$'}a; [ \"${'$'}prev\" = --session-id ] && : > \"${'$'}CLAUDE_CONFIG_DIR/projects/p/${'$'}a.jsonl\"; done" else "true"}""")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = bin.path, exec = Recorder())
        val m = RcAgentManager(env) {}
        val work = File(tmp, "work").apply { mkdirs() }
        assertTrue(m.add(agent, "t", work.path, RcAgentManager.Mode.Foreground.let { RcAgentManager.Mode.Systemd }))
        setup(work, bin)
        return Triple(m, argvLog, work)
    }

    private fun exec(m: RcAgentManager, extraEnv: Map<String, String> = emptyMap()): Int {
        val pb = ProcessBuilder("bash", m.wrapperFile("t").path).redirectErrorStream(true)
        pb.environment()["CLAUDE_CONFIG_DIR"] = File(tmp, "claude-home").path
        pb.environment()["V77_RC_PIN_DELAY"] = "0"
        pb.environment().putAll(extraEnv)
        val p = pb.start(); p.inputStream.readBytes(); p.waitFor(30, TimeUnit.SECONDS)
        return p.exitValue()
    }

    @Test
    fun wrapper_starts_claude_with_session_id_then_resumes_the_same_id() {
        val (m, argvLog, _) = runWrapper("claude")
        val id = m.load("t")!!.sessionId!!
        exec(m); Thread.sleep(300)
        exec(m)
        val lines = argvLog.readLines()
        assertEquals("--session-id $id --remote-control t", lines[0])
        assertEquals("--resume $id --remote-control t", lines[1])
        assertEquals(id, m.load("t")!!.sessionId)
    }

    @Test
    fun wrapper_learns_agy_conversation_then_resumes_it_by_id() {
        val (m, argvLog, _) = runWrapper("agy") { _, _ -> }
        val agyHome = File(tmp, "agyhome")
        val conv = File(agyHome, "conversations").apply { mkdirs() }
        // the "agy" fake writes a conversation db when it runs
        val bin = File(tmp, "bin")
        fakeBin(bin, "agy", """echo "${'$'}*" >> '${argvLog.path}'; [ "${'$'}1" = --conversation ] || : > '${conv.path}/11111111-2222-3333-4444-555555555555.db'""")
        val env = mapOf("AGY_HOME" to agyHome.path)
        exec(m, env)
        Thread.sleep(300)
        assertEquals("11111111-2222-3333-4444-555555555555", m.load("t")!!.sessionId)
        assertTrue(m.load("t")!!.started)
        exec(m, env)
        val lines = argvLog.readLines()
        assertEquals("", lines[0])
        assertEquals("--conversation 11111111-2222-3333-4444-555555555555", lines[1])
    }

    @Test
    fun status_reports_stopped_when_no_tmux_session_and_no_dialog() {
        val rec = Recorder { if (it.contains("has-session")) RcExecResult(1, "") else RcExecResult(0, "inactive") }
        val bin = File(tmp, "bin").apply { mkdirs() }; fakeBin(bin, "claude")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = bin.path, exec = rec)
        val lines = mutableListOf<String>()
        val m = RcAgentManager(env, lines::add)
        m.add("claude", "a", tmp.path)
        lines.clear()
        assertFalse(m.printStatus())
        assertTrue(lines.any { "stopped" in it })
    }

    @Test
    fun status_warns_when_a_dialog_is_on_screen() {
        val screen = """
            |Do you want to proceed?
            |  1. Yes
            |  2. No
            |
            | Enter to confirm · Esc to cancel
        """.trimMargin()
        val rec = Recorder { if (it.contains("capture-pane")) RcExecResult(0, screen) else RcExecResult(0, "active") }
        val bin = File(tmp, "bin").apply { mkdirs() }; fakeBin(bin, "claude")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = bin.path, exec = rec)
        val lines = mutableListOf<String>()
        val m = RcAgentManager(env, lines::add)
        m.add("claude", "a", tmp.path)
        lines.clear()
        assertFalse(m.printStatus())
        assertTrue(lines.any { "dialog is waiting" in it })
    }

    @Test
    fun unit_escapes_dollar_and_rejects_control_chars() {
        val cfg = RcAgents.newConfig("work", "claude", "/home/u/a\$HOME b")
        val unit = RcAgents.renderUnit(cfg, "/usr/bin/tmux", "/w.sh", "/usr/bin")
        assertTrue("a\$\$HOME b" in unit)
        assertFailsWith<IllegalArgumentException> { RcAgents.renderUnit(cfg.copy(dir = "/home/u/x\nExecStart=/bin/evil"), "/usr/bin/tmux", "/w.sh", "/usr/bin") }
        assertFailsWith<IllegalArgumentException> { RcAgents.renderUnit(cfg.copy(socket = "a\u0001b"), "/usr/bin/tmux", "/w.sh", "/usr/bin") }
    }

    @Test
    fun systemExec_rethrows_interrupt_instead_of_returning() {
        var result: RcExecResult? = null
        var thrown = false
        val worker = Thread {
            try {
                result = SystemExec.run(listOf("sleep", "30"))
            } catch (_: InterruptedException) {
                thrown = true
            }
        }
        worker.start()
        Thread.sleep(400)
        worker.interrupt()
        worker.join(5_000)
        assertFalse(worker.isAlive)
        assertTrue(thrown)
        assertNull(result)
    }

    @Test
    fun wrapper_rechecks_the_physical_dir_and_refuses_a_symlink_escape() {
        val (m, argvLog, _) = runWrapper("claude")
        val dir = File(m.load("t")!!.dir)
        val outside = Files.createTempDirectory("v77-rc-out").toFile()
        val parked = File(dir.parentFile, "work-parked")
        try {
            assertTrue(dir.renameTo(parked))
            Files.createSymbolicLink(dir.toPath(), outside.toPath())
            val pb = ProcessBuilder("bash", m.wrapperFile("t").path).redirectErrorStream(true)
            pb.environment()["CLAUDE_CONFIG_DIR"] = File(tmp, "claude-home").path
            pb.environment()["V77_RC_PIN_DELAY"] = "0"
            val p = pb.start()
            val log = File(m.cfgFile("t").path.removeSuffix(".json") + ".log")
            val deadline = System.currentTimeMillis() + 3_000
            while (System.currentTimeMillis() < deadline && !log.isFile) Thread.sleep(50)
            if (p.isAlive) p.destroyForcibly()
            p.waitFor(5, TimeUnit.SECONDS)
            assertFalse(argvLog.exists(), "agent must not exec after the dir is swapped for a symlink")
            assertTrue(log.isFile && "not under home" in log.readText(), log.takeIf { it.isFile }?.readText() ?: "no log")
        } finally {
            outside.deleteRecursively()
        }
    }

    @Test
    fun safe_dir_charset() {
        assertTrue(RcAgents.safeDir("/home/u/my proj-1.2"))
        for (bad in listOf("/h/\$x", "/h/`x`", "/h/a\"b", "/h/a'b", "/h/a\\b", "/h/a\nb", "/h/a;b", "")) assertFalse(RcAgents.safeDir(bad), bad)
    }

    @Test
    fun audit_m5_wrapper_path_is_never_shell_split_and_kill_targets_are_exact() {
        val cfg = RcAgents.newConfig("work", "claude", "/home/u/proj")
        val weird = "/home/u/my cfg;touch x/agents/work.sh"
        val argv = RcAgents.tmuxStartArgv(cfg, "/usr/bin/tmux", weird)
        // the command is separate argv words, so tmux execvp()s it with no `sh -c` to split or interpret the path
        assertEquals(listOf("/usr/bin/env", "bash", weird), argv.takeLast(3))
        val unit = RcAgents.renderUnit(cfg, "/usr/bin/tmux", weird, "/usr/bin")
        assertTrue("/usr/bin/env bash \"$weird\"" in unit)
        assertTrue(unit.lines().filter { "kill-session" in it }.all { "-t \"=work\"" in it })
    }

    @Test
    fun audit_l2_add_validates_model_and_resume_and_writes_owner_only_files() {
        val bin = File(tmp, "bin2").apply { mkdirs() }; fakeBin(bin, "claude")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg2").path, path = bin.path, exec = Recorder())
        val m = RcAgentManager(env) {}
        assertFalse(m.add("claude", "a", tmp.path, model = "x; rm -rf /"))
        assertFalse(m.add("claude", "a", tmp.path, resume = "../../etc"))
        assertTrue(m.add("claude", "a", tmp.path, model = "sonnet", resume = "abc-123"))
        val perms = { f: File -> java.nio.file.Files.getPosixFilePermissions(f.toPath()).joinToString("") { it.name.first().toString() } }
        for (f in listOf(m.cfgFile("a"), m.wrapperFile("a"), m.unitFile("a"))) {
            val p = java.nio.file.Files.getPosixFilePermissions(f.toPath())
            assertTrue(p.none { it.name.startsWith("GROUP") || it.name.startsWith("OTHERS") }, "$f ${perms(f)}")
        }
    }

    @Test
    fun add_uses_the_saved_binary_override_when_valid() {
        val other = File(tmp, "optbin").apply { mkdirs() }; fakeBin(other, "claude")
        val env = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = "", exec = Recorder(),
            binaryOverride = { if (it == "claude") File(other, "claude").path else null })
        val lines = mutableListOf<String>()
        assertTrue(RcAgentManager(env, lines::add).add("claude", "ov", tmp.path, dryRun = true), lines.toString())
        val bad = env.copy(binaryOverride = { File(other, "gone").path })
        assertFalse(RcAgentManager(bad) {}.add("claude", "ov", tmp.path, dryRun = true))
    }

    @Test
    fun validBinary_rejects_path_injection_versioned_real_paths_and_writable_parents() {
        val d = java.nio.file.Files.createTempDirectory("vb").toFile()
        fun exe(f: File) = f.apply { parentFile.mkdirs(); writeText("#!/bin/sh\n"); setExecutable(true) }
        val ok = exe(File(d, "good/claude"))
        assertTrue(RcAgents.validBinary(ok.path))
        assertFalse(RcAgents.validBinary(exe(File(d, "a:b/claude")).path), "colon injects into PATH")
        // symlink whose REAL path is a versioned binary
        val real = exe(File(d, "share/versions/2.1.5"))
        val link = File(d, "bin/claude").also { it.parentFile.mkdirs(); java.nio.file.Files.createSymbolicLink(it.toPath(), real.toPath()) }
        assertFalse(RcAgents.validBinary(link.path))
        // world-writable parent
        val ww = exe(File(d, "ww/claude"))
        java.nio.file.Files.setPosixFilePermissions(ww.parentFile.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwxrwxrwx"))
        assertFalse(RcAgents.validBinary(ww.path))
        d.deleteRecursively()
    }
}
