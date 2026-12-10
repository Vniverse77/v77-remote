package dev.ccpocket.app.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import dev.ccpocket.app.theme.PocketTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Phase 2F: the desktop-only panels live around the shared shell, driven by the title bar toggles and the sidebar bar. */
@OptIn(ExperimentalTestApi::class)
class DesktopPanelsUiTest {
    @Test
    fun emptyStateShowsTheMarkAndTheNewSessionHint() = runDesktopComposeUiTest(1440, 900) {
        setContent { PocketTheme { DesktopShellHost(SeedDesktopModel()) } }
        waitForIdle()
        onNodeWithTag("empty-chat-pane").assertExists()
        onNodeWithTag("empty-v77-mark").assertExists()
    }

    @Test
    fun sidebarHasNoSourceControlButton() = runDesktopComposeUiTest(1440, 900) {
        val model = SeedDesktopModel()
        setContent { PocketTheme { DesktopShellHost(model) } }
        waitForIdle()
        assertEquals(0, onAllNodes(hasTestTag("sidebar-btn-source-control")).fetchSemanticsNodes().size)
    }

    @Test
    fun terminalPanelDocksAroundTheShell() = runDesktopComposeUiTest(1440, 900) {
        val model = SeedDesktopModel()
        setContent { PocketTheme { DesktopShellHost(model) } }
        waitForIdle()
        model.terminalPanel.openEmbedded(model.chatWorkdir)
        waitForIdle()
        assertEquals(TermPanelMode.OPEN, model.terminalPanel.mode)
        onNodeWithTag("empty-chat-pane").assertExists()
    }
}
