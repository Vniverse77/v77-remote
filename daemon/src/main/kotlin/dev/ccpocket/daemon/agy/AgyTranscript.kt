package dev.ccpocket.daemon.agy

import dev.ccpocket.daemon.disk.ReplayBudget
import dev.ccpocket.daemon.disk.ReplaySlice
import dev.ccpocket.protocol.ChatRole
import dev.ccpocket.protocol.HistoryMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path

/** One protobuf wire field: a varint value, or a length-delimited payload (strings, bytes and nested messages). */
class PbField(val num: Int, val varint: Long?, val bytes: ByteArray?)

/**
 * A schemaless protobuf message (wire format only). Antigravity's `steps.step_payload` is an undocumented
 * protobuf, so this reads just enough structure by field NUMBER: strings and nested messages. It never throws;
 * malformed input yields null from [parse] and the caller skips the row.
 */
class PbMsg(val fields: List<PbField>) {
    fun str(num: Int): String? = fields.firstOrNull { it.num == num && it.bytes != null }?.let { utf8(it.bytes!!) }
    fun strs(num: Int): List<String> = fields.filter { it.num == num && it.bytes != null }.mapNotNull { utf8(it.bytes!!) }
    fun msg(num: Int): PbMsg? = fields.firstOrNull { it.num == num && it.bytes != null }?.let { parse(it.bytes!!) }
    fun msgs(num: Int): List<PbMsg> = fields.filter { it.num == num && it.bytes != null }.mapNotNull { parse(it.bytes!!) }
    fun long(num: Int): Long? = fields.firstOrNull { it.num == num && it.varint != null }?.varint

    companion object {
        /** Printable UTF-8 only: a payload that is really a nested message or binary is not a string. */
        fun utf8(b: ByteArray): String? {
            val s = runCatching {
                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString()
            }.getOrNull() ?: return null
            return s.takeIf { t -> t.none { it < ' ' && it != '\n' && it != '\t' && it != '\r' } }
        }

        fun parse(b: ByteArray): PbMsg? {
            val out = ArrayList<PbField>()
            var i = 0
            fun varint(): Long? {
                var r = 0L
                var shift = 0
                while (i < b.size && shift < 64) {
                    val c = b[i++].toInt() and 0xff
                    r = r or ((c and 0x7f).toLong() shl shift)
                    if (c and 0x80 == 0) return r
                    shift += 7
                }
                return null
            }
            while (i < b.size) {
                val key = varint() ?: return null
                val num = (key ushr 3).toInt()
                if (num <= 0) return null
                when ((key and 7).toInt()) {
                    0 -> out += PbField(num, varint() ?: return null, null)
                    1 -> { if (i + 8 > b.size) return null; i += 8 }
                    5 -> { if (i + 4 > b.size) return null; i += 4 }
                    2 -> {
                        val len = varint() ?: return null
                        if (len < 0 || i + len > b.size) return null
                        out += PbField(num, null, b.copyOfRange(i, i + len.toInt()))
                        i += len.toInt()
                    }
                    else -> return null
                }
            }
            return PbMsg(out)
        }
    }
}

/**
 * Antigravity CLI conversation (`~/.gemini/antigravity-cli/conversations/<id>.db`, table `steps`) as chat history.
 * Decoded step types (verified against real conversations): 14 = user message (field 19 → string 2),
 * 15 = model turn (field 20 → string 1 is the reply text; its tool calls are shown through the step-132 rows),
 * 132 = one tool call (field 5 → 4 = id/name/JSON args, result field 140 → 2 → string 1, status 7 = failed with
 * field 31 → string 2). Anything else (reminders, errors, accounting) and any row that does not decode is
 * skipped, never shown as garbage. A row's seq is its step idx.
 */
object AgyTranscript {
    const val STEP_USER = 14
    const val STEP_MODEL = 15
    const val STEP_TOOL = 132
    private const val STATUS_DONE = 3L
    private const val STATUS_FAILED = 7L
    private const val MAX_TOOL_TEXT = 1000
    private const val MAX_TOOL_OUTPUT = 4000
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun dbPath(sessionId: String): Path? {
        if (sessionId.isEmpty() || sessionId.contains('/') || sessionId.contains('\\') || sessionId.contains("..")) return null
        val home = System.getenv("AGY_HOME")?.let { Path.of(it) }
            ?: Path.of(System.getProperty("user.home"), ".gemini", "antigravity-cli")
        return home.resolve("conversations").resolve("$sessionId.db")
    }

