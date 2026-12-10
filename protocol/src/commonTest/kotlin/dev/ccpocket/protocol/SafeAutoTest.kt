package dev.ccpocket.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SafeAutoTest {
    @Test fun claudeAutoIsTheClassifierAndOnlyWhenAdvertised() {
        assertNull(safeAutoMode(AgentKind.CLAUDE, emptyList()))
        assertEquals(
            SafeAutoMode(PermissionMode.DEFAULT, CLAUDE_PERMISSION_MODE_AUTO),
            safeAutoMode(AgentKind.CLAUDE, listOf(CLAUDE_PERMISSION_MODE_AUTO)),
        )
    }

    @Test fun codexAndAgyHaveNoSafeAutoEvenIfACatalogSaysAuto() {
        val advertised = listOf(CLAUDE_PERMISSION_MODE_AUTO)
        assertNull(safeAutoMode(AgentKind.CODEX, advertised))
        assertNull(safeAutoMode(AgentKind.AGY, advertised))
    }

    @Test fun tmuxAutoIsClaudeOnly() {
        assertTrueClaude(null)
        assertTrueClaude("claude")
        assertFalse(tmuxOffersSafeAuto("agy"))
        assertFalse(tmuxOffersSafeAuto("codex"))
        assertFalse(tmuxOffersSafeAuto("grok"))
    }

    private fun assertTrueClaude(agent: String?) {
        kotlin.test.assertTrue(tmuxOffersSafeAuto(agent))
    }
}
