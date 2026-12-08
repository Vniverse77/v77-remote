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
    /** `claude`, `agy`, `grok` or null when the socket is not a known agent session. */
    val agent: String? = null,
    /** Another terminal is attached to it right now. */
    val attached: Boolean = false,
    val cwd: String? = null,
    /** The agent conversation this pane hosts (claude `--resume`/`--session-id`, agy `--conversation`), read from
     *  the live process on every list, or null when it cannot be told. The phone opens it as a normal chat. */
    val sessionId: String? = null,
    /** The hosting agent process's working directory (what OpenSession needs next to [sessionId]). */
    val workdir: String? = null,
    /** Parsed live state (model, effort, mode, busy, context usage, open dialog), or null when the pane is not
     *  a known agent (or an older daemon). Refreshed on every list and every [TmuxScreen]. */
    val state: TmuxAgentState? = null,
)

/** Canonical mode ids used by [TmuxAgentState.mode] / [TmuxAgentState.modes] / [SetTmuxMode.mode]. */
const val TMUX_MODE_ASK = "ask"
const val TMUX_MODE_ACCEPT_EDITS = "accept_edits"
const val TMUX_MODE_PLAN = "plan"
const val TMUX_MODE_AUTO = "auto"
const val TMUX_MODE_BYPASS = "bypass"
/** Grok's read-only "Ask" mode (answers questions, makes no edits). Not the same as [TMUX_MODE_ASK] (= ask before acting). */
const val TMUX_MODE_READ_ONLY = "read_only"

/**
 * What the daemon could read off an agent pane (footer / header) and its transcript. Every field is null/false
 * when the pane does not show it; the phone must treat the values as display state only.
 */
@Serializable
data class TmuxAgentState(
    /** Model display name as the CLI shows it (`Gemini 4 Neon`, `Haiku 5.5`); claude: newest transcript model. */
    val model: String? = null,
    /** Raw model id when known (claude transcript `message.model`), else null. */
    val modelId: String? = null,
    /** `low` / `medium` / `high` / `xhigh` / `max` (what the pane shows), or null. */
    val effort: String? = null,
    /** One of the `TMUX_MODE_*` ids, or null when the footer shows none. */
    val mode: String? = null,
    /** Modes the phone may request with [SetTmuxMode] for this agent. `bypass` is listed for claude only while the
     *  session currently shows it (the CLI offers it in the cycle only when started with it allowed). */
    val modes: List<String> = emptyList(),
    /** The agent is mid-turn (claude `esc to interrupt`). */
    val busy: Boolean = false,
    /** Context window usage 0..100 (claude: last transcript usage vs the model window), or null when unknown. */
    val contextPercent: Int? = null,
    val contextTokens: Long? = null,
    val contextWindow: Long? = null,
    /** A modal dialog/picker is open: typed text would land in it, so the daemon refuses [SendTmux.text]. */
    val dialog: TmuxDialog? = null,
    /** Display names (`Opus 5.5`, `Sonnet 5.5`, `Haiku 5.5`) of the models the CLI offers (claude only): read from
     *  the CLI's own picker when the daemon last saw it, else from the model ids the CLI wrote to its transcripts. */
    val models: List<String> = emptyList(),
)

/** One numbered row of a TUI selection dialog. [index] is the 0-based position in [TmuxDialog.options]. */
@Serializable
data class TmuxDialogOption(
    val index: Int,
    val label: String,
    /** Second column of the row (`Fastest for quick answers`), or null. */
    val description: String? = null,
    /** The CLI's cursor is on this row right now. */
    val selected: Boolean = false,
    /** The CLI marks this row as the current value (`✔`). */
    val current: Boolean = false,
)

