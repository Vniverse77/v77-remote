package dev.ccpocket.app.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.asSkiaBitmap
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.present
import dev.ccpocket.app.theme.PocketTheme
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
class DesktopFilePreviewTest {

    @Test
    fun switchingDocumentsReplacesTheBodyAndMissingFilesShowAnError() {
        val base = createTempDirectory("ccpocket-md-switch").toFile()
        try {
            val first = File(base, "first.md").apply { writeText("# First document") }
            val second = File(base, "second.md").apply { writeText("# Second document") }
            val state = DesktopFilePreviewState().apply { open(first) }
            runDesktopComposeUiTest(width = 1000, height = 700) {
                setContent {
                    PocketTheme {
                        DesktopFilePreviewLayout(state) { Box(Modifier.fillMaxSize().testTag("chat")) }
                    }
                }
                waitUntil(timeoutMillis = 5_000) { present("First document") }
                runOnIdle { state.open(second) }
                waitUntil(timeoutMillis = 5_000) { present("Second document") }
                onNodeWithText("First document").assertDoesNotExist()
                second.delete()
                onNodeWithTag("file-preview-refresh").performClick()
                waitUntil(timeoutMillis = 5_000) { present("file no longer exists") }
                onNodeWithTag("chat").assertIsDisplayed()
            }
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun headerCopiesTheDocumentsAbsolutePath() {
        val base = createTempDirectory("ccpocket-md-copy").toFile()
        try {
            val doc = File(base, "docs/说明.md").apply { parentFile.mkdirs(); writeText("# Copy my path") }
            val state = DesktopFilePreviewState().apply { open(doc) }
            @Suppress("DEPRECATION")
            val clipboard = object : ClipboardManager {
                var copied: AnnotatedString? = null
                override fun getText() = copied
                override fun setText(annotatedString: AnnotatedString) { copied = annotatedString }
            }
            runDesktopComposeUiTest(width = 1000, height = 700) {
                setContent {
                    CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                        PocketTheme {
                            DesktopFilePreviewLayout(state) { Box(Modifier.fillMaxSize().testTag("chat")) }
                        }
                    }
                }
                waitUntil(timeoutMillis = 5_000) { present("Copy my path") }
                onNodeWithTag("file-preview-copy-path").performClick()
                waitForIdle()
                assertEquals(doc.absoluteFile.normalize().path, clipboard.copied?.text)
            }
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun previewIsRememberedPerConversationAcrossSwitches() {
        val base = createTempDirectory("ccpocket-md-convo").toFile()
        try {
            val docA = File(base, "a.md").apply { writeText("# Project A notes") }
            val docB = File(base, "b.md").apply { writeText("# Project B notes") }
            val convo = mutableStateOf("A")
            val state = DesktopFilePreviewState { convo.value }
            runDesktopComposeUiTest(width = 1000, height = 700) {
                setContent {
                    PocketTheme {
                        DesktopFilePreviewLayout(state) { Box(Modifier.fillMaxSize().testTag("chat")) }
                    }
                }
                runOnIdle { state.open(docA) }
                waitUntil(timeoutMillis = 5_000) { present("Project A notes") }
                // switching projects: B has no document of its own, so the dock is absent — A's is not carried over
                runOnIdle { convo.value = "B" }
                waitForIdle()
                onNodeWithTag("desktop-file-preview").assertDoesNotExist()
                runOnIdle { state.open(docB) }
                waitUntil(timeoutMillis = 5_000) { present("Project B notes") }
                // back on A, the document opened there is still open
                runOnIdle { convo.value = "A" }
                waitUntil(timeoutMillis = 5_000) { present("Project A notes") }
                onNodeWithText("Project B notes").assertDoesNotExist()
                // closing on A only forgets A's document; B keeps its own
                onNodeWithTag("file-preview-close").performClick()
                onNodeWithTag("desktop-file-preview").assertDoesNotExist()
                runOnIdle { convo.value = "B" }
                waitUntil(timeoutMillis = 5_000) { present("Project B notes") }
            }
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun localReadIsBoundedAndDoesNotSplitUtf8Characters() {
        val base = createTempDirectory("ccpocket-md-read").toFile()
        try {
            val file = File(base, "large.md").apply { writeText("文".repeat(100_000)) }
            val content = readDesktopMarkdown(file)
            assertTrue(content.ok)
            assertTrue(content.truncated)
            assertEquals(300_000L, content.totalBytes)
            assertEquals("文".repeat(DESKTOP_MARKDOWN_MAX_BYTES / 3), content.text)
            file.writeText("# 中文文档\n完整正文")
            val short = readDesktopMarkdown(file)
            assertEquals(file.readText(), short.text)
            assertFalse(short.truncated)
            file.delete()
            assertFalse(readDesktopMarkdown(file).ok)
        } finally {
            base.deleteRecursively()
        }
    }
}
