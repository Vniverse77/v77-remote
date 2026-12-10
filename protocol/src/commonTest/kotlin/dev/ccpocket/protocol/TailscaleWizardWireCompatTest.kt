package dev.ccpocket.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DaemonInfo as an app from before the Tailscale wizard flag understood it. */
@Serializable
private data class PreTailscaleDaemonInfo(
    val hostname: String? = null,
    val agentLaunchVersion: Int = 0,
)

class TailscaleWizardWireCompatTest {
    @Test
    fun status_frames_roundtrip_and_drop_unknown_keys() {
        val ask = Envelope(id = "t", ts = 0, body = TailscaleStatusGet)
        assertTrue("\"t\":\"pocket/tailscale.statusGet\"" in PocketJson.encodeToString(ask))
        assertEquals(ask, PocketJson.decodeFromString<Envelope>(PocketJson.encodeToString(ask)))

        val ready = TailscaleStatus(TAILSCALE_READY, "example.ts.net", "100.64.1.2", TAILSCALE_OS_LINUX)
        val env = Envelope(id = "t", ts = 0, body = ready)
        val json = PocketJson.encodeToString(env)
        assertTrue("\"t\":\"pocket/tailscale.status\"" in json)
        assertEquals(env, PocketJson.decodeFromString<Envelope>(json))
        assertFalse("tailnet" in PocketJson.encodeToString(TailscaleStatus(TAILSCALE_MISSING)))

        val future = PocketJson.decodeFromString<TailscaleStatus>(
            """{"t":"pocket/tailscale.status","state":"starting","os":"linux","later":1}""",
        )
        assertEquals("starting", future.state)
        assertEquals(null, future.ip)
    }

    @Test
    fun old_daemon_info_hides_the_wizard_and_a_new_flag_survives_an_old_reader() {
        assertFalse(PocketJson.decodeFromString<DaemonInfo>("{}").supportsTailscaleWizard)
        val encoded = PocketJson.encodeToString(DaemonInfo(hostname = "workstation", supportsTailscaleWizard = true))
        assertTrue("supportsTailscaleWizard" in encoded)
        assertTrue(PocketJson.decodeFromString<DaemonInfo>(encoded).supportsTailscaleWizard)
        val old = PocketJson.decodeFromString<PreTailscaleDaemonInfo>(encoded)
        assertEquals("workstation", old.hostname)
        assertEquals(0, old.agentLaunchVersion)
    }

    @Test
    fun install_commands_are_per_os_and_the_login_command_is_not_an_install() {
        assertTrue("curl" in tailscaleInstallCommand(TAILSCALE_OS_LINUX))
        assertTrue(tailscaleInstallCommand("whatever").startsWith("curl"))
        assertEquals("brew install --cask tailscale", tailscaleInstallCommand(TAILSCALE_OS_MAC))
        assertTrue(tailscaleInstallCommand(TAILSCALE_OS_WINDOWS).startsWith("winget install"))
        assertEquals("tailscale up", TAILSCALE_LOGIN_COMMAND)
        assertTrue(TAILSCALE_INSTALL_PAGE.startsWith("https://tailscale.com/"))
    }
}
