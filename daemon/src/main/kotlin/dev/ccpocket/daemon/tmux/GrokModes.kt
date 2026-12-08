package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TMUX_MODE_READ_ONLY

/**
 * One switch for the whole feature: set to false to stop the phone from changing a grok pane's mode
 * (the owner has not decided yet whether he wants it; grok also saves the mode as its default in
 * `~/.grok/config.toml [ui] permission_mode`).
 */
internal const val GROK_PHONE_MODE_SWITCH = true

internal const val GROK_BYPASS_REFUSAL = "always-approve is never set on a grok pane from the phone"
internal const val GROK_BYPASS_ALARM =
    "SAFETY: the grok pane is now in ALWAYS-APPROVE. Nothing more was typed; switch it back at the computer (Shift+Tab)."

/** What the daemon presses to move a grok pane's mode. */
internal sealed interface GrokModeStep {
    /** Shift+Tab: grok cycles default -> plan -> ask (read-only) -> auto-review -> always-approve -> default. */
    data object ShiftTab : GrokModeStep

    /** A slash command typed and sent. Only `/auto-review` is used: in auto-review it toggles back to the default
     *  ("ask") mode (grok docs, 04-slash-commands.md), which is how a walk wraps around WITHOUT always-approve. */
    data class Command(val text: String) : GrokModeStep
}

/** grok's shift+tab cycle as `TMUX_MODE_*` ids (2.0.15, verified on a pane). */
internal val GROK_CYCLE = listOf(TMUX_MODE_ASK, TMUX_MODE_PLAN, TMUX_MODE_READ_ONLY, TMUX_MODE_AUTO, TMUX_MODE_BYPASS)

internal const val GROK_AUTO_REVIEW_OFF = "/auto-review"

/** The mode the pane shows after [step] from [mode] (grok's documented behaviour). */
internal fun grokModeAfter(mode: String, step: GrokModeStep): String = when (step) {
    GrokModeStep.ShiftTab -> GROK_CYCLE[(GROK_CYCLE.indexOf(mode) + 1) % GROK_CYCLE.size]
    // a toggle: in auto-review it turns auto-review off (back to ask); anywhere else it turns auto-review on
    is GrokModeStep.Command -> if (mode == TMUX_MODE_AUTO) TMUX_MODE_ASK else TMUX_MODE_AUTO
}

/**
 * The steps from [current] to [target] that never land on always-approve, or null when [target] is refused
 * (always-approve itself, or an unknown mode). Starting FROM always-approve is fine: one shift+tab leaves it.
 * Wrapping around (a target earlier in the cycle) goes forward to auto-review and toggles it off with
 * `/auto-review`, instead of passing through always-approve.
 */
internal fun grokModeSteps(current: String, target: String): List<GrokModeStep>? {
    if (target == TMUX_MODE_BYPASS || target !in GROK_CYCLE || current !in GROK_CYCLE) return null
    if (current == target) return emptyList()
    val steps = ArrayList<GrokModeStep>()
    var at = current
    fun step(s: GrokModeStep) { steps += s; at = grokModeAfter(at, s) }
    if (at == TMUX_MODE_BYPASS) step(GrokModeStep.ShiftTab) // always-approve -> default
    if (GROK_CYCLE.indexOf(target) < GROK_CYCLE.indexOf(at)) {
        while (at != TMUX_MODE_AUTO) step(GrokModeStep.ShiftTab)
        step(GrokModeStep.Command(GROK_AUTO_REVIEW_OFF)) // auto-review -> default
    }
    while (at != target) step(GrokModeStep.ShiftTab)
    return steps
}
