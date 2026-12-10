package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 0.4.3: on web and desktop Enter sends and Shift+Enter inserts a newline; Android keeps its newline key. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ComposerEnterKeyTest {

    @Test
    fun theRuleIsPureAndIgnoresComposition() {
        fun act(shift: Boolean = false, mod: Boolean = false, composing: Boolean = false, sends: Boolean = true, down: Boolean = true) =
            enterKeyAction(down, shift, mod, composing, sends)
        assertEquals(EnterKeyAction.Send, act())
        assertEquals(EnterKeyAction.Newline, act(shift = true))
        assertEquals(EnterKeyAction.PassThrough, act(sends = false), "Android: Enter stays a newline")
        assertEquals(EnterKeyAction.PassThrough, act(composing = true), "an IME composition owns Enter")
        assertEquals(EnterKeyAction.PassThrough, act(composing = true, shift = true))
        assertEquals(EnterKeyAction.PassThrough, act(mod = true), "Ctrl/Alt/Meta+Enter is not a send")
        assertEquals(EnterKeyAction.PassThrough, act(down = false), "key up is ignored")
    }

    private fun androidx.compose.ui.test.ComposeUiTest.field(state: ComposerState, enterSends: Boolean, sent: MutableList<String>) =
        setContent {
            PocketTheme(dark = true) {
                ComposerField(state, placeholder = "Message", modifier = Modifier.fillMaxSize(),
                    onEnterSend = if (enterSends) ({ sent += state.text; state.clear() }) else null)
            }
        }

    @Test
    fun enterSendsOnWebAndDesktop() = runComposeUiTest {
        val state = ComposerState("hello")
        val sent = mutableListOf<String>()
        field(state, enterSends = true, sent)
        advanceFrameAndWait()
        onNode(hasSetTextAction()).requestFocus()
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        advanceFrameAndWait()
        assertEquals(listOf("hello"), sent)
        assertEquals("", state.text)
    }

    @Test
    fun shiftEnterInsertsANewlineAndDoesNotSend() = runComposeUiTest {
        val state = ComposerState("ab")
        state.update("ab", TextRange(1))
        val sent = mutableListOf<String>()
        field(state, enterSends = true, sent)
        advanceFrameAndWait()
        onNode(hasSetTextAction()).requestFocus()
        onNode(hasSetTextAction()).performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
        advanceFrameAndWait()
        assertTrue(sent.isEmpty(), "Shift+Enter must not send")
        assertEquals("a\nb", state.text)
    }

    @Test
    fun androidKeepsEnterAsNewline() = runComposeUiTest {
        val state = ComposerState("hello")
        val sent = mutableListOf<String>()
        field(state, enterSends = false, sent)
        advanceFrameAndWait()
        onNode(hasSetTextAction()).requestFocus()
        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        advanceFrameAndWait()
        assertTrue(sent.isEmpty(), "Enter without the web/desktop rule never sends")
    }

    @Test
    fun renderScreenshot() {
        val outDir = File(System.getenv("V77_044_SHOTS") ?: return).apply { mkdirs() }
        val state = ComposerState("first line\nsecond line stays in the box")
        val scene = ImageComposeScene(width = 780, height = 360, density = Density(2f)) {
            PocketTheme(dark = true) {
                Column(Modifier.fillMaxSize().background(Tok.base).padding(16.dp)) {
                    ComposerField(state, placeholder = "Message", onEnterSend = {})
                    androidx.compose.material3.Text("Enter sends - Shift+Enter adds a line", color = Tok.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
        try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
            File(outDir, "1-enter-newline-composer.png").writeBytes((scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")).bytes)
        } finally { scene.close() }
    }

    @Test
    fun aHeldEnterActsOncePerPress() {
        var t = 0L
        val g = EnterPressGuard(now = { t }, staleMs = 1_000)
        assertTrue(g.firstDown())
        t += 600; assertEquals(false, g.firstDown(), "auto-repeat")
        t += 30; assertEquals(false, g.firstDown(), "auto-repeat")
        g.up()
        t += 10; assertTrue(g.firstDown(), "a new press after KeyUp")
        t += 5_000; assertTrue(g.firstDown(), "a lost KeyUp expires, Enter is never dead")
    }

    @Test
    fun enterSendsFromTheWaitingScreensField() = runComposeUiTest {
        val got = mutableListOf<String>()
        setContent { dev.ccpocket.app.theme.PocketTheme(dark = true) {
            dev.ccpocket.app.ui.session.WaitingTmuxContent(
                dev.ccpocket.protocol.TmuxSession(id = "t1", label = "x", socket = "s", session = "n", agent = "claude"),
                onBack = {}, onSend = { got += it },
            )
        } }
        advanceFrameAndWait()
        val field = onNodeWithTag(dev.ccpocket.app.ui.session.WAITING_TMUX_FIELD_TAG)
        field.performTextInput("first line")
        advanceFrameAndWait()
        field.performKeyInput { pressKey(Key.Enter) }
        advanceFrameAndWait()
        assertEquals(listOf("first line"), got)
    }
}