    /** Pure mapping of one step row to its history rows (0 or 1 today); [seq] is stamped on each. */
    fun rowsOf(seq: Long, stepType: Int, status: Long, payload: ByteArray): List<HistoryMessage> {
        val top = PbMsg.parse(payload) ?: return emptyList()
        return when (stepType) {
            STEP_USER -> {
                val text = top.msg(19)?.str(2)?.trim().orEmpty()
                if (text.isEmpty()) emptyList() else listOf(HistoryMessage(ChatRole.USER, text, seq = seq))
            }
            STEP_MODEL -> {
                val text = top.msg(20)?.str(1)?.trim().orEmpty()
                if (text.isEmpty()) emptyList() else listOf(HistoryMessage(ChatRole.ASSISTANT, text, seq = seq))
            }
            STEP_TOOL -> toolRow(seq, status, top)?.let { listOf(it) } ?: emptyList()
            else -> emptyList()
        }
    }

    private fun toolRow(seq: Long, status: Long, top: PbMsg): HistoryMessage? {
        val call = top.msg(5)?.msg(4) ?: return null
        val name = call.str(2)?.takeIf { it.isNotBlank() } ?: return null
        val args = runCatching { json.parseToJsonElement(call.str(3) ?: "{}").jsonObject }.getOrDefault(JsonObject(emptyMap()))
        val result = top.msg(140)?.msg(2)?.str(1)?.trim()
        val error = top.msg(31)?.str(2)?.trim()
        val settled = status == STATUS_DONE || status == STATUS_FAILED
        return HistoryMessage(
            role = ChatRole.TOOL,
            text = claudeShaped(name, args).toString().take(dev.ccpocket.daemon.disk.TranscriptReplay.MAX_TOOL_INPUT),
            tool = toolName(name),
            ok = if (settled) status == STATUS_DONE else null,
            error = status == STATUS_FAILED,
            output = (if (status == STATUS_FAILED) error ?: result else result)?.takeIf { settled && it.isNotEmpty() }?.take(MAX_TOOL_OUTPUT),
            seq = seq,
        )
    }

    fun toolName(agy: String): String = when (agy) {
        "run_command" -> "Bash"
        "read_file" -> "Read"
        "write_file" -> "Write"
        "edit_file" -> "Edit"
        "search_web" -> "WebSearch"
        "invoke_subagent" -> "Task"
        else -> agy.split('_').joinToString("") { p -> p.replaceFirstChar { it.uppercase() } }
    }

    /** Args under the key names the shared tool cards read (command / file_path …); unknown tools keep theirs. */
    internal fun claudeShaped(name: String, a: JsonObject): JsonObject {
        fun s(k: String) = a[k]?.jsonPrimitive?.contentOrNull
        return buildJsonObject {
            when (name) {
                "run_command" -> s("CommandLine")?.let { put("command", JsonPrimitive(it)) }
                "read_file" -> s("Path")?.let { put("file_path", JsonPrimitive(it)) }
                "write_file" -> {
                    s("Path")?.let { put("file_path", JsonPrimitive(it)) }
                    s("Content")?.let { put("content", JsonPrimitive(it)) }
                }
                "edit_file" -> {
                    s("Path")?.let { put("file_path", JsonPrimitive(it)) }
                    s("Target")?.let { put("old_string", JsonPrimitive(it)) }
                    s("Replacement")?.let { put("new_string", JsonPrimitive(it)) }
                }
                "search_web" -> s("query")?.let { put("query", JsonPrimitive(it)) }
                else -> a.forEach { (k, v) -> put(k, v) }
            }
        }
    }

    /** What the last read looked like; lets an unchanged tick answer with an empty delta instead of a full window. */
    data class Fingerprint(val count: Long, val maxIdx: Long, val statusSum: Long)

    /** Result of an incremental poll (`idx > afterIdx`), plus unsettled tool rows whose status may later flip. */
    data class IncrementalRead(
        val slice: ReplaySlice,
        val unsettledTools: Map<Long, Long>,
        val maxIdx: Long,
    )

