package dev.ccpocket.daemon.grok

import dev.ccpocket.daemon.agy.AgyModelService.CommandResult
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ModelCapabilities
import dev.ccpocket.protocol.ModelsList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Lists the models `grok models` prints (grok 2.0.15):
 * ```
 * You are logged in with cursor.com.
 *
 * Default model: grok-4.7
 *
 * Available models:
 *   - default
 *   * grok-4.7 (default)
 *   - grok-4.6
 * ```
 * Parsed at runtime and cached 5 minutes; a failure keeps the last good list. No prompt is ever sent. Reasoning
 * effort is a separate ACP option (`reasoning_effort`: low|medium|high|xhigh), so the ids carry no effort suffix.
 */
class GrokModelService(
    private val grokBin: String? = null,
    private val runner: (Path, Long) -> CommandResult = Companion::runModels,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = TTL_MS,
) {
    @Volatile private var cached: Pair<Long, ModelsList>? = null

    suspend fun fetch(forceRefresh: Boolean = false, timeoutMs: Long = DEFAULT_TIMEOUT_MS): ModelsList =
        withContext(Dispatchers.IO) {
            val now = clock()
            cached?.takeIf { !forceRefresh && now - it.first < ttlMs }?.let { return@withContext it.second }
            val fresh = runCatching {
                val exe = GrokLauncher.resolveExecutable(grokBin)
                val result = runner(exe, timeoutMs)
                when {
                    result.timedOut -> failure("grok models timed out after ${timeoutMs / 1000}s")
                    result.exitCode != 0 -> failure(describeFailure(result))
                    else -> parse(result.stdout).takeIf { it.models.isNotEmpty() } ?: failure(describeFailure(result))
                }
            }.getOrElse { e -> failure(e.message ?: e.javaClass.simpleName) }
            if (fresh.error == null) cached = now to fresh
            if (fresh.error != null) cached?.second ?: fresh else fresh
        }

    private fun failure(why: String) = ModelsList(agent = AgentKind.GROK, error = why)

    private fun describeFailure(r: CommandResult): String {
        val text = (r.stderr + "\n" + r.stdout).lowercase()
        if (listOf("not logged in", "log in", "login", "unauthenticated", "auth").any { it in text }) return GrokLauncher.LOGIN_HINT
        val detail = r.stderr.lineSequence().firstOrNull { it.isNotBlank() }?.take(200)
        return "grok models failed" + (detail?.let { ": $it" } ?: " (exit ${r.exitCode}); run `grok` once in a terminal.")
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 20_000L
        const val TTL_MS = 5 * 60_000L

        private val ROW = Regex("""^\s*[-*]\s+([A-Za-z0-9][A-Za-z0-9._/-]*)(\s+\(default\))?\s*$""")

        /** Rows after `Available models:`; the `(default)` row is listed first. `default` (Auto) is kept as is. */
        internal fun parse(stdout: String): ModelsList {
            val lines = stdout.lines()
            val start = lines.indexOfFirst { it.trim().startsWith("Available models", ignoreCase = true) }
            val rows = lines.drop(if (start >= 0) start + 1 else 0).mapNotNull { l ->
                ROW.matchEntire(l)?.let { it.groupValues[1] to it.groupValues[2].isNotEmpty() }
            }.distinctBy { it.first }
            val ordered = rows.filter { it.second } + rows.filterNot { it.second }
            return ModelsList(
                agent = AgentKind.GROK,
                models = ordered.map { it.first },
                modelCapabilities = ordered.map { (id, _) -> ModelCapabilities(model = id, displayName = displayName(id)) },
            )
        }

        /** `grok-4.7` -> `Grok 4.7`, `claude-opus-5-5` -> `Claude Opus 5.5`, `default` -> `Auto`. */
        fun displayName(id: String): String {
            if (id == "default") return "Auto"
            val words = id.replace(Regex("""(\d)-(\d)"""), "$1.$2").split('-')
            return words.joinToString(" ") { w ->
                when {
                    w.equals("gpt", true) || w.equals("glm", true) -> w.uppercase()
                    else -> w.replaceFirstChar { it.uppercase() }
                }
            }.replace(Regex("""^GPT (\d)"""), "GPT-$1")
        }

        internal fun runModels(exe: Path, timeoutMs: Long): CommandResult {
            val proc = ProcessBuilder(exe.toString(), "models").redirectErrorStream(false).start()
            proc.outputStream.close()
            val out = StringBuilder()
            val err = StringBuilder()
            val outThread = Thread { proc.inputStream.bufferedReader().use { out.append(it.readText().take(MAX_OUT)) } }
            val errThread = Thread { proc.errorStream.bufferedReader().use { err.append(it.readText().take(MAX_OUT)) } }
            outThread.start(); errThread.start()
            val exited = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!exited) killTree(proc)
            outThread.join(500); errThread.join(500)
            return CommandResult(if (exited) proc.exitValue() else -1, out.toString().trim(), err.toString().trim(), !exited)
        }

        /** A timed-out `grok models` and everything it started (grok spawns its own agent-host / node children,
         *  which would outlive a parent-only kill), children first. */
        internal fun killTree(proc: Process) {
            val handle = proc.toHandle()
            val children = runCatching { handle.descendants().toList() }.getOrDefault(emptyList())
            children.asReversed().forEach { runCatching { it.destroyForcibly() } }
            proc.destroyForcibly()
            proc.waitFor(1, TimeUnit.SECONDS)
        }

        private const val MAX_OUT = 64_000
    }
}
