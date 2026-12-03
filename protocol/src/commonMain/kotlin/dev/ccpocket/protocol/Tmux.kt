package dev.ccpocket.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ── tmux attach (V77) ──────────────────────────────────────────────────────────────────────────────
//
// The always-on agent sessions on a machine (claude-rc in `tmux -L claude`, agy-rc in `tmux -L agy`) are not
// daemon conversations: they are terminal programs inside tmux. The phone mirrors them as a screen (a
// `capture-pane` snapshot it polls while the view is open) and types into them (`send-keys`). Every key is
// one the user typed or tapped; the daemon never sends input on its own (agy's human-only rule holds).
// Owner only: a bridge/guest credential gets no reply. An older daemon drops these frames, so a client
// shows the section only after a [TmuxSessions] reply arrives.

/** phone -> daemon: list the tmux sessions on this computer. Reply: one [TmuxSessions]. */
@Serializable
@SerialName("pocket/tmux.list")
data object ListTmuxSessions : ToDaemon

/** One tmux session. [id] is `<socket>:<session>` and is the only handle the phone sends back. */
@Serializable
data class TmuxSession(
    val id: String,
    val label: String,
    val socket: String,
    val session: String,
    /** `claude`, `agy` or null when the socket is not a known agent session. */
    val agent: String? = null,
    /** Another terminal is attached to it right now. */
    val attached: Boolean = false,
    val cwd: String? = null,
    /** The agent conversation this pane hosts (claude `--resume`/`--session-id`, agy `--conversation`), read from
     *  the live process on every list, or null when it cannot be told. The phone opens it as a normal chat. */
    val sessionId: String? = null,
    /** The hosting agent process's working directory (what OpenSession needs next to [sessionId]). */
    val workdir: String? = null,
)

/** daemon -> phone: reply to [ListTmuxSessions]. */
@Serializable
@SerialName("pocket/tmux.sessions")
data class TmuxSessions(val items: List<TmuxSession> = emptyList()) : ToPhone

/** phone -> daemon: read the visible screen plus [history] lines of scrollback. Reply: one [TmuxScreen]. */
@Serializable
@SerialName("pocket/tmux.read")
data class ReadTmux(val id: String, val history: Int = 200) : ToDaemon

/** daemon -> phone: plain-text snapshot of the pane (no escape codes). [error] set when it could not be read. */
@Serializable
@SerialName("pocket/tmux.screen")
data class TmuxScreen(
    val id: String,
    val text: String = "",
    val cols: Int = 0,
    val rows: Int = 0,
    val error: String? = null,
) : ToPhone

/**
 * phone -> daemon: type into the session. [text] is sent literally; [key] is one of [TMUX_KEYS]; [enter]
 * presses Enter after the text. Reply: a fresh [TmuxScreen] shortly after.
 */
@Serializable
@SerialName("pocket/tmux.send")
data class SendTmux(
    val id: String,
    val text: String? = null,
    val key: String? = null,
    val enter: Boolean = false,
) : ToDaemon

/** The named keys a phone may send (tmux key names). Anything else is refused by the daemon. */
val TMUX_KEYS: Set<String> = setOf(
    "Enter", "Escape", "Tab", "BTab", "BSpace", "Up", "Down", "Left", "Right",
    "PageUp", "PageDown", "Home", "End", "C-c", "C-d", "C-l", "C-r", "C-o", "C-t", "M-m",
)
