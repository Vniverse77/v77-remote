package dev.ccpocket.app.data

import dev.ccpocket.protocol.AGENT_LAUNCH_VERSION
import dev.ccpocket.protocol.DaemonInfo
import dev.ccpocket.protocol.SessionStart
import dev.ccpocket.protocol.SessionStartResult
import dev.ccpocket.protocol.ThreadEntry
import dev.ccpocket.protocol.TmuxSession
import dev.ccpocket.protocol.TmuxSessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 0.4.4 gate: starting a session from the app and chatting; the pieces the app owns. */
class StartChatFlowAppTest {
    private val sid = "6f1c2a9e-0000-4000-8000-000000000001"
    private val fresh = TmuxSession(
        id = "v77-demo:demo", label = "tmux · v77-demo/demo", socket = "v77-demo", session = "demo", agent = "claude",
        cwd = "/home/x/demo", workdir = "/home/x/demo",
    )

    private fun repo(): PocketRepository {
        Locale.setDefault(Locale.ENGLISH)
        return PocketRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)).also { it.tmuxWaitStepMs = 50 }
    }

    private fun until(ms: Long = 5_000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < end) Thread.sleep(20)
        return cond()
    }

    @Test
    fun waitingScreenSwitchesToTheLiveChatWhenTheTranscriptAppears() {
        val r = repo()
        r.openTmux(fresh)
        assertNotNull(r.waitingTmux.value)
        assertTrue(r.sendWaitingTmuxMessage("hello"))
        // the daemon lists the session again, now with the conversation id (the transcript exists)
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(sessionId = sid))))
        assertTrue(until { r.waitingTmux.value == null }, "the waiting chat ends by itself")
        assertEquals(sid, r.sessionKey.value, "the live chat for that conversation is open")
        assertNull(r.waitingTmuxPending.value)
    }

    @Test
    fun aConversationHostedByALiveSessionOfTheAppIsNotOpenedAsImported() {
        val r = repo()
        r.receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION, supportsThreadHistory = true))
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(sessionId = sid))))
        r.openImportedThread(ThreadEntry("claude", sid, "/home/x/demo", "hello", null, heldBy = "demo"))
        assertNull(r.importedThread.value, "no read-only Imported screen for our own live session")
        assertEquals(sid, r.sessionKey.value)
    }

    @Test
    fun continueHereShowsTheHistoryEvenWhenThePaneIdIsNotResolvedYet() = runBlocking {
        val r = repo()
        r.receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION, supportsThreadHistory = true))
        r.onSendForTest = { f ->
            if (f is SessionStart) {
                assertEquals(sid, f.resume)
                r.receiveForTest(SessionStartResult(f.requestId, ok = true, sessionRef = fresh.id))
                // the pane is listed, but its conversation id is still unknown to the daemon
                r.receiveForTest(TmuxSessions(listOf(fresh)))
            }
        }
        r.openImportedThread(ThreadEntry("claude", sid, "/home/x/demo", "hello", null))
        assertNotNull(r.importedThread.value)
        assertTrue(r.continueImportedHere())
        assertNull(r.waitingTmux.value, "not the empty \"New session\" screen")
        assertEquals(sid, r.sessionKey.value, "the existing conversation (history + composer) is open")
        assertNull(r.importedThread.value)
    }

    @Test
    fun systemBackLeavesImportedAndWaitingScreensInsteadOfTheApp() {
        val r = repo()
        assertFalse(r.systemBackAvailable)
        r.openTmux(fresh)
        assertTrue(r.systemBackAvailable)
        r.systemBack()
        assertNull(r.waitingTmux.value)
        assertFalse(r.systemBackAvailable, "back is handled until the sessions list; the root then exits")
        r.receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION, supportsThreadHistory = true))
        r.openImportedThread(ThreadEntry("claude", sid, "/home/x/demo", "hello", null))
        assertTrue(r.systemBackAvailable)
        r.systemBack()
        assertNull(r.importedThread.value)
    }

    @Test
    fun theInternalTmuxNameIsNeverTheTitle() {
        val r = repo()
        assertEquals("demo", r.tmuxTitle(fresh))
        assertEquals("Claude RC", r.tmuxTitle(fresh.copy(label = "Claude RC")))
    }
}
