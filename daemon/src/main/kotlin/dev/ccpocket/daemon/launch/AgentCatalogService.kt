package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.claude.ClaudeModelService
import dev.ccpocket.daemon.codex.CodexDefaultModel
import dev.ccpocket.daemon.rc.RcAgents
import dev.ccpocket.protocol.AgentCatalog
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.CODEX_MODEL_IDS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Result of one short local command (the seam tests replace). [out] is stdout+stderr, [code] 124 = timed out. */
data class CmdResult(val code: Int, val out: String)

/** What makes one agent different: how its login is detected and which models it offers. Extend [AgentCatalogService.SPECS]. */
internal data class AgentSpec(
    val id: String,
    val displayName: String,
    val models: (AgentCatalogService) -> List<String>,
    val defaultModel: (AgentCatalogService) -> String?,
    /** (loggedIn, account) from the CLI's own status command or the existence of its auth file; never contents. */
    val login: (AgentCatalogService, bin: String) -> Pair<Boolean?, String?>,
)

/**
 * "Which coding agents does this computer have" for the 0.4 new-session screen. Cheap local checks only:
 * PATH lookup, `--version` (2 s timeout each, run in parallel), the CLIs' own login-status commands, and
 * existence checks on auth files. The whole answer is cached for [ttlMs] and every probe shares one 2.8 s budget.
 */
