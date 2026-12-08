package dev.ccpocket.app.data

import dev.ccpocket.protocol.AGENT_WIRE_AGY
import dev.ccpocket.protocol.AgentKind

/**
 * Whether an agent is safe to send to the currently connected daemon.
 *
 * Claude and Codex predate the reverse advertisement and keep their established behavior when an older daemon omits
 * it. Antigravity was added after that boundary: sending `agent:"agy"` to an old daemon can be coerced to the
 * OpenSession default (Claude), so it is deny-by-omission until DaemonInfo advertises the wire name.
 *
 * Deliberately exhaustive (no `else`): a backend added to [AgentKind] must be placed by hand.
 */
internal fun agentAvailableFromDaemon(agent: AgentKind, supportedAgents: Collection<String>): Boolean =
    when (agent) {
        // predate the reverse advertisement: an older daemon that omits it still runs these
        AgentKind.CLAUDE, AgentKind.CODEX -> true
        // added after it: deny by omission
        AgentKind.AGY -> AGENT_WIRE_AGY in supportedAgents
        AgentKind.GROK -> dev.ccpocket.protocol.AGENT_WIRE_GROK in supportedAgents
    }

/** Pure projection shared by the mobile and desktop pickers. */
internal fun availableAgentsFromDaemon(
    supportedAgents: Collection<String>,
    candidates: List<AgentKind> = AgentKind.entries,
): List<AgentKind> = candidates.filter { agentAvailableFromDaemon(it, supportedAgents) }
