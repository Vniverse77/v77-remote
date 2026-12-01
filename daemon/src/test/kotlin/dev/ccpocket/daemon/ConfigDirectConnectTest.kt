package dev.ccpocket.daemon

import com.github.ajalt.clikt.testing.test
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `pairlet config --direct-connect` against a temp prefs file — never the real ~/.cc-pocket. */
class ConfigDirectConnectTest {

    @Test
    fun `lan is refused and nothing is saved`(@TempDir dir: File) {
        val file = File(dir, "prefs.json")
        val r = ConfigCmd(file, osName = "Mac OS X").test(listOf("--direct-connect", "lan"))
        assertTrue(r.statusCode != 0, r.output)
        assertTrue("never listens on all interfaces" in r.output, r.output)
        assertNull(DaemonPrefs.load(file).directConnect)
    }

    @Test
    fun `restart command follows the platform`(@TempDir dir: File) {
        val linux = ConfigCmd(File(dir, "a.json"), osName = "Linux").test(listOf("--direct-connect", "tailscale")).output
        assertTrue("systemctl --user restart v77-remote-daemon" in linux, linux)
        val win = ConfigCmd(File(dir, "b.json"), osName = "Windows 11").test(listOf("--direct-connect", "tailscale")).output
        assertTrue("Start-ScheduledTask -TaskName v77-remote-daemon" in win, win)
    }

    @Test
    fun `local and off are saved without the LAN note`(@TempDir dir: File) {
        val file = File(dir, "prefs.json")
        val local = ConfigCmd(file, osName = "Linux").test(listOf("--direct-connect", "local"))
        assertEquals(DirectConnectMode.LOCAL, DaemonPrefs.load(file).directConnect)
        assertFalse("what this opens" in local.output, local.output)
        assertTrue("restart the daemon" in local.output, local.output)

        val off = ConfigCmd(file, osName = "Linux").test(listOf("--direct-connect", "OFF"))
        assertEquals(DirectConnectMode.OFF, DaemonPrefs.load(file).directConnect)
        assertTrue("direct-connect: off" in off.output, off.output)
        assertFalse("what this opens" in off.output, off.output)
    }

    @Test
    fun `default clears the setting`(@TempDir dir: File) {
        val file = File(dir, "prefs.json")
        DaemonPrefs.load(file).setDirectConnect(DirectConnectMode.LAN)
        val r = ConfigCmd(file, osName = "Linux").test(listOf("--direct-connect", "default"))
        assertNull(DaemonPrefs.load(file).directConnect)
        assertTrue("direct-connect: tailscale (default)" in r.output, r.output)
    }

    @Test
    fun `an unknown value is refused and nothing is saved`(@TempDir dir: File) {
        val file = File(dir, "prefs.json")
        val r = ConfigCmd(file, osName = "Linux").test(listOf("--direct-connect", "0.0.0.0"))
        assertTrue(r.statusCode != 0, r.output)
        assertTrue("tailscale|local|off" in r.output, r.output)
        assertNull(DaemonPrefs.load(file).directConnect)
    }

    @Test
    fun `plain config shows the setting without a restart prompt`(@TempDir dir: File) {
        val r = ConfigCmd(File(dir, "prefs.json"), osName = "Linux").test(emptyList())
        assertTrue("direct-connect: tailscale (default)" in r.output, r.output)
        assertFalse("restart the daemon" in r.output, r.output)
    }
}
