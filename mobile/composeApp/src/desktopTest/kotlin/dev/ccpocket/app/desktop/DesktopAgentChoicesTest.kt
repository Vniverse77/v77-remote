package dev.ccpocket.app.desktop

import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.data.availableAgentsFromDaemon
import dev.ccpocket.protocol.AGENT_WIRE_AGY
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.DAEMON_SUPPORTED_AGENT_WIRES
import dev.ccpocket.protocol.DaemonInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Issue #252: the desktop agent pickers (New session + Settings > Default agent) once read a static
 * desktop-only whitelist, so Kimi — shipped, supported by the daemon, selectable on mobile — was
 * unreachable from the desktop app. Both surfaces now read [DesktopModel.availableAgents], which is
 * the SAME projection mobile uses ([availableAgentsFromDaemon]: the whole enum minus what this daemon
 * can't take). These tests pin that: a new [AgentKind] must show up on desktop without touching any
 * desktop file, and if someone reintroduces a hand-maintained list it turns red here.
 */
class DesktopAgentChoicesTest {

    private fun model(scope: CoroutineScope): Pair<PocketRepository, RepoDesktopModel> {
        val repo = PocketRepository(scope)
        // FakeDesktopStore: never touch the developer's real store file from tests (issue #102)
        return repo to RepoDesktopModel(repo, scope, store = FakeDesktopStore())
    }



    @Test
    fun seedAndPreviewModelsAlsoCoverTheWholeEnum() {
        // The interface default backs previews/screenshots; a whitelist there would hide agents too.
        assertEquals(AgentKind.entries, SeedDesktopModel().availableAgents)
    }



    /**
     * Issue #333: the desktop new-session ladder must be the SAME ladder mobile shows.
     *
     * It was not. dsh and Kimi got Claude's four rungs here while [agentModeChoices] has given them three
     * since #255 — and the extra rung was not merely cosmetic: "Accept edits" maps to no dsh/Kimi
     * behaviour, so picking it started the session on plain DEFAULT while the label claimed otherwise for
     * the rest of the session's life. Compared rung-for-rung rather than by count, because two ladders of
     * equal length in a different order is the same lie.
     */


    /**
     * Issue #333 review (HIGH): the popover remembered a positional mode INDEX that was never re-keyed on
     * the agent, while the ladders differ in length and order. "Plan" is index 2 of Claude's four rungs;
     * dsh's ladder is default/plan/bypass, so the same index landed on **Full access** — the dangerous
     * rung, silently armed under a label the user never picked. [carryModeAcrossAgents] carries the
     * MEANING instead, so this asserts the rung, not an offset.
     */


    /** A rung the new backend does NOT have falls back to that backend's default, never to an offset. */


    /**
     * Claude's native Auto row appears only when the CLI advertises it, which makes Claude's ladder FIVE
     * long — one past the end of dsh's three. The old `getOrElse` swallowed that into a silent plain
     * Default; nothing may now run off the end at all.
     */


    /** Same rung, same agent: carrying must be a no-op rather than a reset to the default. */
    @Test
    fun carryingWithinOneAgentKeepsTheExactRung() {
        val bypass = CLAUDE_MODES.first { it.mode == dev.ccpocket.protocol.PermissionMode.BYPASS_PERMISSIONS }
        assertEquals(
            bypass,
            carryModeAcrossAgents(
                previous = bypass, agent = AgentKind.CLAUDE,
                defaultMode = dev.ccpocket.protocol.PermissionMode.DEFAULT, defaultPermissionMode = null,
            ),
        )
    }

    /** The specific rung that was wrong, named so a regression reads as itself rather than as a diff. */

}
