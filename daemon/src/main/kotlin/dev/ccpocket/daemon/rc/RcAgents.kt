package dev.ccpocket.daemon.rc

import dev.ccpocket.daemon.tmux.PaneParser
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * "RC agents" (remote-control agents): one coding agent per systemd USER unit, running inside its own tmux
 * server, with ONE pinned conversation that is resumed after every restart or reboot. The daemon lists every
 * tmux socket of the user, so a session started here shows up in the app without any further wiring.
 *
 * Everything that decides what is written or run is a pure function in this file, so tests can assert it
 * without touching systemd or tmux.
 */
@Serializable
data class RcAgentConfig(
    val name: String,
    val agent: String,
    val dir: String,
    val socket: String,
    val session: String,
    /** Pinned conversation id; null until it is known (codex/agy learn it after the first start). */
    val sessionId: String? = null,
    /** True once the pinned conversation really exists, so the next start resumes instead of creating. */
    val started: Boolean = false,
    /** Model flag value passed on every start (V77 Remote 0.4 SessionStart); null = the agent's own default. */
    val model: String? = null,
    val version: Int = 1,
)

/** One command execution; the seam tests replace so nothing real runs. */
fun interface RcExec {
    fun run(argv: List<String>): RcExecResult
}

data class RcExecResult(val code: Int, val out: String) {
    val ok get() = code == 0
}

object SystemExec : RcExec {
    /** Interruptible: cancelling the calling thread destroys the child process (no orphan keeps running). */
    override fun run(argv: List<String>): RcExecResult {
        val p = try { ProcessBuilder(argv).redirectErrorStream(true).start() } catch (e: Exception) { return RcExecResult(127, e.message ?: "") }
        try {
            p.outputStream.close()
            val reader = java.util.concurrent.CompletableFuture.supplyAsync { runCatching { dev.ccpocket.daemon.util.readBounded(p.inputStream, 1_000_000) }.getOrDefault("") }
            if (!p.waitFor(20, TimeUnit.SECONDS)) { p.destroyForcibly(); return RcExecResult(124, reader.getNow("")) }
            return RcExecResult(p.exitValue(), reader.get(2, TimeUnit.SECONDS))
        } catch (e: InterruptedException) {
            // Do not return a result: the caller would keep running kill/disable on this same interrupted
            // thread, and waitFor would die immediately. The flag stays set so the caller can roll back elsewhere.
            p.destroyForcibly()
            Thread.currentThread().interrupt()
            throw e
        } catch (e: Exception) {
            p.destroyForcibly()
            return RcExecResult(127, e.message ?: "")
        }
    }
}

/** The pieces of the environment the manager reads; tests point them at a temp dir. */
data class RcEnv(
    val home: String = System.getProperty("user.home"),
    val configHome: String = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config"),
    val path: String = System.getenv("PATH") ?: "",
    val exec: RcExec = SystemExec,
    /** Owner-saved executable per agent id (provider onboarding); null = look it up on [path]. */
    val binaryOverride: (String) -> String? = { null },
) {
    val agentsDir: File get() = File(configHome, "v77-remote/agents")
    val unitDir: File get() = File(configHome, "systemd/user")
}

object RcAgents {
    /** Same shapes SessionLauncher enforces; repeated at the API so no caller can skip them (audit L2). */
    val MODEL_RE = Regex("[A-Za-z0-9][A-Za-z0-9._:/\\[\\]-]{0,127}")
    val ID_RE = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")

