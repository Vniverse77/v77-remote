package dev.ccpocket.daemon.tmux

import dev.ccpocket.daemon.disk.ProjectPaths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path

/**
 * What a claude pane does NOT print (the model, the context usage) read from the conversation transcript the
 * pane's claude process writes: the newest assistant `message.model` + `usage`, overridden by a later
 * `Set model to \`X\`` local-command line (a `/model` switch before the next reply).
 */
object ClaudeTranscriptState {
    data class Info(val modelId: String?, val displayName: String?, val tokens: Long?, val window: Long?) {
        val percent: Int? get() = if (tokens != null && window != null && window > 0) ((tokens * 100) / window).toInt().coerceIn(0, 100) else null
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val TAIL_BYTES = 384 * 1024L
    private val SET_MODEL = Regex("""Set model to `?([^`\n<]+?)`?(?: and saved| for this session|</)""")

    /** Transcript for the pane's conversation: the exact [sessionId] file, else the newest one in the project dir. */
    fun transcriptFor(workdir: String?, sessionId: String?, root: Path = ProjectPaths.projectsRoot()): Path? {
        if (workdir.isNullOrBlank()) return null
        val dir = runCatching { ProjectPaths.dirForUnder(root, workdir) }.getOrNull() ?: return null
        if (!Files.isDirectory(dir)) return null
        if (!sessionId.isNullOrBlank()) dir.resolve("$sessionId.jsonl").takeIf { Files.isRegularFile(it) }?.let { return it }
        return runCatching {
            Files.list(dir).use { s ->
                s.filter { it.fileName.toString().endsWith(".jsonl") }
                    .max(compareBy { Files.getLastModifiedTime(it).toMillis() }).orElse(null)
            }
        }.getOrNull()
    }

    fun read(file: Path): Info? = runCatching {
        val lines = tailLines(file)
        var modelId: String? = null
        var tokens: Long? = null
        var display: String? = null
        for (raw in lines.asReversed()) {
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: continue
            if (display == null && modelId == null) {
                // a /model switch newer than the newest assistant message wins until the next reply
                val content = obj["message"]?.let { m -> (m as? JsonObject)?.get("content") }
                val stdout = (content as? JsonPrimitive)?.contentOrNull ?: obj["content"]?.let { (it as? JsonPrimitive)?.contentOrNull }
                if (stdout != null && "local-command-stdout" in stdout) {
                    SET_MODEL.find(stdout)?.groupValues?.get(1)?.trim()?.let { display = it }
                }
            }
            if (obj["type"]?.let { (it as? JsonPrimitive)?.contentOrNull } == "assistant") {
                val msg = obj["message"] as? JsonObject ?: continue
                val m = (msg["model"] as? JsonPrimitive)?.contentOrNull
                if (m == null || m == "<synthetic>") continue
                val usage = msg["usage"] as? JsonObject
                modelId = m
                tokens = usage?.let { u ->
                    fun l(k: String) = (u[k] as? JsonPrimitive)?.longOrNull ?: 0L
                    l("input_tokens") + l("cache_read_input_tokens") + l("cache_creation_input_tokens") + l("output_tokens")
                }
                break
            }
        }
        if (modelId == null && display == null) return null
        Info(modelId, display ?: displayName(modelId), tokens, modelId?.let(::contextWindow))
    }.getOrNull()

