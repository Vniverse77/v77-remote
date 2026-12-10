package dev.ccpocket.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.getOrNull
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

    private fun composerCase(widthDp: Int, mode: String, model: String, shotName: String?): String {
        var report = ""
        runDesktopComposeUiTest(widthDp, 220) {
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
                        Box(Modifier.fillMaxSize().background(dev.ccpocket.app.theme.Tok.base), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
                            TmuxComposer(
                                repo = repo, session = session,
                                state = TmuxLiveState(model = model, effort = "high", mode = mode),
                                composer = composer, focusRequester = FocusRequester(), draftKey = "k",
                                onFocused = {}, onOpenSheet = {},
                            )
                        }
                    }
                }
            }
            advanceFrameAndWait()
            if (shotName != null) System.getenv("V77_042_SHOTS")?.let { dir ->
                val bmp = onRoot().captureToImage().asSkiaBitmap()
                val png = org.jetbrains.skia.Image.makeFromBitmap(bmp).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!
                java.io.File(dir, "$shotName.png").writeBytes(png.bytes)
            }
            val chip = onNodeWithTag(INLINE_MODEL_PICKER_BTN_TAG).getBoundsInRoot()
            val send = onNodeWithTag(COMPOSER_SEND_BTN_TAG).getBoundsInRoot()
            val attach = onNodeWithTag(COMPOSER_ATTACH_BTN_TAG).getBoundsInRoot()
            assertTrue(chip.right <= send.left + 1.dp, "w=$widthDp $mode: model chip overlaps the right-hand buttons")
            assertTrue(chip.left >= attach.right - 1.dp, "w=$widthDp $mode: model chip overlaps the attach button")
            assertTrue(send.right <= widthDp.dp, "w=$widthDp $mode: send button is pushed off screen")
            val modeNodes = onAllNodes(androidx.compose.ui.test.hasContentDescription("", substring = true) and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
            val modelText = onAllNodes(androidx.compose.ui.test.hasText(model.substringBefore(' '), substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().firstOrNull()
            val results = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            modelText?.config?.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val overflow = results.firstOrNull()?.hasVisualOverflow ?: false
            report = "w=$widthDp mode=$mode model=$model chip=${(chip.right - chip.left).value}dp overflow=$overflow nodes=${modeNodes.size}"
            if (model == "Opus 5.5") assertTrue(!overflow, "model name truncated: $report")
            if (mode == TMUX_MODE_BYPASS && model == "Opus 5.5") {
                val m = onNodeWithContentDescription("Bypass permissions").getBoundsInRoot()
                val mw = m.right - m.left
                // 360/390 dp must show the short "Bypass" label, 600 the full one; 320 may fall back to the icon
                if (widthDp >= 360) assertTrue(mw >= 65.dp, "mode label dropped at $widthDp: $mw")
                if (widthDp >= 600) assertTrue(mw >= 140.dp, "full mode label expected at $widthDp: $mw")
                report += " modeW=${mw.value}"
            }
        }
        return report
    }

    @Test
    fun composerChipsFitAtEveryPhoneWidthForEveryModeAndLongModel() {
        val modes = listOf("ask", "accept_edits", "plan", "auto", TMUX_MODE_BYPASS)
        val out = StringBuilder()
        for (w in listOf(320, 360, 390, 600)) runCatching { composerCase(w, TMUX_MODE_BYPASS, "Opus 5.5", "composer-bypass-$w") }
        for (w in listOf(320, 360, 390, 600)) for (m in modes) for (model in listOf("Opus 5.5", "Claude Sonnet 4.5 (1M context)")) {
            out.appendLine(runCatching { composerCase(w, m, model, null) }.getOrElse { "FAIL " + it.message })
        }
        System.getenv("V77_042_SHOTS")?.let { java.io.File(it, "composer-matrix.txt").writeText(out.toString()) }
        assertTrue("FAIL" !in out, out.toString())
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
