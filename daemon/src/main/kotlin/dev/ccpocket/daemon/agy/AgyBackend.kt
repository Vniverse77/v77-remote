package dev.ccpocket.daemon.agy

import dev.ccpocket.daemon.acp.AcpClient
import dev.ccpocket.daemon.acp.AcpConfigChain
import dev.ccpocket.daemon.acp.arr
import dev.ccpocket.daemon.acp.long
import dev.ccpocket.daemon.acp.obj
import dev.ccpocket.daemon.acp.str
import dev.ccpocket.daemon.agent.AgentBackend
import dev.ccpocket.daemon.agent.AgentEvent
import dev.ccpocket.daemon.agent.AgentIo
import dev.ccpocket.daemon.agent.AgentProcessMode
import dev.ccpocket.daemon.agent.AgentPromptDelivery
import dev.ccpocket.daemon.agent.AgentSpec
import dev.ccpocket.daemon.disk.ReplaySlice
import dev.ccpocket.daemon.kimi.toolCallContentText
import dev.ccpocket.daemon.opencode.ToolNameMapper
import dev.ccpocket.daemon.util.logger
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.HistoryMessage
import dev.ccpocket.protocol.ImageData
import dev.ccpocket.protocol.PermissionMode
import dev.ccpocket.protocol.SessionSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * Drives Google Antigravity (`agy acp`, Agent Client Protocol v1 over stdio) on the shared [AcpClient].
 *
 * ## HUMAN-ONLY (Google policy) — read before changing anything here
 *
 * The ONLY thing that ever reaches `session/prompt` is text a person typed, exactly once:
 *  - [promptDelivery] is [AgentPromptDelivery.HUMAN_ONLY], so Conversation never redelivers a ledger entry to a
 *    fresh process, never heals-and-resends, and refuses a message while a turn runs (`turn_busy`);
 *  - [AcpClient.Config.allowQueueing] is false: a second prompt is dropped with a notice, never parked behind
 *    the first;
 *  - this class has no retry, keep-alive, continue, schedule or "resume the last prompt" code, and
 *    SchedulerService / bridge opens refuse [AgentKind.AGY].
 * `AgyHumanOnlyTest` pins all of it.
 *
 * ## Shapes (probed against `agy` 1.5.19/1.5.20, no prompt sent)
 * `session/new` answers `{sessionId, models{availableModels,currentModelId}, modes, configOptions}`.
 * A model id from `agy models` carries its thinking level (`gemini-4-neon-high`) and is applied with
 * `session/set_model {sessionId, modelId}` (answers `{}`; the config read-back then shows `model` + `thought_level`
 * moved). The permission mode is `session/set_config_option {configId:"mode"}` (default | accept-edits | auto | plan).
 * Tool-call and permission-request shapes follow the ACP spec; they are NOT probed (they need a prompt).
 *
 * There is no session list/replay here (MVP): history on the phone starts empty and resume is not offered.
 */
