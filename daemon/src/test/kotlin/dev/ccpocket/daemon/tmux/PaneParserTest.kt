package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TMUX_MODE_ACCEPT_EDITS
import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Real pane captures (agy 1.5.23, claude 2.1.336; email/paths scrubbed) under src/test/resources/tmux. */
class PaneParserTest {
    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/tmux/$name.txt")) { name }.readText()

    @Test fun claudeAskQuestionKeepsOptionsAcrossTheInnerRule() {
        val d = assertNotNull(PaneParser.parse("claude", fixture("claude_ask_question"))?.dialog)
        assertEquals(listOf("Red", "Blue", "Type something.", "Chat about this"), d.options.map { it.label })
        assertEquals("Which do you pick: red or blue?", d.question)
    }

    @Test fun agyWorkingFooterIsBusyNotADialog() {
        val screen = "> create a file\n\u25cf Create(x)\n\u28fd  Editing files...\n\u2500\u2500\u2500\n>\n\u2500\u2500\u2500\nesc to cancel                    Gemini 4 Carbon \u00b7 medium"
        val s = assertNotNull(PaneParser.parse("agy", screen))
        assertNull(s.dialog)
        assertEquals(true, s.busy)
    }

    @Test fun agyIdleFooterGivesModelEffortAndMode() {
        val s = assertNotNull(PaneParser.parse("agy", fixture("agy_idle")))
        assertEquals("Claude Sonnet 5.5", s.model)
        assertEquals("medium", s.effort)
        assertEquals(TMUX_MODE_ASK, s.mode)
        assertNull(s.dialog, "the 'esc to dismiss' banner is not a dialog")
        assertEquals(false, s.busy)
    }

    @Test fun agyFooterModePrefixes() {
        fun st(footer: String) = assertNotNull(PaneParser.parse("agy", "> \n\u2500\u2500\u2500\n? for shortcuts      $footer"))
        assertEquals(TMUX_MODE_AUTO, st("auto \u00b7 Gemini 4 Neon \u00b7 low").mode)
        assertEquals("Gemini 4 Neon", st("auto \u00b7 Gemini 4 Neon \u00b7 low").model)
        assertEquals(TMUX_MODE_PLAN, st("plan \u00b7 Claude Opus 5.5 \u00b7 high").mode)
        assertEquals(TMUX_MODE_ACCEPT_EDITS, st("accept-edits \u00b7 Claude Opus 5.5 \u00b7 xhigh").mode)
        assertEquals(TMUX_MODE_ASK, st("Claude Opus 5.5 \u00b7 xhigh").mode)
    }

    @Test fun agyFooterWithoutModePrefixIsAsk() {
        val s = assertNotNull(PaneParser.parse("agy", fixture("agy_after_escape")))
        assertEquals("Claude Sonnet 5.5", s.model)
        assertEquals("medium", s.effort)
        assertEquals(TMUX_MODE_ASK, s.mode)
        assertNull(s.dialog)
    }

    @Test fun agyModelPickerIsADialog() {
        val s = assertNotNull(PaneParser.parse("agy", fixture("agy_model_picker")))
        val d = assertNotNull(s.dialog)
        assertEquals("model_picker", d.kind)
        assertEquals("Switch Model", d.title)
        assertTrue(d.lines.any { "Effort" in it })
    }

    @Test fun agyPickerWithSearchTextIsStillADialog() {
        val d = assertNotNull(PaneParser.parse("agy", fixture("agy_model_picker_search"))?.dialog)
        assertEquals("model_picker", d.kind)
        assertTrue(d.lines.any { "Search: neon" in it })
    }

    @Test fun agyPickerRowsAndSliderLabelsAreReadForNavigation() {
        val svc = TmuxService()
        val rows = svc.agyPickerRows(fixture("agy_model_picker"))
        assertEquals(listOf("Gemini 4 Neon", "Gemini 4 Carbon", "Gemini 4 Hydrogen", "Orchestrator", "Claude Opus 5.5", "Claude Sonnet 5.5"), rows.labels)
        assertEquals(5, rows.cursor)
        assertEquals(listOf("low", "medium", "high"), PaneParser.sliderLabels(fixture("agy_model_picker")))
        assertEquals(listOf("low", "medium", "high", "xhigh"), PaneParser.sliderLabels(fixture("agy_model_picker_search")))
        assertEquals(listOf("Gemini 4 Neon"), svc.agyPickerRows(fixture("agy_model_picker_search")).labels)
    }

