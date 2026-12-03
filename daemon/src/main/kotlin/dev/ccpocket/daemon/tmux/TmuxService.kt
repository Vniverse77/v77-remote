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
                "#{session_name}\t#{session_attached}\t#{pane_current_path}")) ?: return@flatMap emptyList()
            out.lines().filter { it.isNotBlank() }.map { line ->
                val p = line.split('\t')
                val session = p[0]
                TmuxSession(
                    id = "$name:$session",
                    label = labelOf(name, session),
                    socket = name,
                    session = session,
                    agent = agentOf(name),
                    attached = (p.getOrNull(1)?.toIntOrNull() ?: 0) > 0,
                    cwd = p.getOrNull(2)?.takeIf { it.isNotBlank() },
                )
            }
        }
    }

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
        val base = listOf(tmux, "-S", target.first, "send-keys", "-t", target.second)
        req.key?.let { key ->
            if (key !in TMUX_KEYS) return@withContext "key not allowed: $key"
            run(base + key) ?: return@withContext "send-keys failed"
        }
        req.text?.takeIf { it.isNotEmpty() }?.let { text ->
            if (text.length > MAX_TEXT) return@withContext "text too long"
            run(base + listOf("-l", "--", text)) ?: return@withContext "send-keys failed"
        }
        if (req.enter) run(base + "Enter") ?: return@withContext "send-keys failed"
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
