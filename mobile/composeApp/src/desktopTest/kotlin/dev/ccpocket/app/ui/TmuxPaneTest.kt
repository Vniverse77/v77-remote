package dev.ccpocket.app.ui

import dev.ccpocket.app.ui.tmux.TmuxMode
import dev.ccpocket.app.ui.tmux.TmuxPaneState
import dev.ccpocket.app.ui.tmux.agyModelMatches
import dev.ccpocket.app.ui.tmux.btabSteps
import dev.ccpocket.app.ui.tmux.claudeModelAlias
import dev.ccpocket.app.ui.tmux.formatTmuxModelName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TmuxPaneTest {
    @Test fun idleClaudeFooterGivesModeAndEffort() {
        val s = TmuxPaneState.parse("done\n  ◐ medium · /effort\n❯ hello\n──────\n  ⏵⏵ auto mode on (shift+tab to cycle) · x", agent = "claude")
        assertFalse(s.busy)
        assertEquals("auto mode on", s.mode)
        assertEquals(TmuxMode.AUTO, s.normalizedMode)
        assertEquals("medium", s.effort)
        assertNull(s.dialog)
    }

    @Test fun claudeManualModeFooterDoesNotLeakAgentHint() {
        val s = TmuxPaneState.parse("❯\n──────\n  ⏸ manual mode on · ? for shortcuts · ← for agents", agent = "claude")
        assertFalse(s.busy)
        assertEquals(TmuxMode.MANUAL, s.normalizedMode)
        assertEquals("manual mode on", s.mode)
    }

    @Test fun claudePlanAndAcceptEditsModesParseCleanly() {
        val plan = TmuxPaneState.parse("  ⏸ plan mode on (shift+tab to cycle) · ← for agents", agent = "claude")
        assertEquals(TmuxMode.PLAN, plan.normalizedMode)
        val edits = TmuxPaneState.parse("  ⏵⏵ accept edits on (shift+tab to cycle) · ← for agents", agent = "claude")
        assertEquals(TmuxMode.ACCEPT_EDITS, edits.normalizedMode)
    }

    @Test fun workingClaudeIsBusy() {
        assertTrue(TmuxPaneState.parse("✻ Cooking… (12s · esc to interrupt)\n❯\n  ⏵⏵ plan mode on (shift+tab to cycle)", agent = "claude").busy)
    }

    @Test fun agyFooterSplitsModeModelAndEffort() {
        val s = TmuxPaneState.parse(">\n? for shortcuts      auto · Gemini 4 Neon · medium", agent = "agy")
        assertEquals(TmuxMode.AUTO, s.normalizedMode)
        assertEquals("auto", s.mode)
        assertEquals("Gemini 4 Neon", s.model)
        assertEquals("medium", s.effort)
        assertTrue(agyModelMatches("gemini-4-neon-medium", "Gemini 4 Neon (Medium)", s.model, s.effort))
        assertFalse(agyModelMatches("gemini-4-neon-high", "Gemini 4 Neon (High)", s.model, s.effort))
    }

    @Test fun agyDefaultFooterWithoutModePrefix() {
        val s = TmuxPaneState.parse(">\n? for shortcuts      Gemini 4 Neon · high", agent = "agy")
        assertEquals(TmuxMode.DEFAULT, s.normalizedMode)
        assertEquals("Gemini 4 Neon", s.model)
        assertEquals("high", s.effort)
    }

    @Test fun btabStepsFollowAgentCycleOrder() {
        assertEquals(0, btabSteps("claude", TmuxMode.MANUAL, TmuxMode.MANUAL))
        assertEquals(1, btabSteps("claude", TmuxMode.MANUAL, TmuxMode.ACCEPT_EDITS))
        assertEquals(2, btabSteps("claude", TmuxMode.MANUAL, TmuxMode.PLAN))
        assertEquals(3, btabSteps("claude", TmuxMode.MANUAL, TmuxMode.AUTO))
        assertEquals(2, btabSteps("claude", TmuxMode.PLAN, TmuxMode.MANUAL))
        assertEquals(1, btabSteps("agy", TmuxMode.DEFAULT, TmuxMode.ACCEPT_EDITS))
        assertEquals(2, btabSteps("agy", TmuxMode.DEFAULT, TmuxMode.AUTO))
        assertEquals(3, btabSteps("agy", TmuxMode.DEFAULT, TmuxMode.PLAN))
    }

    @Test fun claudeModelHelpersNeverExposePaidOnlyModels() {
        assertEquals("opus", claudeModelAlias("claude-opus-5-5"))
        assertEquals("sonnet", claudeModelAlias("claude-sonnet-5-5"))
        assertEquals("haiku", claudeModelAlias("claude-haiku-5-5"))
        assertEquals("Opus 5.5", formatTmuxModelName("claude", "claude-opus-5-5", null, null))
        assertEquals("Gemini 4 Neon · Medium", formatTmuxModelName("agy", null, "Gemini 4 Neon", "medium"))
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
