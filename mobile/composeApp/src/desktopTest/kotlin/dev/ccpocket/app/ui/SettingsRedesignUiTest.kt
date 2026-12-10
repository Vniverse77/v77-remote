package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Phase 2C: desktop/web left-nav Settings and the phone drill-down, with demo data only. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SettingsRedesignUiTest {

    private fun seeded(scope: CoroutineScope) = PocketRepository(scope).apply {
        val now = epochMillis()
        receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION))
        receiveForTest(
            AgentCatalog(
                listOf(
                    AgentInfo("claude", "Claude", true, "2.1.4", true, "Claude Pro subscription"),
                    AgentInfo("codex", "Codex", true, "0.42.0", false),
                    AgentInfo("agy", "Antigravity", true, "1.8.0", true, "Google account"),
                    AgentInfo("grok", "Grok", false, installHint = "install the Grok Build CLI: https://x.ai/cli"),
                ),
            ),
        )
        receiveForTest(
            ProjectHistory(
                listOf(
                    ProjectEntry("/home/alex/projects/web-app", "web-app", now - 5 * 60_000L, listOf("claude", "agy"), 12),
                    ProjectEntry("/home/alex/projects/api-server", "api-server", now - 3 * 3_600_000L, listOf("codex"), 4),
                    ProjectEntry("/home/alex/dotfiles", "dotfiles", now - 4 * 86_400_000L, listOf("claude"), 1),
                ),
            ),
        )
    }

    @Test
    fun wideLayoutHasLeftNavBreadcrumbRestoreAndClose() = runDesktopComposeUiTest(1440, 900) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = seeded(scope)
        var closed = 0
        try {
            setContent {
                PocketTheme(dark = true) {
                    WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                        SettingsScreen(repo, onBack = { closed++ })
                    }
                }
            }
            waitForIdle()
            onNodeWithTag("settings-wide").assertExistsCompat()
            SettingsPage.entries.filter { it.available() }.forEach { onNodeWithTag("nav-${it.name}").assertExistsCompat() }
            // no background-notification engine on desktop: the empty Notifications page is hidden
            assertFalse(SettingsPage.NOTIFICATIONS.available())
            assertPresent(str(Res.string.settings_title))
            onNodeWithTag("nav-PROVIDERS").performClick()
            waitForIdle()
            assertPresent("Claude Pro subscription")
            assertPresent(str(Res.string.agent_ob_status_not_installed))
            assertPresent("install the Grok Build CLI: https://x.ai/cli")
            onNodeWithTag("nav-PROJECTS").performClick()
            waitForIdle()
            assertPresent("web-app")
            assertPresent("/home/alex/projects/api-server")
            onNodeWithTag("nav-KEYBINDINGS").performClick()
            waitForIdle()
            assertPresent(str(Res.string.set2_coming_soon))
            // restore opens a DIALOG (never a bottom sheet) and cancel keeps everything
            onNodeWithTag("settings-restore").performClick()
            waitForIdle()
            assertPresent(str(Res.string.set2_restore_title))
            onNodeWithText(str(Res.string.set2_cancel)).performClick()
            waitForIdle()
            assertFalse(present(str(Res.string.set2_restore_title)))
            onNodeWithTag("settings-close").performClick()
            waitForIdle()
            assertEquals(1, closed)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun wideSearchFiltersAcrossPages() = runDesktopComposeUiTest(1440, 900) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = seeded(scope)
        try {
            setContent {
                PocketTheme(dark = true) {
                    WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                        SettingsScreen(repo, onBack = {})
                    }
                }
            }
            waitForIdle()
            onNodeWithTag("settings-search").performTextInput("provider")
            waitForIdle()
            assertPresent(str(Res.string.set2_result_in, str(Res.string.set2_p_providers)))
            assertFalse(present(str(Res.string.set2_no_results)))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun renderScreenshots() {
        val dir = System.getenv("V77_2C_SHOTS") ?: return
        val out = File(dir).also { it.mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = seeded(scope)
        fun shot(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass, content: @androidx.compose.runtime.Composable () -> Unit) {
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
                val png = scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")
                File(out, name).writeBytes(png.bytes)
            } finally { scene.close() }
        }
        try {
            val big = LayoutDeviceClass.LARGE_SCREEN
            val phone = LayoutDeviceClass.PHONE
            shot("2c-desktop-notifications-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}, SettingsPage.NOTIFICATIONS) }
            shot("2c-desktop-appearance-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}, SettingsPage.APPEARANCE) }
            shot("2c-desktop-providers-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}, SettingsPage.PROVIDERS) }
            shot("2c-desktop-projects-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}, SettingsPage.PROJECTS) }
            shot("2c-desktop-search-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}, SettingsPage.CHAT, "model") }
            shot("2c-desktop-comingsoon-1440.png", 1440, 900, 1f, big) { SettingsShell(repo, {}, SettingsPage.KEYBINDINGS) }
            shot("2c-phone-landing-390.png", 390, 844, 2f, phone) { SettingsShell(repo, {}) }
            shot("2c-phone-landing-search-390.png", 390, 844, 2f, phone) { SettingsShell(repo, {}, null, "theme") }
            shot("2c-phone-providers-390.png", 390, 844, 2f, phone) { SettingsShell(repo, {}, SettingsPage.PROVIDERS) }
            shot("2c-phone-appearance-390.png", 390, 844, 2f, phone) { SettingsShell(repo, {}, SettingsPage.APPEARANCE) }
            shot("2c-phone-projects-390.png", 390, 844, 2f, phone) { SettingsShell(repo, {}, SettingsPage.PROJECTS) }
        } finally { scope.cancel() }
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = assertExists()
