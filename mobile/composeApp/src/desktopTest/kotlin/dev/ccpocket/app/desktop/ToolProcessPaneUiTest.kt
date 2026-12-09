package dev.ccpocket.app.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.SidePane
import dev.ccpocket.app.data.ToolProcessScope
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.chat_tool_failed
import dev.ccpocket.app.resources.tool_process_failed
import dev.ccpocket.app.resources.tool_process_unknown
import dev.ccpocket.app.resources.tool_process_unknown_one
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.ui.chat.CHAT_STREAM_TAG
import dev.ccpocket.app.ui.chat.TOOL_PROCESS_GROUP_TAG
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.PermissionAsk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Issue #380 on the desktop pane, rendered for real: folded runs collapse to one row and open back into the
 * ordinary tool rows; failures, running tools, errors and the approval card are never swallowed; a split
 * column follows ITS session's switch; a page lands on its source row; two panes open folds independently.
 */
@OptIn(ExperimentalTestApi::class)
class ToolProcessPaneUiTest {

    private open class Seed(
        override val messages: SnapshotStateList<ChatItem>,
        private val scope: ToolProcessScope?,
        private val pendingAsk: PermissionAsk? = null,
        private val columns: List<SidePane> = emptyList(),
    ) : SeedDesktopModel() {
        override val toolProcessScope: ToolProcessScope? get() = scope
        override val ask: PermissionAsk? get() = pendingAsk
        override val sidePanes: List<SidePane> get() = columns
        override val streaming: Boolean get() = false
    }

    /** A seed whose transcript pages like the live model: [prepend] lands older rows + bumps the generation. */
    private class PagingSeed(messages: SnapshotStateList<ChatItem>, scope: ToolProcessScope) : Seed(messages, scope) {
        private val gen = mutableStateOf(0)
        private var count = 0
        override val historyHasMore: Boolean get() = true
        override val historyPrependGen: Int get() = gen.value
        override val lastHistoryPrependCount: Int get() = count
        override fun loadOlderHistory() {}
        fun prepend(older: List<ChatItem>) = Snapshot.withMutableSnapshot {
            messages.addAll(0, older)
            count = older.size
            gen.value++
        }
    }

    private fun ComposeUiTest.groups() = onAllNodesWithTag(TOOL_PROCESS_GROUP_TAG).fetchSemanticsNodes().size

    private fun plural(res: org.jetbrains.compose.resources.PluralStringResource, n: Int) =
        kotlinx.coroutines.runBlocking { org.jetbrains.compose.resources.getPluralString(res, n, n) }

    private fun ComposeUiTest.fullyVisibleText(text: String): Boolean {
        val nodes = onAllNodesWithText(text, substring = true)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        val shown = nodes.onFirst().getBoundsInRoot()
        val whole = nodes.onFirst().getUnclippedBoundsInRoot()
        return (shown.bottom - shown.top).value > 0f &&kotlin.math.abs((shown.top - whole.top).value) < 0.5f &&
            kotlin.math.abs((shown.bottom - whole.bottom).value) < 0.5f
    }




    // ── review P1-4 ──────────────────────────────────────────────────────────────────────────────


    @Test
    fun twoPanesOfTheSameSessionOpenFoldsIndependently() = runComposeUiTest {
        val scope = ToolProcessScope("mac-pane-twin", AgentKind.CLAUDE, "s-pane-twin", "c-pane-twin")
        val model = Seed(
            mutableStateListOf(
                ChatItem.User("twin prompt"),
                ChatItem.Tool("Bash", "twin step one", ok = true),
                ChatItem.Tool("Bash", "twin step two", ok = true),
                ChatItem.Assistant("twin reply"),
            ),
            scope,
        )
        setContent {
            PocketTheme {
                Row(Modifier.requiredSize(1400.dp, 700.dp)) {
                    ChatPane(model, Modifier.weight(1f))
                    ChatPane(model, Modifier.weight(1f))
                }
            }
        }
        waitForIdle()
        assertEquals(2, groups(), "one fold per pane")
        onAllNodesWithTag(TOOL_PROCESS_GROUP_TAG).onFirst().performClick()
        waitForIdle()
        assertEquals(1, onAllNodesWithText("twin step one", substring = true).fetchSemanticsNodes().size, "opened in ONE pane only")
        assertEquals(2, groups(), "both panes keep their fold header")
    }

    // ── re-review: P2-5 on the desktop, and short panes ──────────────────────────────────────────────────

    private fun ComposeUiTest.fullyVisibleTag(tag: String): Boolean {
        val nodes = onAllNodesWithTag(tag)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        val shown = nodes.onFirst().getBoundsInRoot()
        val whole = nodes.onFirst().getUnclippedBoundsInRoot()
        return (shown.bottom - shown.top).value > 0f && kotlin.math.abs((shown.top - whole.top).value) < 0.5f &&
            kotlin.math.abs((shown.bottom - whole.bottom).value) < 0.5f
    }


}
