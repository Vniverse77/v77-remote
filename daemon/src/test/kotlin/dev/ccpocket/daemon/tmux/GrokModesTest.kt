package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TMUX_MODE_READ_ONLY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The phone can never walk a grok pane into, or through, always-approve. */
class GrokModesTest {
    private val safe = listOf(TMUX_MODE_ASK, TMUX_MODE_PLAN, TMUX_MODE_READ_ONLY, TMUX_MODE_AUTO)

    @Test fun alwaysApproveIsNeverATarget() {
        (safe + TMUX_MODE_BYPASS).forEach { from -> assertNull(grokModeSteps(from, TMUX_MODE_BYPASS), from) }
        assertNull(grokModeSteps(TMUX_MODE_ASK, "accept_edits"))
    }

    @Test fun everyWalkReachesItsTargetWithoutTouchingAlwaysApprove() {
        for (from in safe + TMUX_MODE_BYPASS) for (to in safe) {
            val steps = assertNotNull(grokModeSteps(from, to), "$from -> $to")
            var at = from
            steps.forEach { s ->
                at = grokModeAfter(at, s)
                assertNotEquals(TMUX_MODE_BYPASS, at, "$from -> $to lands on always-approve: $steps")
            }
            assertEquals(to, at, "$from -> $to: $steps")
        }
    }

    @Test fun wrappingAroundUsesTheAutoReviewToggle() {
        assertEquals(
            listOf(GrokModeStep.ShiftTab, GrokModeStep.Command("/auto-review")),
            grokModeSteps(TMUX_MODE_READ_ONLY, TMUX_MODE_ASK),
        )
        assertEquals(listOf(GrokModeStep.ShiftTab), grokModeSteps(TMUX_MODE_BYPASS, TMUX_MODE_ASK))
        assertEquals(listOf(GrokModeStep.ShiftTab, GrokModeStep.ShiftTab), grokModeSteps(TMUX_MODE_ASK, TMUX_MODE_READ_ONLY))
        assertTrue(grokModeSteps(TMUX_MODE_PLAN, TMUX_MODE_PLAN)!!.isEmpty())
    }

    @Test fun nextFreeSessionName() {
        assertEquals("grok-1", TmuxService.nextGrokSessionName(emptySet()))
        assertEquals("grok-3", TmuxService.nextGrokSessionName(setOf("grok-1", "grok-2", "other")))
    }
}
