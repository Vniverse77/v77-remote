package dev.ccpocket.app.data

import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.protocol.*
import kotlinx.coroutines.*
import kotlin.test.*

/** agy (Antigravity CLI) must only ever receive prompts the human typed: no automatic resend of any kind. */
class HumanOnlyAgyResendTest {
    private fun repository(scope: CoroutineScope, sent: MutableList<Frame>, agent: AgentKind) = PocketRepository(scope).also {
        it.onSendForTest = { frame -> sent += frame }
        it.paired.value = PairedDaemon("wss://test", java.util.UUID.randomUUID().toString(), "pk", "device", "credential")
        it.connected.value = true
        it.convoId.value = "main"
        it.workdir.value = "/w"
        it.sessionAgent.value = agent
    }

    private fun goneThenLive(agent: AgentKind): Triple<PocketRepository, List<Frame>, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val sent = mutableListOf<Frame>()
        val repo = repository(scope, sent, agent)
        repo.receiveForTest(SessionLive("main", "/w", "sess", agent = agent, executing = false))
        assertTrue(repo.sendPrompt("typed once"))
        repo.receiveForTest(SessionGone("main"))
        repo.receiveForTest(SessionLive("main", "/w", "sess", agent = agent, executing = false))
        return Triple(repo, sent, scope)
    }

    @Test fun agy_session_gone_then_live_sends_nothing_and_shows_notice() = runBlocking {
        val (repo, sent, scope) = goneThenLive(AgentKind.AGY)
        try {
            assertEquals(1, sent.filterIsInstance<SendPrompt>().size, "only the human-typed send, never a resend")
            assertFalse(repo.streaming.value)
            assertTrue(repo.messages.any { it is ChatItem.Sys && it.text == HUMAN_ONLY_NOT_RESENT })
        } finally { scope.cancel() }
    }

    @Test fun claude_session_gone_then_live_still_resends() = runBlocking {
        val (repo, sent, scope) = goneThenLive(AgentKind.CLAUDE)
        try {
            assertEquals(listOf("typed once", "typed once"), sent.filterIsInstance<SendPrompt>().map { it.text })
            assertTrue(repo.messages.none { it is ChatItem.Sys && it.text == HUMAN_ONLY_NOT_RESENT })
        } finally { scope.cancel() }
    }

    @Test fun agy_repair_done_does_not_resend() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val sent = mutableListOf<Frame>()
            val repo = repository(scope, sent, AgentKind.AGY)
            repo.receiveForTest(SessionLive("main", "/w", "sess", agent = AgentKind.AGY, executing = false))
            assertTrue(repo.sendPrompt("typed once"))
            repo.receiveForTest(AgentRepairProgress("main", AgentKind.AGY, done = true, ok = true))
            assertEquals(1, sent.filterIsInstance<SendPrompt>().size)
        } finally { scope.cancel() }
    }

    @Test fun claude_repair_done_resends_control() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val sent = mutableListOf<Frame>()
            val repo = repository(scope, sent, AgentKind.CLAUDE)
            repo.receiveForTest(SessionLive("main", "/w", "sess", agent = AgentKind.CLAUDE, executing = false))
            assertTrue(repo.sendPrompt("typed once"))
            repo.receiveForTest(AgentRepairProgress("main", AgentKind.CLAUDE, done = true, ok = true))
            assertEquals(2, sent.filterIsInstance<SendPrompt>().size)
        } finally { scope.cancel() }
    }
}
