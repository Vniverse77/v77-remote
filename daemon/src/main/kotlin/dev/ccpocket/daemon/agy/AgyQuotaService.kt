package dev.ccpocket.daemon.agy

import dev.ccpocket.daemon.util.logger
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_SESSION
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_ALL
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_SCOPED
import dev.ccpocket.protocol.CLAUDE_QUOTA_HTTP
import dev.ccpocket.protocol.CLAUDE_QUOTA_NETWORK
import dev.ccpocket.protocol.CLAUDE_QUOTA_NO_TOKEN
import dev.ccpocket.protocol.CLAUDE_QUOTA_OK
import dev.ccpocket.protocol.ClaudeQuota
import dev.ccpocket.protocol.ClaudeQuotaLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Antigravity (agy) allowance: the CLI's own `agy usage --json` command. agy talks to Google with its own
 * login; the daemon never opens agy's token files, it only reads the command's stdout.
 *
 * `command.data.groups[]` -> `{name, buckets[]{window: "5h"|"weekly", remaining_fraction, reset_time}}`.
 * The first group (Gemini models) is mapped as the account rows; every further group becomes a SCOPED row
 * named by the group ("Claude and GPT models"). `remaining_fraction` is REMAINING, the wire wants USED.
 * Any shape we do not recognise yields no rows, which the client hides.
 */
class AgyQuotaService(
    private val now: () -> Long = { System.currentTimeMillis() },
    private val binary: () -> Path? = { runCatching { AgyLauncher.resolveExecutable() }.getOrNull() },
    /** Runs `agy usage --json`, returns stdout or null. Test seam: tests never spawn agy. */
    private val run: (Path) -> String? = { exe -> runUsage(exe) },
) {
    private val log = logger("AgyQuota")
    private val mutex = Mutex()
    private var cached: ClaudeQuota? = null
    private var cachedAt = 0L

    fun available(): Boolean = runCatching { binary() != null }.getOrDefault(false)

    suspend fun get(forceRefresh: Boolean = false): ClaudeQuota = mutex.withLock {
        val hit = cached
        if (!forceRefresh && hit != null && now() - cachedAt < (if (hit.status == CLAUDE_QUOTA_OK) OK_TTL_MS else FAIL_TTL_MS)) return hit
        val fresh = runCatching { fetch() }.getOrElse {
            log.info("agy usage read failed: ${it::class.simpleName}")
            ClaudeQuota(status = CLAUDE_QUOTA_NETWORK, error = "could not read the Antigravity allowance", agent = AgentKind.AGY)
        }
        cached = fresh; cachedAt = now()
        fresh
    }

    private suspend fun fetch(): ClaudeQuota {
        val exe = withContext(Dispatchers.IO) { binary() }
            ?: return ClaudeQuota(status = CLAUDE_QUOTA_NO_TOKEN, error = "the agy CLI is not installed", agent = AgentKind.AGY)
        val out = withContext(Dispatchers.IO) { run(exe) }
            ?: return ClaudeQuota(status = CLAUDE_QUOTA_NETWORK, error = "agy usage did not answer", agent = AgentKind.AGY)
        return parse(out, now())
    }

    companion object {
        private const val OK_TTL_MS = 60_000L
        private const val FAIL_TTL_MS = 15_000L
        private const val TIMEOUT_S = 20L
        private const val MAX_OUT_BYTES = 1_000_000
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        internal fun runUsage(exe: Path, timeoutS: Long = TIMEOUT_S): String? = runCatching {
            val p = ProcessBuilder(exe.toString(), "usage", "--json")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            p.outputStream.close()
            // read on another thread, byte-capped: a silent or endless process can never block this one (or hold the mutex)
            val reader = java.util.concurrent.CompletableFuture.supplyAsync { dev.ccpocket.daemon.util.readBounded(p.inputStream, MAX_OUT_BYTES) }
            if (!p.waitFor(timeoutS, TimeUnit.SECONDS)) { p.destroyForcibly(); null }
            else runCatching { reader.get(1, TimeUnit.SECONDS) }.getOrNull()
        }.getOrNull()

        internal fun parse(body: String, at: Long): ClaudeQuota {
            val fail = { ClaudeQuota(status = CLAUDE_QUOTA_HTTP, error = "agy returned an unrecognized usage payload", agent = AgentKind.AGY) }
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return fail()
            val groups = (((root["command"] as? JsonObject)?.get("data") as? JsonObject)?.get("groups") as? JsonArray)
                ?: return fail()
            val rows = groups.mapIndexed { i, g ->
                val go = g as? JsonObject ?: return@mapIndexed emptyList()
                val name = (go["name"] as? JsonPrimitive)?.content
                val buckets = go["buckets"] as? JsonArray ?: return@mapIndexed emptyList()
                buckets.mapNotNull { b ->
                    val bo = b as? JsonObject ?: return@mapNotNull null
                    val remaining = (bo["remaining_fraction"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() } ?: return@mapNotNull null
                    val window = (bo["window"] as? JsonPrimitive)?.content
                    val session = window == "5h"
                    if (!session && window != "weekly") return@mapNotNull null
                    val scoped = if (i == 0) null else name
                    ClaudeQuotaLimit(
                        kind = when { session -> CLAUDE_QUOTA_KIND_SESSION; scoped != null -> CLAUDE_QUOTA_KIND_WEEKLY_SCOPED; else -> CLAUDE_QUOTA_KIND_WEEKLY_ALL },
                        group = if (session) "session" else "weekly",
                        percent = ((1.0 - remaining.coerceIn(0.0, 1.0)) * 100).roundToInt().coerceIn(0, 100),
                        resetsAt = (bo["reset_time"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                            ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                        modelDisplayName = scoped,
                    )
                }
            }.flatten()
            if (rows.isEmpty()) return fail()
            return ClaudeQuota(limits = rows, fetchedAt = at, status = CLAUDE_QUOTA_OK, agent = AgentKind.AGY)
        }
    }
}