    fun fingerprint(db: Path): Fingerprint? = runCatching {
        connect(db).use { c ->
            c.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*), COALESCE(MAX(idx),-1), COALESCE(SUM(status),0) FROM steps").use { r ->
                    r.next(); Fingerprint(r.getLong(1), r.getLong(2), r.getLong(3))
                }
            }
        }
    }.getOrNull()

    /** True when any previously-emitted unsettled tool row changed status (so the full window must refresh it). */
    fun unsettledChanged(db: Path, watched: Map<Long, Long>): Boolean {
        if (watched.isEmpty()) return false
        return runCatching {
            connect(db).use { c ->
                val placeholders = watched.keys.joinToString(",") { "?" }
                c.prepareStatement("SELECT idx, status FROM steps WHERE idx IN ($placeholders)").use { st ->
                    watched.keys.forEachIndexed { i, idx -> st.setLong(i + 1, idx) }
                    st.executeQuery().use { r ->
                        var seen = 0
                        while (r.next()) {
                            seen++
                            val idx = r.getLong(1)
                            if (watched[idx] != r.getLong(2)) return@runCatching true
                        }
                        seen != watched.size
                    }
                }
            }
        }.getOrDefault(true)
    }

    /** Unsettled tool rows (`status` neither DONE nor FAILED) among the newest [maxRows] rows. */
    fun readWindowWithUnsettled(db: Path, maxRows: Int = 80): IncrementalRead {
        if (!Files.exists(db)) return IncrementalRead(ReplaySlice(emptyList(), quality = "unavailable"), emptyMap(), -1L)
        return runCatching {
            connect(db).use { c ->
                val rows = ArrayList<HistoryMessage>()
                val unsettled = LinkedHashMap<Long, Long>()
                var total = 0L
                var failed = 0L
                c.prepareStatement(
                    "SELECT idx, step_type, status, step_payload FROM steps WHERE step_type IN (14,15,132) ORDER BY idx DESC",
                ).use { st ->
                    st.executeQuery().use { r ->
                        while (r.next() && rows.size < maxRows + 1) {
                            val idx = r.getLong(1)
                            val type = r.getInt(2)
                            val status = r.getLong(3)
                            total++
                            val payload = r.getBytes(4) ?: continue
                            val mapped = rowsOf(idx, type, status, payload)
                            if (mapped.isEmpty() && PbMsg.parse(payload) == null) failed++
                            if (status != STATUS_DONE && status != STATUS_FAILED && ((type == STEP_TOOL && mapped.isNotEmpty()) || type == STEP_MODEL)) {
                                unsettled[idx] = status
                            }
                            rows.addAll(0, mapped)
                        }
                    }
                }
                val hasMore = rows.size > maxRows
                val window = if (hasMore) rows.takeLast(maxRows) else rows
                val fit = ReplayBudget.fit(window)
                val newest = fingerprint(db)?.maxIdx ?: fit.lastOrNull()?.seq ?: -1L
                val minKept = fit.firstOrNull()?.seq ?: Long.MIN_VALUE
                unsettled.entries.removeIf { it.key < minKept }
                IncrementalRead(
                    ReplaySlice(
                        fit,
                        firstSeq = fit.firstOrNull()?.seq,
                        lastSeq = newest.takeIf { it >= 0L } ?: fit.lastOrNull()?.seq,
                        delta = false,
                        hasMore = hasMore || fit.size < window.size,
                        quality = if (failed == 0L) "complete" else "partial",
                        sourceRows = total,
                        failedRows = failed,
                    ),
                    unsettled,
                    newest,
                )
            }
        }.getOrElse { IncrementalRead(ReplaySlice(emptyList(), quality = "unavailable"), emptyMap(), -1L) }
    }

    /** Incremental tail: read ONLY rows with `idx > afterIdx`, returning a delta [ReplaySlice]. */
    fun readAfter(db: Path, afterIdx: Long, maxRows: Int = 80): IncrementalRead? {
        if (!Files.exists(db)) return null
        return runCatching {
            connect(db).use { c ->
                val rows = ArrayList<HistoryMessage>()
                val unsettled = LinkedHashMap<Long, Long>()
                var total = 0L
                var failed = 0L
                var maxIdx = afterIdx
                c.prepareStatement(
                    "SELECT idx, step_type, status, step_payload FROM steps WHERE idx > ? ORDER BY idx ASC",
                ).use { st ->
                    st.setLong(1, afterIdx)
                    st.executeQuery().use { r ->
                        while (r.next()) {
                            val idx = r.getLong(1)
                            if (idx > maxIdx) maxIdx = idx
                            val type = r.getInt(2)
                            if (type != STEP_USER && type != STEP_MODEL && type != STEP_TOOL) continue
                            val status = r.getLong(3)
                            total++
                            val payload = r.getBytes(4) ?: continue
                            val mapped = rowsOf(idx, type, status, payload)
                            if (mapped.isEmpty() && PbMsg.parse(payload) == null) failed++
                            if (status != STATUS_DONE && status != STATUS_FAILED && ((type == STEP_TOOL && mapped.isNotEmpty()) || type == STEP_MODEL)) {
                                unsettled[idx] = status
                            }
                            rows.addAll(mapped)
                            if (rows.size > maxRows) return@runCatching null // huge burst -> fall back to full window
                        }
                    }
                }
                val fit = ReplayBudget.fit(rows)
                if (fit.size < rows.size) return@runCatching null
                IncrementalRead(
                    ReplaySlice(
                        fit,
                        firstSeq = fit.firstOrNull()?.seq,
                        lastSeq = maxIdx,
                        delta = true,
                        hasMore = false,
                        quality = if (failed == 0L) "complete" else "partial",
                        sourceRows = total,
                        failedRows = failed,
                    ),
                    unsettled,
                    maxIdx,
                )
            }
        }.getOrNull()
    }

    private fun connect(db: Path): java.sql.Connection {
        val cfg = org.sqlite.SQLiteConfig().apply { setReadOnly(true); busyTimeout = 1_500 }
        return java.sql.DriverManager.getConnection("jdbc:sqlite:${db.toAbsolutePath()}", cfg.toProperties())
    }

    /** The newest [maxRows] rows (before [beforeSeq] when given), oldest first. Read-only; never writes the db. */
    fun read(db: Path, maxRows: Int = 100, beforeSeq: Long? = null): ReplaySlice {
        if (!Files.exists(db)) return ReplaySlice(emptyList(), quality = "unavailable")
        return runCatching {
            connect(db).use { c ->
                val rows = ArrayList<HistoryMessage>()
                var total = 0L
                var failed = 0L
                var lastIdx: Long? = null
                c.prepareStatement(
                    "SELECT idx, step_type, status, step_payload FROM steps WHERE step_type IN (14,15,132) AND idx < ? ORDER BY idx DESC",
                ).use { st ->
                    st.setLong(1, beforeSeq ?: Long.MAX_VALUE)
                    st.executeQuery().use { r ->
                        while (r.next() && rows.size < maxRows + 1) {
                            val idx = r.getLong(1)
                            if (lastIdx == null) lastIdx = idx
                            total++
                            val payload = r.getBytes(4) ?: continue
                            val mapped = rowsOf(idx, r.getInt(2), r.getLong(3), payload)
                            if (mapped.isEmpty() && PbMsg.parse(payload) == null) failed++
                            rows.addAll(0, mapped)
                        }
                    }
                }
                val hasMore = rows.size > maxRows
                val window = if (hasMore) rows.takeLast(maxRows) else rows
                val fit = ReplayBudget.fit(window)
                val newest = if (beforeSeq == null) fingerprint(db)?.maxIdx else null
                ReplaySlice(
                    fit,
                    firstSeq = fit.firstOrNull()?.seq,
                    lastSeq = newest ?: fit.lastOrNull()?.seq,
                    delta = false,
                    hasMore = hasMore || fit.size < window.size,
                    quality = if (failed == 0L) "complete" else "partial",
                    sourceRows = total,
                    failedRows = failed,
                )
            }
        }.getOrElse { ReplaySlice(emptyList(), quality = "unavailable") }
    }

    /** Page of older rows for lazy history loading. */
    fun page(db: Path, beforeSeq: Long, limit: Int): ReplaySlice = read(db, limit, beforeSeq)

    /** First user-message line, for the observed view's title. */
    fun title(db: Path): String? = read(db, 200).messages.firstOrNull { it.role == ChatRole.USER }
        ?.text?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(80)
}