    /** Owner-only permissions for the generated files: the config names folders and conversation ids (audit L2). */
    fun ownerOnly(f: File, executable: Boolean = false) {
        runCatching {
            java.nio.file.Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString(if (executable) "rwx------" else "rw-------"))
        }
    }

    /** Supported agents, in the order the wizard lists them. */
    val SUPPORTED = listOf("claude", "codex", "agy", "grok")

    val INSTALL_HINT = mapOf(
        "claude" to "install Claude Code: https://claude.com/claude-code",
        "codex" to "install the Codex CLI: npm install -g @openai/codex",
        "agy" to "install the Antigravity CLI: https://antigravity.google/docs/getting-started",
        "grok" to "install the Grok Build CLI: https://x.ai/cli",
    )

    /** Copyable install commands per agent (provider onboarding). Only commands that are documented by the vendor. */
    val INSTALL_COMMANDS: Map<String, List<dev.ccpocket.protocol.AgentInstallOption>> = mapOf(
        "claude" to listOf(
            dev.ccpocket.protocol.AgentInstallOption("Official script", "curl -fsSL https://claude.ai/install.sh | bash"),
            dev.ccpocket.protocol.AgentInstallOption("npm", "npm install -g @anthropic-ai/claude-code"),
            dev.ccpocket.protocol.AgentInstallOption("Arch (AUR)", "yay -S claude-code"),
        ),
        "codex" to listOf(
            dev.ccpocket.protocol.AgentInstallOption("npm", "npm install -g @openai/codex"),
        ),
        "agy" to listOf(
            dev.ccpocket.protocol.AgentInstallOption("Official page", "https://antigravity.google/docs/getting-started"),
        ),
        "grok" to listOf(
            dev.ccpocket.protocol.AgentInstallOption("Official page", "https://x.ai/cli"),
        ),
    )

    /** What to run in a terminal on the computer to sign in. Never contains a secret. */
    val SIGN_IN_COMMAND = mapOf(
        "claude" to "claude auth login",
        "codex" to "codex login",
        "agy" to "agy login",
        "grok" to "grok login",
    )

    /**
     * True when [path] may be launched: absolute, no control or shell-special characters, an existing executable
     * file, and not a versioned path (the auto-updater deletes those). The one check every launch path shares.
     */
    fun validBinary(path: String): Boolean {
        // ':' would inject extra entries into the PATH baked into the unit / wrapper
        if (path.isEmpty() || path.length > 4096 || !safeDir(path) || path.contains(':') || path.contains("/versions/")) return false
        val f = File(path)
        if (!(f.isAbsolute && f.isFile && f.canExecute())) return false
        // judge what would really run: a symlink into a versioned dir (auto-updater) or sitting in a directory any
        // user can write to is not a stable, trusted binary
        val real = runCatching { f.toPath().toRealPath() }.getOrNull() ?: return false
        val rs = real.toString()
        if (rs.contains(':') || rs.contains("/versions/") || !safeDir(rs)) return false
        val perms = runCatching { java.nio.file.Files.getPosixFilePermissions(real.parent) }.getOrNull() ?: return false
        if (java.nio.file.attribute.PosixFilePermission.OTHERS_WRITE in perms) return false
        return true
    }

    /** Most live RC agents the daemon will hold; further phone-driven starts are refused. */
    const val MAX_AGENTS = 16

    private val NAME_RE = Regex("[a-z0-9][a-z0-9_-]{0,31}")
    /** Folder characters allowed for an agent's working dir: no quotes, `$`, backtick, backslash, `%`, `;`, control chars. */
    private val SAFE_DIR_RE = Regex("[\\p{L}\\p{N} ._/@+=,:~#-]+")
    fun safeDir(d: String) = d.isNotEmpty() && SAFE_DIR_RE.matches(d)

    /** Rejects newline / control characters (they would start a new unit directive). */
    fun unitSafe(s: String): String {
        require(s.none { it.isISOControl() }) { "control character in unit value" }
        return s
    }
    fun validName(n: String) = NAME_RE.matches(n)

    val JSON = Json { prettyPrint = true; prettyPrintIndent = "  "; encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = true }

    /** Absolute path of [bin] on [path], or null. Versioned paths are refused (the auto-updater deletes them). */
    fun which(bin: String, path: String): String? =
        path.split(':').filter { it.isNotBlank() && File(it).isAbsolute }.map { File(it, bin) }
            .firstOrNull { it.isFile && it.canExecute() }?.path?.takeIf { !it.contains("/versions/") }

    fun detect(path: String): Map<String, String?> = SUPPORTED.associateWith { which(it, path) }

    /** `claude` / `agy` keep the socket names the daemon already labels; everything else gets `v77-<name>`. */
    fun socketFor(name: String, agent: String): String =
        if (name == agent && (agent == "claude" || agent == "agy")) agent else "v77-$name"

    fun newConfig(name: String, agent: String, dir: String) =
        RcAgentConfig(name = name, agent = agent, dir = dir, socket = socketFor(name, agent), session = name)

    fun unitName(name: String) = "v77-rc-$name.service"

    /** Claude and grok accept a caller-chosen id on the first start; codex and agy only reveal theirs afterwards. */
    fun pinsUpfront(agent: String) = agent == "claude" || agent == "grok"

    fun newUuid(): String = UUID.randomUUID().toString()

    /** Command line that starts a BRAND NEW conversation. [id] is only used by agents that accept one. */
    fun newArgv(agent: String, bin: String, id: String, name: String, model: String? = null): List<String> = (when (agent) {
        "claude" -> listOf(bin) + modelFlags(agent, model) + listOf("--session-id", id, "--remote-control", name)
        "grok" -> listOf(bin) + modelFlags(agent, model) + listOf("--session-id", id)
        else -> listOf(bin) + modelFlags(agent, model) // codex, agy: plain start; the id is discovered afterwards
    })

    /** The per-agent model flag (all four CLIs take it before any subcommand); empty when no model was asked for. */
    fun modelFlags(agent: String, model: String?): List<String> = when {
        model.isNullOrBlank() -> emptyList()
        agent == "codex" || agent == "grok" -> listOf("-m", model)
        else -> listOf("--model", model)
    }

    /** Command line that resumes the pinned conversation [id]. */
    fun resumeArgv(agent: String, bin: String, id: String, name: String, model: String? = null): List<String> {
        val m = modelFlags(agent, model)
        return when (agent) {
            "claude" -> listOf(bin) + m + listOf("--resume", id, "--remote-control", name)
            "codex" -> listOf(bin) + m + listOf("resume", id)
            "agy" -> listOf(bin) + m + listOf("--conversation", id)
            "grok" -> listOf(bin) + m + listOf("--resume", id)
            else -> error("unsupported agent $agent")
        }
    }

    /** Used only when the id could not be learned: newest conversation for this working folder (codex) / overall (agy). */
    fun fallbackArgv(agent: String, bin: String, model: String? = null): List<String> {
        val m = modelFlags(agent, model)
        return when (agent) {
            "codex" -> listOf(bin) + m + listOf("resume", "--last")
            else -> listOf(bin) + m + listOf("--continue")
        }
    }

    private fun shq(s: String) = "'" + s.replace("'", "'\\''") + "'"

    /** Shell words for an argv; the literal [ID] token becomes the run-time variable. */
    private fun words(argv: List<String>, id: String = "{ID}") =
        argv.joinToString(" ") { if (it == id) "\"\$id\"" else shq(it) }

    private fun discoverBody(agent: String): String = when (agent) {
        // newest rollout file created since the first start whose session_meta cwd is this folder
        "codex" -> """
  local root="${'$'}{CODEX_HOME:-${'$'}HOME/.codex}/sessions" f
  [ -d "${'$'}root" ] || return 1
  while IFS= read -r f; do
    if head -n1 "${'$'}f" 2>/dev/null | grep -Fq "\"cwd\":\"${'$'}DIR\""; then
      id=${'$'}(basename "${'$'}f" .jsonl | sed -E 's/.*-([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})${'$'}/\1/')
      [ -n "${'$'}id" ] && return 0
    fi
  done < <(find "${'$'}root" -name 'rollout-*.jsonl' -newer "${'$'}T0" -printf '%T@ %p\n' 2>/dev/null | sort -rn | cut -d' ' -f2-)
  id=""; return 1"""
        // newest conversation db written since the first start
        "agy" -> """
  local root="${'$'}{AGY_HOME:-${'$'}HOME/.gemini/antigravity-cli}/conversations" f
  [ -d "${'$'}root" ] || return 1
  f=${'$'}(find "${'$'}root" -name '*.db' -newer "${'$'}T0" -printf '%T@ %p\n' 2>/dev/null | sort -rn | head -n1 | cut -d' ' -f2-)
  [ -n "${'$'}f" ] || return 1
  id=${'$'}(basename "${'$'}f" .db); return 0"""
        else -> "  return 1"
    }

    /** The bash script the unit's tmux session runs. Holds NO secrets; all mutable state is in [cfgPath]. */
    fun renderWrapper(cfg: RcAgentConfig, bin: String, cfgPath: String, pathEnv: String, home: String): String {
        val a = cfg.agent
        val newW = words(newArgv(a, bin, "{ID}", cfg.name, cfg.model))
        val resW = words(resumeArgv(a, bin, "{ID}", cfg.name, cfg.model))
        val fbW = words(fallbackArgv(a, bin, cfg.model))
        val upfront = pinsUpfront(a)
        val hasConv = if (a == "claude")
            """compgen -G "${'$'}{CLAUDE_CONFIG_DIR:-${'$'}HOME/.claude}/projects/*/${'$'}id.jsonl" >/dev/null"""
        else """[ "${'$'}started" = true ]"""
        val decide = if (upfront) """
if [ -z "${'$'}id" ]; then id=${'$'}(cat /proc/sys/kernel/random/uuid); set_str sessionId "${'$'}id"; log "pinned new conversation ${'$'}id"; fi
if has_conv; then log "resume ${'$'}id"; ARGV=($resW); else log "new ${'$'}id"; ARGV=($newW); fi""" else """
if [ "${'$'}started" = true ]; then
  [ -z "${'$'}id" ] && discover && set_str sessionId "${'$'}id"
  if [ -n "${'$'}id" ]; then log "resume ${'$'}id"; ARGV=($resW); else log "no id known, fallback"; ARGV=($fbW); fi
else
  : > "${'$'}T0"; log "new conversation"; ARGV=($newW)
fi"""
        val failReset = if (upfront) """set_str sessionId ""; set_raw started false""" else """set_raw sessionId null; set_raw started false"""
        return """#!/usr/bin/env bash
# V77 Remote RC agent "${cfg.name}" (${cfg.agent}). Generated by `v77-remote agent add`; edit the JSON, not this file.
set -u
export PATH=${shq(pathEnv)}
CFG=${shq(cfgPath)}
DIR=${shq(cfg.dir)}
T0="${'$'}{CFG%.json}.t0"
LOG="${'$'}{CFG%.json}.log"
log() { printf '%s %s\n' "${'$'}(date '+%F %T')" "${'$'}*" >> "${'$'}LOG"; }
get() { sed -n "s/^ *\"${'$'}1\": *\"\{0,1\}\([^\",]*\)\"\{0,1\},${'$'}/\1/p" "${'$'}CFG" | head -n1; }
set_raw() { sed -i "s/^\( *\"${'$'}1\": *\).*,${'$'}/\1${'$'}2,/" "${'$'}CFG"; }
set_str() { case "${'$'}2" in *[!A-Za-z0-9._-]*) log "refusing odd value for ${'$'}1"; return 1;; esac; if [ -n "${'$'}2" ]; then set_raw "${'$'}1" "\"${'$'}2\""; else set_raw "${'$'}1" null; fi; }
discover() {${discoverBody(a)}
}
has_conv() { $hasConv; }
# Re-resolve at exec time. The canonical check above can lose a race with a symlink planted at DIR;
# cd -P lands on the physical directory, and the home prefix is checked before the agent runs.
cd -P "${'$'}DIR" || { log "folder missing: ${'$'}DIR"; sleep 30; exit 1; }
case "${'$'}(pwd -P)" in
  ${shq(home)}|${shq(home)}/*) ;;
  *) log "folder is not under home: ${'$'}(pwd -P)"; sleep 30; exit 1;;
esac
id=${'$'}(get sessionId); [ "${'$'}id" = null ] && id=""
started=${'$'}(get started)
$decide
( sleep "${'$'}{V77_RC_PIN_DELAY:-20}"; if kill -0 ${'$'}${'$'} 2>/dev/null; then
    started=true; set_raw started true
    if [ -z "${'$'}(get sessionId | tr -d '\n')" ] || [ "${'$'}(get sessionId)" = null ]; then discover && set_str sessionId "${'$'}id" && log "pinned ${'$'}id"; fi
  fi ) &
t0=${'$'}(date +%s)
"${'$'}{ARGV[@]}"; rc=${'$'}?
dt=${'$'}(( ${'$'}(date +%s) - t0 ))
log "exit ${'$'}rc after ${'$'}{dt}s"
FAILS="${'$'}{CFG%.json}.fails"
if [ "${'$'}rc" -ne 0 ] && [ "${'$'}dt" -lt 60 ]; then
  n=${'$'}(( ${'$'}(cat "${'$'}FAILS" 2>/dev/null || echo 0) + 1 )); echo "${'$'}n" > "${'$'}FAILS"
  if [ "${'$'}n" -ge 3 ]; then
    log "3 quick failures: dropping pinned conversation ${'$'}id, the next start opens a new one"
    echo "${'$'}(date '+%F %T') ${'$'}id" >> "${'$'}{CFG%.json}.old"
    $failReset; echo 0 > "${'$'}FAILS"
  fi
  sleep 5
else
  echo 0 > "${'$'}FAILS"
fi
exit "${'$'}rc"
"""
    }

    /** systemd double-quoted word: `$` is doubled (no variable expansion), `%` doubled, newline/control chars refused. */
    private fun sdq(s: String) = "\"" + unitSafe(s).replace("\\", "\\\\").replace("\"", "\\\"").replace("%", "%%").replace("\$", "\$\$") + "\""

    fun renderUnit(cfg: RcAgentConfig, tmuxBin: String, wrapperPath: String, pathEnv: String): String = """[Unit]
Description=V77 Remote RC agent ${cfg.name} (${cfg.agent})
After=default.target

[Service]
Type=forking
Environment=${sdq("PATH=" + pathEnv.also { require('$' !in it) { "unsafe PATH" } })}
ExecStartPre=-${unitSafe(tmuxBin)} -L ${sdq(cfg.socket)} kill-session -t ${sdq("=" + cfg.session)}
ExecStart=${unitSafe(tmuxBin)} -L ${sdq(cfg.socket)} new-session -d -s ${sdq(cfg.session)} -x 200 -y 50 -c ${sdq(cfg.dir)} /usr/bin/env bash ${sdq(wrapperPath)}
ExecStop=-${unitSafe(tmuxBin)} -L ${sdq(cfg.socket)} kill-session -t ${sdq("=" + cfg.session)}
Restart=always
RestartSec=15

[Install]
WantedBy=default.target
"""

    /** `tmux new-session` argv used by `--no-systemd` (and printed by --dry-run). */
    fun tmuxStartArgv(cfg: RcAgentConfig, tmuxBin: String, wrapperPath: String) = listOf(
        tmuxBin, "-L", cfg.socket, "new-session", "-d", "-s", cfg.session, "-x", "200", "-y", "50", "-c", cfg.dir,
        // separate argv words: tmux execvp()s them directly (no `sh -c`), so a path with spaces/metacharacters is inert
        "/usr/bin/env", "bash", wrapperPath,
    )
}

