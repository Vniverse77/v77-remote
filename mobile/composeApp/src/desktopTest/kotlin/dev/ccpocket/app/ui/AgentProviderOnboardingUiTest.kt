package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.agent_ob_status_not_installed
import dev.ccpocket.app.resources.agent_ob_status_ready
import dev.ccpocket.app.resources.agent_ob_status_signin
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.AgentInstallOption
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AgentProviderOnboardingUiTest {
    private val ready = AgentInfo(
        "claude", "Claude Code", installed = true, version = "2.1.7", loggedIn = true, account = "Claude Pro subscription",
        signInCommand = "claude auth login", binaryPath = "/usr/bin/claude", binaryOverridable = true,
    )
    private val signIn = AgentInfo(
        "codex", "Codex", installed = true, version = "0.42.0", loggedIn = false,
        signInCommand = "codex login", binaryPath = "/usr/bin/codex", binaryOverridable = true,
    )
    private val missing = AgentInfo(
        "grok", "Grok", installed = false, binaryOverridable = true, signInCommand = "grok login",
        installCommands = listOf(
            AgentInstallOption("Arch (AUR)", "yay -S grok-cli"),
            AgentInstallOption("npm", "npm install -g @xai/grok-cli"),
            AgentInstallOption("Official script", "curl -fsSL https://example.invalid/install.sh | bash"),
        ),
    )
    private val unknown = AgentInfo("agy", "Antigravity", installed = true, version = "1.8.0", loggedIn = null, binaryOverridable = false)

    @Test
    fun cardShowsAllThreeStatesWithTheirCommands() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { AgentOnboardingContent("studio", listOf(ready, signIn, missing, unknown), projects = emptyList()) } }
        advanceFrameAndWait()
        assertPresent(str(Res.string.agent_ob_status_ready))
        assertPresent(str(Res.string.agent_ob_status_signin))
        assertPresent(str(Res.string.agent_ob_status_not_installed))
        assertPresent("codex login")
        assertPresent("yay -S grok-cli"); assertPresent("npm install -g @xai/grok-cli")
        assertFalse(present("claude auth login"), "a ready agent shows no sign-in command")
        assertPresent("2.1.7"); assertPresent("Claude Pro subscription", substring = true)
        onNodeWithTag("agent-ob-refresh").assertExists()
        onNodeWithTag("agent-ob-continue-btn").assertExists()
    }

    @Test
    fun legacyHintStillShowsAsOneCommand() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { AgentOnboardingContent("studio", listOf(AgentInfo("grok", "Grok", installHint = "npm i -g x")), projects = emptyList()) } }
        advanceFrameAndWait()
        assertPresent("npm i -g x")
    }

    @Test
    fun refreshAndContinueFire() = runComposeUiTest {
        var refreshed = 0; var continued = 0
        setContent { PocketTheme(dark = true) { AgentOnboardingContent("studio", listOf(ready), projects = emptyList(), onRefresh = { refreshed++ }, onSkip = { continued++ }) } }
        advanceFrameAndWait()
        onNodeWithTag("agent-ob-refresh").performClick(); advanceFrameAndWait()
        onNodeWithTag("agent-ob-continue-btn").performClick(); advanceFrameAndWait()
        assertEquals(1, refreshed); assertEquals(1, continued)
    }

    @Test
    fun binaryPathEditorSavesAndResets() = runComposeUiTest {
        val calls = mutableListOf<Pair<String, String?>>()
        val withOverride = signIn.copy(binaryOverride = "/opt/codex")
        setContent {
            PocketTheme(dark = true) {
                AgentProviderCard(withOverride, binaryError = "not an executable file", onSetBinary = { p -> calls += "codex" to p })
            }
        }
        advanceFrameAndWait()
        assertFalse(present("binary-field-codex")) // collapsed by default
        onNodeWithTag("binary-toggle-codex").performClick(); advanceFrameAndWait()
        onNodeWithTag("binary-error-codex").assertExists()
        onNodeWithTag("binary-field-codex").performTextInput("/x"); advanceFrameAndWait()
        onNodeWithTag("binary-save-codex").performClick(); advanceFrameAndWait()
        assertEquals("codex", calls.last().first); assertTrue(calls.last().second!!.contains("/x"))
        onNodeWithTag("binary-reset-codex").performClick(); advanceFrameAndWait()
        assertEquals("codex" to null, calls.last())
    }

    @Test
    fun firstRunScreenNeverShowsTheBinaryPathRow() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { AgentOnboardingContent("studio", listOf(ready, signIn, missing), projects = emptyList()) } }
        advanceFrameAndWait()
        assertTrue(onAllNodesWithTagCount("binary-toggle-claude") == 0)
        assertTrue(onAllNodesWithTagCount("binary-toggle-codex") == 0)
        assertTrue(onAllNodesWithTagCount("binary-toggle-grok") == 0)
        assertFalse(present("Binary path"))
    }

    @Test
    fun settingsCardHidesEditorWhenDaemonCannotDoIt() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { AgentProviderCard(unknown, onSetBinary = {}) } }
        advanceFrameAndWait()
        assertTrue(onAllNodesWithTagCount("binary-toggle-agy") == 0)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    /** Opt-in: V77_043_ONBOARD_OUT=/abs/dir renders the real dark theme at 390dp and 1280px. */
    @Test
    fun renderScreenshots() {
        val out = System.getenv("V77_043_ONBOARD_OUT") ?: return
        val dir = File(out).apply { mkdirs() }
        val prev = Locale.getDefault(); Locale.setDefault(Locale.ENGLISH)
        try {
            val agents = listOf(ready, signIn, missing, unknown.copy(loggedIn = true, account = "Google account", binaryOverridable = true, binaryPath = "/usr/bin/agy"))
            fun shot(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass) {
                val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) {
                            AgentOnboardingContent("studio-pc", agents, projects = emptyList())
                        }
                    }
                }
                try {
                    Snapshot.sendApplyNotifications(); scene.render(0L); Snapshot.sendApplyNotifications()
                    val png = scene.render(16_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("encode $name")
                    File(dir, name).writeBytes(png.bytes)
                } finally { scene.close() }
            }
            shot("onboarding-phone-390.png", 390, 1500, 2f, LayoutDeviceClass.PHONE)
            shot("onboarding-desktop-1280.png", 1280, 1100, 1f, LayoutDeviceClass.LARGE_SCREEN)
        } finally { Locale.setDefault(prev) }
    }
}
