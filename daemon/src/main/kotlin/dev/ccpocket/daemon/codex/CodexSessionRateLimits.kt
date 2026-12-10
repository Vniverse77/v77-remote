package dev.ccpocket.daemon.codex

import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_SESSION
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_ALL
import dev.ccpocket.protocol.CLAUDE_QUOTA_OK
import dev.ccpocket.protocol.ClaudeQuota
import dev.ccpocket.protocol.ClaudeQuotaLimit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToInt

/**
 * Fallback source for the Codex allowance: the `rate_limits` snapshot Codex itself writes into its
 * session transcripts (`~/.codex/sessions/YYYY/MM/DD/rollout-*.jsonl`, a `token_count` event with
 * `payload.rate_limits.primary/secondary = {used_percent, window_minutes, resets_at}`).
 *
 * Reads transcripts only, never `auth.json`. Used when the live `account/rateLimits/read` call cannot
 * answer (CLI too old, app-server refuses, offline). The snapshot is only as fresh as the last Codex
 * turn, so a window whose `resets_at` already passed is DROPPED (its real usage is now unknown, not the
 * stale percent), and [ClaudeQuota.fetchedAt] carries the transcript line's own age bound (file mtime).
 */
internal object CodexSessionRateLimits {
    private const val TAIL_BYTES = 512L * 1024
    private const val MAX_FILES = 6
    private const val SESSION_MAX_MINS = 360L
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }

    fun defaultDir(): File = File(System.getProperty("user.home"), ".codex/sessions")

    /** Newest usable snapshot under [dir], or null. [now] is epoch ms. */
    fun readLatest(dir: File = defaultDir(), now: Long = System.currentTimeMillis()): ClaudeQuota? {
        if (!dir.isDirectory) return null
        val files = dir.walkTopDown().maxDepth(4).filter { it.isFile && it.name.endsWith(".jsonl") }
            .sortedByDescending { it.lastModified() }.take(MAX_FILES).toList()
        for (f in files) {
            val line = lastRateLimitLine(f) ?: continue
            parse(line, f.lastModified(), now)?.let { return it }
        }
        return null
    }

    private fun lastRateLimitLine(f: File): String? = runCatching {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            val start = (len - TAIL_BYTES).coerceAtLeast(0)
            raf.seek(start)
            val buf = ByteArray((len - start).toInt()).also { raf.readFully(it) }
            String(buf, Charsets.UTF_8).lineSequence().lastOrNull { "\"rate_limits\"" in it && "used_percent" in it }
        }
    }.getOrNull()

    /** One transcript line -> a quota reading, or null (no windows, or every window already rolled over). */
    fun parse(line: String, fetchedAt: Long, now: Long): ClaudeQuota? {
        val root = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return null
        val rl = ((root["payload"] as? JsonObject)?.get("rate_limits") ?: root["rate_limits"]) as? JsonObject ?: return null
        val rows = listOf("primary", "secondary").mapNotNull { key ->
            val w = rl[key] as? JsonObject ?: return@mapNotNull null
            val used = (w["used_percent"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val mins = (w["window_minutes"] as? JsonPrimitive)?.longOrNull
            val resetsAtMs = (w["resets_at"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }?.times(1000)
            if (resetsAtMs != null && resetsAtMs <= now) return@mapNotNull null // rolled over since: unknown, not stale
            val session = mins != null && mins <= SESSION_MAX_MINS
            ClaudeQuotaLimit(
                kind = if (session) CLAUDE_QUOTA_KIND_SESSION else CLAUDE_QUOTA_KIND_WEEKLY_ALL,
                group = if (session) "session" else "weekly",
                percent = used.roundToInt().coerceIn(0, 100),
                resetsAt = resetsAtMs,
            )
        }
        if (rows.isEmpty()) return null
        val plan = (rl["plan_type"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
        return ClaudeQuota(limits = rows, fetchedAt = fetchedAt, status = CLAUDE_QUOTA_OK, agent = AgentKind.CODEX, planType = plan)
    }
}