/** Creates, starts, inspects and removes RC agents. */
class RcAgentManager(val env: RcEnv = RcEnv(), private val out: (String) -> Unit = ::println) {

    fun cfgFile(name: String) = File(env.agentsDir, "$name.json")
    fun wrapperFile(name: String) = File(env.agentsDir, "$name.sh")
    fun unitFile(name: String) = File(env.unitDir, RcAgents.unitName(name))

    fun load(name: String): RcAgentConfig? = cfgFile(name).takeIf { it.isFile }
        ?.let { runCatching { RcAgents.JSON.decodeFromString<RcAgentConfig>(it.readText()) }.getOrNull() }

    fun all(): List<RcAgentConfig> = env.agentsDir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .sortedBy { it.name }.mapNotNull { load(it.name.removeSuffix(".json")) }

    private fun tmux(): String = RcAgents.which("tmux", env.path) ?: "tmux"
    private fun sh(argv: List<String>) = env.exec.run(argv)

    /** PATH baked into the unit and wrapper: the agent's own folder first, then the usual places. */
    fun pathFor(bin: String): String =
        listOf(File(bin).parent?.takeIf { !it.contains(':') }, "${env.home}/.local/bin", "/usr/local/bin", "/usr/bin", "/bin").filterNotNull().distinct().joinToString(":")

