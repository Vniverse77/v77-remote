package dev.ccpocket.daemon.conversation

import dev.ccpocket.daemon.agent.AgentBackend
import dev.ccpocket.daemon.agent.AgentEvent
import dev.ccpocket.daemon.agent.AgentIo
import dev.ccpocket.daemon.agent.AgentPromptDelivery
import dev.ccpocket.daemon.agent.AgentSpec
import dev.ccpocket.daemon.claude.StreamParser
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.AssistantChunk
import dev.ccpocket.protocol.Frame
import dev.ccpocket.protocol.HistoryMessage
import dev.ccpocket.protocol.ImageData
import dev.ccpocket.protocol.PermissionMode
import dev.ccpocket.protocol.PocketError
import dev.ccpocket.protocol.SessionSummary
import dev.ccpocket.protocol.StreamPiece
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * GOOGLE POLICY GUARD for the Antigravity (`agy`) backend: the daemon must NEVER send a prompt a human did not type.
 * These tests drive the REAL Conversation + pump with a scripted HUMAN_ONLY backend and prove every path that
 * would re-send, queue, retry or replay a prompt is shut:
 *  - a crashed process's unconsumed prompt is NOT re-injected into the respawned process;
 *  - a message sent while a turn runs is refused (`turn_busy`), not queued;
 *  - the client's automatic same-promptId resend after a crash is not re-run (no retry);
 *  - the user is told the lost prompt was not re-sent.
 * The same scenarios on a STDIN_REPLAY backend DO re-inject (see ConversationPromptLedgerTest) — that contrast is
 * what makes this a guard and not a tautology (see [control_stdin_replay_backend_does_reinject]).
 */
class AgyHumanOnlyTest {
    private fun win() = System.getProperty("os.name").lowercase().contains("win")

    private class ScriptedBackend(
        private val launches: List<() -> ProcessBuilder>,
        override val promptDelivery: AgentPromptDelivery,
        override val kind: AgentKind,
    ) : AgentBackend {
        val specs = CopyOnWriteArrayList<AgentSpec>()
        val prompts = CopyOnWriteArrayList<String>()
        override fun processBuilder(spec: AgentSpec): ProcessBuilder {
            specs.add(spec)
            return launches[minOf(specs.size, launches.size) - 1]()
        }
        override suspend fun attach(io: AgentIo, spec: AgentSpec) {}
        override suspend fun parse(line: String): List<AgentEvent> = StreamParser.parse(line)
        override suspend fun sendPrompt(text: String, images: List<ImageData>) { prompts.add(text) }
        override suspend fun interrupt() {}
        override suspend fun respondPermission(
            askId: String, allow: Boolean, remember: Boolean,
            originalInput: JsonObject?, updatedInput: String?, denyMessage: String?,
        ) {}
        override fun applySettings(mode: PermissionMode?, model: String?, effort: String?) = false
        override suspend fun onProcessEnded(sessionId: String?) {}
        override fun listSessions(workdir: String): List<SessionSummary> = emptyList()
        override fun replayHistory(workdir: String, sessionId: String): List<HistoryMessage> = emptyList()
        override fun resumeContextTokens(workdir: String, sessionId: String): Long? = null
    }

    private fun agy(vararg launches: () -> ProcessBuilder) =
        ScriptedBackend(launches.toList(), AgentPromptDelivery.HUMAN_ONLY, AgentKind.AGY)

    private fun dyingProcess(): () -> ProcessBuilder = { ProcessBuilder("sh", "-c", "sleep 0.4; exit 7") }
    private fun idleProcess(): () -> ProcessBuilder = { ProcessBuilder("sh", "-c", "sleep 30") }

    private fun withConvo(backend: ScriptedBackend, body: suspend (Conversation, () -> List<Frame>) -> Unit) = runBlocking {
        val dir = Files.createTempDirectory("ccp-agy-human")
        val frames = ArrayList<Frame>()
        val scope = CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val convo = Conversation(
            convoId = "cAgy", initialWorkdir = dir, initialMode = PermissionMode.DEFAULT,
            initialSink = { f -> synchronized(frames) { frames.add(f) } },
            parentScope = scope, backend = backend,
        )
        try {
            convo.open(resumeId = null, model = null)
            body(convo) { synchronized(frames) { frames.toList() } }
        } finally {
            convo.close()
            scope.cancel()
        }
    }

