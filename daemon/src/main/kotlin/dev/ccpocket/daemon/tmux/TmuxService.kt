package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.ReadTmux
import dev.ccpocket.protocol.SendTmux
import dev.ccpocket.protocol.TMUX_KEYS
import dev.ccpocket.protocol.TmuxScreen
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Mirrors the tmux sessions of the daemon's user (V77 tmux attach): lists every live tmux server socket,
 * reads a pane as plain text and types into it. Input only ever comes from a phone request; nothing here
 * sends keys on its own. A session id is re-resolved against the live list on every call, so a phone can
 * never address an arbitrary socket path.
 */
class TmuxService(
    private val tmux: String = System.getenv("V77_TMUX_BIN") ?: "tmux",
    private val socketDir: () -> Path? = ::defaultSocketDir,
) {
    suspend fun list(): List<TmuxSession> = withContext(Dispatchers.IO) { listBlocking() }

    private fun listBlocking(): List<TmuxSession> {
        val dir = socketDir() ?: return emptyList()
        val sockets = runCatching { Files.list(dir).use { s -> s.filter { !Files.isDirectory(it) }.toList() } }
            .getOrDefault(emptyList())
        return sockets.sortedBy { order(it.fileName.toString()) }.flatMap { sock ->
            val name = sock.fileName.toString()
            val out = run(listOf(tmux, "-S", sock.toString(), "list-sessions", "-F",
                "#{session_name}\t#{session_attached}\t#{pane_current_path}\t#{pane_pid}")) ?: return@flatMap emptyList()
            out.lines().filter { it.isNotBlank() }.map { line ->
                val p = line.split('\t')
                val session = p[0]
                val hosted = p.getOrNull(3)?.trim()?.toLongOrNull()?.let { agentOfPane(it) }
                TmuxSession(
                    id = "$name:$session",
                    label = labelOf(name, session),
                    socket = name,
                    session = session,
                    agent = agentOf(name),
                    attached = (p.getOrNull(1)?.toIntOrNull() ?: 0) > 0,
                    cwd = p.getOrNull(2)?.takeIf { it.isNotBlank() },
                    sessionId = hosted?.first,
                    workdir = hosted?.second,
                )
            }
        }
    }

    /** (conversation id, cwd) of the claude/agy process in the pane's process tree; null when none is found. */
    private fun agentOfPane(panePid: Long): Pair<String?, String?>? = runCatching {
        val root = ProcessHandle.of(panePid).orElse(null) ?: return null
        (sequenceOf(root) + root.descendants().toList().asSequence()).forEach { h ->
            // argv[0] from /proc: ~/.local/bin/claude is a symlink to a versioned binary, so the resolved
            // command's basename can be a version number rather than "claude"
            val argv = runCatching { Files.readAllBytes(Path.of("/proc/${h.pid()}/cmdline")).toString(Charsets.UTF_8).split(Char(0)).filter { it.isNotEmpty() } }
                .getOrDefault(emptyList())
            val name = (argv.firstOrNull() ?: h.info().command().orElse("")).substringAfterLast('/')
            if (name != "claude" && name != "agy") return@forEach
            val args = argv.drop(1)
            val cwd = runCatching { Files.readSymbolicLink(Path.of("/proc/${h.pid()}/cwd")).toString() }.getOrNull()
            return parseConversationId(args) to cwd
        }
        null
    }.getOrNull()

    suspend fun read(req: ReadTmux): TmuxScreen = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext TmuxScreen(req.id, error = "tmux session not found")
        val history = req.history.coerceIn(0, 2000)
        val text = run(listOf(tmux, "-S", target.first, "capture-pane", "-p", "-J", "-t", target.second, "-S", "-$history"))
            ?: return@withContext TmuxScreen(req.id, error = "could not read the tmux pane")
        val size = run(listOf(tmux, "-S", target.first, "display-message", "-p", "-t", target.second, "#{pane_width} #{pane_height}"))
            ?.trim()?.split(' ')
        TmuxScreen(
            id = req.id,
            text = text.trimEnd('\n', ' '),
            cols = size?.getOrNull(0)?.toIntOrNull() ?: 0,
            rows = size?.getOrNull(1)?.toIntOrNull() ?: 0,
        )
    }

    /** Types [req] into the pane. Returns an error message, or null on success. */
    suspend fun send(req: SendTmux): String? = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext "tmux session not found"
        // Exit tmux copy-mode if a desktop viewer left the pane scrolled back, otherwise send-keys is swallowed.
        if (run(listOf(tmux, "-S", target.first, "display-message", "-p", "-t", target.second, "#{pane_in_mode}"))?.trim() == "1") {
            run(listOf(tmux, "-S", target.first, "copy-mode", "-q", "-t", target.second))
        }
        val base = listOf(tmux, "-S", target.first, "send-keys", "-t", target.second)
        req.key?.let { key ->
            if (key !in TMUX_KEYS) return@withContext "key not allowed: $key"
            run(base + key) ?: return@withContext "send-keys failed"
        }
        val hasText = !req.text.isNullOrEmpty()
        req.text?.takeIf { it.isNotEmpty() }?.let { text ->
            if (text.length > MAX_TEXT) return@withContext "text too long"
            run(base + listOf("-l", "--", text)) ?: return@withContext "send-keys failed"
        }
        if (req.enter) {
            // Brief settle after literal text so TUI input/autocomplete never treats text+Enter as a paste burst.
            if (hasText) Thread.sleep(250)
            run(base + "Enter") ?: return@withContext "send-keys failed"
        }
        null
    }

    /** `<socket>:<session>` → (socket path, exact session target), only for a session that is live now. */
    private fun resolve(id: String): Pair<String, String>? {
        val live = listBlocking().firstOrNull { it.id == id } ?: return null
        val dir = socketDir() ?: return null
        return dir.resolve(live.socket).toString() to "=${live.session}:"
    }

    private fun run(cmd: List<String>): String? = runCatching {
        val p = ProcessBuilder(cmd).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
        if (p.exitValue() != 0) null else out
    }.getOrNull()

    companion object {
        const val MAX_TEXT = 8_000

        fun agentOf(socket: String): String? = when (socket) {
            "claude" -> "claude"
            "agy" -> "agy"
            else -> null
        }

        fun labelOf(socket: String, session: String): String = when (socket) {
            "claude" -> "Claude RC"
            "agy" -> "Antigravity RC"
            else -> if (socket == "default") "tmux · $session" else "tmux · $socket/$session"
        }

        private val ID_RE = Regex("[0-9A-Za-z][0-9A-Za-z_-]{7,79}")

        /** The conversation id in an agent command line: claude `--resume <id>` / `-r <id>` / `--session-id <id>`,
         *  agy `--conversation <id>` (also the `--flag=<id>` form). Null when the process was started without one. */
        fun parseConversationId(args: List<String>): String? {
            val flags = setOf("--resume", "-r", "--session-id", "--conversation")
            args.forEachIndexed { i, a ->
                val v = when {
                    a in flags -> args.getOrNull(i + 1)
                    flags.any { a.startsWith("$it=") } -> a.substringAfter('=')
                    else -> null
                }
                if (v != null && ID_RE.matches(v)) return v
            }
            return null
        }

        private fun order(socket: String) = when (socket) { "claude" -> 0; "agy" -> 1; else -> 2 }

        /** `$TMUX_TMPDIR/tmux-<uid>` (tmux's own rule; `/tmp` when unset). */
        fun defaultSocketDir(): Path? {
            val uid = runCatching {
                Files.readAllLines(Path.of("/proc/self/status")).firstOrNull { it.startsWith("Uid:") }
                    ?.split(Regex("\\s+"))?.getOrNull(1)
            }.getOrNull() ?: return null
            val base = System.getenv("TMUX_TMPDIR")?.takeIf { it.isNotBlank() } ?: "/tmp"
            return Path.of(base, "tmux-$uid").takeIf { Files.isDirectory(it) }
        }
    }
}
