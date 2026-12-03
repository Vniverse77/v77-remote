package dev.ccpocket.daemon.server

import dev.ccpocket.protocol.ActiveSession
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.DirectoryEntry
import dev.ccpocket.protocol.AuthorizedActionRecorded
import dev.ccpocket.protocol.PermissionRiskUpdated
import dev.ccpocket.protocol.Usage
import dev.ccpocket.protocol.UsageDay
import dev.ccpocket.protocol.UsageModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The ClientCaps wire gate: a client built before `AgentKind.AGY` existed hard-fails the WHOLE
 * Envelope on that value (pinned in `SerializationRoundTripTest`), and every ingress swallows the
 * failure — so the frame just vanishes. The daemon therefore must not put an agy row in front of a
 * peer that never declared support.
 *
 * Filtering the `activeSessions` LIST alone was not enough, and that gap was a shipped-user P0: the
 * sibling scalars (`open`, `activeSessionId`, …) are filled from `live.firstOrNull()` regardless of
 * agent, so the old client still saw a "running" row pointing at an agy session id. Tapping it
 * resolved the agent off the now-empty list (→ CLAUDE), reattached by resumeId, and got back a
 * `SessionLive` carrying `agent="agy"` that it dropped whole — a row that says running, taps that
 * do nothing, and no error anywhere.
 *
 * These pin the row a filtered client sees. [RequestRouter.filterDirs] is `internal` for exactly this.
 */
class ClientCapsFilterTest {
    @Test fun diagnosticMilestonesRequireEachIndividualPeersCapability() {
        val context = dev.ccpocket.protocol.DiagnosticContext("1234567890abcdef1234567890abcdef")
        val frames = listOf(
            dev.ccpocket.protocol.HistoryComplete("c", context),
            dev.ccpocket.protocol.PromptProgress("c", context, "consumed"),
            dev.ccpocket.protocol.ApprovalProgress("c", context, "adapter_returned"),
        )
        val modern = RequestRouter.ClientCapsHolder().apply { supportsDiagnostics = true }
        val legacySibling = RequestRouter.ClientCapsHolder()
        for (frame in frames) {
            assertTrue(RequestRouter.allowedForCaps(frame, modern))
            assertFalse(RequestRouter.allowedForCaps(frame, legacySibling))
            assertFalse(RequestRouter.allowedForCaps(frame, null))
        }
        modern.supportsDiagnostics = false
        assertTrue(frames.none { RequestRouter.allowedForCaps(it, modern) })
    }


    private fun undeclared() = RequestRouter.ClientCapsHolder() // default: supportsAgy = false
    private fun declared() = RequestRouter.ClientCapsHolder().apply { supportsAgy = true }

    private fun entry(vararg live: ActiveSession, sessionAgents: List<AgentKind> = live.map { it.agent }) = DirectoryEntry(
        path = "/w/proj", name = "proj", isDir = true, hasSessions = true,
        open = live.isNotEmpty(),
        executing = live.any { it.executing },
        busy = live.any { it.busy },
        activeSessionId = live.firstOrNull()?.sessionId,
        activeSessionTitle = live.firstOrNull()?.title,
        gitBranch = live.firstOrNull()?.gitBranch,
        activeSessions = live.toList(),
        sessionAgents = sessionAgents,
    )

    private fun agy(id: String, executing: Boolean = false, busy: Boolean = false) =
        ActiveSession(
            sessionId = id, title = "oc", agent = AgentKind.AGY, executing = executing,
            busy = busy, gitBranch = "main", executingAuthoritative = true,
        )

    private fun claude(id: String, executing: Boolean = false, busy: Boolean = false) =
        ActiveSession(
            sessionId = id, title = "cl", agent = AgentKind.CLAUDE, executing = executing,
            busy = busy, gitBranch = "dev", executingAuthoritative = true,
        )

    /** THE P0 regression: an agy-only project must reach an undeclared client with NO tap target. */
    @Test
    fun `an agy-only project leaves no live session for an undeclared client`() {
        val out = RequestRouter.filterDirs(
            listOf(entry(agy("oc-sid-1", executing = true, busy = true))),
            undeclared(),
        )
        val e = out.single()
        assertTrue(e.activeSessions.isEmpty(), "agy row must be stripped")
        assertNull(e.activeSessionId, "a stripped session must not stay reachable through the scalar")
        assertNull(e.activeSessionTitle)
        assertNull(e.gitBranch)
        assertFalse(e.open, "the row must not claim to be open — that is the tap target")
        assertFalse(e.executing, "executing came from the session that was stripped")
        assertFalse(e.busy, "background work from the stripped session must not keep the row Running")
        assertEquals("/w/proj", e.path, "the project row itself stays visible")
    }