    private suspend fun await(frames: () -> List<Frame>, cond: (List<Frame>) -> Boolean) {
        withTimeout(10_000) { while (!cond(frames())) delay(20) }
    }

    @Test
    fun crash_respawn_never_reinjects_the_unconsumed_prompt() {
        if (win()) return
        val backend = agy(dyingProcess(), idleProcess())
        withConvo(backend) { convo, frames ->
            convo.sendPrompt("P1", promptId = "p1")
            await(frames) { fs -> fs.any { it is PocketError && it.code == "process_exited" } }
            // the human types the NEXT message; only that one may reach the fresh process
            convo.sendPrompt("P2", promptId = "p2")
            await(frames) { backend.prompts.size >= 2 }
            delay(300) // a buggy redelivery would append P1 again
            assertEquals(listOf("P1", "P2"), backend.prompts.toList(), "P1 must not be re-sent to the respawned agent")
            assertEquals(2, backend.specs.size)
        }
    }

    @Test
    fun the_user_is_told_the_lost_prompt_was_not_resent() {
        if (win()) return
        val backend = agy(dyingProcess(), idleProcess())
        withConvo(backend) { convo, frames ->
            convo.sendPrompt("P1", promptId = "p1")
            await(frames) { fs ->
                fs.any { f -> f is AssistantChunk && (f.piece as? StreamPiece.Text)?.text?.contains("NOT re-sent") == true }
            }
        }
    }

    @Test
    fun same_promptId_resend_after_a_crash_is_not_rerun() {
        if (win()) return
        // the app's automatic turn-stalled resend (same promptId) must not become a second delivery
        val backend = agy(dyingProcess(), idleProcess())
        withConvo(backend) { convo, frames ->
            convo.sendPrompt("P1", promptId = "p1")
            await(frames) { fs -> fs.any { it is PocketError && it.code == "process_exited" } }
            convo.sendPrompt("P1", promptId = "p1")
            delay(500)
            assertEquals(listOf("P1"), backend.prompts.toList(), "an automatic resend of the same id must not re-run the prompt")
        }
    }

    @Test
    fun message_during_a_running_turn_is_refused_not_queued() {
        if (win()) return
        val backend = agy(idleProcess())
        withConvo(backend) { convo, frames ->
            convo.sendPrompt("P1", promptId = "p1")
            await(frames) { backend.prompts.isNotEmpty() }
            convo.sendPrompt("P2", promptId = "p2") // P1's turn has not finished
            await(frames) { fs -> fs.any { it is PocketError && it.code == "turn_busy" } }
            delay(200)
            assertEquals(listOf("P1"), backend.prompts.toList(), "the second message must never reach the agent")
        }
    }

    @Test
    fun control_stdin_replay_backend_does_reinject() {
        if (win()) return
        // same crash scenario on a non-human-only backend DOES redeliver: proves the guard above is what stops it
        val backend = ScriptedBackend(listOf(dyingProcess(), idleProcess()), AgentPromptDelivery.STDIN_REPLAY, AgentKind.CLAUDE)
        withConvo(backend) { convo, frames ->
            convo.sendPrompt("P1", promptId = "p1")
            await(frames) { fs -> fs.any { it is PocketError && it.code == "process_exited" } }
            convo.sendPrompt("P2", promptId = "p2")
            await(frames) { backend.prompts.size >= 3 }
            assertEquals(listOf("P1", "P1", "P2"), backend.prompts.toList())
        }
    }

    @Test
    fun agy_declares_human_only_delivery() {
        assertEquals(AgentPromptDelivery.HUMAN_ONLY, dev.ccpocket.daemon.agy.AgyBackend(null).promptDelivery)
        assertTrue(dev.ccpocket.daemon.agy.AgyLauncher.buildArgs().none { it.contains("skip-permissions") || it == "--login" })
    }
}
