package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TMUX_MODE_READ_ONLY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Panes captured from grok 2.0.15 (Grok Build TUI) on 2026-12-08; paths scrubbed. */
class GrokPaneParserTest {
    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/tmux/$name.txt")) { name }.readText()

    @Test fun idlePaneShowsModelEffortModeAndContext() {
        val s = PaneParser.parse("grok", fixture("grok_idle"))!!
        assertEquals("Grok 4.6", s.model)
        assertEquals("medium", s.effort)
        assertEquals(TMUX_MODE_ASK, s.mode)
        assertFalse(s.busy)
        assertNull(s.dialog)
        assertEquals(17_000L, s.contextTokens)
        assertEquals(256_000L, s.contextWindow)
        assertEquals(6, s.contextPercent)
        assertEquals(listOf(TMUX_MODE_ASK, TMUX_MODE_PLAN, TMUX_MODE_READ_ONLY, TMUX_MODE_AUTO), s.modes)
    }

    @Test fun busyPaneIsBusy() {
        val s = PaneParser.parse("grok", fixture("grok_busy"))!!
        assertTrue(s.busy)
        assertNull(s.dialog)
    }

    @Test fun footerModeLabels() {
        val idle = fixture("grok_idle")
        fun withMode(label: String) = idle.replace("Grok 4.6 (medium) ─", "Grok 4.6 (medium) · $label ─")
        assertEquals(TMUX_MODE_PLAN, PaneParser.parse("grok", withMode("plan"))!!.mode)
        assertEquals(TMUX_MODE_READ_ONLY, PaneParser.parse("grok", withMode("ask"))!!.mode)
        assertEquals(TMUX_MODE_AUTO, PaneParser.parse("grok", withMode("auto-review"))!!.mode)
        val bypass = PaneParser.parse("grok", withMode("always-approve"))!!
        assertEquals(TMUX_MODE_BYPASS, bypass.mode)
        assertTrue(TMUX_MODE_BYPASS in bypass.modes)
    }

    @Test fun trustDialogHasHotkeyOptions() {
        val s = PaneParser.parse("grok", fixture("grok_trust_dialog"))!!
        val d = assertNotNull(s.dialog)
        assertEquals("Do you trust the contents of this directory?", d.question)
        assertEquals(listOf("Yes, proceed", "No, quit"), d.options.map { it.label })
        assertEquals(listOf("y", "n"), PaneParser.grokHotkeyRows(fixture("grok_trust_dialog").lines()).map { it.key })
    }

    @Test fun modelPickerIsADialog() {
        val d = assertNotNull(PaneParser.parse("grok", fixture("grok_model_picker"))!!.dialog)
        assertEquals("model_picker", d.kind)
        assertEquals("Auto", d.options.first { it.selected }.label)
        assertEquals("Grok 4.6", d.options.single { it.current }.label)
    }

    @Test fun typedPromptsInTheHistoryAreNotDialogs() {
        // a prompt starting with a number is echoed as `❯ 1. …`; it must never block typing
        val idle = fixture("grok_idle").replace("❯ Run the shell command `touch made.txt` here. Nothing else.", "❯ 1. first step")
        assertNull(PaneParser.parse("grok", idle)!!.dialog)
        assertTrue(PaneParser.grokHotkeyRows(fixture("grok_idle").lines()).isEmpty())
    }

    @Test fun rowsEndingInOneCharacterAboveTheInputBoxAreChatNotADialog() {
        // a file table in a reply ("README.md    4") looks like hotkey rows; the input box below it says it is output
        val pane = fixture("grok_file_table")
        assertTrue(PaneParser.grokHotkeyRows(pane.lines()).isEmpty())
        val s = PaneParser.parse("grok", pane)!!
        assertNull(s.dialog)
        assertEquals("Grok 4.6", s.model)
    }

    @Test fun socketsAndLabels() {
        assertEquals("grok", TmuxService.agentOf("grok"))
        assertEquals("grok", TmuxService.agentOf("v77-grok"))
        assertEquals("Grok RC", TmuxService.labelOf("grok", "grok"))
        assertEquals("Grok · grok-1", TmuxService.labelOf("v77-grok", "grok-1"))
    }
}
