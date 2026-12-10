package dev.ccpocket.daemon.disk

import dev.ccpocket.observability.*

import dev.ccpocket.daemon.media.ImageThumbnail
import dev.ccpocket.protocol.ChatRole
import dev.ccpocket.protocol.HistoryMessage
import dev.ccpocket.protocol.ImageData
import dev.ccpocket.protocol.QuestionAnswer
import dev.ccpocket.protocol.TokenUsage
import dev.ccpocket.protocol.isSubagentTool
import dev.ccpocket.protocol.isWorkflowTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.bufferedReader
import kotlin.io.path.exists

/** Reads a session `.jsonl` into a flat list of [HistoryMessage]s for replaying a resumed chat. */
object TranscriptReplay {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val ASK_TOOL = "AskUserQuestion"
    // the CLI records an answered AskUserQuestion as `… "<question>"="<answer>" …` pairs (verified CLI
    // 2.1.206 via scripts/probe-claude-wire.py `ask`); one pair per question, comma-joined for multiSelect
    private val QA_PAIR = Regex("\"([^\"]+)\"=\"([^\"]*)\"")
    private const val MAX_TOOL_TEXT = 1000 // tool label cap (display-on-tap, not the reply body)

    /** Cap for an ordinary tool row's input JSON. High enough that a multi-line Bash command or a normal Edit
     *  stays valid JSON (the app parses it to show the full command); only a pathological input is cut. */
    const val MAX_TOOL_INPUT = 6000

    /** A tool input's JSON text capped at [MAX_TOOL_INPUT] WITHOUT breaking it: an oversized string field
     *  (a long heredoc command) is shortened with an ellipsis so the app still parses the object and shows
     *  the command, rather than receiving half a JSON document. */
    fun capToolInput(input: kotlinx.serialization.json.JsonElement?): String? {
        input ?: return null
        // cheap bounded size estimate first: a multi-MB input is never serialised just to learn it is too big
        if (estimate(input, MAX_TOOL_INPUT * 4) <= MAX_TOOL_INPUT) {
            input.toString().let { if (it.length <= MAX_TOOL_INPUT) return it }
        }
        var leaves = 0
        fun count(e: kotlinx.serialization.json.JsonElement) { if (leaves > 100_000) return; when (e) {
            is JsonObject -> e.values.forEach(::count)
            is kotlinx.serialization.json.JsonArray -> e.forEach(::count)
            is JsonPrimitive -> if (e.isString) leaves++
        } }
        count(input)
        var per = ((MAX_TOOL_INPUT - 400) / leaves.coerceAtLeast(1)).coerceIn(16, MAX_TOOL_INPUT)
        while (true) {
            if (estimate(input, MAX_TOOL_INPUT * 64, per) <= MAX_TOOL_INPUT * 2) {
                val text = shrink(input, per).toString()
                if (text.length <= MAX_TOOL_INPUT) return text
            }
            if (per <= 8) break
            per /= 2
        }
        // still too big (huge arrays / many keys): a small VALID object, never half a JSON document
        return """{"truncated":true}"""
    }

    /** Approximate JSON length, stopping as soon as it passes [limit]; strings count at most [perString] chars. */
    private fun estimate(e: kotlinx.serialization.json.JsonElement, limit: Int, perString: Int = Int.MAX_VALUE): Int {
        var n = 0
        fun walk(x: kotlinx.serialization.json.JsonElement) {
            if (n > limit) return
            when (x) {
                is JsonObject -> { n += 2; for ((k, v) in x) { n += k.length + 4; walk(v); if (n > limit) return } }
                is kotlinx.serialization.json.JsonArray -> { n += 2; for (v in x) { n += 1; walk(v); if (n > limit) return } }
                is JsonPrimitive -> n += if (x.isString) minOf(x.content.length, perString + 2) + 2 else x.content.length
            }
        }
        walk(e)
        return n
    }