    sealed interface Mode { object Systemd : Mode; object Foreground : Mode }

    /**
     * Writes the config, wrapper and unit, then starts it. [dryRun] prints what would happen and changes nothing.
     * Re-adding an existing name keeps its pinned conversation. Returns false when it could not be started.
     */
    fun add(agent: String, name: String, dir: String, mode: Mode = Mode.Systemd, dryRun: Boolean = false, model: String? = null, resume: String? = null): Boolean {
        if (!isLinux()) { out("Linux only for now."); return false }
        if (agent !in RcAgents.SUPPORTED) { out("unsupported agent '$agent' (supported: ${RcAgents.SUPPORTED.joinToString()})"); return false }
        if (model != null && !RcAgents.MODEL_RE.matches(model)) { out("invalid model '$model'"); return false }
        if (resume != null && !RcAgents.ID_RE.matches(resume)) { out("invalid resume id"); return false }
        if (!RcAgents.validName(name)) { out("invalid name '$name': use lowercase letters, digits, - and _ (max 32)"); return false }
        val bin = env.binaryOverride(agent)?.takeIf { RcAgents.validBinary(it) } ?: RcAgents.which(agent, env.path)
        if (bin == null) { out("$agent not found on PATH — ${RcAgents.INSTALL_HINT[agent]}"); return false }
        if (!RcAgents.safeDir(dir)) { out("working folder has unsupported characters: $dir"); return false }
        if (!File(dir).isDirectory) { out("working folder does not exist: $dir"); return false }
        val canon = File(dir).canonicalPath
        // re-checked on the FINAL canonical path (a symlink swapped in after the caller's own check must not escape home)
        val homeCanon = runCatching { File(env.home).canonicalPath }.getOrNull()
        if (homeCanon == null || !(canon == homeCanon || canon.startsWith("$homeCanon/"))) { out("working folder is not under home: $dir"); return false }
        if (!RcAgents.safeDir(canon)) { out("working folder has unsupported characters: $canon"); return false }
        val base = (load(name)?.takeIf { it.agent == agent }?.copy(dir = canon)) ?: RcAgents.newConfig(name, agent, canon)
        // an explicit resume id pins that conversation (started = true so the wrapper resumes instead of creating)
        val cfg = base.copy(model = model ?: base.model).let { c -> if (resume != null) c.copy(sessionId = resume, started = true) else c }
        val cfgWithId = if (RcAgents.pinsUpfront(agent) && cfg.sessionId == null) cfg.copy(sessionId = RcAgents.newUuid()) else cfg
        val path = pathFor(bin)
        val wrapper = RcAgents.renderWrapper(cfgWithId, bin, cfgFile(name).path, path, homeCanon)
        val unit = try { RcAgents.renderUnit(cfgWithId, tmux(), wrapperFile(name).path, path) }
        catch (e: IllegalArgumentException) { out("unsafe value for the unit file: ${e.message}"); return false }
        val json = RcAgents.JSON.encodeToString(RcAgentConfig.serializer(), cfgWithId)

        if (dryRun) {
            out("[dry-run] nothing is written or started.")
            out("[dry-run] config  ${cfgFile(name)}:\n$json")
            out("[dry-run] wrapper ${wrapperFile(name)}:\n$wrapper")
            if (mode is Mode.Systemd) {
                out("[dry-run] unit    ${unitFile(name)}:\n$unit")
                out("[dry-run] would run: systemctl --user daemon-reload")
                out("[dry-run] would run: systemctl --user enable --now ${RcAgents.unitName(name)}")
            } else {
                out("[dry-run] would run: " + RcAgents.tmuxStartArgv(cfgWithId, tmux(), wrapperFile(name).path).joinToString(" "))
            }
            return true
        }

        env.agentsDir.mkdirs()
        RcAgents.ownerOnly(env.agentsDir, executable = true)
        cfgFile(name).writeText(json + "\n")
        RcAgents.ownerOnly(cfgFile(name))
        wrapperFile(name).writeText(wrapper)
        RcAgents.ownerOnly(wrapperFile(name), executable = true)
        return when (mode) {
            Mode.Foreground -> {
                if (sh(listOf(tmux(), "-L", cfgWithId.socket, "has-session", "-t", "=${cfgWithId.session}")).ok) {
                    out("$name is already running (tmux -L ${cfgWithId.socket} attach -t ${cfgWithId.session})"); true
                } else {
                    val r = sh(RcAgents.tmuxStartArgv(cfgWithId, tmux(), wrapperFile(name).path))
                    if (r.ok) { out("started $name in tmux (socket ${cfgWithId.socket}, no systemd — it will not survive a reboot)"); true }
                    else { out("could not start tmux session: ${r.out.trim()}"); false }
                }
            }
            Mode.Systemd -> {
                env.unitDir.mkdirs()
                unitFile(name).writeText(unit)
                RcAgents.ownerOnly(unitFile(name))
                val r1 = sh(listOf("systemctl", "--user", "daemon-reload"))
                val r2 = sh(listOf("systemctl", "--user", "enable", "--now", RcAgents.unitName(name)))
                if (r1.ok && r2.ok) { out("started ${RcAgents.unitName(name)} (tmux -L ${cfgWithId.socket} attach -t ${cfgWithId.session})"); true }
                else { out("systemd could not start it: ${(if (!r1.ok) r1 else r2).out.trim()}\n  unit written to ${unitFile(name)}; try: systemctl --user enable --now ${RcAgents.unitName(name)}"); false }
            }
        }
    }

