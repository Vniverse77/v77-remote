package dev.ccpocket.daemon.grok

import dev.ccpocket.daemon.agy.PbMsg
import dev.ccpocket.daemon.disk.ReplayBudget
import dev.ccpocket.daemon.disk.ReplaySlice
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ChatRole
import dev.ccpocket.protocol.HistoryMessage
import dev.ccpocket.protocol.SessionSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.nio.file.Files
import java.nio.file.Path

/**
 * Grok Build conversation as chat history. Read-only; never writes grok's files.
 *
 * Layout (grok 2.0.15, verified on real sessions 2026-12-08):
 * `~/.grok/agent-host/sessions/<uuid>/` holds `meta.json` (`title`, `workspacePaths`, `updatedAtMs`,
 * `latestRootBlobIdHex`) and `session.sqlite`, a content-addressed store: table `cursorDiskKV`
 * (`agentKv:blob:<sha256 hex>` -> bytes) and table `ItemTable` (`agentHost:sessionManifest` -> JSON naming the
 * root blob). The root blob is a protobuf whose repeated field 1 lists, in order, the 32-byte ids of the
 * conversation's messages. Each message blob is JSON in the AI-SDK shape:
 * `{"role":"system|user|assistant|tool","content": "<text>" | [{"type":"text|reasoning|tool-call|tool-result",…}]}`.
 *
 * Mapping: system and the injected `<user_info>` context are skipped; a user message shows the text inside
 * `<user_query>` (else the text with `<timestamp>`/`<system_reminder>` blocks removed); assistant `text` parts are
 * one ASSISTANT row; each `tool-call` is one TOOL row whose output is the matching `tool-result`. A row's seq is
 * `messageIndex * 64 + rowInMessage`, so it grows with the conversation.
 */
object GrokTranscript {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val MAX_TOOL_TEXT = 1000
    private const val MAX_TOOL_OUTPUT = 4000
    private const val ROWS_PER_MESSAGE = 64L
    private val UUID_RE = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    fun grokHome(): Path = System.getenv("V77_GROK_HOME")?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
        ?: Path.of(System.getProperty("user.home"), ".grok")

    fun sessionsDir(home: Path = grokHome()): Path = home.resolve("agent-host").resolve("sessions")

    fun isSessionId(id: String?): Boolean = id != null && UUID_RE.matches(id)

    /** `…/sessions/<id>/session.sqlite`, or null for anything that is not a plain session uuid. */
    fun dbPath(sessionId: String, home: Path = grokHome()): Path? =
        if (!isSessionId(sessionId)) null else sessionsDir(home).resolve(sessionId).resolve("session.sqlite")

    // ── pure mapping ─────────────────────────────────────────────────────────────────────────────────────

    /** The messages (in order) -> history rows. Pure; [messages] are the parsed message blobs. */
    fun rowsOf(messages: List<JsonObject?>): List<HistoryMessage> {
        // tool results by call id, so a TOOL row carries its output
        val results = HashMap<String, JsonObject>()
        messages.forEach { m ->
            if (m?.str("role") == "tool") parts(m).forEach { p ->
                if (p.str("type") == "tool-result") p.str("toolCallId")?.let { results[it] = p }
            }
        }
        val out = ArrayList<HistoryMessage>()
        messages.forEachIndexed { i, m ->
            m ?: return@forEachIndexed
            val base = i * ROWS_PER_MESSAGE
            when (m.str("role")) {
                "user" -> userText(m)?.let { out += HistoryMessage(ChatRole.USER, it, seq = base) }
                "assistant" -> {
                    var k = 0L
                    val text = parts(m).filter { it.str("type") == "text" }.mapNotNull { it.str("text") }
                        .joinToString("\n\n").trim()
                    if (text.isNotEmpty()) out += HistoryMessage(ChatRole.ASSISTANT, text, seq = base + k++)
                    parts(m).filter { it.str("type") == "tool-call" }.forEach { call ->
                        if (k < ROWS_PER_MESSAGE) toolRow(call, results[call.str("toolCallId")], base + k++)?.let { out += it }
                    }
                }
            }
        }
        return out
    }

