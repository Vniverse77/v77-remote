package dev.ccpocket.daemon.agy

import dev.ccpocket.daemon.agent.AgentEvent
import dev.ccpocket.daemon.agent.AgentIo
import dev.ccpocket.daemon.agent.AgentSpec
import dev.ccpocket.protocol.PermissionMode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * [AgyBackend] against a FAKE `agy acp` (scripted JSON-RPC lines, no real process, no Google call). Request ids are
 * deterministic: initialize=1, session/new=2, then the next request (set_model / set_config_option / prompt)=3, ...
 */
class AgyBackendTest {
    private val initResult = """{"protocolVersion":1,"agentCapabilities":{"promptCapabilities":{"image":true}},"agentInfo":{"name":"Antigravity ACP Server","version":"1.5.19"}}"""
    private val newResult = """{"sessionId":"s1","models":{"availableModels":[{"modelId":"gemini-4-neon-high","name":"Gemini 4 Neon (High)"},{"modelId":"gemini-4-carbon-low","name":"Gemini 4 Carbon (Low)"}],"currentModelId":"gemini-4-neon-high"},""" +
        """"modes":{"currentModeId":"default"},"configOptions":[{"id":"model","type":"select","currentValue":"gemini-4-neon"},{"id":"thought_level","type":"select","currentValue":"high"},{"id":"mode","type":"select","currentValue":"default"}]}"""

    private fun update(u: String) = """{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"s1","update":$u}}"""
    private fun idOf(line: String) = Json.parseToJsonElement(line).jsonObject.getValue("id").jsonPrimitive.content.toLong()
    private fun method(line: String) = Json.parseToJsonElement(line).jsonObject["method"]?.jsonPrimitive?.content
    private fun prompts(w: List<String>) = w.filter { method(it) == "session/prompt" }

    private suspend fun open(w: MutableList<String>, model: String? = null, mode: PermissionMode = PermissionMode.DEFAULT): Pair<AgyBackend, List<AgentEvent>> {
        val b = AgyBackend(null)
        b.attach(AgentIo(writeLine = { w += it }, emit = {}, inject = {}), AgentSpec(Path.of("/repo"), model = model, mode = mode))
        b.parse("""{"jsonrpc":"2.0","id":1,"result":$initResult}""")
        val ev = b.parse("""{"jsonrpc":"2.0","id":2,"result":$newResult}""")
        return b to ev
    }

    @Test
    fun launch_uses_agy_acp_and_never_skips_permissions() {
        val args = AgyLauncher.buildArgs()
        assertEquals("acp", args.first())
        assertTrue(args.none { it == "--dangerously-skip-permissions" || it == "--login" })
    }

    @Test
    fun handshake_then_a_prompt_goes_out_once_and_streams_back() = runBlocking {
        val w = mutableListOf<String>()
        val (b, opened) = open(w)
        assertTrue(opened.any { it is AgentEvent.SessionInit && it.sessionId == "s1" && it.model == "gemini-4-neon-high" })
        assertEquals(listOf("initialize", "session/new"), w.map { method(it) })
        b.sendPrompt("hello", emptyList())
        assertEquals(1, prompts(w).size)
        val text = b.parse(update("""{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"hi"}}"""))
        assertEquals("hi", (text.single() as AgentEvent.AssistantText).text)
        val done = b.parse("""{"jsonrpc":"2.0","id":${idOf(prompts(w).single())},"result":{"stopReason":"end_turn"}}""")
        assertTrue(done.any { it is AgentEvent.UserReplay })
        assertTrue(done.any { it is AgentEvent.TurnResult })
    }

    @Test
    fun HUMAN_ONLY_a_second_prompt_is_never_queued_or_written() = runBlocking {
        val w = mutableListOf<String>()
        val (b, _) = open(w)
        b.sendPrompt("first", emptyList())
        b.sendPrompt("second", emptyList()) // while the first runs
        assertEquals(1, prompts(w).size, "the second prompt must not reach agy")
        // the first settles: still nothing is flushed from a queue, because nothing was queued
        b.parse("""{"jsonrpc":"2.0","id":${idOf(prompts(w).single())},"result":{"stopReason":"end_turn"}}""")
        assertEquals(1, prompts(w).size, "settling a turn must not release a parked prompt")
    }

    @Test
    fun HUMAN_ONLY_a_prompt_waiting_for_the_gate_is_the_only_one_and_a_second_is_refused() = runBlocking {
        val w = mutableListOf<String>()
        val b = AgyBackend(null)
        b.attach(AgentIo(writeLine = { w += it }, emit = {}, inject = {}), AgentSpec(Path.of("/repo")))
        b.sendPrompt("typed by the human", emptyList()) // session not open yet: parked behind the gate (the ONE prompt)
        b.sendPrompt("another", emptyList()) // must be dropped, not parked
        b.parse("""{"jsonrpc":"2.0","id":1,"result":$initResult}""")
        b.parse("""{"jsonrpc":"2.0","id":2,"result":$newResult}""")
        val sent = prompts(w)
        assertEquals(1, sent.size, "only the first prompt may be released when the gate opens")
        assertTrue("typed by the human" in sent.single())
    }

