package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import dev.ccpocket.app.ui.chat.COMPOSER_SEND_BTN_TAG
import dev.ccpocket.app.ui.session.WAITING_TMUX_FIELD_TAG
import dev.ccpocket.app.ui.session.WAITING_TMUX_PENDING_TAG
import dev.ccpocket.app.ui.session.WAITING_TMUX_RETRY_TAG
import dev.ccpocket.app.ui.session.WAITING_TMUX_TIMEOUT_TAG
import dev.ccpocket.protocol.SendTmux
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.session.WAITING_TMUX_TAG
import dev.ccpocket.app.ui.session.WaitingTmuxContent
import dev.ccpocket.protocol.TmuxSession
import dev.ccpocket.protocol.TmuxSessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 0.4.3: opening a just-created session that has no transcript yet shows an empty chat that fills in later. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class WaitingTmuxChatTest {
    private val fresh = TmuxSession(id = "t1", label = "demo-app", socket = "s", session = "n", agent = "claude", cwd = "/home/x/demo-app", workdir = "/home/x/demo-app")

    private fun repo(): PocketRepository {
        Locale.setDefault(Locale.ENGLISH)
        return PocketRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)).also { it.tmuxWaitStepMs = 50 }
    }

    @Test
    fun aSessionWithoutATranscriptOpensEmptyInsteadOfDoingNothing() {
        val r = repo()
        r.openTmux(fresh)
        assertEquals("t1", r.waitingTmux.value?.id)
        assertNull(r.tmuxUnresolved.value)
        r.closeWaitingTmux()
        assertNull(r.waitingTmux.value, "Back leaves the empty chat")
    }

    @Test
    fun theEmptyChatTurnsIntoTheRealOneWhenTheTranscriptAppears() {
        val r = repo()
        r.openTmux(fresh)
        assertNotNull(r.waitingTmux.value)
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(sessionId = "abc-123"))))
        val end = System.currentTimeMillis() + 5_000
        while (r.waitingTmux.value != null && System.currentTimeMillis() < end) Thread.sleep(20)
        assertNull(r.waitingTmux.value, "the wait ends by itself once the conversation id is known")
    }

    @Test
    fun theEmptyChatShowsTheSessionAndAHint() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { WaitingTmuxContent(fresh, onBack = {}) } }
        advanceFrameAndWait()
        onNodeWithTag(WAITING_TMUX_TAG).assertExists()
    }

    @Test
    fun theFirstMessageGoesToThePaneAndShowsAsAPendingBubbleWhileWaiting() {
        val r = repo()
        val sent = mutableListOf<Any>()
        r.onSendForTest = { sent += it }
        r.openTmux(fresh)
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(state = dev.ccpocket.protocol.TmuxAgentState()))))
        assertTrue(r.sendWaitingTmuxMessage("  hello there "))
        val end = System.currentTimeMillis() + 3_000
        while (sent.none { it is SendTmux } && System.currentTimeMillis() < end) Thread.sleep(20)
        val f = sent.filterIsInstance<SendTmux>().single()
        assertEquals("t1", f.id); assertEquals("hello there", f.text); assertTrue(f.enter)
        assertEquals("hello there", r.waitingTmuxPending.value)
        assertNotNull(r.waitingTmux.value, "still waiting for the transcript")
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(sessionId = "abc-123"))))
        val end2 = System.currentTimeMillis() + 5_000
        while (r.waitingTmux.value != null && System.currentTimeMillis() < end2) Thread.sleep(20)
        assertNull(r.waitingTmux.value)
        assertNull(r.waitingTmuxPending.value)
        r.closeWaitingTmux()
    }

    @Test
    fun theComposerSendsTypedTextAndThePendingBubbleAppears() = runComposeUiTest {
        var got: String? = null
        val pending = androidx.compose.runtime.mutableStateOf<String?>(null)
        setContent { PocketTheme(dark = true) { WaitingTmuxContent(fresh, onBack = {}, pending = pending.value, onSend = { got = it; pending.value = it }) } }
        advanceFrameAndWait()
        onNodeWithTag(WAITING_TMUX_FIELD_TAG).performTextInput("first one")
        advanceFrameAndWait()
        onNodeWithTag(COMPOSER_SEND_BTN_TAG).performClick()
        advanceFrameAndWait()
        assertEquals("first one", got)
        onNodeWithTag(WAITING_TMUX_PENDING_TAG).assertIsDisplayed()
    }

    @Test
    fun renderScreenshot() {
        val outDir = File(System.getenv("V77_044_SHOTS") ?: return).apply { mkdirs() }
        val scene = ImageComposeScene(width = 780, height = 960, density = Density(2f)) {
            PocketTheme(dark = true) { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Tok.base)) { WaitingTmuxContent(fresh, onBack = {}) } }
        }
        val scene2 = ImageComposeScene(width = 780, height = 960, density = Density(2f)) {
            PocketTheme(dark = true) { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Tok.base)) { WaitingTmuxContent(fresh, onBack = {}, pending = "Add a README to this project") } }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene2.render(it * 16_000_000L) }
            File(outDir, "5b-new-session-composer.png").writeBytes((scene2.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")).bytes)
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
            File(outDir, "5-new-session-empty-chat.png").writeBytes((scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")).bytes)
        } finally { scene.close(); scene2.close() }
        assertTrue(File(outDir, "5-new-session-empty-chat.png").exists())
    }

    @Test
    fun theFirstLineWaitsForThePromptAndANoticeAppearsWhenTheWaitRunsOut() {
        val r = repo()
        val sent = mutableListOf<Any>()
        r.onSendForTest = { sent += it }
        r.openTmux(fresh)
        // the pane shows a dialog (or nothing parseable yet): the line stays queued, not typed into it
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(state = dev.ccpocket.protocol.TmuxAgentState(dialog = dev.ccpocket.protocol.TmuxDialog(kind = "trust", title = "t", options = emptyList()))))))
        assertTrue(r.sendWaitingTmuxMessage("hi"))
        Thread.sleep(300)
        assertTrue(sent.none { it is SendTmux }, "not typed while a dialog is open")
        // the prompt comes up: now it is sent, exactly once
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(state = dev.ccpocket.protocol.TmuxAgentState()))))
        val end = System.currentTimeMillis() + 3_000
        while (sent.none { it is SendTmux } && System.currentTimeMillis() < end) Thread.sleep(20)
        Thread.sleep(200)
        assertEquals(1, sent.count { it is SendTmux })
        // nothing ever lists the conversation id: the wait ends with a visible timeout...
        val end2 = System.currentTimeMillis() + 10_000
        while (!r.waitingTmuxTimedOut.value && System.currentTimeMillis() < end2) Thread.sleep(50)
        assertTrue(r.waitingTmuxTimedOut.value)
        assertNotNull(r.waitingTmux.value)
        // ...and a list that carries the id later still opens the chat
        r.receiveForTest(TmuxSessions(listOf(fresh.copy(sessionId = "abc-123"))))
        assertNull(r.waitingTmux.value)
        assertEquals(false, r.waitingTmuxTimedOut.value)
        // retry restarts the wait
        r.openTmux(fresh); r.waitingTmuxTimedOut.value = true
        r.retryWaitingTmux()
        assertEquals(false, r.waitingTmuxTimedOut.value)
        r.closeWaitingTmux()
    }

    @Test
    fun theTimeoutNoticeAndRetryButtonShow() = runComposeUiTest {
        var retried = false
        setContent { PocketTheme(dark = true) { WaitingTmuxContent(fresh, onBack = {}, timedOut = true, onRetry = { retried = true }) } }
        advanceFrameAndWait()
        onNodeWithTag(WAITING_TMUX_TIMEOUT_TAG).assertIsDisplayed()
        onNodeWithTag(WAITING_TMUX_RETRY_TAG).performClick()
        assertTrue(retried)
    }
}
