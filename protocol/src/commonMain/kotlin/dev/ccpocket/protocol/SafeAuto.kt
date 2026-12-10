package dev.ccpocket.protocol

/**
 * The safe "Auto" permission mode for one agent, or null when that agent has none.
 *
 * Claude Code's `--permission-mode auto` is a classifier: the CLI decides which calls to allow and still
 * asks for the rest. It is not bypass. [PermissionMode] stays [PermissionMode.DEFAULT] so an older peer
 * that ignores [nativeMode] keeps the ask-each-step rung.
 *
 * Codex has no classifier mode. Its unattended workspace preset ("Autonomous") and its full-filesystem
 * preset are already separate rows; a second row named Auto would either duplicate one or arm the other.
 *
 * Antigravity's config value `auto` is the skip-permissions mode. The daemon never sends it
 * (`AgyBackend.agyMode`). Grok's launcher has no permission-mode flag. Both stay hidden.
 */
data class SafeAutoMode(val mode: PermissionMode, val nativeMode: String?)

fun safeAutoMode(agent: AgentKind, advertisedPermissionModes: List<String>): SafeAutoMode? = when (agent) {
    AgentKind.CLAUDE ->
        if (CLAUDE_PERMISSION_MODE_AUTO in advertisedPermissionModes) {
            SafeAutoMode(PermissionMode.DEFAULT, CLAUDE_PERMISSION_MODE_AUTO)
        } else {
            null
        }
    AgentKind.CODEX, AgentKind.AGY -> null
}

/** Tmux pane cycle: only Claude's footer "auto mode" is the safe classifier. Other agents' "auto" is not. */
fun tmuxOffersSafeAuto(agentWire: String?): Boolean = agentWire == null || agentWire == "claude"