    @Test
    fun a_fresh_process_sends_nothing_by_itself() = runBlocking {
        val w = mutableListOf<String>()
        val (b, _) = open(w)
        b.sendPrompt("p", emptyList())
        // the process dies; a relaunch (attach) must not re-send the prompt
        b.onProcessEnded("s1")
        val w2 = mutableListOf<String>()
        b.attach(AgentIo(writeLine = { w2 += it }, emit = {}, inject = {}), AgentSpec(Path.of("/repo"), resumeId = "s1"))
        b.parse("""{"jsonrpc":"2.0","id":${idOf(w2.last())},"result":$initResult}""")
        b.parse("""{"jsonrpc":"2.0","id":${idOf(w2.last())},"result":{}}""")
        assertTrue(prompts(w2).isEmpty(), "no prompt on a fresh process: $w2")
    }

    @Test
    fun chosen_model_is_applied_with_set_model_before_the_prompt_gate_opens() = runBlocking {
        val w = mutableListOf<String>()
        val (b, opened) = open(w, model = "gemini-4-carbon-low")
        assertEquals("session/set_model", method(w.last()))
        val params = Json.parseToJsonElement(w.last()).jsonObject.getValue("params").jsonObject
        assertEquals("gemini-4-carbon-low", params.getValue("modelId").jsonPrimitive.content)
        assertTrue(opened.none { it is AgentEvent.SessionInit }, "announced only after the model write landed")
        b.sendPrompt("hi", emptyList())
        assertTrue(prompts(w).isEmpty(), "the gate stays shut until the model is set")
        val ev = b.parse("""{"jsonrpc":"2.0","id":${idOf(w.last())},"result":{}}""")
        assertTrue(ev.any { it is AgentEvent.SessionInit && it.model == "gemini-4-carbon-low" })
        assertEquals(1, prompts(w).size)
    }

    @Test
    fun a_refused_model_fails_the_open_instead_of_running_on_another_model() = runBlocking {
        val w = mutableListOf<String>()
        val (b, _) = open(w, model = "no-such-model")
        b.sendPrompt("hi", emptyList())
        val ev = b.parse("""{"jsonrpc":"2.0","id":${idOf(w.last())},"error":{"code":-32602,"message":"Unknown model ID: no-such-model"}}""")
        assertTrue(ev.any { it is AgentEvent.AssistantText && "model" in it.text })
        assertTrue(prompts(w).isEmpty())
    }

    @Test
    fun permission_request_becomes_a_card_and_the_answer_selects_the_option() = runBlocking {
        val w = mutableListOf<String>()
        val (b, _) = open(w)
        b.sendPrompt("run ls", emptyList())
        b.parse(update("""{"sessionUpdate":"tool_call","toolCallId":"t1","title":"Run ls","kind":"execute","status":"pending","rawInput":{"command":"ls"}}"""))
        val ev = b.parse("""{"jsonrpc":"2.0","id":77,"method":"session/request_permission","params":{"sessionId":"s1","toolCall":{"toolCallId":"t1","title":"Run ls"},"options":[{"optionId":"allow","name":"Allow","kind":"allow_once"},{"optionId":"deny","name":"Reject","kind":"reject_once"}]}}""")
        val ask = ev.single() as AgentEvent.ControlRequest
        assertEquals("77", ask.requestId)
        b.respondPermission(ask.requestId, allow = true, remember = false, originalInput = null, updatedInput = null, denyMessage = null)
        val answer = Json.parseToJsonElement(w.last()).jsonObject
        assertEquals(77L, answer.getValue("id").jsonPrimitive.content.toLong())
        assertEquals("allow", answer.getValue("result").jsonObject.getValue("outcome").jsonObject.getValue("optionId").jsonPrimitive.content)
    }

    @Test
    fun tool_call_lifecycle_maps_to_tool_use_and_result() = runBlocking {
        val w = mutableListOf<String>()
        val (b, _) = open(w)
        b.sendPrompt("x", emptyList())
        val start = b.parse(update("""{"sessionUpdate":"tool_call","toolCallId":"t1","title":"Run ls","kind":"execute","status":"pending","rawInput":{"command":"ls"}}"""))
        val use = assertIs<AgentEvent.AssistantToolUse>(start.single())
        assertEquals("Bash", use.name)
        val end = b.parse(update("""{"sessionUpdate":"tool_call_update","toolCallId":"t1","status":"completed","rawOutput":"a.txt"}"""))
        val res = assertIs<AgentEvent.ToolResult>(end.single())
        assertEquals("a.txt", res.content)
    }

    @Test
    fun cancel_is_a_session_cancel_notification() = runBlocking {
        val w = mutableListOf<String>()
        val (b, _) = open(w)
        b.interrupt()
        assertEquals("session/cancel", method(w.last()))
    }

    @Test
    fun auth_failure_on_session_new_says_to_log_in() = runBlocking {
        val w = mutableListOf<String>()
        val b = AgyBackend(null)
        b.attach(AgentIo(writeLine = { w += it }, emit = {}, inject = {}), AgentSpec(Path.of("/repo")))
        b.parse("""{"jsonrpc":"2.0","id":1,"result":$initResult}""")
        val ev = b.parse("""{"jsonrpc":"2.0","id":2,"error":{"code":-32000,"message":"Authentication required: please login"}}""")
        val text = ev.filterIsInstance<AgentEvent.AssistantText>().joinToString { it.text }
        assertTrue("not logged in" in text, text)
    }
}
