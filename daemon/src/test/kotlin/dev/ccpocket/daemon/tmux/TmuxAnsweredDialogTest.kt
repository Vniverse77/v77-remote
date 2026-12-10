package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxDialog
import dev.ccpocket.protocol.TmuxDialogOption
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TmuxAnsweredDialogTest {
    private val dir = Files.createTempDirectory("tmuxans")
    private val svc = TmuxService(socketDir = { dir }, claudeProjects = { dir.resolve("projects") })

    private fun dlg(q: String) = TmuxDialog(
        kind = "selection", title = null, lines = listOf(q), question = q,
        options = listOf(TmuxDialogOption(1, "Yes", selected = true), TmuxDialogOption(2, "No")),
    )

    @Test fun answeredDialogIsHiddenWhileItsTextStaysAndClearsWhenItGoes() {
        val open = TmuxAgentState(dialog = dlg("Run ls?"))
        assertNotNull(svc.suppressAnswered("c:1", open).dialog, "nothing answered yet")
        svc.markAnswered("c:1", dlg("Run ls?"))
        assertNull(svc.suppressAnswered("c:1", open).dialog, "same dialog text after the answer is scrollback")
        assertNull(svc.suppressAnswered("c:1", open).dialog)
        // the pane no longer shows it: memory is cleared, a later identical dialog is live again
        svc.suppressAnswered("c:1", TmuxAgentState())
        assertNotNull(svc.suppressAnswered("c:1", open).dialog)
    }

    @Test fun aDifferentDialogIsNeverSuppressed() {
        svc.markAnswered("c:1", dlg("Run ls?"))
        assertEquals("Run rm?", svc.suppressAnswered("c:1", TmuxAgentState(dialog = dlg("Run rm?"))).dialog?.question)
    }
}
