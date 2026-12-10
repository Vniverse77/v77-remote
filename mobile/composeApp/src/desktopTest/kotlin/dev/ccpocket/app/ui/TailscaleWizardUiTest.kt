package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.ProjectEntry
import dev.ccpocket.protocol.TAILSCALE_LOGGED_OUT
import dev.ccpocket.protocol.TAILSCALE_MISSING
import dev.ccpocket.protocol.TAILSCALE_OS_LINUX
import dev.ccpocket.protocol.TAILSCALE_OS_MAC
import dev.ccpocket.protocol.TAILSCALE_OS_WINDOWS
import dev.ccpocket.protocol.TAILSCALE_READY
import dev.ccpocket.protocol.TailscaleStatus
import dev.ccpocket.protocol.tailscaleInstallCommand
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** First-run Tailscale step: three states, no automatic install or login, hidden on an old daemon. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TailscaleWizardUiTest {
    private val agents = listOf(
        AgentInfo("claude", "Claude", installed = true, loggedIn = true, models = listOf("claude-sonnet-4-6"), defaultModel = "claude-sonnet-4-6"),
    )
    private val projects = listOf(ProjectEntry("/home/alex/projects/demo-app", "demo-app", 1_765_000_000_000L - 3 * 3_600_000L, listOf("claude"), 2))

    @Composable
    private fun wizard(status: TailscaleStatus?, onRecheck: () -> Unit = {}) {
        PocketTheme(dark = true) {
            Box(Modifier.size(1440.dp, 900.dp)) {
                WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                    AgentOnboardingContent(
                        computerName = "workstation-01",
                        agents = agents,
                        projects = projects,
                        tailscale = status,
                        onRecheckTailscale = onRecheck,
                    )
                }
            }
        }
    }

    @Composable
    private fun step(status: TailscaleStatus, wide: Boolean = true, onRecheck: () -> Unit = {}) {
        PocketTheme(dark = true) {
            Box(Modifier.size(800.dp, 700.dp).background(Tok.base)) {
                TailscaleWizardBody(status, loading = false, wide = wide, onRecheck = onRecheck)
            }
        }
    }

    @Test
    fun old_daemon_hides_the_step() = runComposeUiTest {
        setContent { wizard(status = null) }
        advanceFrameAndWait()
        onAllNodesWithTag("tailscale-step").assertCountEquals(0)
    }

    @Test
    fun missing_shows_the_os_command_and_recheck_does_not_run_it() = runComposeUiTest {
        var checks = 0
        setContent { step(TailscaleStatus(TAILSCALE_MISSING, os = TAILSCALE_OS_LINUX)) { checks++ } }
        advanceFrameAndWait()
        onNodeWithText(tailscaleInstallCommand(TAILSCALE_OS_LINUX)).assertIsDisplayed()
        onNodeWithText("tailscale up").assertDoesNotExist()
        onNodeWithTag("tailscale-qr").assertIsDisplayed()
        onNodeWithTag("tailscale-recheck").performClick()
        advanceFrameAndWait()
        assertEquals(1, checks)
        setContent { step(TailscaleStatus(TAILSCALE_MISSING, os = TAILSCALE_OS_LINUX), wide = false) }
        advanceFrameAndWait()
        onNodeWithTag("tailscale-qr").assertDoesNotExist()
        onNodeWithText(tailscaleInstallCommand(TAILSCALE_OS_LINUX)).assertIsDisplayed()
    }

    @Test
    fun mac_and_windows_commands_differ_and_login_is_only_an_instruction() = runComposeUiTest {
        setContent { step(TailscaleStatus(TAILSCALE_MISSING, os = TAILSCALE_OS_MAC)) }
        advanceFrameAndWait()
        onNodeWithText(tailscaleInstallCommand(TAILSCALE_OS_MAC)).assertIsDisplayed()
        setContent { step(TailscaleStatus(TAILSCALE_MISSING, os = TAILSCALE_OS_WINDOWS)) }
        advanceFrameAndWait()
        onNodeWithText(tailscaleInstallCommand(TAILSCALE_OS_WINDOWS)).assertIsDisplayed()
        setContent { step(TailscaleStatus(TAILSCALE_LOGGED_OUT, os = TAILSCALE_OS_LINUX)) }
        advanceFrameAndWait()
        onNodeWithText("sudo tailscale up").assertIsDisplayed()
        onNodeWithTag("tailscale-login-hint").assertIsDisplayed()
        onNodeWithText(tailscaleInstallCommand(TAILSCALE_OS_LINUX)).assertDoesNotExist()
        setContent { step(TailscaleStatus(TAILSCALE_LOGGED_OUT, os = TAILSCALE_OS_MAC)) }
        advanceFrameAndWait()
        onNodeWithText("tailscale up").assertIsDisplayed()
        onNodeWithTag("tailscale-login-hint").assertDoesNotExist()
        onNodeWithTag("tailscale-qr").assertDoesNotExist()
    }

    @Test
    fun headline_does_not_claim_ready_while_tailscale_is_missing_or_signed_out() = runComposeUiTest {
        setContent { wizard(TailscaleStatus(TAILSCALE_LOGGED_OUT, os = TAILSCALE_OS_LINUX)) }
        advanceFrameAndWait()
        onNodeWithText("You're set.", substring = true).assertDoesNotExist()
        onNodeWithText("Sign in to Tailscale.", substring = true).assertExists()
        setContent { wizard(TailscaleStatus(TAILSCALE_MISSING, os = TAILSCALE_OS_LINUX)) }
        advanceFrameAndWait()
        onNodeWithText("Install Tailscale.", substring = true).assertExists()
    }

    @Test
    fun ready_shows_the_tailnet_and_address() = runComposeUiTest {
        val ready = TailscaleStatus(TAILSCALE_READY, "example.ts.net", "100.64.1.2", TAILSCALE_OS_LINUX)
        setContent { step(ready) }
        advanceFrameAndWait()
        onNodeWithText("example.ts.net").assertIsDisplayed()
        onNodeWithText("100.64.1.2").assertIsDisplayed()
        onNodeWithTag("tailscale-recheck").assertDoesNotExist()
        setContent { wizard(ready) }
        advanceFrameAndWait()
        onNodeWithTag("tailscale-name").assertExists()
        onNodeWithText("You're set.", substring = true).assertExists()
        onNodeWithTag("agent-ob-start-btn").assertExists()
    }

    /**
     * Headless screenshots for the 0.4 Tailscale wizard step. Fixed path (no environment variable):
     * the vault folder the review reads, prefix 3d-.
     */
    @Test
    fun renderTailscaleWizardScreenshots() {
        val outDir = File("/home/vniverse77/Documents/Obsidian-Vault/2 Bridge/Work/attachments/v77-04-3").apply { mkdirs() }
        val prev = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            fun capture(name: String, width: Int, height: Int, phone: Boolean, status: TailscaleStatus) {
                val scene = ImageComposeScene(width = width, height = height, density = Density(1f)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(
                            Modifier.fillMaxSize().background(Tok.base),
                            policy = WideLayoutPolicy(if (phone) LayoutDeviceClass.PHONE else LayoutDeviceClass.LARGE_SCREEN),
                        ) {
                            AgentOnboardingContent(
                                computerName = "workstation-01",
                                agents = agents,
                                projects = projects,
                                tailscale = status,
                            )
                        }
                    }
                }
                try {
                    repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
                    val image = scene.render(80_000_000L)
                    val png = image.encodeToData(EncodedImageFormat.PNG) ?: error("encode $name")
                    File(outDir, name).writeBytes(png.bytes)
                    println("rendered $name ${image.width}x${image.height}")
                    assertEquals(width, image.width, name)
                } finally {
                    scene.close()
                }
            }
            val missing = TailscaleStatus(TAILSCALE_MISSING, os = TAILSCALE_OS_LINUX)
            val loggedOut = TailscaleStatus(TAILSCALE_LOGGED_OUT, os = TAILSCALE_OS_LINUX)
            val ready = TailscaleStatus(TAILSCALE_READY, "example.ts.net", "100.64.1.2", TAILSCALE_OS_LINUX)
            capture("3d-tailscale-install-1440.png", 1440, 900, phone = false, missing)
            capture("3d-tailscale-install-390.png", 390, 844, phone = true, missing)
            capture("3d-tailscale-login-1440.png", 1440, 900, phone = false, loggedOut)
            capture("3d-tailscale-login-390.png", 390, 844, phone = true, loggedOut)
            capture("3d-tailscale-ready-1440.png", 1440, 900, phone = false, ready)
            capture("3d-tailscale-ready-390.png", 390, 844, phone = true, ready)
        } finally {
            Locale.setDefault(prev)
        }
    }
}
