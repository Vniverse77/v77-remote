package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.rc.RcAgentConfig
import dev.ccpocket.daemon.rc.RcAgents
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Resume guard (phase 3B): which process or RC agent already holds a conversation. A conversation held by a live
 * process must never be resumed a second time (two writers on one transcript). Three sources, all read-only:
 *  1. running `claude` / `codex` / `agy` / `grok` processes started with `--resume <id>`, `--resume=<id>`, `-r <id>`,
 *     `--session-id <id>` (Claude) or `resume <id>` (Codex), found from the process argument vectors;
 *  2. a tmux RC agent whose config (`~/.config/v77-remote/agents/<name>.json`) PINS that id: the agent resumes it
 *     after every restart, so it holds the thread even between two runs;
 *  3. a conversation this daemon itself drives ([ownLive]).
 * The answer is the display name of the holder (the RC agent's name, or `claude process <pid>`), never a path.
 */
class ThreadHolders(
    private val agentsDir: () -> File = { dev.ccpocket.daemon.rc.RcEnv().agentsDir },
    private val processes: () -> List<Proc> = ::systemProcesses,
    private val ownLive: (String) -> Boolean = { false },
    private val maxConfigs: Int = 64,
    private val maxConfigBytes: Long = 64 * 1024,
    private val selfPid: Long = ProcessHandle.current().pid(),
) {
    /** One process as the probe sees it: its pid, executable path and argument vector. */
    data class Proc(val pid: Long, val command: String, val args: List<String>)

    /** One frozen view of the machine; cheap to ask for many threads (a list call asks for up to 100). */
    inner class Snapshot internal constructor(private val procs: List<Proc>, private val pins: Map<String, String>) {
        /** Display name of what holds [id] for [agent], or null when it is free. */
        fun heldBy(agent: String, id: String): String? {
            pins["$agent:$id"]?.let { return it }
            procs.firstOrNull { it.pid != selfPid && matches(agent, id, it) }?.let { return "$agent process ${it.pid}" }
            if (ownLive(id)) return "V77 session"
            return null
        }
    }

    /** Name of the RC agent (one this daemon manages) that pins [id] for [agent], or null. */
    fun pinnedAgent(agent: String, id: String): String? = readPins()["$agent:$id"]

    fun snapshot(): Snapshot = Snapshot(runCatching { processes() }.getOrDefault(emptyList()), readPins())

    /** Convenience for one-off checks (the start guard). */
    fun heldBy(agent: String, id: String): String? = snapshot().heldBy(agent, id)

    private fun readPins(): Map<String, String> {
        val dir = agentsDir()
        val files = runCatching {
            Files.newDirectoryStream(dir.toPath(), "*.json").use { s -> s.asSequence().take(maxConfigs).toList() }
        }.getOrDefault(emptyList())
        val out = HashMap<String, String>()
        for (f in files) {
            val cfg = runCatching {
                if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) || Files.size(f) > maxConfigBytes) return@runCatching null
                RcAgents.JSON.decodeFromString(RcAgentConfig.serializer(), Files.readString(f))
            }.getOrNull() ?: continue
            val id = cfg.sessionId ?: continue
            if (RcAgents.validName(cfg.name)) out.putIfAbsent("${cfg.agent}:$id", cfg.name)
        }
        return out
    }

    companion object {
        /** Does [p] run [agent] on conversation [id]? Exact argv tokens only: an id inside a longer word never matches. */
        internal fun matches(agent: String, id: String, p: Proc): Boolean {
            val argv = (listOf(p.command) + p.args)
            // path SEGMENTS, so `.../share/claude/versions/2.1.5` (the native binary) and `node .../bin/claude` both count
            val isAgent = argv.take(3).any { a -> a.replace('\\', '/').lowercase().split('/').any { it == agent || it == "$agent.exe" } }
            if (!isAgent) return false
            for ((i, a) in p.args.withIndex()) {
                val next = p.args.getOrNull(i + 1)
                when (agent) {
                    "claude" -> {
                        if ((a == "--resume" || a == "-r" || a == "--session-id") && next == id) return true
                        if (a == "--resume=$id" || a == "--session-id=$id") return true
                    }
                    // flags may sit between `resume` and the id (`codex resume -m model <id>`)
                    "codex" -> if (a == "resume" && p.args.drop(i + 1).any { it == id }) return true
                    "agy" -> if ((a == "--conversation" && next == id) || a == "--conversation=$id") return true
                    "grok" -> {
                        if ((a == "--resume" || a == "--session-id") && next == id) return true
                        if (a == "--resume=$id" || a == "--session-id=$id") return true
                    }
                }
            }
            return false
        }

        /** Every process whose command or argv names claude/codex, from the JVM's process table (no shell, no lsof). */
        fun systemProcesses(): List<Proc> = ProcessHandle.allProcesses().toList().asSequence().mapNotNull { h ->
            val info = h.info()
            val cmd = info.command().orElse("")
            val args = info.arguments().map { it.toList() }.orElse(emptyList())
            if (!(cmd.contains("claude") || cmd.contains("codex") || cmd.contains("agy") || cmd.contains("grok") || cmd.endsWith("/node") || args.any { it.contains("claude") || it.contains("codex") || it.contains("agy") || it.contains("grok") })) return@mapNotNull null
            Proc(h.pid(), cmd, args)
        }.take(4000).toList()
    }
}
