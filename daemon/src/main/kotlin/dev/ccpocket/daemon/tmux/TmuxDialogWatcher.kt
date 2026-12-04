package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TmuxDialogEvent
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Turns successive session listings into dialog events: one `open` event per DISTINCT dialog, one `close` event
 * when it goes away. Pure state machine (no I/O), so the dedupe is unit-testable. Picker dialogs (model/effort)
 * are never reported: they are opened by the phone itself.
 */
class TmuxDialogTracker {
    private val seen = HashMap<String, String>() // session id -> signature of the open dialog

    fun update(sessions: List<TmuxSession>): List<TmuxDialogEvent> {
        val out = ArrayList<TmuxDialogEvent>()
        val live = HashSet<String>()
        for (s in sessions) {
            val d = s.state?.dialog?.takeIf { s.agent != null && it.kind == "selection" && it.options.isNotEmpty() } ?: continue
            live += s.id
            val sig = (d.question ?: d.title).orEmpty() + "\u0000" + d.options.joinToString("\u0001") { it.label }
            if (seen[s.id] == sig) continue
            seen[s.id] = sig
            out += event(s, open = true)
        }
        for (id in seen.keys.toList()) if (id !in live) {
            seen.remove(id)
            val gone = sessions.firstOrNull { it.id == id }
            out += if (gone != null) event(gone, open = false) else TmuxDialogEvent(id = id, label = id.substringAfter(':'), open = false)
        }
        return out
    }

    fun reset() = seen.clear()

    /** Currently open dialogs, for a fresh subscriber. */
    fun current(sessions: List<TmuxSession>): List<TmuxDialogEvent> =
        sessions.filter { it.id in seen }.map { event(it, open = true) }

    private fun event(s: TmuxSession, open: Boolean): TmuxDialogEvent {
        val d = s.state?.dialog
        return TmuxDialogEvent(
            id = s.id, label = s.label, agent = s.agent,
            title = (d?.question ?: d?.title)?.takeIf { it.isNotBlank() },
            options = if (open) d?.options.orEmpty() else emptyList(),
            open = open, sessionId = s.sessionId, workdir = s.workdir ?: s.cwd,
        )
    }
}

/**
 * Polls the agent panes (read-only `capture-pane` through [TmuxService.list]) every [intervalMs] while at least one
 * owner phone is subscribed, and pushes [TmuxDialogEvent]s to the subscribers. It never sends input.
 */
class TmuxDialogWatcher(
    private val scope: CoroutineScope,
    private val list: suspend () -> List<TmuxSession>,
    private val intervalMs: Long = 2000,
) {
    private val subscribers = ConcurrentHashMap<Any, suspend (TmuxDialogEvent) -> Unit>()
    private val tracker = TmuxDialogTracker()
    private var job: Job? = null

    @Synchronized
    fun subscribe(key: Any, deliver: suspend (TmuxDialogEvent) -> Unit) {
        val fresh = subscribers.put(key, deliver) == null
        if (job?.isActive != true) job = scope.launch { loop() }
        if (fresh) scope.launch {
            // a late subscriber learns about dialogs that are already open
            runCatching { tracker.current(list()) }.getOrDefault(emptyList()).forEach { runCatching { deliver(it) } }
        }
    }

    fun unsubscribe(key: Any) { subscribers.remove(key) }

    private suspend fun loop() {
        while (scope.isActive && subscribers.isNotEmpty()) {
            val events = runCatching { tracker.update(list()) }.getOrDefault(emptyList())
            for (e in events) for ((k, d) in subscribers) {
                runCatching { d(e) }.onFailure { subscribers.remove(k) }
            }
            delay(intervalMs)
        }
        tracker.reset()
    }
}