    @Test fun agyQueryNormalisationTurnsIdsIntoDisplaySearch() {
        assertEquals("gemini 4 neon", PaneParser.agyModelQuery("gemini-4-neon-low"))
        assertEquals("claude sonnet 5.5", PaneParser.agyModelQuery("claude-sonnet-5-5-high"))
        assertEquals("Claude Sonnet 5.5", PaneParser.agyModelQuery("Claude Sonnet 5.5"))
        assertEquals("high", PaneParser.effortSuffix("claude-sonnet-5-5-high"))
        assertNull(PaneParser.effortSuffix("gemini-4-neon"))
    }

    @Test fun claudeIdleShowsBypassModeAndEffort() {
        val s = assertNotNull(PaneParser.parse("claude", fixture("claude_idle")))
        assertEquals(TMUX_MODE_BYPASS, s.mode)
        assertEquals(false, s.busy)
        assertNull(s.dialog)
        assertTrue(TMUX_MODE_BYPASS in s.modes)
        // the effort lives in the header line, which scrolls out of a short capture
        assertEquals("medium", PaneParser.parse("claude", "\u25d0 medium \u00b7 /effort\n\u276f \n\u2500\u2500\n  \u23f5\u23f5 auto mode on (shift+tab to cycle)")?.effort)
    }

    @Test fun claudeBusyFooterSetsBusyButNotDialog() {
        val s = assertNotNull(PaneParser.parse("claude", fixture("claude_busy")))
        assertEquals(true, s.busy)
        assertNull(s.dialog)
    }

    @Test fun claudeModelPickerAndEffortSliderAreDialogs() {
        val picker = assertNotNull(PaneParser.parse("claude", fixture("claude_model_picker"))?.dialog)
        assertEquals("model_picker", picker.kind)
        val rows = assertNotNull(PaneParser.claudePickerRows(fixture("claude_model_picker")))
        assertEquals(listOf("Default (recommended)", "Opus 5.5", "Sonnet 5.5", "Fable 5.2", "Haiku 5.5"), rows.labels)
        assertEquals(4, rows.cursor)
        assertEquals(2, PaneParser.claudeRowFor(rows.labels, "sonnet"))
        assertEquals(4, PaneParser.claudeRowFor(rows.labels, "claude-haiku-5-5"))
        assertEquals(0, PaneParser.claudeRowFor(rows.labels, "default"))
        assertEquals(-1, PaneParser.claudeRowFor(rows.labels, "gpt-5"))
        val slider = assertNotNull(PaneParser.parse("claude", fixture("claude_effort_slider"))?.dialog)
        assertEquals("effort_picker", slider.kind)
        assertEquals(listOf("low", "medium", "high", "xhigh", "max"), PaneParser.sliderLabels(fixture("claude_effort_slider")))
    }

    @Test fun claudeFooterModeLabels() {
        fun mode(label: String) = PaneParser.claudeMode("x\n❯ \n────\n  $label (shift+tab to cycle)")
        assertEquals("bypass", mode("⏵⏵ bypass permissions on"))
        assertEquals("auto", mode("⏵⏵ auto mode on"))
        assertEquals("ask", mode("⏸ manual mode on"))
        assertEquals("accept_edits", mode("⏵⏵ accept edits on"))
        assertEquals("plan", mode("⏸ plan mode on"))
    }

    @Test fun claudeDisplayNameAndContextWindow() {
        assertEquals("Haiku 5.5", ClaudeTranscriptState.displayName("claude-haiku-5-5"))
        assertEquals("Sonnet 5.5", ClaudeTranscriptState.displayName("claude-sonnet-5-5-20260101"))
        assertEquals("weird", ClaudeTranscriptState.displayName("weird"))
        assertEquals(200_000L, ClaudeTranscriptState.contextWindow("claude-haiku-5-5"))
        assertEquals(1_000_000L, ClaudeTranscriptState.contextWindow("claude-opus-5-5[1m]"))
    }

    @Test fun unknownProgramWithoutDialogHasNoState() {
        assertNull(PaneParser.parse(null, "hello\nworld"))
        assertNull(PaneParser.parse("claude", ""))
    }

