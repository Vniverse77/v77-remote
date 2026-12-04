package dev.ccpocket.app.ui

import dev.ccpocket.app.ui.tmux.TmuxMode
import dev.ccpocket.app.ui.tmux.TmuxPaneState
import dev.ccpocket.app.ui.tmux.agyGroupMatches
import dev.ccpocket.app.ui.tmux.agyModelMatches
import dev.ccpocket.app.ui.tmux.btabSteps
import dev.ccpocket.app.ui.tmux.buildTmuxLiveState
import dev.ccpocket.app.ui.tmux.claudeModelAlias
import dev.ccpocket.app.ui.tmux.defaultModesFor
import dev.ccpocket.app.ui.tmux.formatTmuxEffortDisplay
import dev.ccpocket.app.ui.tmux.formatTmuxHeaderSubtitle
import dev.ccpocket.app.ui.tmux.formatTmuxModelChip
import dev.ccpocket.app.ui.tmux.formatTmuxModelName
import dev.ccpocket.app.ui.tmux.formatTmuxModelOnly
import dev.ccpocket.app.ui.tmux.formatTmuxSessionSummary
import dev.ccpocket.app.ui.tmux.groupAgyModels
import dev.ccpocket.app.ui.tmux.supportedEffortsFor
import dev.ccpocket.protocol.TMUX_MODE_ACCEPT_EDITS
import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxDialog as ProtocolTmuxDialog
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

    @Test fun liveStateFormatsHeaderChipAndSessionSummaryCleanly() {
        val agentState = TmuxAgentState(
            model = "Opus 5.5",
            modelId = "claude-opus-5-5",
            effort = "high",
            mode = TMUX_MODE_PLAN,
            modes = listOf(TMUX_MODE_ASK, TMUX_MODE_ACCEPT_EDITS, TMUX_MODE_PLAN, TMUX_MODE_AUTO),
            busy = false,
            contextPercent = 42,
        )
        val live = buildTmuxLiveState("claude", agentState, parsed = null)
        val modelOnly = formatTmuxModelOnly("claude", live.model, live.modelId)
        val effortDisplay = formatTmuxEffortDisplay(live.effort)
        assertEquals("Opus 5.5", modelOnly)
        assertEquals("High", effortDisplay)
        assertEquals("Opus 5.5 · High", formatTmuxModelChip(modelOnly, effortDisplay))
        assertEquals("Ultron · Opus 5.5 · High", formatTmuxHeaderSubtitle("Ultron", modelOnly, effortDisplay))
        assertEquals("Opus 5.5 · High · Plan", formatTmuxSessionSummary(modelOnly, effortDisplay, "Plan"))
        assertEquals(42, live.contextPercent)
    }

    @Test fun agyModelsGroupByBaseModelAndPreserveSupportedEfforts() {
        val entries = listOf(
            "gemini-4-neon-low" to "Gemini 4 Neon (Low)",
            "gemini-4-neon-medium" to "Gemini 4 Neon (Medium)",
            "gemini-4-neon-high" to "Gemini 4 Neon (High)",
            "gemini-4-neon-xhigh" to "Gemini 4 Neon (Extra)",
            "claude-sonnet-5-5-medium" to "Claude Sonnet 5.5 (Medium)",
            "claude-sonnet-5-5-high" to "Claude Sonnet 5.5 (High)",
        )
        val groups = groupAgyModels(entries)
        assertEquals(2, groups.size)
        assertEquals("Gemini 4 Neon", groups[0].baseName)
        assertEquals(listOf("low", "medium", "high", "xhigh"), groups[0].efforts)
        assertEquals("Claude Sonnet 5.5", groups[1].baseName)
        assertEquals(listOf("medium", "high"), groups[1].efforts)
        assertTrue(agyGroupMatches(groups[0], "Gemini 4 Neon"))
        assertFalse(agyGroupMatches(groups[1], "Gemini 4 Neon"))
        assertEquals(listOf("medium", "high"), supportedEffortsFor("agy", "Claude Sonnet 5.5", groups, "medium"))
    }

    @Test fun dialogRefusalSurfacesDialogAndClearsBusy() {
        val dlg = ProtocolTmuxDialog(kind = "selection", title = "Allow command?", lines = listOf("1. Yes", "2. No"))
        val state = buildTmuxLiveState(
            agent = "claude",
            agentState = TmuxAgentState(busy = true, mode = TMUX_MODE_BYPASS),
            parsed = null,
            refusedDialog = dlg,
        )
        assertEquals(dlg, state.dialog)
        assertTrue(state.dialogRefusedSend)
        assertFalse(state.busy)
        assertTrue(TMUX_MODE_BYPASS in defaultModesFor("claude", TMUX_MODE_BYPASS))
        assertFalse(TMUX_MODE_BYPASS in defaultModesFor("claude", TMUX_MODE_ASK))
    }
}
