package dev.ccpocket.daemon.session

import dev.ccpocket.daemon.conversation.KeyedSink
import dev.ccpocket.daemon.conversation.OutboundSink
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.Frame
import dev.ccpocket.protocol.ObservationErrors
import dev.ccpocket.protocol.OpenSession
import dev.ccpocket.protocol.PocketError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A grok session that another grok process holds open (the owner's tmux pane, a terminal) is only ever observed:
 * resuming it would put two `--no-leader` writers on one session.sqlite. Backends are EMPTY: any path that tried to
 * launch grok would fail with "no backend registered", which is exactly what must not happen.
 */
class SessionRegistryGrokHeldTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tmp: Path = Files.createTempDirectory("ccp-grok-held")
    private val workdir = tmp.resolve("proj").also { Files.createDirectories(it) }.toString()
    private val sid = "11111111-2222-3333-4444-555555555555"
    private val db: Path = tmp.resolve("session.sqlite").also { Files.writeString(it, "") }

    private class Capture : OutboundSink {
        val frames = CopyOnWriteArrayList<Frame>()
        override suspend fun emit(frame: Frame) { frames += frame }
        inline fun <reified T : Frame> last(): T? = frames.filterIsInstance<T>().lastOrNull()
    }

    private fun registry(held: Boolean) = SessionRegistry(
        scope,
        backends = emptyMap(),
        transcriptResolver = { agent, _, s -> if (agent == AgentKind.GROK && s == sid) db else null },
        grokHeldElsewhere = { it == sid && held },
    )

    @AfterTest
    fun tearDown() {
        scope.cancel()
        tmp.toFile().deleteRecursively()
    }

    @Test
    fun a_session_held_by_another_grok_opens_observe_only() = runBlocking<Unit> {
        val r = registry(held = true)
        val c = Capture()
        val convoId = r.open(OpenSession(workdir, sid, agent = AgentKind.GROK), KeyedSink("dev:phone", c))
        assertTrue(convoId.isNotEmpty(), "an observe view, not a launch: ${c.frames}")
        assertTrue(r.observing(convoId))
        assertFalse(r.isLiveSession(sid), "no controllable grok conversation was created")
    }

    @Test
    fun taking_over_a_held_grok_session_is_refused() = runBlocking<Unit> {
        val r = registry(held = true)
        val c = Capture()
        val convoId = r.open(OpenSession(workdir, sid, agent = AgentKind.GROK, takeOver = true), KeyedSink("dev:phone", c))
        assertEquals("", convoId)
        val err = assertNotNull(c.last<PocketError>())
        assertEquals(ObservationErrors.READ_ONLY, err.code)
        assertTrue("another grok process" in err.message, err.message)
    }

    @Test
    fun a_session_nobody_holds_is_not_forced_read_only() = runBlocking<Unit> {
        val r = registry(held = false)
        val c = Capture()
        // with no grok backend registered the controllable open fails — but it is NOT an observe view
        val convoId = runCatching { r.open(OpenSession(workdir, sid, agent = AgentKind.GROK), KeyedSink("dev:phone", c)) }.getOrDefault("")
        assertFalse(convoId.isNotEmpty() && r.observing(convoId), "an unheld session must not be demoted to observe")
    }
}