    @Test fun claudePlanApprovalIsADialogWithoutAFooterHint() {
        val rule = "\u2500".repeat(80)
        val screen = listOf(
            "\u276f say hi", "\u25cf Hi there", rule,
            "  Claude has written up a plan and is ready to execute. Would you like to proceed?",
            "  \u276f 1. Yes, and switch to BYPASS PERMISSIONS", "    2. Yes, manually approve edits", "    3. Tell Claude what to change",
        ).joinToString("\n")
        val d = assertNotNull(PaneParser.parse("claude", screen)?.dialog)
        assertEquals("selection", d.kind)
        assertTrue(d.lines.any { it.contains("Would you like to proceed?") })
    }

    @Test fun claudePlanDialogParsesIntoQuestionAndRowsWithoutHints() {
        val d = assertNotNull(PaneParser.parse("claude", fixture("claude_plan_dialog"))?.dialog)
        assertEquals("Claude has written up a plan and is ready to execute. Would you like to proceed?", d.question)
        assertEquals(3, d.options.size)
        assertEquals("Yes, and switch to BYPASS PERMISSIONS (no further prompts) for this session", d.options[0].label)
        assertEquals("Yes, manually approve edits", d.options[1].label)
        assertEquals("Tell Claude what to change", d.options[2].label)
        assertEquals(listOf(true, false, false), d.options.map { it.selected })
        assertTrue(d.options.none { it.description?.contains("shift+tab") == true }, "keyboard hints are dropped")
        assertNull(d.detail, "a long plan above the question is not context")
    }

    @Test fun claudeModelPickerRowsKeepVersionsAndTheCurrentMark() {
        val d = assertNotNull(PaneParser.parse("claude", fixture("claude_model_picker"))?.dialog)
        assertEquals(listOf("Default (recommended)", "Opus 5.5", "Sonnet 5.5", "Fable 5.2", "Haiku 5.5"), d.options.map { it.label })
        assertEquals(listOf(false, false, false, false, true), d.options.map { it.selected })
        assertEquals("Select model", d.question)
    }

    @Test fun agyTrustDialogParsesUnnumberedRows() {
        val d = assertNotNull(PaneParser.parse("agy", fixture("agy_trust_dialog"))?.dialog)
        assertEquals("Do you trust the contents of this project?", d.question)
        assertEquals(listOf("Yes, I trust this folder", "No, exit"), d.options.map { it.label })
        assertEquals(listOf(true, false), d.options.map { it.selected })
    }

    @Test fun claudeBannerGivesTheModelWhenNoTranscriptExists() {
        assertEquals("Sonnet 5.5", PaneParser.claudeBannerModel(" \u2590\u259b\u2588\u2588\u2588\u259c\u258c   Claude Code v2.1.336\n\u259d\u259c\u2588\u2588\u2588\u2588\u2588\u2588\u259b\u2598  Sonnet 5.5 \u00b7 Claude Pro\n"))
    }

    private val rule = "\u2500".repeat(80)
    private val staleDialogRows = listOf(
        "  Do you want to proceed?",
        "  \u276f 1. Yes", "    2. Yes, and don't ask again", "    3. No, and tell Claude what to do differently",
    )

    @Test fun answeredApprovalLeftInScrollbackIsNotAnOpenDialog() {
        val screen = (listOf("\u276f run ls", rule) + staleDialogRows + listOf(
            "", "\u25cf Done, the folder has 3 files.", "", rule, "\u276f ", rule,
            "  \u23f5\u23f5 accept edits on (shift+tab to cycle)",
        )).joinToString("\n")
        assertNull(PaneParser.parse("claude", screen)?.dialog)
    }

    @Test fun answeredApprovalFollowedByANewPromptTextIsNotOpen() {
        val screen = (staleDialogRows + listOf("", "\u276f next question", "  ? for shortcuts")).joinToString("\n")
        assertNull(PaneParser.parse("claude", screen)?.dialog)
    }

    @Test fun approvalThatIsReallyOpenIsStillADialog() {
        val screen = (listOf("\u276f run ls", "\u25cf Bash(ls)", rule) + staleDialogRows).joinToString("\n")
        val d = assertNotNull(PaneParser.parse("claude", screen)?.dialog)
        assertEquals(3, d.options.size)
        assertEquals(listOf(true, false, false), d.options.map { it.selected })
    }

    @Test fun numberedListWithoutACursorIsNotADialog() {
        val screen = listOf("\u25cf Here are the steps:", "  1. Install", "  2. Build", "  Enter to confirm").joinToString("\n")
        assertNull(PaneParser.parse("claude", screen)?.dialog)
    }
}
