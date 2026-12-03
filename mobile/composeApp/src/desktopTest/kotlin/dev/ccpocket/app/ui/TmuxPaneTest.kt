package dev.ccpocket.app.ui

import dev.ccpocket.app.ui.tmux.TmuxPaneState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TmuxPaneTest {
    @Test fun idleClaudeFooterGivesMode() {
        val s = TmuxPaneState.parse("done\n❯ hello\n──────\n  ⏵⏵ auto mode on (shift+tab to cycle) · x")
        assertFalse(s.busy); assertEquals("auto mode on", s.mode); assertNull(s.dialog)
    }

    @Test fun workingClaudeIsBusy() {
        assertTrue(TmuxPaneState.parse("✻ Cooking… (12s · esc to interrupt)\n❯\n  ⏵⏵ plan mode on (shift+tab to cycle)").busy)
    }

    @Test fun agyFooterMode() {
        val s = TmuxPaneState.parse(">\n? for shortcuts      auto · Gemini 4 Neon · medium")
        assertEquals("auto · Gemini 4 Neon · medium", s.mode)
    }

    @Test fun numberedAnswerIsNotADialog() {
        assertNull(TmuxPaneState.parse("Options:\n1. first\n2. second\n❯ ok").dialog)
    }

    @Test fun selectionDialogGivesButtons() {
        val d = TmuxPaneState.parse("Do you want to proceed?\n❯ 1. Yes\n  2. Yes, and don't ask again\n  3. No\nEsc to cancel").dialog
        assertEquals("Do you want to proceed?", d?.text)
        assertEquals(listOf("1", "2", "3"), d?.options?.map { it.key })
        assertEquals("Yes", d?.options?.first()?.label)
    }
}
