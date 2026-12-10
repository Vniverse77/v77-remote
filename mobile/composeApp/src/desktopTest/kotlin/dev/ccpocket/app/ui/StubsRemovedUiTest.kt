package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.fleet.MachineStatus
import dev.ccpocket.app.ui.tmux.SidebarHomeContent
import dev.ccpocket.app.ui.tmux.SidebarMachineGroupUi
import dev.ccpocket.app.ui.tmux.SidebarSessionUi
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner rule 2026-12-10: no "coming soon" entries. Session rename/archive are real; rows the daemon can't manage get no entry. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class StubsRemovedUiTest {
    private fun groups(): List<SidebarMachineGroupUi> {
        val now = epochMillis()
        fun row(id: String, title: String, manage: String?) = SidebarSessionUi(
            id = id, accountId = "acct", title = title, agentId = "claude", workdir = "/home/alex/projects/cloud-api",
            projectName = "cloud-api", working = false, online = true, selected = false,
            lastActivityMs = now - 3_600_000L, manageId = manage,
        )
        return listOf(
            SidebarMachineGroupUi(
                accountId = "acct", name = "workstation-linux", status = MachineStatus.ONLINE, current = true,
                supportsAgentLaunch = true, working = emptyList(),
                settled = listOf(row("manageable", "Add websocket retry backoff", "claude-sid-1"), row("plain", "Plain tmux pane", null)),
            ),
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.rowMenu(index: Int) {
        onAllNodesWithTagCompat("sidebar-row-hoverable")[index].performMouseInput { rightClick() }
        advanceFrameAndWait()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTagCompat(tag: String) =
        onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().indices.map { onAllNodes(hasTestTag(tag))[it] }

    @Test
    fun renameAndArchiveAreRealAndOnlyOnManageableRows() = runComposeUiTest {
        var renamed: Pair<String, String>? = null
        var archived: String? = null
        setContent {
            PocketTheme(dark = true) {
                WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                    SidebarHomeContent(
                        groups = groups(), projects = emptyList(),
                        onRenameSession = { item, t -> renamed = item.manageId!! to t },
                        onArchiveSession = { archived = it.manageId },
                    )
                }
            }
        }
        advanceFrameAndWait()
        // a row with no daemon-side conversation: copy path only, no rename/archive entries at all
        rowMenu(1)
        assertTrue(onAllNodes(hasTestTag("sidebar-ctx-rename")).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasTestTag("sidebar-ctx-archive")).fetchSemanticsNodes().isEmpty())
        onNodeWithTag("sidebar-ctx-copy_path").performClick()
        advanceFrameAndWait()

        rowMenu(0)
        onNodeWithTag("sidebar-ctx-rename").performClick()
        advanceFrameAndWait()
        onNodeWithTag("sidebar-rename-field").performTextInput("Retry backoff v2")
        onNodeWithTag("sidebar-rename-save").performClick()
        advanceFrameAndWait()
        assertEquals("claude-sid-1" to "Retry backoff v2", renamed)

        rowMenu(0)
        onNodeWithTag("sidebar-ctx-archive").performClick()
        advanceFrameAndWait()
        assertEquals("claude-sid-1", archived)
        assertTrue(onAllNodes(hasTestTag("sidebar-stub-notice")).fetchSemanticsNodes().isNotEmpty())
    }

    /** Screenshots with the real dark theme, only when V77_042_SHOTS points at an output dir. */
    @Test
    fun renderScreenshots() {
        val dir = System.getenv("V77_042_SHOTS") ?: return
        val out = File(dir).also { it.mkdirs() }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)
        val repo = dev.ccpocket.app.data.PocketRepository(scope)
        fun shot(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass, content: @androidx.compose.runtime.Composable () -> Unit) {
            val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) { content() }
                }
            }
            try {
                Snapshot.sendApplyNotifications(); scene.render(0L)
                Snapshot.sendApplyNotifications(); scene.render(50_000_000L)
                val png = scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")
                File(out, name).writeBytes(png.bytes)
            } finally { scene.close() }
        }
        try {
            for (p in SettingsPage.entries.filter { it.available() }) {
                shot("settings-${p.name.lowercase()}-1280.png", 1280, 800, 1f, LayoutDeviceClass.LARGE_SCREEN) { SettingsShell(repo, {}, p) }
                shot("settings-${p.name.lowercase()}-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) { SettingsShell(repo, {}, p) }
            }
            for ((name, w, h, sc, cls, y) in listOf(
                Quint("sessions-context-menu-1280.png", 1280, 800, 1f, LayoutDeviceClass.LARGE_SCREEN, 130f),
                Quint("sessions-context-menu-plain-row-1280.png", 1280, 800, 1f, LayoutDeviceClass.LARGE_SCREEN, 167f),
            )) {
                val scene = ImageComposeScene(width = (w * sc).toInt(), height = (h * sc).toInt(), density = Density(sc)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) {
                            SidebarHomeContent(groups = groups(), projects = emptyList())
                        }
                    }
                }
                try {
                    Snapshot.sendApplyNotifications(); scene.render(0L)
                    scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.geometry.Offset(120f, y))
                    scene.sendPointerEvent(
                        androidx.compose.ui.input.pointer.PointerEventType.Press, androidx.compose.ui.geometry.Offset(120f, y),
                        buttons = androidx.compose.ui.input.pointer.PointerButtons(isSecondaryPressed = true),
                    )
                    Snapshot.sendApplyNotifications(); scene.render(50_000_000L)
                    Snapshot.sendApplyNotifications(); scene.render(100_000_000L)
                    // let the popup's fade/scale-in animation finish before the shot
                    for (t in 2..12) { Snapshot.sendApplyNotifications(); scene.render(t * 100_000_000L) }
                    val png = scene.render(1_500_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")
                    File(out, name).writeBytes(png.bytes)
                } finally { scene.close() }
            }
            shot("settings-landing-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) { SettingsShell(repo, {}) }
            shot("settings-landing-1280.png", 1280, 800, 1f, LayoutDeviceClass.LARGE_SCREEN) { SettingsShell(repo, {}) }
        } finally { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
    }
}

private data class Quint(val a: String, val b: Int, val c: Int, val d: Float, val e: LayoutDeviceClass, val f: Float)
