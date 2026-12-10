package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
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
    fun renderScreenshot() {
        val outDir = File(System.getenv("V77_044_SHOTS") ?: return).apply { mkdirs() }
        val scene = ImageComposeScene(width = 780, height = 960, density = Density(2f)) {
            PocketTheme(dark = true) { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Tok.base)) { WaitingTmuxContent(fresh, onBack = {}) } }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
            File(outDir, "5-new-session-empty-chat.png").writeBytes((scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")).bytes)
        } finally { scene.close() }
        assertTrue(File(outDir, "5-new-session-empty-chat.png").exists())
    }
}
