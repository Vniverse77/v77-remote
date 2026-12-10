package dev.ccpocket.daemon.tailscale

import dev.ccpocket.daemon.launch.CmdResult
import dev.ccpocket.protocol.TAILSCALE_LOGGED_OUT
import dev.ccpocket.protocol.TAILSCALE_MISSING
import dev.ccpocket.protocol.TAILSCALE_OS_LINUX
import dev.ccpocket.protocol.TAILSCALE_OS_MAC
import dev.ccpocket.protocol.TAILSCALE_OS_WINDOWS
import dev.ccpocket.protocol.TAILSCALE_READY
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TailscaleStatusServiceTest {
    private val tmp = Files.createTempDirectory("ts-probe").toFile()

    private fun bin(name: String = "tailscale"): String {
        val file = File(tmp, name)
        file.writeText("#!/bin/sh\n")
        file.setExecutable(true)
        return file.path
    }

    @Test
    fun missing_binary_is_not_installed_and_runs_nothing() {
        var ran = false
        val status = TailscaleStatusService(path = { tmp.path }, osName = { "Linux" }, run = { _, _ -> ran = true; null }).probe()
        assertEquals(TAILSCALE_MISSING, status.state)
        assertEquals(TAILSCALE_OS_LINUX, status.os)
        assertFalse(ran)
        val lines = TailscaleStatusService.wizardLines(status).joinToString("\n")
        assertTrue("not installed" in lines)
        assertTrue("curl -fsSL https://tailscale.com/install.sh" in lines)
        assertFalse("tailscale up" in lines.substringBefore("install.sh"))
    }

    @Test
    fun running_json_reports_tailnet_and_ip_and_drops_the_auth_url() {
        bin()
        val calls = mutableListOf<List<String>>()
        var timeout = 0L
        val secret = "https://login.tailscale.com/a/secret-token"
        val status = TailscaleStatusService(
            path = { tmp.path },
            osName = { "Linux" },
            run = { argv, ms ->
                calls += argv
                timeout = ms
                CmdResult(
                    0,
                    """{"BackendState":"Running","AuthURL":"$secret","User":{"LoginName":"person@example.com"},
                        "TailscaleIPs":["fd7a:115c:a1e0::32","100.64.1.2"],
                        "CurrentTailnet":{"Name":"example.ts.net"}}""",
                )
            },
        ).probe()
        assertEquals(TAILSCALE_READY, status.state)
        assertEquals("example.ts.net", status.tailnet)
        assertEquals("100.64.1.2", status.ip)
        assertEquals(listOf(File(tmp, "tailscale").path, "status", "--json"), calls.single())
        assertEquals(TailscaleStatusService.STATUS_TIMEOUT_MS, timeout)
        assertFalse(secret in status.toString())
        assertFalse("person@" in status.toString())
        assertTrue(calls.single().none { it == "up" || it == "sudo" || it == "login" })
    }

    @Test
    fun needs_login_timeout_and_public_ip_are_not_ready() {
        bin()
        fun probe(out: CmdResult) = TailscaleStatusService(
            path = { tmp.path },
            osName = { "Mac OS X" },
            run = { _, _ -> out },
        ).probe()
        val needs = probe(CmdResult(0, """{"BackendState":"NeedsLogin","AuthURL":"https://login.tailscale.com/a/secret"}"""))
        assertEquals(TAILSCALE_LOGGED_OUT, needs.state)
        assertEquals(TAILSCALE_OS_MAC, needs.os)
        assertNull(needs.ip)
        assertFalse("secret" in needs.toString())
        assertTrue("tailscale up" in TailscaleStatusService.wizardLines(needs).joinToString())
        assertEquals(TAILSCALE_LOGGED_OUT, probe(CmdResult(124, "")).state)
        assertEquals(TAILSCALE_LOGGED_OUT, probe(CmdResult(0, """{"BackendState":"Running","TailscaleIPs":["8.8.8.8"]}""")).state)
        assertEquals(TAILSCALE_LOGGED_OUT, probe(CmdResult(1, "failed to connect to local tailscaled")).state)
    }

    @Test
    fun dns_name_fills_the_tailnet_and_windows_uses_the_exe() {
        val reading = readTailscaleStatus(
            """{"BackendState":"Running","Self":{"DNSName":"workstation.example.ts.net.","TailscaleIPs":["100.100.2.3"]}}""",
        )
        assertEquals(TAILSCALE_READY, reading.state)
        assertEquals("example.ts.net", reading.tailnet)
        assertEquals("100.100.2.3", reading.ip)
        assertEquals(TAILSCALE_LOGGED_OUT, readTailscaleStatus("not-json").state)

        val exe = bin("tailscale.exe")
        val status = TailscaleStatusService(
            path = { tmp.path },
            osName = { "Windows 11" },
            run = { argv, _ ->
                assertTrue(argv[0].endsWith("tailscale.exe"), argv.toString())
                CmdResult(0, """{"BackendState":"Running","TailscaleIPs":["100.64.9.9"],"CurrentTailnet":{"Name":"user@example.com"}}""")
            },
        ).probe()
        assertEquals(TAILSCALE_OS_WINDOWS, status.os)
        assertEquals(TAILSCALE_READY, status.state)
        assertEquals("100.64.9.9", status.ip)
        assertNull(status.tailnet)
        assertTrue(exe.endsWith("tailscale.exe"))
        assertTrue("winget install" in TailscaleStatusService.wizardLines(
            status.copy(state = TAILSCALE_MISSING),
        ).joinToString())
    }

    @Test
    fun status_command_refuses_anything_but_status_json() {
        assertNull(runStatusCommand(listOf("tailscale", "up"), 100))
        assertNull(runStatusCommand(listOf("sudo", "tailscale", "status", "--json"), 100))
    }
}

class TailscaleHardeningTest {
    @kotlin.test.Test fun relative_path_entries_are_never_searched() {
        val dir = java.nio.file.Files.createTempDirectory("ts-rel").toFile()
        java.io.File(dir, "tailscale").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
        val old = System.getProperty("user.dir")
        // "." / a relative dir resolve against the daemon's cwd: refuse, only absolute entries count
        kotlin.test.assertNull(findTailscale(".:bin:${dir.name}", "linux"))
        kotlin.test.assertEquals(java.io.File(dir, "tailscale").path, findTailscale(dir.path, "linux"))
        check(old == System.getProperty("user.dir"))
    }

    @kotlin.test.Test fun bounded_read_keeps_only_the_cap_and_drains_the_rest() {
        val big = ByteArray(5_000_000) { 'a'.code.toByte() }
        val s = dev.ccpocket.daemon.util.readBounded(big.inputStream(), 1000)
        kotlin.test.assertEquals(1000, s.length)
    }
}
