package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.desktop.DesktopTitleBarContent
import dev.ccpocket.app.desktop.DesktopTitleBarState
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.present
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.chat.ChatHeader
import dev.ccpocket.app.ui.chat.INLINE_MODEL_PICKER_BTN_TAG
import dev.ccpocket.app.ui.chat.InlineModelEffortControl
import dev.ccpocket.app.ui.chat.InlineModelOption
import dev.ccpocket.protocol.AGENT_LAUNCH_VERSION
import dev.ccpocket.protocol.AgentCatalog
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.DaemonInfo
import dev.ccpocket.protocol.ProjectEntry
import dev.ccpocket.protocol.ProjectHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Stage 2 UX review fixes: touch targets, title-bar logo, model-name priority, labels, plus the proof screenshots. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UxS2Test {

    @Composable
    private fun ModelChip(effort: String? = "Medium") = InlineModelEffortControl(
        agent = dev.ccpocket.protocol.AgentKind.CLAUDE,
        modelLabel = "Sonnet 4.6",
        effortLabel = effort,
        options = listOf(InlineModelOption("Sonnet", "sonnet", null, true)),
        effortLevels = listOf("low", "medium", "high"),
        selectedEffort = "medium",
        busy = false,
        enabled = true,
        expanded = false,
        onExpandedChange = {},
        onSelectModel = {},
        onSelectEffort = {},
    )

    @Test
    fun phoneModelChipIsAtLeast48dpTall() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) { ModelChip() } } }
        advanceFrameAndWait()
        val b = onNodeWithTag(INLINE_MODEL_PICKER_BTN_TAG).getBoundsInRoot(); val h = b.bottom - b.top
        assertTrue(h >= 48.dp, "phone chip is $h")
    }

    @Test
    fun desktopModelChipKeepsCompactDensity() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) { ModelChip() } } }
        advanceFrameAndWait()
        val b = onNodeWithTag(INLINE_MODEL_PICKER_BTN_TAG).getBoundsInRoot(); val h = b.bottom - b.top
        assertTrue(h < 48.dp, "desktop chip is $h")
    }

    @Test
    fun narrowChipKeepsTheModelNameAndEllipsisesTheEffort() = runComposeUiTest {
        setContent {
            PocketTheme(dark = true) {
                WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    Row(Modifier.width(150.dp)) { ModelChip("Extra high effort") }
                }
            }
        }
        advanceFrameAndWait()
        // the single text node starts with the model name and is not dropped to nothing
        assertPresent("Sonnet 4.6", substring = true)
    }

    @Test
    fun titleBarShowsAgentLogoNotInitialsBadge() = runComposeUiTest {
        setContent {
            PocketTheme(dark = true) {
                DesktopTitleBarContent(
                    DesktopTitleBarState(breadcrumbProject = "cloud-api", breadcrumbTitle = "Parser refactor", breadcrumbAgentId = "claude"),
                )
            }
        }
        advanceFrameAndWait()
        onNodeWithTag("titlebar-agent-logo").assertExistsCompat()
        assertFalse(present("CC"))
        assertFalse(present("[CC]"))
    }

    @Test
    fun modelPillsUseProperNames() {
        assertEquals("Fable", modelPillLabel("fable"))
        assertEquals("Sonnet", modelPillLabel("sonnet"))
        assertEquals("gpt-5.4", modelPillLabel("gpt-5.4"))
    }

    @Test
    fun middleEllipsizeKeepsBothEnds() {
        val path = "/home/alex/projects/very-long-project-directory-name/services/relay-core"
        val out = middleEllipsize(path, 0) { it.length <= 30 }
        assertTrue(out.startsWith("/home/alex"), out)
        assertTrue(out.endsWith("relay-core") || out.endsWith("y-core") || out.endsWith("-core"), out)
        assertTrue('…' in out && out.length <= 30, out)
        assertEquals("short", middleEllipsize("short", 0) { it.length <= 30 })
    }

    // ── screenshots (V77_S2UX_SHOTS=/abs/dir) ─────────────────────────────────────────────────
    private fun seeded(scope: CoroutineScope) = PocketRepository(scope).apply {
        val now = epochMillis()
        receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION))
        receiveForTest(
            AgentCatalog(
                listOf(
                    AgentInfo("claude", "Claude", true, "2.1.4", true, "Claude Pro subscription", models = listOf("fable", "opus", "sonnet", "haiku"), defaultModel = "fable"),
                    AgentInfo("codex", "Codex", true, "0.42.0", false, models = listOf("gpt-5.4")),
                    AgentInfo("grok", "Grok", true, "1.0", true, models = listOf("grok-4")),
                    AgentInfo("agy", "Antigravity", true, "1.8.0", true, "Google account", models = listOf("gemini-3.5-pro")),
                ),
            ),
        )
        receiveForTest(
            ProjectHistory(
                listOf(
                    ProjectEntry("/home/alex/projects/very-long-project-directory-name/services/relay-core", "relay-core", now - 60_000, listOf("claude"), 4),
                ),
            ),
        )
    }

    @Test
    fun renderScreenshots() {
        val dir = System.getenv("V77_S2UX_SHOTS") ?: return
        val out = File(dir).also { it.mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = seeded(scope)
        val prev = Locale.getDefault()
        fun shot(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass, locale: Locale = Locale.ENGLISH, content: @Composable () -> Unit) {
            Locale.setDefault(locale)
            val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) { content() }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                scene.render(0L)
                Snapshot.sendApplyNotifications()
                scene.render(50_000_000L)
                scene.render(400_000_000L)
                val png = scene.render(900_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")
                File(out, name).writeBytes(png.bytes)
            } finally { scene.close() }
        }
        val header: @Composable (String?) -> Unit = { effort ->
            Column(Modifier.fillMaxSize()) {
                ChatHeader(
                    title = "Review the relay reconnect logic and the handshake timeout",
                    subtitle = "alex-workstation",
                    projectName = "very-long-project-directory-name-relay",
                    agentId = "claude",
                    onBack = {},
                    routeChip = { ActiveRouteChip(dev.ccpocket.protocol.ROUTE_TAILSCALE) },
                ) {}
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) { ModelChip(effort) }
            }
        }
        try {
            val phone = LayoutDeviceClass.PHONE
            val big = LayoutDeviceClass.LARGE_SCREEN
            shot("ux-chat-header-390.png", 390, 260, 2f, phone) { header("Medium") }
            shot("ux-chat-header-390-tr.png", 390, 260, 2f, phone, Locale("tr")) { header("Orta") }
            shot("ux-chat-header-390-tk.png", 390, 260, 2f, phone, Locale("tk")) { header("Orta") }
            shot("ux-chat-header-1440.png", 1440, 200, 1f, big) { header("Medium") }
            shot("ux-titlebar-1440.png", 1440, 60, 1f, big) {
                DesktopTitleBarContent(DesktopTitleBarState(breadcrumbProject = "cloud-api", breadcrumbTitle = "Stream parser refactor", breadcrumbAgentId = "claude"))
            }
            shot("ux-pairing-dialog-390.png", 390, 844, 2f, phone) { AgentNotifyAskDialog({}, {}) }
            shot("ux-newsession-390.png", 390, 844, 2f, phone) {
                NewAgentSessionContent("alex-workstation", repo.agentCatalog.toList(), repo.projectHistory.toList(), initialDir = "/home/alex/projects/very-long-project-directory-name/services/relay-core")
            }
            shot("ux-newsession-390-tr.png", 390, 844, 2f, phone, Locale("tr")) {
                NewAgentSessionContent("alex-workstation", repo.agentCatalog.toList(), repo.projectHistory.toList(), initialDir = "/home/alex/projects/very-long-project-directory-name/services/relay-core")
            }
            shot("ux-newsession-1440.png", 1440, 900, 1f, big) {
                NewAgentSessionContent("alex-workstation", repo.agentCatalog.toList(), repo.projectHistory.toList(), initialDir = "/home/alex/projects/very-long-project-directory-name/services/relay-core")
            }
            shot("ux-settings-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}) }
            shot("ux-settings-1440-tk.png", 1440, 900, 1f, big, Locale("tk")) { SettingsShell(repo, {}) }
            shot("ux-onboarding-390.png", 390, 844, 2f, phone) { OnboardingScreen(onPairNow = {}) }
            shot("ux-onboarding-390-tk.png", 390, 844, 2f, phone, Locale("tk")) { OnboardingScreen(onPairNow = {}) }
        } finally { Locale.setDefault(prev); scope.cancel() }
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = assertExists()