    /** Every string leaf (nested objects and arrays too) cut to [per] chars plus an ellipsis; structure is kept. */
    private fun shrink(e: kotlinx.serialization.json.JsonElement, per: Int): kotlinx.serialization.json.JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { (_, v) -> shrink(v, per) })
        is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.map { shrink(it, per) })
        is JsonPrimitive -> if (e.isString && e.content.length > per) JsonPrimitive(e.content.take(per) + "\n…") else e
    }
    private val EMPTY_USER = UserContent("", emptyList())

    /** Count-capped, then byte-budgeted (issue #81) so one ConvoHistory frame stays under the relay's 4 MiB cap. */
    fun read(file: Path, maxMessages: Int = 100, maxFrameTextBytes: Long = ReplayBudget.MAX_FRAME_TEXT_BYTES): List<HistoryMessage> =
        slice(file, sinceSeq = null, maxMessages = maxMessages, maxFrameTextBytes = maxFrameTextBytes).messages

    /** The (re)open replay with cursor metadata (issue #147): a DELTA past [sinceSeq] when it can be
     *  honored, else the same full tail window as [read] — see [ReplaySlicer.slice] for the fallbacks.
     *  [firstWindowBytes]: [ReplaySlicer.slice]'s narrowed first window; null (every caller today) = off. */
    fun slice(
        file: Path,
        sinceSeq: Long?,
        maxMessages: Int = 100,
        maxFrameTextBytes: Long = ReplayBudget.MAX_FRAME_TEXT_BYTES,
        firstWindowBytes: Long? = null,
    ): ReplaySlice {
        val parsed = parse(file)
        return ReplaySlicer.slice(parsed.first, parsed.second, sinceSeq, maxMessages, maxFrameTextBytes, firstWindowBytes)
            .copy(quality = parsed.quality, sourceRows = parsed.second, failedRows = parsed.failedRows, sourceBytes = file.sizeOrNull())
    }

    /** One page of history OLDER than [beforeSeq] — the scroll-to-top lazy load (issue #147).
     *  For large transcripts (> 2 MiB), scans raw newline offsets and JSON-parses only the slice before [beforeSeq]. */
    fun page(
        file: Path,
        beforeSeq: Long,
        limit: Int = 100,
        maxFrameTextBytes: Long = ReplayBudget.MAX_FRAME_TEXT_BYTES,
    ): ReplaySlice {
        if (!file.exists() || beforeSeq <= 1L) return ReplaySlice(emptyList(), hasMore = false, quality = "complete")
        val fileSize = file.sizeOrNull() ?: 0L
        if (fileSize > TAIL_FAST_THRESHOLD_BYTES && limit <= 10_000 && beforeSeq < Int.MAX_VALUE) {
            return pageWindowed(file, beforeSeq, limit, maxFrameTextBytes)
        }
        val parsed = parse(file)
        return ReplaySlicer.page(parsed.first, beforeSeq, limit, maxFrameTextBytes)
            .copy(quality = parsed.quality, sourceRows = parsed.second, failedRows = parsed.failedRows)
    }

    /** Large-file paging: scan raw newline byte offsets (no JSON parse) to find a generous window ending
     *  right before [beforeSeq], then parse only those lines. */
    private fun pageWindowed(file: Path, beforeSeq: Long, limit: Int, maxFrameTextBytes: Long): ReplaySlice {
        val windowLines = maxOf(limit * 8, 600).toLong()
        val startLine = maxOf(1L, beforeSeq - windowLines)
        val state = TailState()
        var readFailed = false
        runCatching {
            RandomAccessFile(file.toFile(), "r").use { raf ->
                val len = raf.length()
                val startOffset = byteOffsetOfLine(raf, len, startLine)
                // read DURATION_LOOKAHEAD_LINES past the edge: the last row's duration needs the row after it
                val readUntil = beforeSeq + DURATION_LOOKAHEAD_LINES
                val endOffset = byteOffsetOfLine(raf, len, readUntil)
                state.lineNo = startLine - 1L
                raf.seek(startOffset)
                val buf = ByteArray(64 * 1024)
                val lineBuf = ByteArrayOutputStream()
                var remaining = (endOffset - startOffset).coerceAtLeast(0L)
                while (remaining > 0L) {
                    val count = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                    if (count < 0) break
                    remaining -= count
                    var s = 0
                    for (idx in 0 until count) if (buf[idx] == 10.toByte()) {
                        lineBuf.write(buf, s, idx - s)
                        state.consume(lineBuf.toString(Charsets.UTF_8.name()))
                        lineBuf.reset()
                        s = idx + 1
                    }
                    lineBuf.write(buf, s, count - s)
                }
                if (lineBuf.size() > 0 && state.lineNo + 1L < readUntil) {
                    state.consume(lineBuf.toString(Charsets.UTF_8.name()))
                }
            }
        }.onFailure { readFailed = true }
        val rows = slicerRows(state.out).filter { it.line < beforeSeq }
        val sliced = ReplaySlicer.page(rows, beforeSeq, limit, maxFrameTextBytes)
        return sliced.copy(
            hasMore = sliced.hasMore || startLine > 1L,
            quality = if (readFailed || state.malformed > 0) "partial" else "complete",
            sourceRows = state.lineNo,
            failedRows = state.malformed,
        )
    }

    /** Byte offset of 1-based line [targetLine] (returns EOF when [targetLine] exceeds the file's lines). */
    private fun byteOffsetOfLine(raf: RandomAccessFile, fileLen: Long, targetLine: Long): Long {
        if (targetLine <= 1L) return 0L
        raf.seek(0L)
        val buf = ByteArray(128 * 1024)
        var line = 1L
        var pos = 0L
        while (pos < fileLen) {
            val n = raf.read(buf, 0, minOf(buf.size.toLong(), fileLen - pos).toInt())
            if (n <= 0) break
            for (i in 0 until n) {
                if (buf[i] == 10.toByte()) {
                    line++
                    if (line == targetLine) return pos + i + 1L
                }
            }
            pos += n
        }
        return fileLen
    }

    private const val TAIL_FAST_THRESHOLD_BYTES = 2L * 1024 * 1024
    private const val TAIL_SEED_LINES = 600
    private const val TAIL_HEAD_SCAN_BYTES = 32L * 1024

    /**
     * Incremental observer tail for a Claude `.jsonl` transcript (mirrors `CodexTranscriptReplay.Tail`).
     * On huge transcripts (e.g. 100 MB Claude RC sessions), initial open scans raw newline bytes to jump
     * directly to the last [TAIL_SEED_LINES] lines, and every subsequent poll seeks directly to [offset]
     * to parse only newly appended bytes — never re-reading the file for history, model, usage, or title.
     */
    internal class Tail(
        private val initialMaxMessages: Int = 80,
        private val openFile: (Path) -> RandomAccessFile = { RandomAccessFile(it.toFile(), "r") },
    ) {
        var retryRead = false
            private set
        private var initialized = false
        private var path: Path? = null
        private var key: Any? = null
        private var size = -1L
        private var offset = 0L
        private var boundary = byteArrayOf()
        private var state = TailState()

        val model: String? get() = state.model
        val contextUsed: Long? get() = state.contextUsed
        val title: String? get() = state.title
        internal var bytesRead = 0L
            private set

        fun slice(file: Path, sinceSeq: Long?): ReplaySlice = try {
            readSlice(file, sinceSeq).also { retryRead = false }
        } catch (error: java.io.IOException) {
            path = null
            retryRead = true
            Diagnostics.report(ErrorPath.HISTORY_READ, Stage.READ, ErrorCode.READ_FAILED, error,
                SafeMetrics(resultQuality = ResultQuality.PARTIAL))
            ReplaySlice(emptyList(), delta = true, quality = "unavailable")
        }

        private fun readSlice(file: Path, sinceSeq: Long?): ReplaySlice {
            val attrs = try {
                Files.readAttributes(file, BasicFileAttributes::class.java)
            } catch (_: java.nio.file.NoSuchFileException) {
                null
            }
            if (attrs == null) {
                path = null
                state = TailState()
                return ReplaySlice(emptyList(), quality = "unavailable")
            }
            var reset = path != file || key != attrs.fileKey() || attrs.size() < size
            openFile(file).use { input ->
                if (!reset && boundary.isNotEmpty()) {
                    input.seek(offset - boundary.size)
                    val actual = ByteArray(boundary.size)
                    reset = input.read(actual) != actual.size || !actual.contentEquals(boundary)
                }
                if (reset) {
                    state = TailState()
                    offset = 0L
                    if (attrs.size() > TAIL_FAST_THRESHOLD_BYTES) {
                        seedLargeFileTail(input, attrs.size())
                    }
                }
                input.seek(offset)
                val buffer = ByteArray(64 * 1024)
                val line = ByteArrayOutputStream()
                var remaining = attrs.size() - offset
                while (remaining > 0L) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) break
                    bytesRead += count
                    remaining -= count
                    var start = 0
                    for (index in 0 until count) if (buffer[index] == 10.toByte()) {
                        line.write(buffer, start, index - start)
                        state.consume(line.toString(Charsets.UTF_8.name()))
                        offset += line.size() + 1L
                        line.reset()
                        state.trim()
                        start = index + 1
                    }
                    line.write(buffer, start, count - start)
                }
                // Trailing bytes without newline remain unconsumed until the writer finishes the line.
                boundary = ByteArray(minOf(offset, 128L).toInt())
                if (boundary.isNotEmpty()) {
                    input.seek(offset - boundary.size)
                    input.readFully(boundary)
                }
            }
            path = file; key = attrs.fileKey(); size = attrs.size()
            val cursor = sinceSeq?.takeUnless { (reset && initialized) || it < state.discardedThrough }
            initialized = true
            val rows = slicerRows(state.out)
            val result = ReplaySlicer.slice(rows, state.lineNo, cursor, initialMaxMessages, ReplayBudget.MAX_FRAME_TEXT_BYTES)
            return result.copy(
                hasMore = result.hasMore || (!result.delta && state.discardedThrough > 0L),
                quality = if (state.malformed > 0 || offset < attrs.size()) "partial" else "complete",
                sourceRows = state.lineNo,
                failedRows = state.malformed,
                sourceBytes = attrs.size(),
            )
        }

        /** Jump straight to the last [TAIL_SEED_LINES] lines of a multi-MB transcript using a raw newline scan
         *  (no JSON decoding of earlier history), while peeking the first 32 KB for an initial title if present. */
        private fun seedLargeFileTail(input: RandomAccessFile, fileLen: Long) {
            // 1. Peek head for title so non-tmux observers still keep a sensible fallback title.
            input.seek(0L)
            val headBytes = ByteArray(minOf(fileLen, TAIL_HEAD_SCAN_BYTES).toInt())
            val headRead = input.read(headBytes)
            if (headRead > 0) {
                val headText = String(headBytes, 0, headRead, Charsets.UTF_8)
                for (raw in headText.lineSequence()) {
                    val trimmed = raw.trim()
                    if (trimmed.isEmpty()) continue
                    val obj = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject ?: continue
                    state.captureTitleOnly(obj)
                    if (state.title != null) break
                }
            }
            // 2. Scan raw bytes once to locate the byte offset of the last TAIL_SEED_LINES newlines.
            input.seek(0L)
            val ring = LongArray(TAIL_SEED_LINES)
            var totalNewlines = 0L
            val buf = ByteArray(128 * 1024)
            var pos = 0L
            while (pos < fileLen) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), fileLen - pos).toInt())
                if (n <= 0) break
                for (i in 0 until n) {
                    if (buf[i] == 10.toByte()) {
                        ring[(totalNewlines % TAIL_SEED_LINES).toInt()] = pos + i + 1L
                        totalNewlines++
                    }
                }
                pos += n
            }
            if (totalNewlines > TAIL_SEED_LINES) {
                // ring[k % N] stores the byte offset immediately AFTER the (k+1)-th newline (start of line k+2).
                // The oldest retained entry is at slot (totalNewlines % N), written for k = totalNewlines - N,
                // so exactly (totalNewlines - N + 1) lines precede startOffset.
                val skippedLines = totalNewlines - TAIL_SEED_LINES + 1L
                val startOffset = ring[(totalNewlines % TAIL_SEED_LINES).toInt()]
                offset = startOffset
                state.lineNo = skippedLines
                state.discardedThrough = skippedLines
            }
        }
    }

    /** Stateful line-by-line reducer shared by [Tail] and large-file paging. */
    private class TailState {
        val out = ArrayList<MutableRow>()
        val taskIdx = HashMap<String, Int>()
        val questionIdx = HashMap<String, Int>()
        val toolIdx = HashMap<String, Int>()
        var lineNo = 0L
        var malformed = 0L
        var lastMalformed = -1L
        var firstError: Throwable? = null
        var discardedThrough = 0L
        var model: String? = null
        var contextUsed: Long? = null
        private var firstPrompt: String? = null
        private var aiTitle: String? = null
        private var customTitle: String? = null
        val title: String?
            get() = customTitle?.takeIf { it.isNotBlank() }
                ?: aiTitle?.takeIf { it.isNotBlank() }
                ?: firstPrompt?.lineSequence()?.firstOrNull()?.take(60)?.takeIf { it.isNotBlank() }

        fun captureTitleOnly(obj: JsonObject) {
            when (obj.str("type")) {
                "user" -> if (firstPrompt == null && isRealUserTurn(obj)) {
                    userContent(obj).text.takeIf { it.isNotBlank() && !TranscriptNoise.isNoiseUserText(it) }?.let { firstPrompt = it }
                }
                "ai-title" -> obj.str("aiTitle")?.let { aiTitle = it }
                "custom-title" -> obj.str("customTitle")?.let { customTitle = it }
            }
        }

        fun trim() {
            if (out.size > 1024) {
                val removed = out.size - 512
                discardedThrough = out[removed - 1].line
                out.subList(0, removed).clear()
                fun shift(map: HashMap<String, Int>) {
                    map.entries.removeIf { it.value < removed }
                    map.replaceAll { _, idx -> idx - removed }
                }
                shift(taskIdx); shift(questionIdx); shift(toolIdx)
            }
        }

        fun consume(raw: String) {
            lineNo += 1
            val line = raw.trim()
            if (line.isEmpty()) return
            val obj = runCatching { json.parseToJsonElement(line) }.onFailure {
                malformed++; lastMalformed = lineNo
                if (firstError == null) firstError = it
            }.getOrNull() as? JsonObject ?: return
            val isSidechain = (obj["isSidechain"] as? JsonPrimitive)?.booleanOrNull == true
            when (obj.str("type")) {
                "ai-title" -> obj.str("aiTitle")?.let { aiTitle = it }
                "custom-title" -> obj.str("customTitle")?.let { customTitle = it }
                "system" -> if (!isSidechain && obj.str("subtype") == "compact_boundary") {
                    contextUsed = (obj["compactMetadata"] as? JsonObject)?.get("postTokens")
                        ?.let { (it as? JsonPrimitive)?.longOrNull }?.takeIf { it >= 0 }
                }
            }
            if (isSidechain) return
            when (obj.str("type")) {
                "user" -> {
                    attachSubagentResults(obj, out, taskIdx, lineNo)
                    attachQuestionAnswers(obj, out, questionIdx, lineNo)
                    attachToolResults(obj, out, toolIdx, lineNo)
                    val compactSummary = (obj["isCompactSummary"] as? JsonPrimitive)?.booleanOrNull == true
                    if (compactSummary || isRealUserTurn(obj)) userContent(obj)
                        .takeIf { (it.text.isNotBlank() || it.images.isNotEmpty()) && !TranscriptNoise.isNoiseUserText(it.text) }
                        ?.let {
                            if (!compactSummary && firstPrompt == null && it.text.isNotBlank()) firstPrompt = it.text
                            out += MutableRow(
                                HistoryMessage(
                                    ChatRole.USER, it.text, images = it.images,
                                    seq = if (compactSummary) null else lineNo,
                                    uuid = if (compactSummary) null else obj.str("uuid"),
                                    compactSummary = compactSummary,
                                ),
                                lineNo, obj.str("parentUuid"),
                            ).also { it.ts = tsOf(obj) }
                        }
                }
                "assistant" -> {
                    val message = obj["message"] as? JsonObject
                    message?.str("model")?.takeIf { it.isNotBlank() && it != "<synthetic>" }?.let { model = it }
                    (message?.get("usage") as? JsonObject)?.let { usage ->
                        val total = TokenUsage(
                            inputTokens = (usage["input_tokens"] as? JsonPrimitive)?.longOrNull ?: 0L,
                            outputTokens = (usage["output_tokens"] as? JsonPrimitive)?.longOrNull ?: 0L,
                            cacheCreationInputTokens = (usage["cache_creation_input_tokens"] as? JsonPrimitive)?.longOrNull,
                            cacheReadInputTokens = (usage["cache_read_input_tokens"] as? JsonPrimitive)?.longOrNull,
                        ).contextTokens
                        if (total > 0L) contextUsed = total
                    }
                    assistantBlocks(obj).forEach { (msg, id) ->
                        id?.let {
                            val tool = msg.tool ?: ""
                            when {
                                tool == ASK_TOOL -> questionIdx[it] = out.size
                                isSubagentTool(tool) || isWorkflowTool(tool) -> taskIdx[it] = out.size
                                else -> toolIdx[it] = out.size
                            }
                        }
                        out += MutableRow(msg.copy(seq = lineNo), lineNo, obj.str("parentUuid")).also { it.ts = tsOf(obj) }
                    }
                }
            }
        }
    }

    /**
     * One parsed row plus its transcript CHAIN identity (issue #282) — the rewind planner's view.
     * [parentUuid] is the row's own `parentUuid` field, i.e. the chain entry immediately before it, which
     * is precisely the CLI's `--resume-session-at` anchor for "drop this row and everything after it".
     * Read off the record rather than inferred from the previous visible row, because the entry before a
     * user prompt is often one the replay filters out (a tool_result record, a meta injection) and the CLI
     * resolves the anchor against ITS parse, not ours.
     */
    data class ChainRow(val msg: HistoryMessage, val line: Long, val parentUuid: String?)

    /** Every replayed row with its chain identity, in file order — the input to a rewind/fork anchor
     *  translation and to the dry-run "what would this drop" count (issue #282). Deliberately the SAME
     *  rows the phone was shown: the person points at a bubble they can see, and the preview counts what
     *  they could scroll back and verify. */
    fun chain(file: Path): List<ChainRow> =
        parseRows(file).first.map { ChainRow(it.msg, it.line, it.parentUuid) }

    /** A parsed row still open to patching, finalized into [ReplaySlicer.Row] once the file is read. */
    private class MutableRow(var msg: HistoryMessage, val line: Long, val parentUuid: String? = null) {
        var patchLine: Long = 0L
        /** Epoch ms of the source record's `timestamp`, null when absent/unparsable (phase 3B tool durations). */
        var ts: Long? = null
    }

    /** Record timestamp (ISO-8601 `timestamp` field) in epoch ms, or null. */
    private fun tsOf(obj: JsonObject): Long? = obj.str("timestamp")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }

    /** Longest gap still counted as work: a tool call waiting overnight on an approval is idle time, not "Worked for 14h". */
    private const val MAX_STEP_MS = 2L * 60 * 60 * 1000
    private const val DURATION_LOOKAHEAD_LINES = 32L

    /**
     * Rows as the slicer takes them, with each TOOL row's [HistoryMessage.durationSec] = the gap to the next
     * record (tool run + the model's follow-up), so a turn's tool rows sum to "Worked for 3m 16s" in the
     * Phase 2B fold. A tool followed by a user turn, a missing timestamp or an idle-sized gap stays null.
     */
    private fun slicerRows(rows: List<MutableRow>): List<ReplaySlicer.Row> = rows.mapIndexed { i, r ->
        var msg = r.msg
        if (msg.role == ChatRole.TOOL && msg.tool != ASK_TOOL && msg.durationSec == null) {
            val t0 = r.ts
            val next = rows.getOrNull(i + 1)
            val t1 = next?.takeIf { it.msg.role != ChatRole.USER }?.ts
            // the next row must sit within DURATION_LOOKAHEAD_LINES, so a page window that reads that far past its edge
            // computes the SAME value a whole-file parse does (paging must not change a row)
            if (t0 != null && t1 != null && next.line - r.line <= DURATION_LOOKAHEAD_LINES && t1 - t0 in 0..MAX_STEP_MS) msg = msg.copy(durationSec = ((t1 - t0) / 1000).toInt())
        }
        ReplaySlicer.Row(msg, r.line, r.patchLine)
    }

    /** Parse the whole transcript into rows tagged with their source line (the #147 seq) + the total
     *  line count (the cursor). Every raw line — noise included — advances the cursor, so it equals
     *  the file's line count and stays stable under append-only growth. */
    private fun parse(file: Path): ReplayRead<ReplaySlicer.Row> =
        parseRows(file).let { parsed -> ReplayRead(slicerRows(parsed.first),
            parsed.second, parsed.quality, parsed.failedRows) }

    /** The shared pass behind [parse] and [chain] — the latter needs the chain identity the former drops. */
    private fun parseRows(file: Path): ReplayRead<MutableRow> {
        if (!file.exists()) return ReplayRead(emptyList(), 0L, "unavailable")
        val out = ArrayList<MutableRow>()
        val taskIdx = HashMap<String, Int>() // sub-agent tool_use id -> its card's index in `out` (issue #77)
        val questionIdx = HashMap<String, Int>() // AskUserQuestion tool_use id -> its row's index (issue #110)
        val toolIdx = HashMap<String, Int>() // ordinary tool_use id -> its row's index: outcome (#380) + images (#332)
        var lineNo = 0L
        var malformed = 0L
        var lastMalformed = -1L
        var firstError: Throwable? = null
        var readFailed = false
        runCatching {
            file.bufferedReader().useLines { lines ->
                for (raw in lines) {
                    lineNo += 1
                    val line = raw.trim()
                    if (line.isEmpty()) continue
                    val obj = runCatching { json.parseToJsonElement(line) }.onFailure {
                        malformed++; lastMalformed = lineNo
                        if (firstError == null) firstError = it
                    }.getOrNull() as? JsonObject ?: continue
                    // a sub-agent's inner records share the file with isSidechain:true — they fold into
                    // the Task card (live: parent-tagged tool events), never the main transcript (issue #77)
                    if ((obj["isSidechain"] as? JsonPrimitive)?.booleanOrNull == true) continue
                    when (obj.str("type")) {
                        // drop harness plumbing (standalone task-notifications, the resume nudge) so the
                        // phone replays the real conversation, not background-shell chatter
                        "user" -> {
                            attachSubagentResults(obj, out, taskIdx, lineNo)
                            attachQuestionAnswers(obj, out, questionIdx, lineNo)
                            attachToolResults(obj, out, toolIdx, lineNo)
                            val compactSummary = (obj["isCompactSummary"] as? JsonPrimitive)?.booleanOrNull == true
                            if (compactSummary || isRealUserTurn(obj)) userContent(obj)
                                // an IMAGE-ONLY prompt has no text at all (issue #254) — keeping the row
                                // on its attachments is why this is no longer a bare isNotBlank() gate
                                .takeIf { (it.text.isNotBlank() || it.images.isNotEmpty()) && !TranscriptNoise.isNoiseUserText(it.text) }
                                // seq/uuid ride along on USER rows (issue #282) — the pair the phone hands
                                // back to name a rewind anchor. uuid comes off the record, never invented.
                                ?.let {
                                    out += MutableRow(
                                        HistoryMessage(
                                            ChatRole.USER, it.text, images = it.images,
                                            seq = if (compactSummary) null else lineNo,
                                            uuid = if (compactSummary) null else obj.str("uuid"),
                                            compactSummary = compactSummary,
                                        ),
                                        lineNo, obj.str("parentUuid"),
                                    ).also { it.ts = tsOf(obj) }
                                }
                        }
                        // the id keys the AskUserQuestion row (issue #110) or the sub-agent card (issue #77);
                        // the tool name says which map so its later tool_result patches the right one
                        "assistant" -> assistantBlocks(obj).forEach { (msg, id) ->
                            // three destinations. All three patch an OUTCOME onto the row once its
                            // tool_result shows up: the question card its answers (#110), the sub-agent card
                            // its report (#77), and — since #380 live folding — the ordinary tool row its
                            // ok (plus pictures, #332), so a reopened transcript folds exactly like the
                            // live stream did.
                            id?.let {
                                val tool = msg.tool ?: ""
                                when {
                                    tool == ASK_TOOL -> questionIdx[it] = out.size
                                    isSubagentTool(tool) || isWorkflowTool(tool) -> taskIdx[it] = out.size
                                    else -> toolIdx[it] = out.size
                                }
                            }
                            // seq only: a rewind anchor is always a user message, so a non-USER row's uuid
                            // would be an attractive nuisance on the wire (issue #282)
                            out += MutableRow(msg.copy(seq = lineNo), lineNo, obj.str("parentUuid")).also { it.ts = tsOf(obj) }
                        }
                    }
                }
            }
        }
        .onFailure { readFailed = true; Diagnostics.report(ErrorPath.HISTORY_READ, Stage.READ, ErrorCode.READ_FAILED, it,
            SafeMetrics(totalCount = lineNo, returnedCount = out.size.toLong(), resultQuality = ResultQuality.PARTIAL)) }
        // A writer's unfinished final line is expected during tailing. Older malformed rows are not.
        if (malformed > 0) {
            val corrupt = malformed > 1 || lastMalformed != lineNo
            Diagnostics.report(ErrorPath.HISTORY_READ, Stage.PARSE,
                if (corrupt) ErrorCode.DECODE_FAILED else ErrorCode.INCOMPLETE,
                if (corrupt) firstError else null,
                SafeMetrics(totalCount = lineNo, failedCount = malformed, returnedCount = out.size.toLong(), resultQuality = ResultQuality.PARTIAL),
                isError = corrupt)
        }
        return ReplayRead(out, lineNo, if (readFailed || malformed > 0) "partial" else "complete", malformed)
    }

    /** One history row + (for a sub-agent tool_use) its tool_use id, so the reader can key the card. */
    private fun assistantBlocks(obj: JsonObject): List<Pair<HistoryMessage, String?>> {
        val message = obj["message"] as? JsonObject
        val content = message?.get("content") as? JsonArray ?: return emptyList()
        // `<synthetic>` = a CLI-written placeholder, not a real reply. Two kinds share the model tag, told
        // apart by the record's `isApiErrorMessage`: true = every API call failed (replay as an error row —
        // issue #65; live turns get the same treatment via StreamParser); false = the CLI closing an
        // INTERRUPTED turn ("No response requested." after a user stop / a killed process). The live path
        // shows nothing for a cancelled turn, so the replay shows nothing either — painting it as "API
        // request failed" told users their own stop was an outage. Absent field (older CLI) = error, as before.
        val synthetic = message.str("model") == "<synthetic>"
        if (synthetic && obj.bool("isApiErrorMessage") == false) return emptyList()
        val items = ArrayList<Pair<HistoryMessage, String?>>()
        for (el in content) {
            val block = el as? JsonObject ?: continue
            when (block.str("type")) {
                "text" -> block.str("text")?.takeIf { it.isNotBlank() }
                    ?.let { items += HistoryMessage(ChatRole.ASSISTANT, it, error = synthetic) to null }
                "tool_use" -> {
                    val name = block.str("name") ?: "tool"
                    val input = block["input"] as? JsonObject
                    when {
                        isSubagentTool(name) -> {
                            // sub-agent card: same "<type>: <description>" label as the live ToolEvent (issue #77);
                            // its ok/output are patched in when the matching tool_result scrolls past
                            val label = listOfNotNull(input.str("subagent_type"), input.str("description"))
                                .joinToString(": ").ifBlank { "sub-agent" }
                            items += HistoryMessage(ChatRole.TOOL, label.take(MAX_TOOL_TEXT), tool = name) to block.str("id")
                        }
                        isWorkflowTool(name) -> {
                            // Workflow run card (issue #106): keyed like a sub-agent so the launch ack's
                            // tool_result can patch in the run id (the separately-replayed WorkflowUpdate
                            // then binds the full progress tree to this row)
                            val label = input.str("description")?.ifBlank { null } ?: "workflow"
                            items += HistoryMessage(ChatRole.TOOL, label.take(MAX_TOOL_TEXT), tool = name) to block.str("id")
                        }
                        name == ASK_TOOL -> {
                            // AskUserQuestion (issue #110): NOT the raw questions JSON (which read like a Bash
                            // dump). Carry the question text for the rare unanswered replay; `answers` is patched
                            // in from the matching tool_result so the phone shows the same compact answered row
                            // the live path leaves behind. Keyed by tool_use id like a sub-agent card.
                            val questions = (input?.get("questions") as? JsonArray).orEmpty()
                                .mapNotNull { (it as? JsonObject).str("question") }
                            val label = questions.joinToString("\n").ifBlank { "Question" }
                            items += HistoryMessage(ChatRole.TOOL, label.take(MAX_TOOL_TEXT), tool = name) to block.str("id")
                        }
                        // An ORDINARY tool row now carries its tool_use id too (issue #332) — not to be
                        // patched with an outcome (it never was, and adding one would turn every
                        // replayed row into a ✓/✗ the live stream never showed), but so a result that
                        // returned a SCREENSHOT can find this row and hang its thumbnails on it.
                        else -> items += HistoryMessage(
                            ChatRole.TOOL,
                            text = capToolInput(input) ?: "", // the app parses + shows it in full on tap-to-expand
                            tool = name,
                        ) to block.str("id")
                    }
                }
            }
        }
        return items
    }

    /** Patch a sub-agent/workflow card with its outcome when the main-chain tool_result shows up.
     *  A Workflow launch's record also carries a root-level `toolUseResult {taskType:"local_workflow",
     *  runId}` — that run id binds the card to its separately-replayed [WorkflowFiles] run (#106).
     *  Stamps [MutableRow.patchLine] so a delta read knows the mutation's source line (issue #147). */
    private fun attachSubagentResults(obj: JsonObject, out: ArrayList<MutableRow>, taskIdx: HashMap<String, Int>, lineNo: Long) {
        if (taskIdx.isEmpty()) return
        val content = (obj["message"] as? JsonObject)?.get("content") as? JsonArray ?: return
        val workflowRunId = (obj["toolUseResult"] as? JsonObject)
            ?.takeIf { it.str("taskType") == "local_workflow" }?.str("runId")
        for (el in content) {
            val block = el as? JsonObject ?: continue
            if (block.str("type") != "tool_result") continue
            val idx = block.str("tool_use_id")?.let(taskIdx::remove) ?: continue
            val row = out.getOrNull(idx) ?: continue
            row.msg = row.msg.copy(
                ok = (block["is_error"] as? JsonPrimitive)?.booleanOrNull != true,
                output = subagentReport(toolResultText(block["content"])),
                workflowRunId = workflowRunId ?: row.msg.workflowRunId,
            )
            row.patchLine = lineNo
        }
    }

    /**
     * Patch an ordinary tool row when its main-chain tool_result shows up: the OUTCOME (`ok`, from the
     * block's `is_error` — issue #380 live folding, so a reopened transcript folds finished steps exactly
     * like the live stream, which now settles every card through an outcome RESULT), and the PICTURES the
     * result returned (issue #332). A text-only result still stamps the outcome; only a missing
     * tool_result leaves the row outcome-free (`ok == null`), which the clients read as "unknown" and
     * never fold.
     *
     * Images are thumbnailed through the same [ImageThumbnail] the live path uses — the raw blocks are up
     * to ~620 KB of base64 apiece (measured), which the replay budget would simply shed.
     */
    private fun attachToolResults(obj: JsonObject, out: ArrayList<MutableRow>, toolIdx: HashMap<String, Int>, lineNo: Long) {
        if (toolIdx.isEmpty()) return
        val content = (obj["message"] as? JsonObject)?.get("content") as? JsonArray ?: return
        for (el in content) {
            val block = el as? JsonObject ?: continue
            if (block.str("type") != "tool_result") continue
            // consume the entry either way — a later result must never match a stale id
            val idx = block.str("tool_use_id")?.let(toolIdx::remove) ?: continue
            val row = out.getOrNull(idx) ?: continue
            val raw = (block["content"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.takeIf { b -> b.str("type") == "image" }?.let(::imageBlock) }
                .orEmpty()
            // all undecodable: say nothing about pictures rather than claim a lost one — the outcome still lands
            val thumbs = if (raw.isEmpty()) emptyList() else ImageThumbnail.thumbnails(raw)
            row.msg = row.msg.copy(
                ok = (block["is_error"] as? JsonPrimitive)?.booleanOrNull != true,
                images = if (thumbs.isEmpty()) row.msg.images else thumbs,
                imagesTruncated = if (thumbs.isEmpty()) row.msg.imagesTruncated else thumbs.size < raw.size,
            )
            row.patchLine = lineNo
        }
    }

    /** Patch an AskUserQuestion row with the user's picks when its main-chain tool_result shows up
     *  (issue #110) — the mirror of [attachSubagentResults] for the question card. */
    private fun attachQuestionAnswers(obj: JsonObject, out: ArrayList<MutableRow>, questionIdx: HashMap<String, Int>, lineNo: Long) {
        if (questionIdx.isEmpty()) return
        val content = (obj["message"] as? JsonObject)?.get("content") as? JsonArray ?: return
        for (el in content) {
            val block = el as? JsonObject ?: continue
            if (block.str("type") != "tool_result") continue
            val idx = block.str("tool_use_id")?.let(questionIdx::remove) ?: continue
            val row = out.getOrNull(idx) ?: continue
            val answers = parseAnswers(toolResultText(block["content"])) ?: continue
            row.msg = row.msg.copy(answers = answers)
            row.patchLine = lineNo
        }
    }

    /** Pull the (question → answer) pairs out of AskUserQuestion's tool_result text. The structured
     *  picks arrive as `"<question>"="<answer>"` pairs; a freeform reply arrives after a "responded:"
     *  marker (kept as a blank-question answer). Returns null when neither matches, so the row falls
     *  back to showing the question text — never the raw JSON. */
    private fun parseAnswers(content: String?): List<QuestionAnswer>? {
        content ?: return null
        val pairs = QA_PAIR.findAll(content)
            .map { QuestionAnswer(it.groupValues[1].trim().take(2000), it.groupValues[2].trim().take(2000)) }
            .toList()
        if (pairs.isNotEmpty()) return pairs
        val freeform = content.substringAfter("responded:", "").trim().trim('"', ' ', '.').ifBlank { null }
        return freeform?.let { listOf(QuestionAnswer("", it.take(2000))) }
    }

    /** tool_result `content` is either a raw string or an array of {type:text,text:…} blocks. */
    private fun toolResultText(el: Any?): String? = when (el) {
        is JsonPrimitive -> el.contentOrNull
        is JsonArray -> el.mapNotNull { (it as? JsonObject)?.str("text") }.joinToString("\n").ifBlank { null }
        else -> null
    }

    /** The report minus the CLI's trailing "agentId: …" continuation plumbing, capped like the live path. */
    private fun subagentReport(content: String?, maxLen: Int = 4000): String? {
        content ?: return null
        val cut = content.indexOf("\nagentId: ")
        val body = if (cut >= 0) content.substring(0, cut) else content
        return body.trim().take(maxLen).ifBlank { null }
    }

    private fun isRealUserTurn(obj: JsonObject): Boolean {
        // harness-injected user records (a Skill load writing the whole SKILL.md, slash-command
        // wrappers) are tagged isMeta:true at the root — never the user typing, so never a bubble
        // (issue #126; live streams don't surface these, only the replay path saw them)
        if ((obj["isMeta"] as? JsonPrimitive)?.booleanOrNull == true) return false
        if (obj.containsKey("toolUseResult")) return false
        val content = (obj["message"] as? JsonObject)?.get("content")
        if (content is JsonArray && content.isNotEmpty()) {
            val allToolResult = content.all { (it as? JsonObject)?.str("type") == "tool_result" }
            if (allToolResult) return false
        }
        return true
    }

    /** What a user turn carries: the bubble text plus any inline images (issue #254). */
    private class UserContent(val text: String, val images: List<ImageData>)

    /**
     * A user record's content is either a bare string or a block array. [UserContent.text] keeps the
     * long-standing "the FIRST text block" semantics deliberately — the phone's [TranscriptMerge]
     * pairs a replayed user row against its live bubble by EXACT text equality, so concatenating
     * blocks here would silently stop those rows matching and duplicate every prompt on reattach.
     * Image blocks are collected in file order (the CLI writes them BEFORE the text block).
     */
    private fun userContent(obj: JsonObject): UserContent {
        val content = (obj["message"] as? JsonObject)?.get("content") ?: return EMPTY_USER
        return when (content) {
            is JsonPrimitive -> UserContent(content.contentOrNull ?: "", emptyList())
            is JsonArray -> {
                var text: String? = null
                val images = ArrayList<ImageData>()
                for (el in content) {
                    val block = el as? JsonObject ?: continue
                    when (block.str("type")) {
                        "text" -> if (text == null) text = block.str("text")
                        "image" -> imageBlock(block)?.let { images += it }
                    }
                }
                UserContent(text ?: "", images)
            }
            else -> EMPTY_USER
        }
    }

    /** `{"type":"image","source":{"type":"base64","media_type":…,"data":…}}` — the one shape both the
     *  CLI's own paste path and this daemon's uplink write (`ClaudeBackend.sendPrompt`). A `url` source
     *  carries no bytes to replay, so it is skipped rather than sent as an un-renderable tile. */
    private fun imageBlock(block: JsonObject): ImageData? {
        val src = block["source"] as? JsonObject ?: return null
        if (src.str("type") != "base64") return null
        val data = src.str("data")?.takeIf { it.isNotBlank() } ?: return null
        return ImageData(src.str("media_type")?.takeIf { it.isNotBlank() } ?: "image/jpeg", data)
    }

    private fun JsonObject?.str(key: String): String? = (this?.get(key) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject?.bool(key: String): Boolean? = (this?.get(key) as? JsonPrimitive)?.booleanOrNull
}
