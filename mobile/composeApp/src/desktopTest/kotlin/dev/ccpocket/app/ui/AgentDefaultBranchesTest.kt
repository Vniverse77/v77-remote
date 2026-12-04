package dev.ccpocket.app.ui

import dev.ccpocket.app.data.agentAvailableFromDaemon
import dev.ccpocket.app.ui.entry.agentDefaultMode
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.DAEMON_SUPPORTED_AGENT_WIRES
import dev.ccpocket.protocol.PermissionMode
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The `when`s that used to end in a permissive `else` (agent availability, the agent glyph, the fallback
 * mode rung) are exhaustive now, so a new [AgentKind] fails the build until it is placed. These pin the
 * six backends' results to exactly what the `else` versions produced, for an older daemon that advertises
 * nothing and for today's daemon that advertises every wire it routes.
 */
class AgentDefaultBranchesTest {




}