    fun remove(name: String): Boolean {
        val cfg = load(name)
        if (cfg == null && !unitFile(name).exists()) { out("no RC agent named '$name'"); return false }
        if (unitFile(name).exists()) {
            sh(listOf("systemctl", "--user", "disable", "--now", RcAgents.unitName(name)))
            unitFile(name).delete()
            sh(listOf("systemctl", "--user", "daemon-reload"))
        }
        if (cfg != null) sh(listOf(tmux(), "-L", cfg.socket, "kill-session", "-t", "=${cfg.session}"))
        env.agentsDir.listFiles { f -> f.name == "$name.sh" || f.name.startsWith("$name.") }.orEmpty().forEach { it.delete() }
        out("removed '$name' (the agent's own conversation history is untouched)")
        return true
    }

    data class Status(
        val cfg: RcAgentConfig,
        val running: Boolean,
        val systemd: String?,
        val dialog: String?,
    )

    fun status(cfg: RcAgentConfig): Status {
        val t = tmux()
        val running = sh(listOf(t, "-L", cfg.socket, "has-session", "-t", "=${cfg.session}")).ok
        val sd = if (unitFile(cfg.name).exists()) sh(listOf("systemctl", "--user", "is-active", RcAgents.unitName(cfg.name))).out.trim().ifEmpty { null } else null
        val dialog = if (running) {
            val screen = sh(listOf(t, "-L", cfg.socket, "capture-pane", "-p", "-t", "=${cfg.session}:")).out
            PaneParser.findDialog(screen.lines())?.let { d -> d.title ?: d.lines.firstOrNull { it.isNotBlank() }?.trim() ?: "a question" }
        } else null
        return Status(cfg, running, sd, dialog)
    }