/** A modal selection dialog the agent is showing. The phone renders it as a card with [keys]. */
@Serializable
data class TmuxDialog(
    /** `model_picker`, `effort_picker` or `selection`. */
    val kind: String = "selection",
    val title: String? = null,
    /** The pane lines of the dialog, trimmed, for the card body. */
    val lines: List<String> = emptyList(),
    /** Keys from [TMUX_KEYS] that make sense for it (navigate / confirm / cancel). */
    val keys: List<String> = listOf("Up", "Down", "Left", "Right", "Enter", "Escape"),
    /** The question, parsed off the pane (`Would you like to proceed?`), when the dialog is a numbered list. */
    val question: String? = null,
    /** Context the question is about (a command, a file) with keyboard-hint lines removed, or null. */
    val detail: String? = null,
    /** The numbered rows, in screen order. Empty when the dialog could not be parsed (use [keys] then). */
    val options: List<TmuxDialogOption> = emptyList(),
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
    /** Parsed state of the same pane (see [TmuxAgentState]); null for an unknown program. */
    val state: TmuxAgentState? = null,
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

/**
 * phone -> daemon, owner only: switch the model (and optionally the effort) of an agent pane. The DAEMON drives
 * the CLI's own dialog keys (agy `/model` picker + effort slider, claude `/model` + `/effort` pickers, always
 * "this session only"), re-reads the footer to verify, and presses Escape if a picker is still open.
 * [model] is an id, alias or display name (`gemini-4-neon`, `sonnet`, `Claude Sonnet 5.5`); [effort] is
 * `low|medium|high|xhigh|max`. Reply: one [TmuxStateReply].
 */
@Serializable
@SerialName("pocket/tmux.set_model")
data class SetTmuxModel(val id: String, val model: String? = null, val effort: String? = null) : ToDaemon

/** phone -> daemon, owner only: move the agent pane to [mode] (a `TMUX_MODE_*` id) by cycling shift+tab. Reply: [TmuxStateReply]. */
@Serializable
@SerialName("pocket/tmux.set_mode")
data class SetTmuxMode(val id: String, val mode: String) : ToDaemon

/**
 * phone -> daemon, owner only: answer the open numbered dialog by choosing row [index] (0-based, as in
 * [TmuxDialog.options]). The DAEMON moves the cursor with Up/Down, checks on a fresh capture that the cursor
 * is on that row, presses Enter and re-reads the pane. Reply: [TmuxStateReply].
 */
@Serializable
@SerialName("pocket/tmux.choose")
data class ChooseTmuxOption(val id: String, val index: Int) : ToDaemon

/**
 * phone -> daemon, owner only: start a new agent session inside tmux on this computer (today only [agent] `grok`).
 * The daemon runs the agent on its own tmux socket (`tmux -L v77-<agent>`) in [workdir], never with a bypass /
 * always-approve flag. Reply: one [TmuxStateReply] whose [TmuxStateReply.id] is the new session's id; the session
 * then shows up in [TmuxSessions] like the always-on ones.
 */
@Serializable
@SerialName("pocket/tmux.start")
data class StartTmuxSession(
    val agent: String,
    val workdir: String,
    /** Echoed in the reply's [TmuxStateReply.requestId] so the phone matches its own start (even a failed one). */
    val requestId: String? = null,
) : ToDaemon

/** daemon -> phone: result of [SetTmuxModel] / [SetTmuxMode] with the re-read state. [ok]=false carries [error]. */
@Serializable
@SerialName("pocket/tmux.state")
data class TmuxStateReply(
    val id: String,
    val ok: Boolean,
    val error: String? = null,
    val state: TmuxAgentState? = null,
    /** The [StartTmuxSession.requestId] this reply answers; null for every other request (and older daemons). */
    val requestId: String? = null,
) : ToPhone

/**
 * phone -> daemon, owner only: subscribe this connection to [TmuxDialogEvent] pushes. The daemon then polls the
 * agent panes read-only (capture-pane, never any input) and tells the phone when a permission request or question
 * dialog opens or closes, so a backgrounded app can raise a notification. Idempotent; an older daemon drops it.
 */
@Serializable
@SerialName("pocket/tmux.watch")
data object WatchTmuxDialogs : ToDaemon

/**
 * daemon -> phone (owner subscribers only): a numbered dialog appeared on an agent pane ([open]=true, sent once per
 * distinct dialog) or went away ([open]=false: answered, cancelled or replaced). [options] are the rows as shown;
 * [sessionId]/[workdir] let the phone open the matching chat.
 */
@Serializable
@SerialName("pocket/tmux.dialog")
data class TmuxDialogEvent(
    val id: String,
    val label: String,
    val agent: String? = null,
    val title: String? = null,
    val options: List<TmuxDialogOption> = emptyList(),
    val open: Boolean = true,
    val sessionId: String? = null,
    val workdir: String? = null,
) : ToPhone
