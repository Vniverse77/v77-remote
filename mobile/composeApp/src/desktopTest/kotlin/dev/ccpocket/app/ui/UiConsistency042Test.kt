package dev.ccpocket.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.ccpocket.app.ui.tmux.TmuxHeaderActions
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.ui.chat.COMPOSER_ATTACH_BTN_TAG
import dev.ccpocket.app.ui.chat.COMPOSER_SEND_BTN_TAG
import dev.ccpocket.app.ui.chat.INLINE_MODEL_PICKER_BTN_TAG
import dev.ccpocket.app.ui.tmux.TmuxComposer
import dev.ccpocket.app.ui.tmux.TmuxLiveState
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TmuxSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 0.4.2 UI consistency: escape text, composer chip collapse, all at phone widths. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UiConsistency042Test {

    @Test
    fun jsonEscapesInToolPayloadBecomeRealLineBreaks() {
        val raw = "{\"plan\":\"Do it (both ACP).\\n  - These 4 items go first\\n  - then \\\"ship\\\"\"}"
        val shown = unescapeJsonDisplay(raw)
        assertTrue("(both ACP).\n  - These 4 items go first" in shown, shown)
        assertTrue("\"ship\"" in shown, shown)
        assertTrue("\\n" !in shown, shown)
    }

    @Test
    fun escapeDecodingLeavesPlainTextAndRealMultilineAlone() {
        val noBackslash = "echo hi"
        assertSame(noBackslash, unescapeJsonDisplay(noBackslash))
        val cmd = "printf 'a\\n'\nls C:\\temp"
        assertEquals(cmd, unescapeJsonDisplay(cmd))
        // an unknown escape such as a Windows path segment is kept as written
        assertEquals("[\"C:\\temp\\x\"]".replace("\\t", "\t"), unescapeJsonDisplay("[\"C:\\temp\\x\"]"))
    }

    @Test
    fun modelChipKeepsItsSizeAt360dpWithTheLongestModeLabel() = runDesktopComposeUiTest(360, 640) {
        mainClock.autoAdvance = false
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, PairedDaemon("wss://test.invalid", "acct", "pub", "dev", "cred", hostName = "demo"))
            }
            val composer = remember { ComposerState("") }
            val session = TmuxSession(id = "t1", label = "demo", socket = "claude", session = "main", agent = "claude")
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    Box(Modifier.fillMaxSize()) {
                        TmuxComposer(
                            repo = repo, session = session,
                            state = TmuxLiveState(model = "Opus 5.5", effort = "high", mode = TMUX_MODE_BYPASS),
                            composer = composer, focusRequester = FocusRequester(), draftKey = "k",
                            onFocused = {}, onOpenSheet = {},
                        )
                    }
                }
            }
        }
        advanceFrameAndWait()
        System.getenv("V77_042_SHOTS")?.let { dir ->
            val bmp = onRoot().captureToImage().asSkiaBitmap()
            val png = org.jetbrains.skia.Image.makeFromBitmap(bmp).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!
            java.io.File(dir, (System.getenv("V77_042_NAME") ?: "composer-360") + ".png").writeBytes(png.bytes)
        }
        val chip = onNodeWithTag(INLINE_MODEL_PICKER_BTN_TAG).getBoundsInRoot()
        assertTrue(chip.right - chip.left >= 90.dp, "model chip collapsed to ${chip.right - chip.left}")
        val send = onNodeWithTag(COMPOSER_SEND_BTN_TAG).getBoundsInRoot()
        val attach = onNodeWithTag(COMPOSER_ATTACH_BTN_TAG).getBoundsInRoot()
        assertTrue(chip.right <= send.left + 1.dp, "model chip overlaps the right-hand buttons")
        assertTrue(chip.left >= attach.right - 1.dp, "model chip overlaps the attach button")
        assertTrue(send.right <= 360.dp, "send button is pushed off screen")
    }

    @Test
    fun headerUsageRingAndMoreButtonAreTheSameRoundPill() = runDesktopComposeUiTest(360, 200) {
        mainClock.autoAdvance = false
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, PairedDaemon("wss://test.invalid", "acct", "pub", "dev", "cred", hostName = "demo"))
            }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxSize(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                        TmuxHeaderActions(repo, "t1", TmuxLiveState(model = "Opus 5.5", contextPercent = 42, contextTokens = 84_000, contextWindow = 200_000, busy = true)) {}
                    }
                }
            }
        }
        advanceFrameAndWait()
        System.getenv("V77_042_SHOTS")?.let { dir ->
            val bmp = onRoot().captureToImage().asSkiaBitmap()
            val png = org.jetbrains.skia.Image.makeFromBitmap(bmp).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!
            java.io.File(dir, "header-usage-ring-360.png").writeBytes(png.bytes)
        }
        val ring = onNodeWithContentDescription("Context").getBoundsInRoot()
        val more = onNodeWithContentDescription("More").getBoundsInRoot()
        assertEquals(ring.right - ring.left, more.right - more.left)
        assertEquals(ring.bottom - ring.top, more.bottom - more.top)
        assertEquals(ring.top, more.top)
    }
}