class AgyBackend(
    private val agyBin: String?,
    private val handshakeTimeoutMs: Long = HANDSHAKE_TIMEOUT_MS,
    private val configTimeoutMs: Long = HANDSHAKE_TIMEOUT_MS,
) : AgentBackend {
    private val log = logger("AgyBackend")

    @Volatile private var resolvedExe: Path? = null
    @Volatile private var mode: PermissionMode = PermissionMode.DEFAULT
    @Volatile private var model: String? = null
    @Volatile private var currentModel: String? = null
    @Volatile private var currentMode: String? = null
    @Volatile private var announced = false
    @Volatile private var scope: CoroutineScope? = null

    private val client = AcpClient(
        AcpClient.Config(
            tag = "agy",
            productName = "Antigravity",
            resume = AcpClient.Resume.RESUME,
            stageHandshake = STAGE_HANDSHAKE,
            stageNew = STAGE_NEW,
            stageResume = STAGE_RESUME,
            handshakeTimeoutMs = handshakeTimeoutMs,
            handshakeHint = { "no answer to `initialize` within ${handshakeTimeoutMs / 1000}s — check that `agy acp` works in a terminal. ${AgyLauncher.LOGIN_HINT}" },
            describeError = ::describeError,
            allowQueueing = false, // HUMAN-ONLY: one prompt at a time, nothing parked
        ),
        log,
        object : AcpClient.Host {
            override suspend fun onSessionOpened(sessionId: String, result: JsonObject?) = sessionOpened(sessionId, result)
            override fun onUpdate(update: JsonObject) = handleUpdate(update)
            override fun permissionCard(params: JsonObject?) = approvalCard(params)
            override suspend fun onResponse(id: Long, result: JsonObject?): List<AgentEvent>? = config.onResponse(id, result)
            override suspend fun onErrorResponse(id: Long?, why: String): List<AgentEvent>? = config.onErrorResponse(id, why)
            override suspend fun onSyntheticFrame(type: String?, root: JsonObject): List<AgentEvent>? =
                config.onSyntheticFrame(type, root)
            override fun holdsPromptGate(): Boolean = config.busy()
        },
    )

    private val config: AcpConfigChain = AcpConfigChain(
        client, log,
        tag = "agy",
        agentName = "Antigravity",
        stageConfig = STAGE_CONFIG,
        timeoutMs = configTimeoutMs,
        host = object : AcpConfigChain.Host {
            override fun describe(configId: String) = if (configId == CONFIG_MODEL) "the model" else "the permission mode"

            override suspend fun onApplied(write: AcpConfigChain.Write, result: JsonObject?): List<AgentEvent> {
                if (write.viaSetModel) currentModel = write.value // set_model answers {} — the request is the record
                readBack(result?.arr("configOptions"))
                return if (announced) listOfNotNull(runtimeMeta()) else emptyList()
            }

            override suspend fun onChainSettled(timedOut: Boolean): List<AgentEvent> = announce(timedOut)
        },
    )

    private val toolCalls = ConcurrentHashMap<String, String>() // toolCallId -> display title (for permission cards)
    private val startedTools = ConcurrentHashMap.newKeySet<String>()

    override val kind: AgentKind = AgentKind.AGY
    override val processMode: AgentProcessMode get() = AgentProcessMode.LONG_RUNNING
    override val promptDelivery: AgentPromptDelivery get() = AgentPromptDelivery.HUMAN_ONLY

    override fun processBuilder(spec: AgentSpec): ProcessBuilder = AgyLauncher.processBuilder(exe(), spec)

    private fun exe(): Path = resolvedExe ?: AgyLauncher.resolveExecutable(agyBin).also { resolvedExe = it }

    override suspend fun attach(io: AgentIo, spec: AgentSpec) {
        mode = spec.mode
        model = spec.model
        currentModel = null; currentMode = null; announced = false
        config.reset(); toolCalls.clear(); startedTools.clear()
        scope?.let { runCatching { it.cancel() } }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        client.attach(io, spec.workdir.toString(), spec.resumeId)
    }

    override suspend fun parse(line: String): List<AgentEvent> = client.parse(line)

    private suspend fun sessionOpened(sid: String, result: JsonObject?): List<AgentEvent> {
        currentModel = result?.obj("models")?.str("currentModelId")
        currentMode = null
        readBack(result?.arr("configOptions"))
        client.bindSession(sid)
        if (config.start(launchWrites())) return emptyList()
        return announce(timedOut = false) + client.openPromptGate()
    }

    /** The user's model (when it is not already current), then a mode when it differs. Nothing for what agy is already on. */
    private fun launchWrites(): List<AcpConfigChain.Write> = buildList {
        model?.takeIf { it.isNotBlank() && it != currentModel }?.let {
            add(AcpConfigChain.Write(CONFIG_MODEL, it, announce = false, required = true, viaSetModel = true))
        }
        agyMode(mode)?.takeIf { it != (currentMode ?: MODE_DEFAULT) }
            ?.let { add(AcpConfigChain.Write(CONFIG_MODE, it, announce = false)) }
    }

    private fun readBack(options: JsonArray?) {
        AcpConfigChain.currentValue(options, CONFIG_MODE)?.takeIf { it.isNotBlank() }?.let { currentMode = it }
    }

    private fun announce(timedOut: Boolean): List<AgentEvent> {
        val sid = client.sessionId ?: return emptyList()
        if (announced) return emptyList()
        announced = true
        return listOfNotNull(
            AgentEvent.SessionInit(sessionId = sid, cwd = client.workdir, model = if (timedOut) null else currentModel ?: model),
            if (timedOut) null else runtimeMeta(),
        )
    }

    private fun runtimeMeta(contextWindow: Long? = null): AgentEvent.RuntimeMeta? {
        val m = currentModel?.takeIf { it.isNotBlank() }
        val w = contextWindow?.takeIf { it > 0 }
        return if (m == null && w == null) null else AgentEvent.RuntimeMeta(model = m, contextWindow = w)
    }

    // ---- inbound: session/update ----

    private fun handleUpdate(update: JsonObject): List<AgentEvent> = when (val k = update.str("sessionUpdate")) {
        "agent_message_chunk" -> textOf(update)?.let { listOf(AgentEvent.AssistantText(it)) }.orEmpty()
        "agent_thought_chunk" -> textOf(update)?.let { listOf(AgentEvent.AssistantThinking(it)) }.orEmpty()
        "usage_update" -> {
            val used = update.long("used")
            listOfNotNull(
                runtimeMeta(contextWindow = update.long("size")),
                used?.takeIf { it > 0 }?.let { AgentEvent.AssistantUsage(inputTokens = it, cacheCreationInputTokens = null, cacheReadInputTokens = null) },
            )
        }
        "tool_call", "tool_call_update" -> onToolCall(update)
        else -> listOf(AgentEvent.Ignored(k))
    }

    private fun textOf(update: JsonObject): String? =
        update.obj("content")?.takeIf { it.str("type") == "text" }?.str("text")?.takeIf { it.isNotEmpty() }

    /** ACP `tool_call` / `tool_call_update` (spec shapes): one tool-use card per id, a result when it settles. */
    private fun onToolCall(update: JsonObject): List<AgentEvent> {
        val id = update.str("toolCallId") ?: return emptyList()
        val title = update.str("title")
        if (title != null) toolCalls[id] = title
        val out = ArrayList<AgentEvent>(2)
        if (startedTools.add(id)) {
            val name = ToolNameMapper.map(update.str("kind") ?: title ?: "tool")
            val input = update.obj("rawInput") ?: buildJsonObject { (title ?: toolCalls[id])?.let { put("description", it) } }
            out += AgentEvent.AssistantToolUse(id, name, input)
        }
        val status = update.str("status")
        if (status == "completed" || status == "failed") {
            val output = (update["rawOutput"] as? JsonPrimitive)?.contentOrNull
                ?: update["rawOutput"]?.takeIf { it !is JsonNull }?.toString()
                ?: toolCallContentText(update["content"])
            out += AgentEvent.ToolResult(id, output, isError = status == "failed")
            toolCalls.remove(id); startedTools.remove(id)
        }
        return out
    }

    private fun approvalCard(params: JsonObject?): Pair<String, JsonObject> {
        val toolCall = params?.obj("toolCall")
        val id = toolCall?.str("toolCallId")
        val title = toolCall?.str("title") ?: id?.let { toolCalls[it] }
        val name = ToolNameMapper.map(toolCall?.str("kind") ?: title ?: "tool")
        val input = toolCall?.obj("rawInput") ?: buildJsonObject {
            put("description", toolCallContentText(toolCall?.get("content")) ?: title ?: "tool")
        }
        return name to input
    }

    // ---- outbound ----

    override suspend fun sendPrompt(text: String, images: List<ImageData>) = client.sendPrompt(text, images)

    override suspend fun interrupt() = client.interrupt()

    override suspend fun respondPermission(
        askId: String, allow: Boolean, remember: Boolean,
        originalInput: JsonObject?, updatedInput: String?, denyMessage: String?,
    ) {
        client.respondPermission(askId, allow, remember)
    }

    /**
     * A model pick is `session/set_model` on the open session (no relaunch); the prompt gate stays shut until agy has
     * answered, so the next human message runs on the picked model. A mode change is written the same way.
     * Effort is part of the model id (see [AgyModelService]); a separate effort is not offered.
     */
    override fun applySettings(mode: PermissionMode?, model: String?, effort: String?): Boolean {
        model?.takeIf { it.isNotBlank() }?.let { this.model = it }
        mode?.let { this.mode = it }
        if (client.sessionId == null) return false // the launch writes carry it
        val writes = buildList {
            model?.takeIf { it.isNotBlank() && it != currentModel }?.let {
                add(AcpConfigChain.Write(CONFIG_MODEL, it, announce = true, required = true, viaSetModel = true))
            }
            mode?.let { agyModeSwitch(it) }?.takeIf { it != (currentMode ?: MODE_DEFAULT) }
                ?.let { add(AcpConfigChain.Write(CONFIG_MODE, it, announce = true)) }
        }
        if (writes.isEmpty()) return false
        config.enqueue(writes)
        client.shutPromptGate()
        scope?.launch { config.kick() }
        return false
    }

    override fun applyEffort(effort: String?): Boolean = false
    override fun supportedEfforts(model: String?): Set<String>? = emptySet()
    override fun normalizeEffort(model: String?, effort: String?): String? = null

    override suspend fun onProcessEnded(sessionId: String?) {
        client.processEnded()
        config.close()
        runCatching { scope?.cancel() }
        scope = null
    }

    // ---- disk: none in the MVP (no history browser, no resume list) ----

    override fun listSessions(workdir: String): List<SessionSummary> = emptyList()
    override fun replayHistory(workdir: String, sessionId: String): List<HistoryMessage> = emptyList()
    override fun replaySlice(workdir: String, sessionId: String, sinceSeq: Long?): ReplaySlice = ReplaySlice.EMPTY
    override fun resumeContextTokens(workdir: String, sessionId: String): Long? = null

    internal companion object {
        const val STAGE_HANDSHAKE = "Antigravity never completed its handshake"
        const val STAGE_NEW = "could not start an Antigravity session"
        const val STAGE_RESUME = "could not resume this Antigravity session — nothing was sent to a different one"
        const val STAGE_CONFIG = "could not apply the chosen model to the Antigravity session — nothing was sent on a different model"
        const val HANDSHAKE_TIMEOUT_MS = 30_000L
        const val CONFIG_MODEL = "model"
        const val CONFIG_MODE = "mode"
        const val MODE_DEFAULT = "default"

        /** cc-pocket mode -> agy mode at launch. BYPASS stays on agy's `default`: the daemon's bridge answers the asks;
         *  agy's own `auto` (and `--dangerously-skip-permissions`) is never used. */
        internal fun agyMode(mode: PermissionMode): String? = when (mode) {
            PermissionMode.DEFAULT -> MODE_DEFAULT
            PermissionMode.PLAN -> "plan"
            PermissionMode.ACCEPT_EDITS -> "accept-edits"
            PermissionMode.BYPASS_PERMISSIONS -> null
        }

        internal fun agyModeSwitch(mode: PermissionMode): String = agyMode(mode) ?: MODE_DEFAULT

        private const val MAX_ERROR_DETAIL_CHARS = 300

        internal fun describeError(error: JsonObject?): String {
            val message = error?.str("message")?.takeIf { it.isNotBlank() } ?: "agy error"
            val data = error?.get("data")
            val details = ((data as? JsonObject)?.str("details") ?: (data as? JsonPrimitive)?.takeIf { it.isString }?.content)
                ?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotBlank() && it != message }
            val base = if (details == null) message else "$message: ${details.take(MAX_ERROR_DETAIL_CHARS)}"
            val authish = (message + " " + (details ?: "")).lowercase().let { t ->
                listOf("auth", "login", "log in", "credential", "unauthenticated").any { it in t }
            }
            return if (authish) "$base. ${AgyLauncher.LOGIN_HINT}" else base
        }
    }
}