class AgentCatalogService(
    private val path: () -> String = { System.getenv("PATH") ?: "" },
    internal val home: String = System.getProperty("user.home"),
    private val run: (List<String>, Long) -> CmdResult? = ::runCmd,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = 30_000,
    /** Cached agy model ids if the daemon has them (never blocks). */
    private val agyModels: () -> List<String> = { emptyList() },
    private val budgetMs: Long = 2_800,
    /** Where owner-chosen executable paths are saved (`{"codex":"/opt/codex"}`); only paths, never secrets. */
    private val overridesFile: File = File(
        System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.config", "v77-remote/agent-paths.json",
    ),
    private val envHas: (String) -> Boolean = { !System.getenv(it).isNullOrBlank() },
) {
    @Volatile private var cache: Pair<Long, AgentCatalog>? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "agent-catalog").apply { isDaemon = true } }

    fun get(force: Boolean = false): AgentCatalog {
        val now = clock()
        cache?.takeIf { !force && now - it.first < ttlMs }?.let { return it.second }
        return synchronized(this) {
            cache?.takeIf { !force && clock() - it.first < ttlMs }?.second ?: compute().also { cache = clock() to it }
        }
    }

    /** The saved executable for [id] when it is still a valid one, else null (the PATH lookup then applies). */
    fun overrideOf(id: String): String? = savedOverride(id)?.takeIf { RcAgents.validBinary(it) }

    /** The installed binary for [id], or null. Not cached: callers validate a launch against the live PATH. */
    fun binaryOf(id: String): String? = overrideOf(id) ?: RcAgents.which(id, path())

    private fun savedOverride(id: String): String? = runCatching {
        (JSON.parseToJsonElement(overridesFile.readText()) as? JsonObject)?.get(id)?.let { (it as? JsonPrimitive)?.contentOrNull }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * Saves ([path] valid) or clears ([path] null/blank) the executable for [id]. Returns null on success, else a short
     * message. Only the path text is stored; the file is never opened or read.
     */
    fun setOverride(id: String, path: String?): String? {
        if (SPECS.none { it.id == id }) return "unknown agent"
        val p = path?.trim()?.takeIf { it.isNotEmpty() }
        if (p != null && !RcAgents.validBinary(p)) return "not an executable file (use a full path)"
        synchronized(overridesLock) {
            val cur = runCatching { (JSON.parseToJsonElement(overridesFile.readText()) as? JsonObject) }.getOrNull() ?: JsonObject(emptyMap())
            val next = cur.toMutableMap().apply { if (p == null) remove(id) else put(id, JsonPrimitive(p)) }
            runCatching {
                overridesFile.parentFile?.mkdirs()
                val tmp = File(overridesFile.path + ".tmp")
                tmp.writeText(JsonObject(next).toString())
                RcAgents.ownerOnly(tmp)
                java.nio.file.Files.move(tmp.toPath(), overridesFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }.onFailure { return "could not save" }
        }
        cache = null
        return null
    }
    private val overridesLock = Any()

    /** Fresh single-agent row (used by SessionStart validation); shares nothing with the cache. */
    fun infoFor(id: String): AgentInfo? = SPECS.firstOrNull { it.id == id }?.let { probe(it, binaryOf(id), clock() + budgetMs) }

    private fun compute(): AgentCatalog {
        val deadline = clock() + budgetMs
        val futures = SPECS.map { spec -> spec to pool.submit(Callable { probe(spec, binaryOf(spec.id), deadline) }) }
        return AgentCatalog(futures.map { (spec, f) ->
            runCatching { f.get(maxOf(1, deadline - clock()), TimeUnit.MILLISECONDS) }.getOrNull()
                ?: notInstalledRow(spec)
        })
    }

    private fun notInstalledRow(spec: AgentSpec) = AgentInfo(
        spec.id, spec.displayName, installed = false, installHint = RcAgents.INSTALL_HINT[spec.id],
        installCommands = RcAgents.INSTALL_COMMANDS[spec.id].orEmpty(), signInCommand = RcAgents.SIGN_IN_COMMAND[spec.id],
        binaryOverride = savedOverride(spec.id), binaryOverridable = true,
    )

    private fun probe(spec: AgentSpec, bin: String?, deadline: Long): AgentInfo {
        if (bin == null) return notInstalledRow(spec)
        val ver = pool.submit(Callable { version(bin) })
        val login = pool.submit(Callable { runCatching { spec.login(this, bin) }.getOrDefault(null to null) })
        val left = { maxOf(1, deadline - clock()) }
        val v = runCatching { ver.get(left(), TimeUnit.MILLISECONDS) }.getOrNull()
        val (ok, account) = runCatching { login.get(left(), TimeUnit.MILLISECONDS) }.getOrDefault(null to null)
        val models = runCatching { spec.models(this) }.getOrDefault(emptyList())
        val def = runCatching { spec.defaultModel(this) }.getOrNull()
        return AgentInfo(spec.id, spec.displayName, installed = true, version = v, loggedIn = ok, account = account,
            models = models, defaultModel = def?.takeIf { it in models },
            installCommands = RcAgents.INSTALL_COMMANDS[spec.id].orEmpty(), signInCommand = RcAgents.SIGN_IN_COMMAND[spec.id],
            binaryPath = bin, binaryOverride = savedOverride(spec.id), binaryOverridable = true)
    }

    private fun version(bin: String): String? {
        val r = run(listOf(bin, "--version"), 2_000) ?: return null
        if (r.code != 0) return null
        return VERSION_RE.find(r.out.lineSequence().firstOrNull { it.isNotBlank() } ?: return null)?.value
    }

    internal fun cmd(argv: List<String>, timeoutMs: Long = 2_000): CmdResult? = run(argv, timeoutMs)
    internal fun envSet(name: String) = envHas(name)
    internal fun exists(rel: String) = File(home, rel).isFile
    internal fun agyModelIds() = agyModels()

    companion object {
        private val VERSION_RE = Regex("""\d+\.\d+(\.\d+)?[\w.+-]*""")
        private val JSON = Json { ignoreUnknownKeys = true; isLenient = true }

        internal val SPECS: List<AgentSpec> = listOf(
            AgentSpec("claude", "Claude Code",
                models = { ClaudeModelService.CLAUDE_MODEL_ALIASES },
                defaultModel = { it.claudeDefault() },
                login = { s, bin -> s.claudeLogin(bin) }),
            AgentSpec("codex", "Codex",
                models = { s -> (listOfNotNull(CodexDefaultModel.resolve(File(s.home, ".codex/config.toml").toPath())) + CODEX_MODEL_IDS).distinct() },
                defaultModel = { s -> CodexDefaultModel.resolve(File(s.home, ".codex/config.toml").toPath()) ?: CODEX_MODEL_IDS.firstOrNull() },
                login = { s, bin -> s.codexLogin(bin) }),
            AgentSpec("agy", "Antigravity",
                models = { it.agyModelIds() },
                defaultModel = { null },
                // best effort: the OAuth token file exists after `agy` sign-in; absence proves nothing, so null
                login = { s, _ -> if (s.exists(".gemini/antigravity-cli/antigravity-oauth-token")) true to "Google account" else null to null }),
            AgentSpec("grok", "Grok",
                models = { emptyList() },
                defaultModel = { null },
                // `grok about` could print the account, but the CLI keeps its login in ~/.grok/auth.json: existence only
                login = { s, _ ->
                    when {
                        s.exists(".grok/auth.json") -> true to "signed in"
                        s.envSet("GROK_API_KEY") || s.envSet("XAI_API_KEY") -> true to "API key"
                        else -> false to null
                    }
                }),
        )

        private fun AgentCatalogService.claudeDefault(): String? =
            runCatching { dev.ccpocket.daemon.claude.ClaudeDefaultModel.resolve(home, null, home = File(home)) }.getOrNull()

        /** Only a known plan name is echoed; anything else (raw/untrusted value) becomes "signed in". */
        internal fun planLabel(raw: String?): String? = when (raw?.trim()?.lowercase()) {
            "pro" -> "Pro"; "max" -> "Max"; "team" -> "Team"; "enterprise" -> "Enterprise"
            else -> null
        }

        private fun AgentCatalogService.claudeLogin(bin: String): Pair<Boolean?, String?> {
            val r = cmd(listOf(bin, "auth", "status"))
            if (r != null && r.code == 0) {
                val o = runCatching { JSON.parseToJsonElement(r.out.trim()) as? JsonObject }.getOrNull()
                if (o != null) {
                    val ok = (o["loggedIn"] as? JsonPrimitive)?.booleanOrNull
                    val sub = (o["subscriptionType"] as? JsonPrimitive)?.contentOrNull
                    val account = when {
                        ok != true -> null
                        planLabel(sub) != null -> "Claude ${planLabel(sub)} subscription"
                        else -> "signed in"
                    }
                    if (ok != null) return ok to account
                }
            }
            // older CLI without `auth status`: the credentials file existing means signed in
            return if (exists(".claude/.credentials.json")) true to "signed in" else null to null
        }

        private fun AgentCatalogService.codexLogin(bin: String): Pair<Boolean?, String?> {
            val r = cmd(listOf(bin, "login", "status"))
            if (r != null) {
                if (r.code == 0) {
                    val t = r.out.lowercase()
                    return true to when { "chatgpt" in t -> "ChatGPT account"; "api key" in t -> "API key"; else -> "signed in" }
                }
                if (r.code != 124 && r.code != 127 && "not logged" in r.out.lowercase()) return false to null
            }
            return if (exists(".codex/auth.json")) true to "signed in" else null to null
        }

        fun runCmd(argv: List<String>, timeoutMs: Long): CmdResult? = runCatching {
            val p = ProcessBuilder(argv).redirectErrorStream(true).start()
            p.outputStream.close()
            val reader = java.util.concurrent.CompletableFuture.supplyAsync { dev.ccpocket.daemon.util.readBounded(p.inputStream, 1_000_000) }
            if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) { p.destroyForcibly(); return CmdResult(124, "") }
            CmdResult(p.exitValue(), runCatching { reader.get(500, TimeUnit.MILLISECONDS) }.getOrDefault(""))
        }.getOrNull()
    }
}