    private val EFFORT_SET = Regex("""Set effort level to (low|medium|high|xhigh|max)\b""")
    private val EFFORT_REQUEST = Regex(""""output_config":\{"effort":"(low|medium|high|xhigh|max)"""")
    private const val EFFORT_CHUNK = 1024 * 1024
    private const val EFFORT_MAX_SCAN = 32L * 1024 * 1024

    /**
     * The effort the CLI is using, from what it wrote to the transcript (no pane typing): the newest of a
     * `Set effort level to X` local-command line and the `output_config.effort` of the newest API request.
     * Scans backwards in 1 MiB chunks (the request blobs are large), at most 32 MiB.
     */
    fun readEffort(file: Path): String? = runCatching {
        RandomAccessFile(file.toFile(), "r").use { f ->
            val len = f.length()
            var end = len
            val floor = (len - EFFORT_MAX_SCAN).coerceAtLeast(0)
            while (end > floor) {
                val start = (end - EFFORT_CHUNK).coerceAtLeast(floor)
                val buf = ByteArray((end - start).toInt())
                f.seek(start); f.readFully(buf)
                val text = String(buf, Charsets.ISO_8859_1)
                val a = EFFORT_SET.findAll(text).lastOrNull()
                val b = EFFORT_REQUEST.findAll(text).lastOrNull()
                val best = listOfNotNull(a, b).maxByOrNull { it.range.first }
                if (best != null) return@use best.groupValues[1]
                if (start == floor) break
                end = start + 128 // overlap so a match cut by the chunk edge is seen whole
            }
            null
        }
    }.getOrNull()

    private val PERMISSION_MODE = Regex(""""type":"permission-mode","permissionMode":"([A-Za-z]+)"""")

    /** The canonical `TMUX_MODE_*` id of the newest `permission-mode` line in the transcript, or null. */
    fun readMode(file: Path): String? = runCatching {
        val text = String(tailBytes(file, 1024 * 1024L), Charsets.ISO_8859_1)
        when (PERMISSION_MODE.findAll(text).lastOrNull()?.groupValues?.get(1)) {
            "default" -> dev.ccpocket.protocol.TMUX_MODE_ASK
            "acceptEdits" -> dev.ccpocket.protocol.TMUX_MODE_ACCEPT_EDITS
            "plan" -> dev.ccpocket.protocol.TMUX_MODE_PLAN
            "auto" -> dev.ccpocket.protocol.TMUX_MODE_AUTO
            "bypassPermissions" -> dev.ccpocket.protocol.TMUX_MODE_BYPASS
            else -> null
        }
    }.getOrNull()

    private val MODEL_ID = Regex(""""model":"claude-(opus|sonnet|haiku)-(\d+)-(\d{1,2})"""")

    /** Newest `Opus 5.5` / `Sonnet 5.5` / `Haiku 5.5` the CLI has used in any transcript under [root], by family. */
    fun knownModels(root: Path): Map<String, String> = runCatching {
        val files = Files.walk(root, 2).use { s ->
            s.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".jsonl") }
                .sorted(compareByDescending { Files.getLastModifiedTime(it).toMillis() }).limit(24).toList()
        }
        val best = HashMap<String, Pair<Int, Int>>()
        for (f in files) {
            val text = runCatching { String(tailBytes(f, 256 * 1024L), Charsets.ISO_8859_1) }.getOrNull() ?: continue
            for (m in MODEL_ID.findAll(text)) {
                val v = m.groupValues[2].toInt() to m.groupValues[3].toInt()
                val cur = best[m.groupValues[1]]
                if (cur == null || v.first > cur.first || (v.first == cur.first && v.second > cur.second)) best[m.groupValues[1]] = v
            }
        }
        best.mapValues { (fam, v) -> "${fam.replaceFirstChar { it.uppercase() }} ${v.first}.${v.second}" }
    }.getOrDefault(emptyMap())

    private fun tailBytes(file: Path, n: Long): ByteArray = RandomAccessFile(file.toFile(), "r").use { f ->
        val start = (f.length() - n).coerceAtLeast(0)
        f.seek(start)
        ByteArray((f.length() - start).toInt()).also { f.readFully(it) }
    }

    private fun tailLines(file: Path): List<String> {
        RandomAccessFile(file.toFile(), "r").use { f ->
            val len = f.length()
            val start = (len - TAIL_BYTES).coerceAtLeast(0)
            f.seek(start)
            val buf = ByteArray((len - start).toInt())
            f.readFully(buf)
            val lines = String(buf, Charsets.UTF_8).lines()
            return if (start > 0) lines.drop(1) else lines // the first line of a mid-file window is cut
        }
    }

    /** `claude-haiku-5-5` -> `Haiku 5.5`; unknown shapes come back unchanged. */
    fun displayName(id: String?): String? {
        if (id == null) return null
        val m = Regex("""^claude-([a-z]+)-(\d+)(?:-(\d+))?(?:-\d{8})?(\[1m])?$""").find(id) ?: return id
        val family = m.groupValues[1].replaceFirstChar { it.uppercase() }
        val ver = m.groupValues[2] + (m.groupValues[3].takeIf { it.isNotEmpty() && it.length < 3 }?.let { ".$it" } ?: "")
        return "$family $ver"
    }

    /** Context window by id: `[1m]` / `-1m` ids are 1M, everything else 200k (the CLI does not print its window). */
    fun contextWindow(id: String): Long = if (id.contains("[1m]") || id.contains("-1m")) 1_000_000L else 200_000L
}
