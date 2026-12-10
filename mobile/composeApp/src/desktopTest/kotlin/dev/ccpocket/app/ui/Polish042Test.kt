package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.ui.chat.USER_BUBBLE_TAG
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.Directories
import dev.ccpocket.protocol.DirectoryEntry
import dev.ccpocket.protocol.PermissionMode
import dev.ccpocket.protocol.SessionLive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PATH = "/tmp/x/gate/home/projects/demo-app/.v77-remote/inbox/5ba5356052fa8f92/image-0.jpg"

private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
    fun lum(c: androidx.compose.ui.graphics.Color): Double {
        fun ch(v: Float): Double = v.toDouble().let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }
    val l1 = lum(a); val l2 = lum(b)
    return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
}

/** 0.4.2 polish: image path in a user turn, one header family for every chat. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class Polish042Test {

    @Test
    fun inboxPathsAreStrippedAndCounted() {
        val s = splitInboxImageRefs("$PATH describe this picture")
        assertEquals(1, s.imageCount)
        assertEquals("describe this picture", s.text)
        val two = splitInboxImageRefs("@$PATH \"$PATH\" what differs?")
        assertEquals(2, two.imageCount)
        assertEquals("what differs?", two.text)
        val only = splitInboxImageRefs(PATH)
        assertEquals(1, only.imageCount)
        assertEquals("", only.text)
        // uploads that landed before the inbox moved to .v77-remote keep rendering as a photo chip
        val old = splitInboxImageRefs("/tmp/x/demo-app/.ccpocket/inbox/5ba5356052fa8f92/image-0.jpg and this?")
        assertEquals(1, old.imageCount)
        assertEquals("and this?", old.text)
        val plain = splitInboxImageRefs("look at /home/me/.ccpocket/notes.txt")
        assertEquals(0, plain.imageCount)
        assertEquals("look at /home/me/.ccpocket/notes.txt", plain.text)
    }

    private fun shot(name: String, node: androidx.compose.ui.test.SemanticsNodeInteraction) {
        System.getenv("V77_042_POLISH_SHOTS")?.let { dir ->
            val png = org.jetbrains.skia.Image.makeFromBitmap(node.captureToImage().asSkiaBitmap())
                .encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!
            java.io.File(dir, "$name.png").writeBytes(png.bytes)
        }
    }

    private fun chat(widthDp: Int, heightDp: Int, tag: String, dark: Boolean = true) = runDesktopComposeUiTest(widthDp, heightDp) {
        var contrastTx = 0.0
        var contrastTx2 = 0.0
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, PairedDaemon("wss://test.invalid", "acct", "pub", "dev", "cred", hostName = "demo")).apply {
                    receiveForTest(Directories(listOf(DirectoryEntry(path = "/w", name = "w", isDir = true))))
                    openSession("/w", "s1", agent = AgentKind.CLAUDE)
                    receiveForTest(SessionLive("c1", "/w", "s1", mode = PermissionMode.DEFAULT, executing = false))
                    connected.value = true
                    contextWindow.value = 200_000L
                    contextUsed.value = 84_000L
                    messages.add(ChatItem.User("$PATH describe this picture"))
                    messages.add(ChatItem.Assistant("Looks like a gradient."))
                    messages.add(ChatItem.User("A much longer follow-up question that keeps going and going so that it has to wrap onto several lines inside the bubble instead of stretching across the whole screen width, which is what a messenger would do."))
                }
            }
            PocketTheme(dark = dark) {
                contrastTx = contrast(dev.ccpocket.app.theme.Tok.tx, dev.ccpocket.app.theme.Tok.base)
                contrastTx2 = contrast(dev.ccpocket.app.theme.Tok.tx2, dev.ccpocket.app.theme.Tok.base)
                // the real app root paints the base surface; without it the shot renders on white
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(dev.ccpocket.app.theme.Tok.base),
                ) { ChatScreen(repo) }
            }
        }
        advanceFrameAndWait()
        waitForIdle()
        shot(tag, onRoot())
        // the raw path never reaches the screen; a Photo chip and the human text do
        assertTrue(onAllNodesWithTag("x").fetchSemanticsNodes().isEmpty())
        onAllNodesWithTag(INBOX_IMAGE_CHIP_TAG).assertCountEquals(1)
        onAllNodes(hasText(".v77-remote/inbox", substring = true)).assertCountEquals(0)
        onAllNodes(hasText("describe this picture", substring = true)).assertCountEquals(1)
        // messenger alignment: user bubbles hug the right edge and stay under the width cap; the agent stays left
        val bubbles = onAllNodesWithTag(USER_BUBBLE_TAG).fetchSemanticsNodes()
        assertEquals(2, bubbles.size)
        val cap = if (widthDp >= 600) minOf(widthDp * 0.7f, 640f) else widthDp * 0.8f
        for (b in bubbles) {
            val r = b.boundsInRoot
            assertTrue(r.right >= density.run { (widthDp - 24).dp.toPx() }, "user bubble not right-aligned: ${r.right}")
            assertTrue(r.width <= density.run { cap.dp.toPx() } + 1f, "bubble wider than cap $cap: ${r.width}")
        }
        val short = bubbles.minByOrNull { it.boundsInRoot.width }!!.boundsInRoot
        assertTrue(short.left > density.run { (widthDp * 0.4f).dp.toPx() }, "short bubble must hug its text on the right: ${short.left}")
        val agent = onAllNodes(hasText("Looks like a gradient.", substring = true)).fetchSemanticsNodes().first().boundsInRoot
        assertTrue(agent.left < density.run { 40.dp.toPx() }, "agent text must stay left: ${agent.left}")
        // agent and user text read on the real surface in this theme (WCAG AA 4.5:1; secondary 3:1 floor)
        assertTrue(contrastTx >= 4.5, "agent/primary text contrast ${contrastTx} in ${if (dark) "dark" else "light"} theme")
        assertTrue(contrastTx2 >= 3.0, "secondary text contrast ${contrastTx2}")
        // header family: usage ring, vertical more pill, no horizontal ellipsis glyph, "+" kept
        onAllNodes(hasContentDescription("Context")).assertCountEquals(1)
        onAllNodes(hasContentDescription("More")).assertCountEquals(1)
        // the header ring is the ONLY usage indicator: no second ring beside the paperclip
        onAllNodes(hasContentDescription("Context usage", substring = true)).assertCountEquals(0)
    }

    @Test fun lightThemePhoneAndWideAreReadable() {
        chat(390, 760, "after-phone-390-light", dark = false)
        chat(1280, 800, "after-desktop-1280-light", dark = false)
    }

    @Test fun phoneChatShowsPhotoChipAndSharedHeaderPills() = chat(390, 760, "after-phone-390")

    @Test fun wideChatShowsPhotoChipAndSharedHeaderPills() = chat(1280, 800, "after-desktop-1280")
}