    /** A mixed project keeps its claude session — and the scalars must describe THAT one, not the
     *  agy session that happened to sort first. */
    @Test
    fun `a mixed project keeps the surviving session and describes it in the scalars`() {
        val out = RequestRouter.filterDirs(
            listOf(entry(agy("oc-sid", executing = true, busy = true), claude("cl-sid"))),
            undeclared(),
        )
        val e = out.single()
        assertEquals(listOf("cl-sid"), e.activeSessions.map { it.sessionId })
        assertEquals("cl-sid", e.activeSessionId, "scalar must follow the survivor, not the stripped row")
        assertEquals("cl", e.activeSessionTitle)
        assertEquals("dev", e.gitBranch)
        assertTrue(e.open)
        assertFalse(e.executing, "only the stripped agy session was executing")
        assertFalse(e.busy, "only the stripped agy session had background work")
        assertTrue(e.activeSessions.single().executingAuthoritative, "filtering preserves the survivor's work source")
    }

    /** A declared client is untouched — the gate must cost nothing once support is announced. */
    @Test
    fun `a declared client sees the agy rows unchanged`() {
        val input = listOf(entry(agy("oc-sid", executing = true), claude("cl-sid")))
        assertEquals(input, RequestRouter.filterDirs(input, declared()))
    }

    /** No agy anywhere = identity, so ordinary fleets pay nothing for this. */
    @Test
    fun `projects without agy pass through untouched`() {
        val input = listOf(entry(claude("cl-sid", executing = true)))
        assertEquals(input, RequestRouter.filterDirs(input, undeclared()))
        assertEquals(input, RequestRouter.filterDirs(input, null))
    }

    /** A null holder is a legacy ingress / bridge — it must filter like an undeclared client, never
     *  fail open, because those peers are exactly the ones least likely to understand the new value. */
    @Test
    fun `a null caps holder filters like an undeclared client`() {
        val e = RequestRouter.filterDirs(listOf(entry(agy("oc-sid"))), null).single()
        assertTrue(e.activeSessions.isEmpty())
        assertNull(e.activeSessionId)
        assertFalse(e.open)
    }

    @Test
    fun `approval v2 filtering is independent for mixed attached devices`() {
        val legacy = RequestRouter.ClientCapsHolder()
        val modern = RequestRouter.ClientCapsHolder().apply { supportsApprovalV2 = true }
        val chip = AuthorizedActionRecorded("c1", "e1", "git status", "task-grant", 1L)
        val risk = PermissionRiskUpdated("c1", "a1", "high")

        for (frame in listOf(chip, risk)) {
            assertFalse(RequestRouter.allowedForCaps(frame, legacy), "legacy sibling must not receive ${frame::class.simpleName}")
            assertTrue(RequestRouter.allowedForCaps(frame, modern), "modern sibling should receive ${frame::class.simpleName}")
        }
    }

    // ── issue #258: the usage reply's by-model rows carry the same AgentKind vocabulary ──────────

    private fun usage(vararg models: UsageModel) = Usage(
        days = listOf(UsageDay("Mon", 300)),
        models = models.toList(),
        tokensToday = 300,
    )

    /**
     * An undeclared peer gets the post-baseline badges DOWNGRADED to CLAUDE, not dropped: those tokens
     * are already inside the hero total and the trend, so removing the bars would make the page
     * contradict itself. Everything else about the reply must survive untouched.
     */
    @Test
    fun `usage model badges degrade to the baseline agent for an undeclared peer`() {
        val reply = usage(
            UsageModel("claude-opus-5", 100, AgentKind.CLAUDE),
            UsageModel("gemini-4-neon", 120, AgentKind.AGY),
        )
        for (caps in listOf(null, undeclared())) {
            val gated = RequestRouter.gateUsageAgents(reply, caps)
            assertEquals(2, gated.models.size, "row COUNT never changes — only the badge degrades")
            assertTrue(gated.models.all { it.agent == AgentKind.CLAUDE })
            // the honest parts of the row survive: model id, tokens, and the window statistics
            assertEquals(
                listOf("claude-opus-5", "gemini-4-neon"),
                gated.models.map { it.model },
            )
            assertEquals(listOf(100L, 120L), gated.models.map { it.tokens })
            assertEquals(reply.tokensToday, gated.tokensToday)
            assertEquals(reply.days, gated.days)
        }
    }

    @Test
    fun `a peer that declared the vocabulary keeps every badge verbatim`() {
        val reply = usage(
            UsageModel("gemini-4-neon", 120, AgentKind.AGY),
        )
        val modern = RequestRouter.ClientCapsHolder().apply {
            supportsAgy = true
        }
        assertEquals(reply, RequestRouter.gateUsageAgents(reply, modern), "a declared peer's reply is returned as-is")
    }

    /** A Claude/Codex-only reply is baseline vocabulary, so the gate must not even copy the frame. */
    @Test
    fun `a baseline-only reply is passed through untouched`() {
        val reply = usage(
            UsageModel("claude-opus-5", 100, AgentKind.CLAUDE),
            UsageModel("gpt-5.1-codex", 50, AgentKind.CODEX),
        )
        assertSame(reply, RequestRouter.gateUsageAgents(reply, undeclared()))
    }
}