    private fun parts(m: JsonObject): List<JsonObject> = (m["content"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    private val QUERY = Regex("""<user_query>\s*(.*?)\s*</user_query>""", RegexOption.DOT_MATCHES_ALL)
    private val NOISE = Regex("""<(timestamp|system_reminder|user_info|attached_files|open_and_recently_viewed_files)>.*?</\1>""", RegexOption.DOT_MATCHES_ALL)

    /** What the person typed, or null for injected context (system info, reminders only). */
    internal fun userText(m: JsonObject): String? {
        val raw = when (val c = m["content"]) {
            is JsonPrimitive -> c.contentOrNull.orEmpty()
            is JsonArray -> c.mapNotNull { (it as? JsonObject)?.takeIf { p -> p.str("type") == "text" }?.str("text") }.joinToString("\n")
            else -> ""
        }
        val queries = QUERY.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        if (queries.isNotEmpty()) return queries.joinToString("\n\n")
        if (raw.trimStart().startsWith("<user_info>")) return null
        return raw.replace(NOISE, "").trim().takeIf { it.isNotEmpty() }
    }

    private fun toolRow(call: JsonObject, result: JsonObject?, seq: Long): HistoryMessage? {
        val name = call.str("toolName")?.takeIf { it.isNotBlank() } ?: return null
        val args = call["args"] as? JsonObject ?: JsonObject(emptyMap())
        val output = result?.let { resultText(it["result"]) }?.trim()
        val failed = result?.let { isError(it) } == true
        return HistoryMessage(
            role = ChatRole.TOOL,
            text = claudeShaped(name, args).toString().take(MAX_TOOL_TEXT),
            tool = toolName(name),
            ok = if (result != null) !failed else null,
            error = failed,
            output = output?.takeIf { it.isNotEmpty() }?.take(MAX_TOOL_OUTPUT),
            seq = seq,
        )
    }

    private fun resultText(e: JsonElement?): String? = when (e) {
        null -> null
        is JsonPrimitive -> e.contentOrNull
        is JsonArray -> e.mapNotNull { el -> (el as? JsonObject)?.str("text") ?: (el as? JsonPrimitive)?.contentOrNull }.joinToString("\n")
        is JsonObject -> e.str("text") ?: e.toString()
    }

    private fun isError(result: JsonObject): Boolean {
        (result["isError"] as? JsonPrimitive)?.contentOrNull?.let { return it == "true" }
        val text = resultText(result["result"]).orEmpty()
        return Regex("""^exit: (\d+)""").find(text)?.groupValues?.get(1)?.let { it != "0" } ?: false
    }

    /** grok tool names -> the names the shared tool cards know. */
    fun toolName(grok: String): String = when (grok) {
        "Shell" -> "Bash"
        "StrReplace", "Edit", "MultiEdit" -> "Edit"
        "Read", "Write", "Grep", "Glob", "WebSearch", "WebFetch", "Task" -> grok
        "Delete" -> "Delete"
        else -> grok
    }

    /** Args under the key names the shared tool cards read (command / file_path / old_string …). */
    internal fun claudeShaped(name: String, a: JsonObject): JsonObject {
        fun s(k: String) = (a[k] as? JsonPrimitive)?.contentOrNull
        return buildJsonObject {
            a.forEach { (k, v) ->
                when (k) {
                    "path" -> if (name != "Grep" && name != "Glob") put("file_path", v) else put("path", v)
                    "contents" -> put("content", v)
                    "glob_pattern" -> put("pattern", v)
                    "target_directory" -> put("path", v)
                    else -> put(k, v)
                }
            }
            if (name == "Shell" && s("command") == null) s("cmd")?.let { put("command", JsonPrimitive(it)) }
        }
    }

    // ── sqlite ───────────────────────────────────────────────────────────────────────────────────────────

    private fun connect(db: Path): java.sql.Connection {
        val cfg = org.sqlite.SQLiteConfig().apply { setReadOnly(true); busyTimeout = 1_500 }
        return java.sql.DriverManager.getConnection("jdbc:sqlite:${db.toAbsolutePath()}", cfg.toProperties())
    }

    /** The root blob id the manifest names right now; changes on every step grok records. Null when unreadable. */
    fun fingerprint(db: Path): String? = if (!Files.exists(db)) null else runCatching {
        connect(db).use { c -> rootOf(c) }
    }.getOrNull()

    private fun rootOf(c: java.sql.Connection): String? =
        c.prepareStatement("SELECT value FROM ItemTable WHERE key = 'agentHost:sessionManifest'").use { st ->
            st.executeQuery().use { r ->
                if (!r.next()) return null
                val text = r.getBytes(1)?.toString(Charsets.UTF_8) ?: return null
                json.parseToJsonElement(text).jsonObject.str("latestRootBlobIdHex")
            }
        }

    private fun blob(c: java.sql.Connection, hex: String): ByteArray? =
        c.prepareStatement("SELECT value FROM cursorDiskKV WHERE key = ?").use { st ->
            st.setString(1, "agentKv:blob:$hex")
            st.executeQuery().use { r -> if (r.next()) r.getBytes(1) else null }
        }

    /** Parsed message blobs, in order (null for a blob that is missing or not JSON), plus the count of those. */
    internal class Loaded(val messages: List<JsonObject?>, val failed: Int)

    internal fun load(db: Path): Loaded? = runCatching {
        connect(db).use { c ->
            val root = rootOf(c) ?: return@runCatching null
            val top = blob(c, root)?.let { PbMsg.parse(it) } ?: return@runCatching null
            var failed = 0
            val msgs = top.fields.filter { it.num == 1 && it.bytes?.size == 32 }.map { f ->
                val hex = f.bytes!!.joinToString("") { b -> "%02x".format(b) }
                val o = blob(c, hex)?.let { b -> runCatching { json.parseToJsonElement(b.toString(Charsets.UTF_8)) as? JsonObject }.getOrNull() }
                if (o == null) failed++
                o
            }
            Loaded(msgs, failed)
        }
    }.getOrNull()

    /** The newest [maxRows] rows (before [beforeSeq] when given), oldest first. */
    fun read(db: Path, maxRows: Int = 100, beforeSeq: Long? = null): ReplaySlice {
        if (!Files.exists(db)) return ReplaySlice(emptyList(), quality = "unavailable")
        val loaded = load(db) ?: return ReplaySlice(emptyList(), quality = "unavailable")
        val all = rowsOf(loaded.messages)
        val before = if (beforeSeq == null) all else all.filter { (it.seq ?: 0L) < beforeSeq }
        val window = before.takeLast(maxRows)
        val fit = ReplayBudget.fit(window)
        val newest = if (beforeSeq == null) (loaded.messages.size * ROWS_PER_MESSAGE - 1).takeIf { it >= 0 } else null
        return ReplaySlice(
            fit,
            firstSeq = fit.firstOrNull()?.seq,
            lastSeq = newest ?: fit.lastOrNull()?.seq,
            delta = false,
            hasMore = before.size > window.size || fit.size < window.size,
            quality = if (loaded.failed == 0) "complete" else "partial",
            sourceRows = loaded.messages.size.toLong(),
            failedRows = loaded.failed.toLong(),
        )
    }

    fun page(db: Path, beforeSeq: Long, limit: Int): ReplaySlice = read(db, limit, beforeSeq)

    // ── meta.json / session list ─────────────────────────────────────────────────────────────────────────

    data class Meta(val sessionId: String, val title: String?, val workspaces: List<String>, val createdAtMs: Long?, val updatedAtMs: Long?)

    fun meta(sessionDir: Path): Meta? = runCatching {
        val o = json.parseToJsonElement(Files.readString(sessionDir.resolve("meta.json"))).jsonObject
        Meta(
            sessionId = o.str("sessionId") ?: sessionDir.fileName.toString(),
            title = o.str("title")?.takeIf { it.isNotBlank() },
            workspaces = (o["workspacePaths"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
            createdAtMs = (o["createdAtMs"] as? JsonPrimitive)?.longOrNull,
            updatedAtMs = (o["updatedAtMs"] as? JsonPrimitive)?.longOrNull,
        )
    }.getOrNull()

    fun allMeta(home: Path = grokHome()): List<Meta> = runCatching {
        Files.list(sessionsDir(home)).use { s -> s.filter { Files.isDirectory(it) && isSessionId(it.fileName.toString()) }.toList() }
            .mapNotNull { meta(it) }
    }.getOrDefault(emptyList())

    /** Title for the observed view: grok's own title, else the first typed line. */
    fun title(db: Path): String? = meta(db.parent)?.title
        ?: read(db, 200).messages.firstOrNull { it.role == ChatRole.USER }?.text?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(80)

    /** Sessions whose first workspace is [workdir], newest first. Cheap: meta.json only. */
    fun listSessions(workdir: String, home: Path = grokHome(), now: Long = System.currentTimeMillis()): List<SessionSummary> {
        val want = workdir.trimEnd('/')
        return allMeta(home).filter { it.workspaces.firstOrNull()?.trimEnd('/') == want }
            .sortedByDescending { it.updatedAtMs ?: 0L }
            .map { m ->
                val updated = m.updatedAtMs ?: 0L
                SessionSummary(
                    sessionId = m.sessionId,
                    title = m.title ?: "Grok session",
                    firstPrompt = m.title ?: "",
                    messageCount = 0,
                    cwd = want,
                    lastModified = updated,
                    live = now - updated < 60_000,
                    agent = AgentKind.GROK,
                )
            }
    }

    /** The newest session for [cwd] updated at or after [sinceMs] (a pane's grok that was started without an id). */
    fun newestFor(cwd: String, sinceMs: Long, home: Path = grokHome()): String? {
        val want = cwd.trimEnd('/')
        return allMeta(home).filter { m -> m.workspaces.firstOrNull()?.trimEnd('/') == want && (m.updatedAtMs ?: 0L) >= sinceMs }
            .maxByOrNull { it.updatedAtMs ?: 0L }?.sessionId
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
