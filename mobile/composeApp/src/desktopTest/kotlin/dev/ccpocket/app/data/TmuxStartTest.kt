package dev.ccpocket.app.data

import dev.ccpocket.protocol.Frame
import dev.ccpocket.protocol.StartTmuxSession
import dev.ccpocket.protocol.TmuxStateReply
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "New Grok session": the spinner ends on ITS reply (matched by request id) and never stays stuck. */
class TmuxStartTest {
    private fun withRepo(body: (PocketRepository, MutableList<Frame>) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val sent = mutableListOf<Frame>()
        val repo = PocketRepository(scope).apply { onSendForTest = { sent += it } }
        try { body(repo, sent) } finally { scope.cancel() }
    }

    @Test
    fun theReplyCarryingTheRequestIdEndsTheStart() = withRepo { repo, sent ->
        repo.startTmuxSession("grok", "~/project")
        val start = assertNotNull(sent.filterIsInstance<StartTmuxSession>().singleOrNull(), "$sent")
        assertNotNull(start.requestId)
        assertTrue(repo.tmuxStarting.value)

        // a reply to something else (another start id, or a mode switch) leaves it running
        repo.receiveForTest(TmuxStateReply("v77-grok:grok-9", ok = true, requestId = "someone-else"))
        repo.receiveForTest(TmuxStateReply("claude:claude", ok = true))
        assertTrue(repo.tmuxStarting.value)

        repo.receiveForTest(TmuxStateReply("", ok = false, error = "boom", requestId = start.requestId))
        assertFalse(repo.tmuxStarting.value)
        assertEquals("boom", repo.tmuxStartError.value)
    }

    @Test
    fun aSuccessfulStartClearsTheError() = withRepo { repo, sent ->
        repo.startTmuxSession("grok", "~/project")
        val id = sent.filterIsInstance<StartTmuxSession>().single().requestId
        repo.receiveForTest(TmuxStateReply("v77-grok:grok-1", ok = true, requestId = id))
        assertFalse(repo.tmuxStarting.value)
        assertNull(repo.tmuxStartError.value)
    }

    @Test
    fun aDisconnectNeverLeavesTheButtonSpinning() = withRepo { repo, _ ->
        repo.startTmuxSession("grok", "~/project")
        assertTrue(repo.tmuxStarting.value)
        repo.disconnect()
        assertFalse(repo.tmuxStarting.value)
    }
}
