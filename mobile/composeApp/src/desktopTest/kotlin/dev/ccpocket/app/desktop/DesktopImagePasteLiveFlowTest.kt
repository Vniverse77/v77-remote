package dev.ccpocket.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ccpocket.app.data.FleetCoordinator
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.theme.PocketTheme
import java.awt.Color
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Live walkthrough of image paste on the desktop composer, fully offscreen (no window, no real clipboard):
 * pair with the test daemon, open the demo session, press Ctrl+V with an image on an injected clipboard,
 * see the chip, send, and read the fake agent's "images=1" echo.
 * Skipped unless V77_UT_HOST and V77_UT_MINT are set (same contract as [DesktopPairingUserFlowTest]).
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DesktopImagePasteLiveFlowTest {

    private val shots: File? = System.getenv("V77_UT_SHOTS")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }

    private fun ComposeUiTest.shot(name: String) {
        val dir = shots ?: return
        waitForIdle()
        ImageIO.write(onNodeWithTag("ut-root").captureToImage().toAwtImage(), "png", File(dir, "$name.png"))
    }

    private fun mintCode(script: String): String {
        val out = File.createTempFile("v77-ut-pair", ".txt")
        ProcessBuilder(script, out.absolutePath).redirectErrorStream(true).start()
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            Regex("code:\\s+(\\d{3}) (\\d{3})").find(out.readText())?.let { return it.groupValues[1] + it.groupValues[2] }
            Thread.sleep(300)
        }
        error("no pairing code printed")
    }

    private fun colourful(): BufferedImage {
        val img = BufferedImage(320, 200, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 320) for (y in 0 until 200) img.setRGB(x, y, Color(x * 255 / 320, y * 255 / 200, 160).rgb)
        return img
    }

    private class ImageClip(private val img: BufferedImage) : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.imageFlavor
        override fun getTransferData(f: DataFlavor): Any = img
    }

    @Test
    fun liveCtrlVOfAnImageReachesTheAgent() {
        val host = System.getenv("V77_UT_HOST")?.takeIf { it.isNotBlank() } ?: return
        val mint = System.getenv("V77_UT_MINT")?.takeIf { it.isNotBlank() } ?: return
        runComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val fleet = FleetCoordinator(scope, PocketRepository(scope)).also {
                it.promoteHotSatellites = true
                dev.ccpocket.app.data.FleetRuntime.coordinator = it
                it.start()
            }
            val model = RepoDesktopModel(fleet.primary, scope, fleet, FakeDesktopStore())
            setContent {
                PocketTheme {
                    androidx.compose.foundation.layout.Box(Modifier.testTag("ut-root")) {
                        val repo = fleet.primary
                        val connected by repo.sessionActive
                        if (connected) {
                            DesktopShell(
                                repo = repo, model = model, settingsRequested = false, onSettingsClosed = {},
                                sidebarCollapsed = false, newSessionOpen = false, onNewSession = { _, _ -> },
                            )
                        } else ConnectPanel(repo)
                    }
                }
            }
            try {
                val code = mintCode(mint)
                onAllNodes(hasSetTextAction())[0].requestFocus(); onAllNodes(hasSetTextAction())[0].performTextInput(host)
                onAllNodes(hasSetTextAction())[1].requestFocus(); onAllNodes(hasSetTextAction())[1].performTextInput(code)
                waitUntil(timeoutMillis = 60_000) { fleet.primary.sessionActive.value }
                shot("d00-connected")
                // open a fresh direct conversation in the demo folder (what the New session popover does)
                val dir = System.getenv("V77_UT_DIR") ?: error("V77_UT_DIR")
                model.newSession(dir, dev.ccpocket.protocol.AgentKind.CLAUDE, dev.ccpocket.protocol.PermissionMode.DEFAULT, null, null, null)
                waitUntil(timeoutMillis = 30_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                shot("d01-session-open-empty-composer")
                // a clipboard holding an image, then the real Ctrl+V key path of the composer
                clipboardContentsSource = { ImageClip(colourful()) }
                val field = onAllNodes(hasSetTextAction())[0]
                field.requestFocus()
                field.performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.V); keyUp(Key.V); keyUp(Key.CtrlLeft) }
                waitUntil(timeoutMillis = 15_000) { fleet.primary.pendingImages.isNotEmpty() }
                shot("d02-after-ctrl-v-image-chip")
                field.performTextInput("what is in this picture")
                shot("d03-prompt-typed-with-image")
                onNodeWithTag(dev.ccpocket.app.ui.chat.COMPOSER_SEND_BTN_TAG).performClick()
                waitUntil(timeoutMillis = 25_000) { onAllNodes(hasText("images=1", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                shot("d04-agent-received-one-image")
                assertTrue(true)
            } finally {
                clipboardContentsSource = { java.awt.Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }
                scope.cancel()
            }
        }
    }
}
