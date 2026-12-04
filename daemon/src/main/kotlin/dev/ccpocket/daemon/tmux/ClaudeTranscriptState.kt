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
