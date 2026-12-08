package dev.ccpocket.daemon.grok

import dev.ccpocket.daemon.acp.AcpClient
import dev.ccpocket.daemon.acp.AcpConfigChain
import dev.ccpocket.daemon.acp.arr
import dev.ccpocket.daemon.acp.long
import dev.ccpocket.daemon.acp.obj
import dev.ccpocket.daemon.acp.str
import dev.ccpocket.daemon.acp.toolCallContentText
import dev.ccpocket.daemon.agent.AgentBackend
import dev.ccpocket.daemon.agent.AgentEvent
import dev.ccpocket.daemon.agent.AgentIo
import dev.ccpocket.daemon.agent.AgentProcessMode
import dev.ccpocket.daemon.agent.AgentPromptDelivery
import dev.ccpocket.daemon.agent.AgentSpec
import dev.ccpocket.daemon.agent.ToolNameMapper
import dev.ccpocket.daemon.disk.ReplaySlice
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
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * Drives xAI Grok Build (`grok agent --no-leader stdio`, Agent Client Protocol v1) on the shared [AcpClient].
 *
 * ## Shapes (probed against grok 2.0.15 on 2026-12-08, no prompt sent)
 * `initialize` advertises `loadSession`, `sessionCapabilities {list, resume, close}` and image prompts.
 * `session/new` answers `{sessionId, modes{currentModeId, availableModes: default|plan|ask},
 * models{currentModelId, availableModels}, configOptions:[model, reasoning_effort(low|medium|high|xhigh), fast]}`.
 * So: the model and the effort are `session/set_config_option` (`model`, `reasoning_effort`, read back from the
 * answer's `configOptions`), the mode is `session/set_mode`. Tool-call and permission-request shapes follow the
 * ACP spec like agy; they are NOT probed against a real turn yet.
 *
 * Permissions: nothing is auto-approved. grok's `--always-approve` is never passed; BYPASS stays on grok's
 * `default` mode and the daemon's own bridge answers the asks.
 *
 * History: grok keeps every session under `~/.grok/agent-host/sessions/<id>/` ([GrokTranscript]); the list and
 * replay read it, and a reopen uses `session/resume`.
 */
class GrokBackend(
    private val grokBin: String?,
    private val handshakeTimeoutMs: Long = HANDSHAKE_TIMEOUT_MS,
    private val configTimeoutMs: Long = HANDSHAKE_TIMEOUT_MS,
) : AgentBackend {
    private val log = logger("GrokBackend")

    @Volatile private var resolvedExe: Path? = null
    @Volatile private var mode: PermissionMode = PermissionMode.DEFAULT
    @Volatile private var model: String? = null
    @Volatile private var effort: String? = null
    @Volatile private var currentModel: String? = null
    @Volatile private var currentEffort: String? = null
    @Volatile private var currentMode: String? = null
    @Volatile private var contextWindow: Long? = null
    @Volatile private var announced = false
    @Volatile private var scope: CoroutineScope? = null

    private val client = AcpClient(
        AcpClient.Config(
            tag = "grok",
            productName = "Grok",
            resume = AcpClient.Resume.RESUME,
            stageHandshake = STAGE_HANDSHAKE,
            stageNew = STAGE_NEW,
            stageResume = STAGE_RESUME,
            handshakeTimeoutMs = handshakeTimeoutMs,
            handshakeHint = { "no answer to `initialize` within ${handshakeTimeoutMs / 1000}s — check that `grok agent stdio` works in a terminal. ${GrokLauncher.LOGIN_HINT}" },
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
        tag = "grok",
        agentName = "Grok",
        stageConfig = STAGE_CONFIG,
        timeoutMs = configTimeoutMs,
        host = object : AcpConfigChain.Host {
            override fun describe(configId: String) = when (configId) {
                CONFIG_MODEL -> "the model"
                CONFIG_EFFORT -> "the reasoning effort"
                else -> "the permission mode"
            }

            override suspend fun onApplied(write: AcpConfigChain.Write, result: JsonObject?): List<AgentEvent> {
                if (write.viaSetMode) currentMode = write.value // set_mode has no read-back
                readBack(result?.arr("configOptions"))
                return if (announced) listOfNotNull(runtimeMeta()) else emptyList()
            }

            override suspend fun onChainSettled(timedOut: Boolean): List<AgentEvent> = announce(timedOut)
        },
    )

    private val toolCalls = ConcurrentHashMap<String, String>()
    private val startedTools = ConcurrentHashMap.newKeySet<String>()

    override val kind: AgentKind = AgentKind.GROK
    override val processMode: AgentProcessMode get() = AgentProcessMode.LONG_RUNNING

    /** Same rule as agy: only a prompt a person typed, once — no queue, redelivery, schedule, retry or bridge.
     *  Not a vendor policy for xAI (none is known); chosen so an always-on agent with tool access never runs a
     *  prompt nobody typed. */
    override val promptDelivery: AgentPromptDelivery get() = AgentPromptDelivery.HUMAN_ONLY

    override fun processBuilder(spec: AgentSpec): ProcessBuilder = GrokLauncher.processBuilder(exe(), spec)

    private fun exe(): Path = resolvedExe ?: GrokLauncher.resolveExecutable(grokBin).also { resolvedExe = it }

    override suspend fun attach(io: AgentIo, spec: AgentSpec) {
        mode = spec.mode
        model = spec.model
        effort = normalizeEffort(spec.model, spec.effort)
        currentModel = null; currentEffort = null; currentMode = null; contextWindow = null; announced = false
        config.reset(); toolCalls.clear(); startedTools.clear()
        scope?.let { runCatching { it.cancel() } }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        client.attach(io, spec.workdir.toString(), spec.resumeId)
    }

    override suspend fun parse(line: String): List<AgentEvent> = client.parse(line)

    private suspend fun sessionOpened(sid: String, result: JsonObject?): List<AgentEvent> {
        currentModel = result?.obj("models")?.str("currentModelId")
        currentMode = result?.obj("modes")?.str("currentModeId")
        readBack(result?.arr("configOptions"))
        client.bindSession(sid)
        if (config.start(launchWrites())) return emptyList()
        return announce(timedOut = false) + client.openPromptGate()
    }

    private fun launchWrites(): List<AcpConfigChain.Write> = buildList {
        model?.takeIf { it.isNotBlank() && it != currentModel }?.let {
            add(AcpConfigChain.Write(CONFIG_MODEL, it, announce = false, required = true))
        }
        effort?.takeIf { it != currentEffort }?.let { add(AcpConfigChain.Write(CONFIG_EFFORT, it, announce = false)) }
        grokMode(mode).takeIf { it != (currentMode ?: MODE_DEFAULT) }
            ?.let { add(AcpConfigChain.Write(CONFIG_MODE, it, announce = false, viaSetMode = true)) }
    }

    private fun readBack(options: JsonArray?) {
        AcpConfigChain.currentValue(options, CONFIG_MODEL)?.takeIf { it.isNotBlank() }?.let { currentModel = it }
        AcpConfigChain.currentValue(options, CONFIG_EFFORT)?.takeIf { it.isNotBlank() }?.let { currentEffort = it }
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

    private fun runtimeMeta(window: Long? = null): AgentEvent.RuntimeMeta? {
        window?.takeIf { it > 0 }?.let { contextWindow = it }
        val m = currentModel?.takeIf { it.isNotBlank() }
        val w = contextWindow
        return if (m == null && w == null) null else AgentEvent.RuntimeMeta(model = m, contextWindow = w)
    }

    // ---- inbound: session/update ----

    private fun handleUpdate(update: JsonObject): List<AgentEvent> = when (val k = update.str("sessionUpdate")) {
        "agent_message_chunk" -> textOf(update)?.let { listOf(AgentEvent.AssistantText(it)) }.orEmpty()
        "agent_thought_chunk" -> textOf(update)?.let { listOf(AgentEvent.AssistantThinking(it)) }.orEmpty()
        "usage_update" -> {
            val used = update.long("used")
            listOfNotNull(
                runtimeMeta(window = update.long("size")),
                used?.takeIf { it > 0 }?.let { AgentEvent.AssistantUsage(inputTokens = it, cacheCreationInputTokens = null, cacheReadInputTokens = null) },
            )
        }
        "current_mode_update" -> { update.str("currentModeId")?.let { currentMode = it }; emptyList() }
        "tool_call", "tool_call_update" -> onToolCall(update)
        else -> listOf(AgentEvent.Ignored(k))
    }

    private fun textOf(update: JsonObject): String? =
        update.obj("content")?.takeIf { it.str("type") == "text" }?.str("text")?.takeIf { it.isNotEmpty() }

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

    /** Model / effort / mode switches go to the open session (no relaunch); the gate stays shut until grok answered. */
    override fun applySettings(mode: PermissionMode?, model: String?, effort: String?): Boolean {
        model?.takeIf { it.isNotBlank() }?.let { this.model = it }
        normalizeEffort(model, effort)?.let { this.effort = it }
        mode?.let { this.mode = it }
        if (client.sessionId == null) return false
        val writes = buildList {
            model?.takeIf { it.isNotBlank() && it != currentModel }?.let {
                add(AcpConfigChain.Write(CONFIG_MODEL, it, announce = true, required = true))
            }
            normalizeEffort(model, effort)?.takeIf { it != currentEffort }?.let {
                add(AcpConfigChain.Write(CONFIG_EFFORT, it, announce = true))
            }
            mode?.let { grokMode(it) }?.takeIf { it != (currentMode ?: MODE_DEFAULT) }
                ?.let { add(AcpConfigChain.Write(CONFIG_MODE, it, announce = true, viaSetMode = true)) }
        }
        if (writes.isEmpty()) return false
        config.enqueue(writes)
        client.shutPromptGate()
        scope?.launch { config.kick() }
        return false
    }

    override fun supportedEfforts(model: String?): Set<String>? = EFFORTS
    override fun normalizeEffort(model: String?, effort: String?): String? = effort?.trim()?.lowercase()?.takeIf { it in EFFORTS }

    override suspend fun onProcessEnded(sessionId: String?) {
        client.processEnded()
        config.close()
        runCatching { scope?.cancel() }
        scope = null
    }

    // ---- disk: grok's own session store (read-only) ----

    override fun listSessions(workdir: String): List<SessionSummary> = runCatching { GrokTranscript.listSessions(workdir) }.getOrDefault(emptyList())

    override fun replayHistory(workdir: String, sessionId: String): List<HistoryMessage> =
        replaySlice(workdir, sessionId, null).messages

    override fun replaySlice(workdir: String, sessionId: String, sinceSeq: Long?): ReplaySlice {
        val db = GrokTranscript.dbPath(sessionId)?.takeIf { Files.exists(it) } ?: return ReplaySlice.EMPTY
        return GrokTranscript.read(db, maxRows = 100)
    }

    override fun replayPage(workdir: String, sessionId: String, beforeSeq: Long, limit: Int): ReplaySlice {
        val db = GrokTranscript.dbPath(sessionId)?.takeIf { Files.exists(it) } ?: return ReplaySlice.EMPTY
        return GrokTranscript.page(db, beforeSeq, limit)
    }

    override fun resumeContextTokens(workdir: String, sessionId: String): Long? = null

    override fun resumeTitle(workdir: String, sessionId: String): String? =
        GrokTranscript.dbPath(sessionId)?.parent?.let { GrokTranscript.meta(it)?.title }

    internal companion object {
        const val STAGE_HANDSHAKE = "Grok never completed its handshake"
        const val STAGE_NEW = "could not start a Grok session"
        const val STAGE_RESUME = "could not resume this Grok session — nothing was sent to a different one"
        const val STAGE_CONFIG = "could not apply the chosen model to the Grok session — nothing was sent on a different model"
        const val HANDSHAKE_TIMEOUT_MS = 30_000L
        const val CONFIG_MODEL = "model"
        const val CONFIG_EFFORT = "reasoning_effort"
        const val CONFIG_MODE = "mode"
        const val MODE_DEFAULT = "default"
        val EFFORTS = setOf("low", "medium", "high", "xhigh")

        /** cc-pocket mode -> grok ACP mode. grok has no accept-edits rung and its always-approve is never used:
         *  ACCEPT_EDITS and BYPASS stay on `default` (the daemon's bridge answers the asks). */
        internal fun grokMode(mode: PermissionMode): String = when (mode) {
            PermissionMode.PLAN -> "plan"
            PermissionMode.DEFAULT, PermissionMode.ACCEPT_EDITS, PermissionMode.BYPASS_PERMISSIONS -> MODE_DEFAULT
        }

        private const val MAX_ERROR_DETAIL_CHARS = 300

        internal fun describeError(error: JsonObject?): String {
            val message = error?.str("message")?.takeIf { it.isNotBlank() } ?: "grok error"
            val data = error?.get("data")
            val details = ((data as? JsonObject)?.str("details") ?: (data as? JsonPrimitive)?.takeIf { it.isString }?.content)
                ?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotBlank() && it != message }
            val base = if (details == null) message else "$message: ${details.take(MAX_ERROR_DETAIL_CHARS)}"
            val authish = (message + " " + (details ?: "")).lowercase().let { t ->
                listOf("auth", "login", "log in", "credential", "unauthenticated").any { it in t }
            }
            return if (authish) "$base. ${GrokLauncher.LOGIN_HINT}" else base
        }
    }
}
