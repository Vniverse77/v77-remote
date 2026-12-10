package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.DemoData
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.continue_here
import dev.ccpocket.app.resources.thread_held_by
import dev.ccpocket.app.resources.thread_row_held
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.chat.TOOL_PROCESS_GROUP_TAG
import dev.ccpocket.app.ui.session.IMPORTED_CONTINUE_TAG
import dev.ccpocket.app.ui.session.IMPORTED_HELD_TAG
import dev.ccpocket.protocol.AGENT_LAUNCH_VERSION
import dev.ccpocket.protocol.DaemonInfo
import dev.ccpocket.protocol.ThreadList
import dev.ccpocket.protocol.ThreadTranscriptGet
import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxSession
import dev.ccpocket.protocol.TmuxSessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ImportedThreadUiTest {
    private fun account() = PairedDaemon(
        relay = "wss://test.invalid", accountId = "acct-demo-3b", daemonPub = "pub-demo", deviceId = "dev-demo",
        credential = "cred-demo", hostName = "workstation-01",
    )

    private fun seed(repo: PocketRepository) {
        repo.receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION, supportsThreadHistory = true))
        repo.receiveForTest(
            TmuxSessions(
                listOf(
                    TmuxSession(
                        id = "claude:api", label = "Claude RC", socket = "claude", session = "api", agent = "claude",
                        cwd = "/home/vniverse/projects/v77-remote", workdir = "/home/vniverse/projects/v77-remote",
                        sessionId = "s-live", state = TmuxAgentState(model = "Opus 5.5", modelId = "claude-opus-5-5"),
                    ),
                ),
            ),
        )
        repo.receiveForTest(ThreadList("th-1", null, DemoData.threads()))
    }

    /** The reply the daemon would send to the open thread's first page. */
    private fun deliver(repo: PocketRepository, id: String) {
        val st = repo.importedThread.value!!
        if (!st.loading.value) return
        val reply = DemoData.threadTranscript(ThreadTranscriptGet(st.pendingRequest!!, st.entry.agent, id))
        repo.receiveForTest(reply)
    }

    @Test
    fun a_thread_row_opens_a_read_only_chat_that_folds_the_work_and_offers_continue_when_free() = runDesktopComposeUiTest(1440, 900) {
        mainClock.autoAdvance = false
        lateinit var repo: PocketRepository
        setContent {
            val scope = rememberCoroutineScope()
            repo = remember { PocketRepository(scope).also { it.enterDemo() } }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) { ContentRouter(repo) }
            }
        }
        advanceFrameAndWait()
        // old conversations are rows of the sidebar, held ones say who holds them
        assertPresent("Fix retry backoff in the worker pool", substring = true)
        assertPresent(str(Res.string.thread_row_held, "claude-main"), substring = true)
        onAllNodes(androidx.compose.ui.test.hasText("Fix retry backoff in the worker pool", substring = true)).onFirst().performClick()
        advanceFrameAndWait()
        assertNotNull(repo.importedThread.value)
        deliver(repo, DemoData.THREAD_FREE_ID)
        advanceFrameAndWait()
        // 38 + 92 + 66 = 196 s, and the clean answer stays visible
        assertPresent("Worked for 3m 16s", substring = true)
        assertPresent("Backoff is in", substring = true)
        assertFalse(present("RetryPolicy.kt", substring = true))
        onNodeWithTag(TOOL_PROCESS_GROUP_TAG).performClick()
        advanceFrameAndWait()
        assertPresent("RetryPolicy.kt", substring = true)
        // free thread: the bar offers "Continue here", there is no composer
        assertTrue(onAllNodesWithTag(IMPORTED_CONTINUE_TAG).fetchSemanticsNodes().isNotEmpty())
        assertFalse(onAllNodesWithTag(IMPORTED_HELD_TAG).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun a_held_thread_is_read_only_with_the_holder_named_and_no_continue() = runDesktopComposeUiTest(390, 844) {
        mainClock.autoAdvance = false
        lateinit var repo: PocketRepository
        setContent {
            val scope = rememberCoroutineScope()
            repo = remember { PocketRepository(scope).also { it.enterDemo() } }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) { ContentRouter(repo) }
            }
        }
        advanceFrameAndWait()
        repo.openImportedThread(DemoData.threads().first { it.heldBy != null })
        deliver(repo, DemoData.THREAD_HELD_ID)
        advanceFrameAndWait()
        assertPresent(str(Res.string.thread_held_by, "claude-main"), substring = true)
        assertTrue(onAllNodesWithTag(IMPORTED_HELD_TAG).fetchSemanticsNodes().isNotEmpty())
        assertFalse(onAllNodesWithTag(IMPORTED_CONTINUE_TAG).fetchSemanticsNodes().isNotEmpty(), "a held thread never offers Continue")
        assertFalse(present(str(Res.string.continue_here)))
    }

    @Test
    fun a_failed_read_shows_a_short_reason_with_retry() = runDesktopComposeUiTest(390, 844) {
        mainClock.autoAdvance = false
        lateinit var repo: PocketRepository
        setContent {
            val scope = rememberCoroutineScope()
            repo = remember { PocketRepository(scope, account()).also(::seed) }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) { ContentRouter(repo) }
            }
        }
        advanceFrameAndWait()
        repo.openImportedThread(DemoData.threads().first())
        val st = repo.importedThread.value!!
        repo.receiveForTest(dev.ccpocket.protocol.ThreadTranscript(st.pendingRequest!!, ok = false, error = "too_large"))
        advanceFrameAndWait()
        assertPresent("too large", substring = true)
        assertTrue(onAllNodesWithTag("imported-retry").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun renderPhase3bScreenshots() {
        val outPath = System.getenv("V77_3B_SHOTS") ?: return
        val outDir = File(outPath).apply { mkdirs() }
        val prev = Locale.getDefault(); Locale.setDefault(Locale.ENGLISH)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            fun capture(name: String, w: Int, h: Int, scale: Float, dc: LayoutDeviceClass, openId: String?, content: @androidx.compose.runtime.Composable (PocketRepository) -> Unit) {
                val repo = PocketRepository(scope).also { it.enterDemo() }
                if (openId != null) {
                    repo.openImportedThread(DemoData.threads().first { it.threadId == openId })
                    deliver(repo, openId)
                }
                val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(dc)) { content(repo) }
                    }
                }
                try {
                    Snapshot.sendApplyNotifications(); scene.render(0L)
                    Snapshot.sendApplyNotifications(); scene.render(250_000_000L)
                    Snapshot.sendApplyNotifications()
                    val png = scene.render(350_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("encode $name")
                    File(outDir, name).writeBytes(png.bytes)
                } finally { scene.close() }
            }
            capture("3b-imported-desktop-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN, DemoData.THREAD_FREE_ID) { ContentRouter(it) }
            capture("3b-imported-held-desktop-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN, DemoData.THREAD_HELD_ID) { ContentRouter(it) }
            capture("3b-imported-phone-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE, DemoData.THREAD_FREE_ID) { ContentRouter(it) }
            capture("3b-imported-held-phone-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE, DemoData.THREAD_HELD_ID) { ContentRouter(it) }
            capture("3b-sidebar-threads-phone-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE, null) { ContentRouter(it) }
        } finally {
            scope.cancel(); Locale.setDefault(prev)
        }
    }
}
