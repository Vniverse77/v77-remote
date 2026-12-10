package dev.ccpocket.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ── agent catalog / project history / session start (V77 Remote 0.4) ─────────────────────────────────
//
// Contract: docs/dev/protocol-04.md. Gated by [DaemonInfo.agentLaunchVersion] >= [AGENT_LAUNCH_VERSION]; an old
// daemon silently drops these unknown frame types (inbound decodes are runCatching-wrapped), so a client must
// not send them without the capability. Agent ids are plain strings (claude, codex, agy, grok, ...) so a new
// agent never breaks an old peer's decode. Every new field is trailing + defaulted.

/** The contract version this build speaks; compare with [DaemonInfo.agentLaunchVersion]. */
const val AGENT_LAUNCH_VERSION: Int = 1

/** Oldest contract the app still talks to (catalog, history, start, setModel). */
const val AGENT_LAUNCH_MIN_VERSION: Int = 1

/** phone -> daemon: which coding agents exist on this computer. Reply: one [AgentCatalog]. */
@Serializable
@SerialName("pocket/agents.catalogGet")
data object AgentCatalogGet : ToDaemon

/** One agent CLI as seen on the computer. [id] is the wire name (`claude`, `codex`, `agy`, `grok`, ...). */
@Serializable
data class AgentInfo(
    val id: String,
    val displayName: String,
    val installed: Boolean = false,
    val version: String? = null,
    /** null = unknown / cannot be checked. */
    val loggedIn: Boolean? = null,
    /** Human label such as "Claude Pro subscription" or "Google account"; never a token or e-mail secret. */
    val account: String? = null,
    val models: List<String> = emptyList(),
    val defaultModel: String? = null,
    /** Shown when [installed] is false, e.g. an install command. */
    val installHint: String? = null,
    /** Provider onboarding (0.4.3): copyable install commands, one per way to install (Arch, npm, official script). */
    val installCommands: List<AgentInstallOption> = emptyList(),
    /** Command to run in a terminal on the computer when [loggedIn] is false (e.g. `codex login`). */
    val signInCommand: String? = null,
    /** The executable the daemon will launch (override or PATH hit); null when not installed. */
    val binaryPath: String? = null,
    /** The owner-chosen executable path saved on the daemon, or null when the PATH lookup is used. */
    val binaryOverride: String? = null,
    /** True when this daemon accepts [AgentBinarySet]; an older daemon leaves it false and the field stays hidden. */
    val binaryOverridable: Boolean = false,
)

/** One way to install an agent: [label] such as "npm", "Arch (AUR)" or "Official script", [command] to copy. */
@Serializable
data class AgentInstallOption(val label: String, val command: String)

/**
 * phone -> daemon: save (or clear with null/blank) the executable path for [agent]. The daemon validates that it is
 * an absolute path to an existing executable file. Reply: one [AgentBinaryResult], then a fresh [AgentCatalog].
 */
@Serializable
@SerialName("pocket/agents.binarySet")
data class AgentBinarySet(val agent: String, val path: String? = null) : ToDaemon

/** daemon -> phone: result of [AgentBinarySet]. On failure [error] is a short human message. */
@Serializable
@SerialName("pocket/agents.binaryResult")
data class AgentBinaryResult(val agent: String, val ok: Boolean, val error: String? = null) : ToPhone

/** daemon -> phone: reply to [AgentCatalogGet]. */
@Serializable
@SerialName("pocket/agents.catalog")
data class AgentCatalog(val agents: List<AgentInfo> = emptyList()) : ToPhone

/** phone -> daemon: recent projects across agents. Reply: one [ProjectHistory]. */
@Serializable
@SerialName("pocket/projects.historyGet")
data class ProjectHistoryGet(val limit: Int = 50) : ToDaemon

/** A project directory with history. [agents] = agent ids that have history there. */
@Serializable
data class ProjectEntry(
    val path: String,
    val name: String,
    val lastUsedEpochMs: Long? = null,
    val agents: List<String> = emptyList(),
    val threadCount: Int? = null,
)

/** daemon -> phone: reply to [ProjectHistoryGet], newest first, at most `limit` rows. */
@Serializable
@SerialName("pocket/projects.history")
data class ProjectHistory(val projects: List<ProjectEntry> = emptyList()) : ToPhone

/**
 * phone -> daemon: start (or resume) an agent session in [dir]. [resume] = conversation id to resume, null for new.
 * [keepAlive] true = host it in a long-lived tmux session. Reply: one [SessionStartResult] with the same [requestId].
 */
@Serializable
@SerialName("pocket/session.start")
data class SessionStart(
    val requestId: String,
    val agent: String,
    val dir: String,
    val name: String? = null,
    val model: String? = null,
    val resume: String? = null,
    val keepAlive: Boolean = true,
) : ToDaemon

/**
 * daemon -> phone: result of [SessionStart]. On success [sessionRef] is the [TmuxSession.id] (`<socket>:<session>`)
 * of the new session, the same handle the existing tmux session list uses; the app opens it from a fresh
 * [ListTmuxSessions]. On failure [ok] is false and [error] is a short human message.
 */
@Serializable
@SerialName("pocket/session.startResult")
data class SessionStartResult(
    val requestId: String,
    val ok: Boolean,
    val sessionRef: String? = null,
    val error: String? = null,
) : ToPhone

/** phone -> daemon: change a running session's model (and, Phase 3, its agent). [sessionRef] as in [SessionStartResult]. */
@Serializable
@SerialName("pocket/session.setModel")
data class SessionSetModel(
    val sessionRef: String,
    val model: String,
    val agent: String? = null,
) : ToDaemon

/** daemon -> phone: reply to [SessionSetModel]. */
@Serializable
@SerialName("pocket/session.setModelResult")
data class SessionSetModelResult(
    val ok: Boolean,
    val error: String? = null,
) : ToPhone