    fun printList() {
        val all = all()
        if (all.isEmpty()) { out("no RC agents yet — add one:  v77-remote agent add claude"); return }
        all.forEach { c ->
            out("${c.name.padEnd(14)} ${c.agent.padEnd(7)} ${c.dir}  [tmux -L ${c.socket}]  conversation: ${c.sessionId ?: "(learned after first start)"}")
        }
    }

    /** Returns true when every agent is running without a waiting dialog. */
    fun printStatus(): Boolean {
        val all = all()
        if (all.isEmpty()) { out("no RC agents yet — add one:  v77-remote agent add claude"); return true }
        var healthy = true
        all.forEach { c ->
            val s = status(c)
            val state = if (s.running) "running" else "stopped"
            out("${c.name.padEnd(14)} ${c.agent.padEnd(7)} $state${s.systemd?.let { " (systemd: $it)" } ?: ""}  ${c.dir}")
            if (!s.running) { healthy = false; out("    start it:  systemctl --user start ${RcAgents.unitName(c.name)}   (or re-run: v77-remote agent add ${c.agent} --name ${c.name} --dir ${c.dir})") }
            s.dialog?.let { healthy = false; out("    ! a dialog is waiting on screen: $it\n      answer it from the app, or: tmux -L ${c.socket} attach -t ${c.session}") }
        }
        return healthy
    }

    companion object {
        fun isLinux() = System.getProperty("os.name").lowercase().let { !it.contains("mac") && !it.contains("win") }
    }
}
