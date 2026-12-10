package dev.ccpocket.app.desktop

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.platform.testTag
import dev.ccpocket.app.media.PastedItem
import dev.ccpocket.app.media.imagePasteReceiver
import dev.ccpocket.app.media.pastedImageBytes
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun png(w: Int = 8, h: Int = 6): ByteArray {
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
}

private class FakeClip(private val flavor: DataFlavor, private val data: Any) : Transferable {
    override fun getTransferDataFlavors() = arrayOf(flavor)
    override fun isDataFlavorSupported(f: DataFlavor) = f == flavor
    override fun getTransferData(f: DataFlavor): Any = if (f == flavor) data else throw java.awt.datatransfer.UnsupportedFlavorException(f)
}

/** Desktop paste/attach logic with an injected clipboard (no real system clipboard involved). */
@OptIn(ExperimentalTestApi::class, ExperimentalEncodingApi::class, ExperimentalComposeUiApi::class)
class ImagePasteDesktopTest {

    @AfterTest
    fun restore() {
        clipboardContentsSource = { java.awt.Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }
    }

    @Test
    fun bitmapOnTheClipboardBecomesOnePng() {
        val img = BufferedImage(10, 4, BufferedImage.TYPE_INT_ARGB)
        val out = clipboardImages { FakeClip(DataFlavor.imageFlavor, img) }
        assertEquals(1, out.size)
        val back = ImageIO.read(out[0].inputStream())
        assertEquals(10, back.width); assertEquals(4, back.height)
    }

    @Test
    fun copiedImageFilesAreReadAndOtherFilesIgnored() {
        val dir = kotlin.io.path.createTempDirectory("v77-paste").toFile()
        try {
            val a = File(dir, "a.png").apply { writeBytes(png()) }
            val b = File(dir, "notes.txt").apply { writeText("x") }
            val out = clipboardImages { FakeClip(DataFlavor.javaFileListFlavor, listOf(a, b)) }
            assertEquals(1, out.size)
            assertContentEquals(a.readBytes(), out[0])
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun plainTextOrEmptyClipboardYieldsNothing() {
        assertTrue(clipboardImages { StringSelection("hello") }.isEmpty())
        assertTrue(clipboardImages { null }.isEmpty())
    }

    @Test
    fun ctrlVWithAnImageAttachesItAndTextPasteFallsThrough() = runComposeUiTest {
        val got = mutableListOf<List<ByteArray>>()
        setContent {
            BasicTextField(
                state = rememberTextFieldState(),
                modifier = Modifier.testTag("field").imagePasteReceiver { got += it },
            )
        }
        val field = onNodeWithTag("field")
        field.requestFocus()
        clipboardContentsSource = { FakeClip(DataFlavor.imageFlavor, BufferedImage(5, 5, BufferedImage.TYPE_INT_ARGB)) }
        field.performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.V); keyUp(Key.V); keyUp(Key.CtrlLeft) }
        waitForIdle()
        assertEquals(1, got.size, "an image paste reaches the attach callback")
        assertEquals(1, got[0].size)
        // plain text on the clipboard: the receiver must NOT consume it
        clipboardContentsSource = { StringSelection("just text") }
        field.performKeyInput { keyDown(Key.CtrlLeft); keyDown(Key.V); keyUp(Key.V); keyUp(Key.CtrlLeft) }
        waitForIdle()
        assertEquals(1, got.size, "a text paste attaches nothing")
    }

    // ---- browser blob -> attachment conversion (shared with the web paste handler) ----

    @Test
    fun pastedItemsKeepOnlyDecodableImages() {
        val bytes = png()
        val b64 = Base64.Default.encode(bytes)
        val out = pastedImageBytes(
            listOf(
                PastedItem("image/png", b64),
                PastedItem("text/plain", Base64.Default.encode("hi".encodeToByteArray())),
                PastedItem("image/png", ""),
                PastedItem("image/jpeg", "!!not base64!!"),
            ),
        )
        assertEquals(1, out.size)
        assertContentEquals(bytes, out[0])
    }
}
