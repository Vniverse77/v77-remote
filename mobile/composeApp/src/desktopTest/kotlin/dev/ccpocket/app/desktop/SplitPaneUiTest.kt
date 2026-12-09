package dev.ccpocket.app.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.SidePane
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.msg_no_response_click
import dev.ccpocket.app.resources.msg_undelivered_reconnecting
import dev.ccpocket.app.resources.split_pane_close
import dev.ccpocket.app.resources.split_pane_focus
import dev.ccpocket.app.resources.split_session_ended
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.PermissionAsk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop split view (issue #311), rendered for real.
 *
 * The claims that matter are the ones a screenshot cannot make: that three conversations are on screen at
 * the same time, that each column has its OWN composer (the whole point — a column you can only read is
 * not a split), and that a column does not offer the header verbs that would act on
 * a different conversation.
 */
@OptIn(ExperimentalTestApi::class)
class SplitPaneUiTest {

    /** A seed shell with [n] extra columns, each carrying one assistant line so it renders a transcript. */
    private class SplitSeed(private val extra: List<SidePane>) : SeedDesktopModel() {
        var promoted: SidePane? = null
        var closed: Long? = null
        var resent: SidePane? = null
        override val sidePanes: List<SidePane> get() = extra
        override val canSplit: Boolean get() = extra.size < 2
        override fun promoteSplit(pane: SidePane) { promoted = pane }
        override fun closeSplit(paneId: Long) { closed = paneId }
        override fun sendSidePrompt(pane: SidePane, text: String): Boolean = true
        override fun resendSideStalled(pane: SidePane) { resent = pane }
    }

    private fun pane(id: Long, title: String, line: String, agent: AgentKind = AgentKind.CLAUDE) =
        SidePane(id, "sid-$id", "/Users/dev/api", title, agent).apply {
            convoId.value = "convo-$id"
            opening.value = false
            transcript.messages.add(ChatItem.Assistant(line))
        }









}
