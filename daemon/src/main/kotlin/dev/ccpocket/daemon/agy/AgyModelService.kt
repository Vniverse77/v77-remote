package dev.ccpocket.daemon.agy

import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ModelCapabilities
import dev.ccpocket.protocol.ModelsList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Lists the models `agy models` prints (`<modelId>\t<display name>`, preceded by a "Fetching available models..."
 * line). The id already carries its thinking level (`gemini-4-neon-high`), so the picker IS the model + effort
 * choice; it is applied with `session/set_model`. Parsed at runtime and cached (the list changes between agy
 * releases); a failure answers the last good list, or an explanatory error. No prompt is ever sent.
 */
class AgyModelService(
    private val agyBin: String? = null,
    private val runner: (Path, Long) -> CommandResult = Companion::runModels,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = TTL_MS,
) {
    @Volatile private var cached: Pair<Long, ModelsList>? = null

    /** Model ids of the last good fetch, never blocking; a background refresh is started when none is cached. */
    fun cachedIds(): List<String> {
        val c = cached
        if (c == null) kotlin.concurrent.thread(isDaemon = true, name = "agy-models") { runCatching { kotlinx.coroutines.runBlocking { fetch() } } }
        return c?.second?.models.orEmpty()
    }

    suspend fun fetch(forceRefresh: Boolean = false, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ModelsList =
        withContext(Dispatchers.IO) {
            val now = clock()
            cached?.takeIf { !forceRefresh && now - it.first < ttlMs }?.let { return@withContext it.second }
            val fresh = runCatching {
                val exe = AgyLauncher.resolveExecutable(agyBin)
                val result = runner(exe, timeoutMs)
                when {
                    result.timedOut -> failure("agy models timed out after ${timeoutMs / 1000}s")
                    result.exitCode != 0 -> failure(describeFailure(result))
                    else -> parse(result.stdout).takeIf { it.models.isNotEmpty() } ?: failure(describeFailure(result))
                }
            }.getOrElse { e -> failure(e.message ?: e.javaClass.simpleName) }
            if (fresh.error == null) cached = now to fresh
            // a failed refresh keeps showing the last good list rather than emptying the picker
            if (fresh.error != null) cached?.second ?: fresh else fresh
        }

    private fun failure(why: String) = ModelsList(agent = AgentKind.AGY, error = why)

    private fun describeFailure(r: CommandResult): String {
        val text = (r.stderr + "\n" + r.stdout).lowercase()
        val loginProblem = listOf("login", "log in", "unauthenticated", "not authenticated", "auth", "credential")
            .any { it in text }
        val detail = r.stderr.lineSequence().firstOrNull { it.isNotBlank() }?.take(200)
        return if (loginProblem) AgyLauncher.LOGIN_HINT
        else "agy models failed" + (detail?.let { ": $it" } ?: " (exit ${r.exitCode}); is agy logged in? Run `agy` once in a terminal.")
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000L
        const val TTL_MS = 5 * 60_000L

        /** Tolerant TSV parse: skips the "Fetching..." line and anything without a model-id-shaped first column. */
        internal fun parse(stdout: String): ModelsList {
            val rows = stdout.lineSequence().mapNotNull { line ->
                val parts = line.split('\t')
                val id = parts[0].trim()
                if (parts.size < 2 || !ID.matches(id)) return@mapNotNull null
                id to (parts[1].trim().ifBlank { id })
            }.distinctBy { it.first }.toList()
            return ModelsList(
                agent = AgentKind.AGY,
                models = rows.map { it.first },
                modelCapabilities = rows.map { (id, name) -> ModelCapabilities(model = id, displayName = name) },
            )
        }

        private val ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*$")

        internal fun runModels(exe: Path, timeoutMs: Long): CommandResult {
            val proc = ProcessBuilder(exe.toString(), "models").redirectErrorStream(false).start()
            proc.outputStream.close()
            val out = StringBuilder()
            val err = StringBuilder()
            val outThread = Thread { proc.inputStream.bufferedReader().use { out.append(it.readText().take(MAX_OUT)) } }
            val errThread = Thread { proc.errorStream.bufferedReader().use { err.append(it.readText().take(MAX_OUT)) } }
            outThread.start(); errThread.start()
            val exited = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!exited) { proc.destroyForcibly(); proc.waitFor(1, TimeUnit.SECONDS) }
            outThread.join(500); errThread.join(500)
            return CommandResult(if (exited) proc.exitValue() else -1, out.toString().trim(), err.toString().trim(), !exited)
        }

        private const val MAX_OUT = 64_000
    }

    data class CommandResult(val exitCode: Int, val stdout: String, val stderr: String, val timedOut: Boolean)
}
