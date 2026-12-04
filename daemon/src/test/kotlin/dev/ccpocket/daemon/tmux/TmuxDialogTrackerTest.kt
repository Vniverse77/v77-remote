package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxDialog
import dev.ccpocket.protocol.TmuxDialogOption
import dev.ccpocket.protocol.TmuxSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TmuxDialogTrackerTest {
    private fun session(dialog: TmuxDialog?, agent: String? = "claude") = TmuxSession(
        id = "claude:claude", label = "Claude RC", socket = "claude", session = "claude", agent = agent,
        sessionId = "s1", workdir = "/w", state = TmuxAgentState(dialog = dialog),
    )
    private fun dlg(q: String, vararg labels: String, kind: String = "selection") =
        TmuxDialog(kind = kind, question = q, options = labels.mapIndexed { i, l -> TmuxDialogOption(i, l) })

    @Test fun newDialogFiresOnceThenIsDeduped() {
        val t = TmuxDialogTracker()
        val d = dlg("Proceed?", "Yes", "No")
        val first = t.update(listOf(session(d)))
        assertEquals(1, first.size)
        assertTrue(first[0].open); assertEquals("Proceed?", first[0].title); assertEquals(2, first[0].options.size)
        assertEquals(0, t.update(listOf(session(d))).size)
    }

    @Test fun closingAndReopeningFiresAgain() {
        val t = TmuxDialogTracker()
        t.update(listOf(session(dlg("A?", "Yes", "No"))))
        val closed = t.update(listOf(session(null)))
        assertEquals(1, closed.size); assertTrue(!closed[0].open)
        assertEquals(1, t.update(listOf(session(dlg("A?", "Yes", "No")))).size)
    }

    @Test fun differentDialogReplacesAndPickersAndNonAgentsAreIgnored() {
        val t = TmuxDialogTracker()
        t.update(listOf(session(dlg("A?", "Yes", "No"))))
        assertEquals(1, t.update(listOf(session(dlg("B?", "Yes", "No")))).count { it.open })
        val t2 = TmuxDialogTracker()
        assertEquals(0, t2.update(listOf(session(dlg("Model", "Opus", "Haiku", kind = "model_picker")))).size)
        assertEquals(0, t2.update(listOf(session(dlg("A?", "Yes"), agent = null))).size)
    }
}
