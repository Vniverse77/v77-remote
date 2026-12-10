package dev.ccpocket.daemon.rc

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RcSetupWizardTest {
    private val tmp = Files.createTempDirectory("rc-wiz").toFile()
    private val bin = File(tmp, "bin").apply { mkdirs() }

    init {
        listOf("claude", "agy").forEach { File(bin, it).apply { writeText("#!/bin/sh\n"); setExecutable(true) } }
    }

    private class Io(val answers: MutableList<String> = mutableListOf()) : WizardIo {
        val out = mutableListOf<String>()
        override fun say(s: String) { out += s }
        override fun ask(prompt: String, default: String): String { out += "? $prompt"; return answers.removeFirstOrNull() ?: default }
    }

    private fun env(exec: RcExec) = RcEnv(home = tmp.path, configHome = File(tmp, "cfg").path, path = bin.path, exec = exec)

    @Test
    fun dry_run_prints_units_and_commands_and_touches_nothing() {
        val calls = mutableListOf<List<String>>()
        val exec = RcExec { calls += it; RcExecResult(1, "") }
        val io = Io()
        var paired = false
        val ok = RcSetupWizard(env(exec), io, user = "tester", ensureDaemon = { "  [dry-run] daemon" }, pair = { paired = true })
            .run(listOf("claude", "agy"), tmp.path, yes = true, dryRun = true)
        assertTrue(ok)
        val text = io.out.joinToString("\n")
        assertTrue("v77-rc-claude.service" in text && "v77-rc-agy.service" in text)
        assertTrue("--session-id" in text)
        assertTrue("loginctl enable-linger tester" in text)
        assertTrue("tailscale is not installed" in text)
        assertFalse(paired)
        assertFalse(File(tmp, "cfg").exists())
        // only read-only queries (loginctl) may have run; nothing mutating
        assertTrue(calls.none { "systemctl" in it || "new-session" in it || "enable" in it })
    }

    @Test
    fun linger_hint_is_skipped_when_already_enabled() {
        val exec = RcExec { if (it.first() == "loginctl") RcExecResult(0, "Linger=yes\n") else RcExecResult(1, "") }
        val lines = RcSetupWizard(env(exec), Io(), user = "tester").linger()
        assertEquals(1, lines.size)
        assertFalse(lines.any { "enable-linger" in it })
    }

    @Test
    fun tailscale_logged_in_shows_the_100_address() {
        File(bin, "tailscale").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
        val calls = mutableListOf<List<String>>()
        val exec = RcExec {
            calls += it
            RcExecResult(0, """{"BackendState":"Running","TailscaleIPs":["100.64.1.2"],"CurrentTailnet":{"Name":"example.ts.net"}}""")
        }
        val text = RcSetupWizard(env(exec), Io()).tailscale().joinToString()
        assertTrue("100.64.1.2" in text && "example.ts.net" in text)
        assertEquals(listOf(File(bin, "tailscale").path, "status", "--json"), calls.single())
        assertTrue(calls.single().none { it == "up" || it == "sudo" })
    }

    @Test
    fun tailscale_logged_out_prints_the_up_instruction_and_does_not_run_it() {
        File(bin, "tailscale").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
        val calls = mutableListOf<List<String>>()
        val exec = RcExec {
            calls += it
            RcExecResult(0, """{"BackendState":"NeedsLogin","AuthURL":"https://login.tailscale.com/a/secret-token"}""")
        }
        val text = RcSetupWizard(env(exec), Io()).tailscale().joinToString("\n")
        assertTrue("tailscale up" in text)
        assertFalse("secret-token" in text)
        assertTrue(calls.none { "up" in it || "sudo" in it || "login" in it })
    }

    @Test
    fun interactive_checklist_greys_out_missing_agents_and_uses_answers() {
        val exec = RcExec { RcExecResult(1, "") }
        val io = Io(mutableListOf("claude", tmp.path))
        RcSetupWizard(env(exec), io, ensureDaemon = { null }).run(null, null, yes = false, dryRun = true)
        val text = io.out.joinToString("\n")
        assertTrue("[x] claude" in text && "[x] agy" in text)
        assertTrue("[ ] codex" in text && "not installed" in text)
        assertTrue("v77-rc-claude.service" in text)
        assertFalse("v77-rc-agy.service" in text)
    }
}
