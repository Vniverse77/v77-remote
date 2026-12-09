package dev.ccpocket.app.ui

import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import dev.ccpocket.app.resources.fl_waiting_many
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.action_back
import dev.ccpocket.app.resources.chat_code_wrap_off
import dev.ccpocket.app.resources.chat_code_wrap_on
import dev.ccpocket.app.resources.chat_composer_placeholder
import dev.ccpocket.app.resources.chat_project_add_script
import dev.ccpocket.app.resources.chat_project_init_git
import dev.ccpocket.app.resources.chat_project_open_folder
import dev.ccpocket.app.resources.jump_to_latest
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.chat.CHAT_BREADCRUMB_TAG
import dev.ccpocket.app.ui.chat.CHAT_PROJECT_MENU_BTN_TAG
import dev.ccpocket.app.ui.chat.CHAT_TOAST_TAG
import dev.ccpocket.app.ui.chat.COMPOSER_ATTACH_BTN_TAG
import dev.ccpocket.app.ui.chat.COMPOSER_MIC_BTN_TAG
import dev.ccpocket.app.ui.chat.COMPOSER_SEND_BTN_TAG
import dev.ccpocket.app.ui.chat.ChatProjectMenuCard
import dev.ccpocket.app.ui.chat.INLINE_MODEL_PICKER_BTN_TAG
import dev.ccpocket.app.ui.chat.INLINE_MODEL_PICKER_MENU_TAG
import dev.ccpocket.app.ui.chat.TOOL_PROCESS_GROUP_TAG
import dev.ccpocket.app.ui.chat.formatWorkedDuration
import dev.ccpocket.protocol.AGENT_LAUNCH_VERSION
import dev.ccpocket.protocol.AgentCatalog
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.DaemonInfo
import dev.ccpocket.protocol.Frame
import dev.ccpocket.protocol.PermissionMode
import dev.ccpocket.protocol.SessionLive
import dev.ccpocket.protocol.SessionSetModel
import dev.ccpocket.protocol.SessionSetModelResult
import dev.ccpocket.protocol.SetTmuxModel
import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxSession
import dev.ccpocket.protocol.TmuxSessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ChatPhase2bUiTest {

    private val demoWorkdir = "/home/alex/projects/cloud-api"
    private val demoHost = "workstation-01"
    private val demoConvo = "c-demo-2b"

    private fun demoAccount() = PairedDaemon(
        relay = "wss://test.invalid",
        accountId = "acct-demo-2b",
        daemonPub = "pub-demo",
        deviceId = "dev-demo",
        credential = "cred-demo",
        hostName = demoHost,
    )

    private fun seedRichChat(
        repo: PocketRepository,
        withScrollableOverflow: Boolean = false,
        compactReply: Boolean = false,
    ) {
        repo.receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION))
        repo.receiveForTest(
            SessionLive(
                convoId = demoConvo,
                workdir = demoWorkdir,
                sessionId = "s-demo-2b",
                mode = PermissionMode.DEFAULT,
                executing = false,
                model = "claude-opus-5-5",
                effort = "medium",
                agent = AgentKind.CLAUDE,
                contextUsed = 48_200,
                contextWindow = 200_000,
            ),
        )
        repo.chatTitle.value = "Fix retry backoff in worker pool"
        repo.effort.value = "medium"
        repo.messages.clear()

        if (withScrollableOverflow) {
            repo.messages.add(ChatItem.User("Can you review the retry policy in worker pool and check why jobs stall after a transient 503?"))
            repo.messages.add(
                ChatItem.Tool(
                    tool = "Read",
                    preview = "src/pool/RetryPolicy.kt",
                    ok = true,
                    output = "class RetryPolicy(val maxAttempts: Int = 3, val baseDelayMs: Long = 250L)",
                    durationSeconds = 4,
                ),
            )
            repo.messages.add(
                ChatItem.Assistant(
                    """
                    I checked `RetryPolicy.kt`. The base delay is `250ms`, and the cap was missing for exponential growth when jitter is disabled.

                    - Current attempts: **3** before dead-lettering.
                    - Missing jitter causes synchronized bursts across worker threads.
                    """.trimIndent(),
                ),
            )
        }

        repo.messages.add(
            ChatItem.User(
                "Add exponential backoff with capped jitter and update the unit tests so flaky network spikes never deadlock the pool.",
            ),
        )
        repo.messages.add(
            ChatItem.Tool(
                tool = "Read",
                preview = "src/pool/WorkerPool.kt",
                ok = true,
                output = "fun submit(job: Job) { retryExecutor.runWithBackoff(job) }",
                durationSeconds = 38,
            ),
        )
        repo.messages.add(
            ChatItem.Tool(
                tool = "Edit",
                preview = "src/pool/RetryPolicy.kt",
                ok = true,
                output = "Updated nextDelayMs() with decorrelated jitter capped at 15_000 ms.",
                durationSeconds = 92,
            ),
        )
        repo.messages.add(
            ChatItem.Tool(
                tool = "Bash",
                preview = "./gradlew :worker:test --tests '*RetryPolicyTest*'",
                ok = true,
                output = "BUILD SUCCESSFUL in 6s\n12 tests completed, 0 failed",
                durationSeconds = 66,
            ),
        )
        val replyText = if (compactReply) {
            """
            Updated the retry backoff and verified the worker pool tests.

            ## Summary of changes
            - **Capped delay**: `nextDelayMs()` caps at `15s`.
            - **Full jitter**: Deterministic seed in `RetryPolicy`.

            ```kotlin
            fun nextDelayMs(attempt: Int, rand: Double): Long {
                val exp = (baseDelayMs * (1L shl attempt)).coerceAtMost(maxDelayMs)
                return (exp * (0.5 + 0.5 * rand)).toLong()
            }
            ```

            All 12 tests pass without flakes.
            """.trimIndent()
        } else {
            """
            Updated the retry backoff and verified the worker pool tests.

            ## Summary of changes
            - **Capped exponential delay**: `nextDelayMs()` now doubles from `250ms` up to a hard `15s` ceiling so long outages cannot overflow timeouts.
            - **Full jitter**: Added deterministic seed injection in `RetryPolicy` so production spreads retries while tests stay reproducible.
            - **Test coverage**: Added 4 new cases in `RetryPolicyTest.kt` covering 503 bursts, cap enforcement, and cancellation.

            ```kotlin
            fun nextDelayMs(attempt: Int, random: Double): Long {
                val exp = (baseDelayMs * (1L shl attempt.coerceAtMost(10))).coerceAtMost(maxDelayMs)
                return (exp * (0.5 + 0.5 * random)).toLong().coerceAtLeast(baseDelayMs)
            }
            ```

            All 12 tests pass without flakes.
            """.trimIndent()
        }
        repo.messages.add(ChatItem.Assistant(replyText))
    }

    private fun seedDemoSidebarSessions(repo: PocketRepository) {
        repo.receiveForTest(
            TmuxSessions(
                listOf(
                    TmuxSession(
                        id = "claude:api",
                        label = "Claude RC",
                        socket = "claude",
                        session = "api",
                        agent = "claude",
                        cwd = "/home/alex/projects/cloud-api",
                        workdir = "/home/alex/projects/cloud-api",
                        sessionId = "s-demo-2b",
                        state = TmuxAgentState(
                            model = "Opus 5.5",
                            modelId = "claude-opus-5-5",
                            effort = "medium",
                            mode = "auto",
                            contextPercent = 24,
                        ),
                    ),
                    TmuxSession(
                        id = "agy:web",
                        label = "Antigravity RC",
                        socket = "agy",
                        session = "web",
                        agent = "agy",
                        cwd = "/home/alex/projects/web-console",
                        workdir = "/home/alex/projects/web-console",
                        sessionId = "s-demo-web",
                        state = TmuxAgentState(
                            model = "Gemini 4 Neon",
                            effort = "high",
                            mode = "plan",
                            contextPercent = 18,
                        ),
                    ),
                ),
            ),
        )
    }

    @Test
    fun formatWorkedDurationHandlesSecondsMinutesAndHours() {
        assertEquals("42s", formatWorkedDuration(42))
        assertEquals("3m 16s", formatWorkedDuration(196))
        assertEquals("2m", formatWorkedDuration(120))
        assertEquals("1h 4m", formatWorkedDuration(3840))
    }

    @Test
    fun headerShowsBreadcrumbHidesBackInTwoPaneAndOpensProjectMenu() {
        // Two-pane desktop mode: breadcrumb visible, back arrow hidden
        runDesktopComposeUiTest(1440, 900) {
            mainClock.autoAdvance = false
            setContent {
                val scope = rememberCoroutineScope()
                val repo = remember {
                    PocketRepository(scope, demoAccount()).apply {
                        seedRichChat(this)
                    }
                }
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                        ChatScreen(repo)
                    }
                }
            }
            advanceFrameAndWait()
            assertTrue(onAllNodesWithTag(CHAT_BREADCRUMB_TAG).fetchSemanticsNodes().isNotEmpty())
            assertPresent("cloud-api", substring = true)
            assertPresent("Fix retry backoff in worker pool", substring = true)
            assertTrue(
                onAllNodes(hasContentDescription(str(Res.string.action_back))).fetchSemanticsNodes().isEmpty(),
                "Back button must be hidden in two-pane mode",
            )

            // Open project menu and verify host + stub items
            onNodeWithTag(CHAT_PROJECT_MENU_BTN_TAG).performClick()
            advanceFrameAndWait()
            assertPresent(demoHost, substring = true)
            assertPresent(str(Res.string.chat_project_open_folder))
            assertPresent(str(Res.string.chat_project_add_script))
            assertPresent(str(Res.string.chat_project_init_git))

            // Tapping a stub shows toast
            onAllNodes(hasText(str(Res.string.chat_project_open_folder))).onFirst().performClick()
            advanceFrameAndWait()
            assertTrue(onAllNodesWithTag(CHAT_TOAST_TAG).fetchSemanticsNodes().isNotEmpty())
        }

        // Phone single-pane mode: back arrow visible
        runDesktopComposeUiTest(390, 844) {
            mainClock.autoAdvance = false
            setContent {
                val scope = rememberCoroutineScope()
                val repo = remember {
                    PocketRepository(scope, demoAccount()).apply {
                        seedRichChat(this)
                    }
                }
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                        ChatScreen(repo)
                    }
                }
            }
            advanceFrameAndWait()
            assertTrue(
                onAllNodes(hasContentDescription(str(Res.string.action_back))).fetchSemanticsNodes().isNotEmpty(),
                "Back button must be shown on phone",
            )
        }
    }

    @Test
    fun workedForBlockCollapsesToolsAndExpandsOnTapAndCodeWrapToggles() = runDesktopComposeUiTest(390, 960) {
        mainClock.autoAdvance = false
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, demoAccount()).apply {
                    seedRichChat(this, compactReply = true)
                }
            }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    ChatScreen(repo)
                }
            }
        }
        advanceFrameAndWait()

        // 38 + 92 + 66 = 196s -> "Worked for 3m 16s"
        assertPresent("Worked for 3m 16s", substring = true)
        // Final assistant text stays visible while tools are folded
        assertPresent("Summary of changes", substring = true)
        assertFalse(present("WorkerPool.kt", substring = true))

        // Composer controls present
        assertPresent(str(Res.string.chat_composer_placeholder))
        assertPresent("Opus 5.5", substring = true)
        assertPresent("Medium", substring = true)
        assertTrue(onAllNodesWithTag(COMPOSER_ATTACH_BTN_TAG).fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithTag(INLINE_MODEL_PICKER_BTN_TAG).fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithTag(COMPOSER_MIC_BTN_TAG).fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithTag(COMPOSER_SEND_BTN_TAG).fetchSemanticsNodes().isNotEmpty())

        // Tap "Worked for 3m 16s" -> expands tools
        onNodeWithTag(TOOL_PROCESS_GROUP_TAG).performClick()
        advanceFrameAndWait()
        assertPresent("WorkerPool.kt", substring = true)
        assertPresent("RetryPolicy.kt", substring = true)

        // Code block wrap toggle switches between wrap on and wrap off
        assertTrue(onAllNodes(hasContentDescription(str(Res.string.chat_code_wrap_on))).fetchSemanticsNodes().isNotEmpty())
        onNodeWithTag(CODE_WRAP_TOGGLE_TAG).performClick()
        advanceFrameAndWait()
        assertTrue(onAllNodes(hasContentDescription(str(Res.string.chat_code_wrap_off))).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun scrollToEndPillAppearsWhenScrolledUp() = runDesktopComposeUiTest(390, 700) {
        mainClock.autoAdvance = false
        val listState = LazyListState()
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, demoAccount()).apply {
                    seedRichChat(this, withScrollableOverflow = true)
                }
            }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    ChatScreen(repo, listStateForTest = listState)
                }
            }
        }
        mainClock.advanceTimeBy(250)
        advanceFrameAndWait()
        // Scroll to top away from the bottom -> "Scroll to end" pill shows
        runOnUiThread { runBlocking { listState.scrollToItem(0, 0) } }
        advanceFrameAndWait()
        assertTrue(onAllNodesWithTag("scroll-to-end-pill").fetchSemanticsNodes().isNotEmpty())
        assertPresent(str(Res.string.jump_to_latest))
    }

    @Test
    fun tmuxInlineModelPickerUsesProtocol04SessionSetModelAndShowsErrorToast() = runDesktopComposeUiTest(420, 844) {
        mainClock.autoAdvance = false
        val sent = mutableListOf<Frame>()
        lateinit var repoRef: PocketRepository
        val tmuxId = "claude:demo"
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, demoAccount()).apply {
                    onSendForTest = { sent.add(it) }
                    receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION))
                    receiveForTest(
                        AgentCatalog(
                            listOf(
                                AgentInfo("claude", "Claude", installed = true, loggedIn = true, models = listOf("opus", "sonnet", "haiku")),
                            ),
                        ),
                    )
                    val session = TmuxSession(
                        id = tmuxId,
                        label = "Claude RC",
                        socket = "claude",
                        session = "demo",
                        agent = "claude",
                        cwd = demoWorkdir,
                        workdir = demoWorkdir,
                        sessionId = "s-tmux-1",
                        state = TmuxAgentState(
                            model = "Opus 5.5",
                            modelId = "claude-opus-4-6",
                            effort = "medium",
                            modes = listOf("ask", "auto"),
                            mode = "auto",
                        ),
                    )
                    receiveForTest(TmuxSessions(listOf(session)))
                    receiveForTest(
                        SessionLive(
                            convoId = "c-tmux",
                            workdir = demoWorkdir,
                            sessionId = "s-tmux-1",
                            mode = PermissionMode.DEFAULT,
                            executing = false,
                            model = "claude-opus-4-6",
                            agent = AgentKind.CLAUDE,
                            observing = true,
                        ),
                    )
                    chatTitle.value = "Claude RC"
                }
            }
            repoRef = repo
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    ChatScreen(repo)
                }
            }
        }
        advanceFrameAndWait()

        // Inline model + effort chip shows "Opus" + "Medium"
        assertPresent("Medium", substring = true)
        onNodeWithTag(INLINE_MODEL_PICKER_BTN_TAG).performClick()
        advanceFrameAndWait()
        assertTrue(onAllNodesWithTag(INLINE_MODEL_PICKER_MENU_TAG).fetchSemanticsNodes().isNotEmpty())

        // Pick Sonnet -> sends protocol 0.4 SessionSetModel
        onAllNodes(hasText("Sonnet", substring = true)).onFirst().performClick()
        advanceFrameAndWait()
        val setModelFrame = sent.filterIsInstance<SessionSetModel>().firstOrNull()
        assertTrue(setModelFrame != null, "Expected SessionSetModel frame on protocol 0.4 daemon, sent=$sent")
        assertEquals(tmuxId, setModelFrame.sessionRef)
        assertEquals("sonnet", setModelFrame.model)

        // Daemon replies with error -> error toast displayed
        runOnUiThread { repoRef.receiveForTest(SessionSetModelResult(ok = false, error = "busy")) }
        advanceFrameAndWait()
        assertTrue(onAllNodesWithTag(CHAT_TOAST_TAG).fetchSemanticsNodes().isNotEmpty())
        assertPresent("busy", substring = true)
    }

    @Test
    fun oldDaemonNeverSendsProtocol04SessionSetModel() = runDesktopComposeUiTest(420, 844) {
        mainClock.autoAdvance = false
        val sent = mutableListOf<Frame>()
        val tmuxId = "claude:legacy"
        setContent {
            val scope = rememberCoroutineScope()
            val repo = remember {
                PocketRepository(scope, demoAccount()).apply {
                    onSendForTest = { sent.add(it) }
                    receiveForTest(DaemonInfo(agentLaunchVersion = 0))
                    val session = TmuxSession(
                        id = tmuxId,
                        label = "Legacy RC",
                        socket = "claude",
                        session = "legacy",
                        agent = "claude",
                        cwd = demoWorkdir,
                        workdir = demoWorkdir,
                        sessionId = "s-legacy-1",
                        state = TmuxAgentState(
                            model = "Opus 5.5",
                            modelId = "claude-opus-4-6",
                            effort = "medium",
                        ),
                    )
                    receiveForTest(TmuxSessions(listOf(session)))
                    receiveForTest(
                        SessionLive(
                            convoId = "c-legacy",
                            workdir = demoWorkdir,
                            sessionId = "s-legacy-1",
                            mode = PermissionMode.DEFAULT,
                            executing = false,
                            model = "claude-opus-4-6",
                            agent = AgentKind.CLAUDE,
                            observing = true,
                        ),
                    )
                }
            }
            PocketTheme(dark = true) {
                WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) {
                    ChatScreen(repo)
                }
            }
        }
        advanceFrameAndWait()
        onNodeWithTag(INLINE_MODEL_PICKER_BTN_TAG).performClick()
        advanceFrameAndWait()
        onAllNodes(hasText("Sonnet", substring = true)).onFirst().performClick()
        advanceFrameAndWait()

        assertTrue(sent.filterIsInstance<SessionSetModel>().isEmpty(), "Old daemon must never receive SessionSetModel")
        assertTrue(sent.filterIsInstance<SetTmuxModel>().isNotEmpty(), "Old daemon falls back to existing SetTmuxModel")
    }

    /**
     * Opt-in headless PNG renderer for Phase 2B visual verification.
     *
     *   V77_04_2B_SCREENSHOT_OUT="/abs/path" \
     *     ./gradlew :mobile:composeApp:desktopTest --tests dev.ccpocket.app.ui.ChatPhase2bUiTest.renderPhase2bScreenshots
     */
    @Test
    fun renderPhase2bScreenshots() {
        val outPath = System.getenv("V77_04_2B_SCREENSHOT_OUT") ?: return
        val outDir = File(outPath).apply { mkdirs() }
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            fun capture(
                fileName: String,
                widthDp: Int,
                heightDp: Int,
                scale: Float,
                deviceClass: LayoutDeviceClass,
                afterLand: (() -> Unit)? = null,
                content: @androidx.compose.runtime.Composable () -> Unit,
            ) {
                val scene = ImageComposeScene(
                    width = (widthDp * scale).toInt(),
                    height = (heightDp * scale).toInt(),
                    density = Density(scale),
                ) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(
                            Modifier.fillMaxSize().background(Tok.base),
                            policy = WideLayoutPolicy(deviceClass),
                        ) {
                            content()
                        }
                    }
                }
                try {
                    Snapshot.sendApplyNotifications()
                    scene.render(0L)
                    Snapshot.sendApplyNotifications()
                    scene.render(250_000_000L) // pass 180ms landed grace so transcript is visible at full alpha
                    if (afterLand != null) {
                        afterLand()
                        Snapshot.sendApplyNotifications()
                        scene.render(300_000_000L)
                    }
                    Snapshot.sendApplyNotifications()
                    val png = scene.render(350_000_000L).encodeToData(EncodedImageFormat.PNG)
                        ?: error("Failed to encode $fileName")
                    File(outDir, fileName).writeBytes(png.bytes)
                    println("rendered $fileName (${(widthDp * scale).toInt()}x${(heightDp * scale).toInt()})")
                } finally {
                    scene.close()
                }
            }

            // 1. Desktop 1440px two-pane chat (collapsed "Worked for 3m 16s ›", code block w/ wrap+copy, markdown, composer)
            val desktopRepo = PocketRepository(scope, demoAccount()).apply {
                seedDemoSidebarSessions(this)
                seedRichChat(this, withScrollableOverflow = false)
            }
            capture("2b-chat-desktop-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN) {
                ContentRouter(desktopRepo)
            }

            // 2. Desktop 1440px with Project Menu open & "Scroll to end" pill visible
            val desktopMenuRepo = PocketRepository(scope, demoAccount()).apply {
                seedDemoSidebarSessions(this)
                seedRichChat(this, withScrollableOverflow = true)
            }
            val desktopScrollState = LazyListState()
            capture(
                "2b-chat-desktop-menu-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN,
                afterLand = { runBlocking { desktopScrollState.scrollToItem(0, 0) } },
            ) {
                Box(Modifier.fillMaxSize()) {
                    ContentRouter(desktopMenuRepo, chatListStateForTest = desktopScrollState)
                    ChatProjectMenuCard(
                        hostName = demoHost,
                        onOpenFolder = {},
                        onAddScript = {},
                        onInitGit = {},
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 54.dp, end = 16.dp),
                    )
                }
            }

            // 3. Phone 390px single-pane chat (back arrow, breadcrumb, "Worked for 3m 16s ›", code block, composer)
            val phoneRepo = PocketRepository(scope, demoAccount()).apply {
                seedRichChat(this, withScrollableOverflow = false, compactReply = true)
            }
            capture("2b-chat-phone-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                ChatScreen(phoneRepo)
            }

            // 4. Phone 390px scrolled up showing "Scroll to end" pill & markdown typography
            val phoneLongRepo = PocketRepository(scope, demoAccount()).apply {
                seedRichChat(this, withScrollableOverflow = true)
            }
            val phoneScrollState = LazyListState()
            capture(
                "2b-chat-phone-scrolled-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE,
                afterLand = { runBlocking { phoneScrollState.scrollToItem(0, 0) } },
            ) {
                ChatScreen(phoneLongRepo, listStateForTest = phoneScrollState)
            }
        } finally {
            scope.cancel()
            Locale.setDefault(prevLocale)
        }
    }

    // ── Phase 2E: the cross-machine approvals banner takes its own row, it never covers messages ─────
    private fun bannerRepo(scope: CoroutineScope) = PocketRepository(scope, demoAccount()).apply {
        seedRichChat(this, withScrollableOverflow = false, compactReply = true)
        demoMode.value = true // the demo fleet carries two approvals waiting on OTHER computers
    }

    @Test
    fun approvalsBannerSitsAboveTheTranscriptWithoutCoveringIt() {
        runDesktopComposeUiTest(390, 844) {
            mainClock.autoAdvance = false
            setContent {
                val scope = rememberCoroutineScope()
                val repo = remember { bannerRepo(scope) }
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(LayoutDeviceClass.PHONE)) { ChatScreen(repo) }
                }
            }
            advanceFrameAndWait()
            val banner = onAllNodes(hasText(str(Res.string.fl_waiting_many, 2), substring = true)).onFirst().getUnclippedBoundsInRoot()
            val list = onAllNodes(hasScrollAction()).onFirst().getUnclippedBoundsInRoot()
            assertTrue(banner.bottom <= list.top + 0.5.dp, "the banner ($banner) must end above the transcript ($list)")
        }
    }

    @Test
    fun renderPhase2eBannerScreenshots() {
        val out = System.getenv("V77_2E_SHOTS") ?: return
        val outDir = File(out).apply { mkdirs() }
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            fun capture(fileName: String, w: Int, h: Int, scale: Float, dc: LayoutDeviceClass, content: @androidx.compose.runtime.Composable () -> Unit) {
                val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(dc)) { content() }
                    }
                }
                try {
                    Snapshot.sendApplyNotifications(); scene.render(0L)
                    Snapshot.sendApplyNotifications(); scene.render(250_000_000L)
                    Snapshot.sendApplyNotifications()
                    val png = scene.render(350_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("encode $fileName")
                    File(outDir, fileName).writeBytes(png.bytes)
                } finally { scene.close() }
            }
            val desktop = bannerRepo(scope).also { seedDemoSidebarSessions(it) }
            capture("2e-chat-banner-desktop-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN) { ContentRouter(desktop) }
            val phone = bannerRepo(scope)
            capture("2e-chat-banner-phone-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) { ChatScreen(phone) }
        } finally {
            scope.cancel(); Locale.setDefault(prevLocale)
        }
    }

    // ── Phase 2D screenshots (V77_2D_SHOTS=/abs/dir) ──────────────────────────────────────────────

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun render2dScreenshots() {
        val dir = System.getenv("V77_2D_SHOTS") ?: return
        val out = File(dir).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val now = dev.ccpocket.app.epochMillis()
        fun catalogRepo(chat: Boolean) = PocketRepository(scope, demoAccount()).apply {
            enterDemo()
            if (chat) seedRichChat(this, withScrollableOverflow = false)
            receiveForTest(dev.ccpocket.protocol.DaemonInfo(agentLaunchVersion = dev.ccpocket.protocol.AGENT_LAUNCH_VERSION))
            receiveForTest(
                dev.ccpocket.protocol.AgentCatalog(
                    listOf(
                        dev.ccpocket.protocol.AgentInfo("claude", "Claude", true, "2.1.4", true, "Claude Pro subscription"),
                        dev.ccpocket.protocol.AgentInfo("codex", "Codex", true, "0.42.0", false),
                        dev.ccpocket.protocol.AgentInfo("agy", "Antigravity", true, "1.8.0", true, "Google account"),
                        dev.ccpocket.protocol.AgentInfo("grok", "Grok", false, installHint = "install the Grok Build CLI: https://x.ai/cli"),
                    ),
                ),
            )
            receiveForTest(
                dev.ccpocket.protocol.ProjectHistory(
                    listOf(
                        dev.ccpocket.protocol.ProjectEntry("/home/alex/projects/cloud-api", "cloud-api", now - 300_000L, listOf("claude", "agy"), 12),
                        dev.ccpocket.protocol.ProjectEntry("/home/alex/projects/web-console", "web-console", now - 3 * 3_600_000L, listOf("codex"), 4),
                    ),
                ),
            )
        }
        fun shot(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass, content: @androidx.compose.runtime.Composable () -> Unit) {
            val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) { content() }
                }
            }
            try {
                Snapshot.sendApplyNotifications(); scene.render(0L)
                Snapshot.sendApplyNotifications(); scene.render(250_000_000L)
                Snapshot.sendApplyNotifications()
                val png = scene.render(350_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")
                File(out, name).writeBytes(png.bytes)
            } finally { scene.close() }
        }
        val agents = catalogRepo(false).agentCatalog.toList().map {
            if (it.id == "claude") it.copy(models = listOf("opus-5-5", "sonnet-5-5", "haiku-5")) else it
        }
        val big = LayoutDeviceClass.LARGE_SCREEN
        val phone = LayoutDeviceClass.PHONE
        try {
            shot("2d-home-desktop-1440.png", 1440, 900, 1f, big) { ContentRouter(catalogRepo(true)) }
            shot("2d-home-phone-390.png", 390, 844, 2f, phone) { dev.ccpocket.app.ui.tmux.SessionsHomeScreen(catalogRepo(false)) }
            shot("2d-chat-phone-390.png", 390, 844, 2f, phone) { ChatScreen(catalogRepo(true)) }
            shot("2d-newsession-desktop-1440.png", 1440, 900, 1f, big) {
                Box(Modifier.fillMaxSize()) {
                    ContentRouter(catalogRepo(true))
                    NewAgentSessionContent(computerName = "workstation-01", agents = agents, projects = catalogRepo(false).projectHistory.toList())
                }
            }
            shot("2d-newsession-phone-390.png", 390, 844, 2f, phone) {
                NewAgentSessionContent(computerName = "workstation-01", agents = agents, projects = catalogRepo(false).projectHistory.toList())
            }
            shot("2d-settings-providers-desktop-1440.png", 1440, 900, 1f, big) { SettingsShell(catalogRepo(false), {}, SettingsPage.PROVIDERS) }
            shot("2d-settings-usage-desktop-1440.png", 1440, 900, 1f, big) { SettingsShell(catalogRepo(false), {}, SettingsPage.SCHEDULED) }
            shot("2d-settings-providers-phone-390.png", 390, 844, 2f, phone) { SettingsShell(catalogRepo(false), {}, SettingsPage.PROVIDERS) }
        } finally { scope.cancel() }
        // right-click menu: needs real pointer input, so run it in the test harness
        androidx.compose.ui.test.runDesktopComposeUiTest(1440, 900) {
            val r = catalogRepo(true)
            setContent { PocketTheme(dark = true) { WideLayoutScope(policy = WideLayoutPolicy(big)) { ContentRouter(r) } } }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            onAllNodesWithText("Antigravity RC", useUnmergedTree = true).onFirst().performMouseInput { rightClick() }
            waitForIdle()
            val img = onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().captureToImage().asSkiaBitmap()
            val data = org.jetbrains.skia.Image.makeFromBitmap(img).encodeToData(EncodedImageFormat.PNG)!!
            File(out, "2d-context-menu-desktop-1440.png").writeBytes(data.bytes)
        }
    }

    // ── Phase 2F screenshots (V77_2F_SHOTS=/abs/dir) ──────────────────────────────────────────────

    @Test
    fun render2fScreenshots() {
        val dir = System.getenv("V77_2F_SHOTS") ?: return
        val out = File(dir).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val now = dev.ccpocket.app.epochMillis()
        fun repoWith(chat: Boolean) = PocketRepository(scope, demoAccount()).apply {
            enterDemo()
            if (chat) seedRichChat(this)
            receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION))
            receiveForTest(
                dev.ccpocket.protocol.ProjectHistory(
                    listOf(
                        dev.ccpocket.protocol.ProjectEntry("/home/alex/projects/cloud-api", "cloud-api", now - 300_000L, listOf("claude"), 12),
                        dev.ccpocket.protocol.ProjectEntry("/home/alex/projects/web-console", "web-console", now - 3 * 3_600_000L, listOf("codex"), 4),
                        dev.ccpocket.protocol.ProjectEntry("/home/alex/projects/docs-site", "docs-site", now - 26 * 3_600_000L, listOf("claude"), 2),
                    ),
                ),
            )
        }
        fun shot(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass, content: @androidx.compose.runtime.Composable () -> Unit) {
            val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) { content() }
                }
            }
            try {
                Snapshot.sendApplyNotifications(); scene.render(0L)
                Snapshot.sendApplyNotifications(); scene.render(250_000_000L)
                Snapshot.sendApplyNotifications()
                val png = scene.render(350_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("png")
                File(out, name).writeBytes(png.bytes)
            } finally { scene.close() }
        }
        val big = LayoutDeviceClass.LARGE_SCREEN
        try {
            val repo = repoWith(true)
            shot("2f-desktop-empty-1440.png", 1440, 900, 1f, big) {
                dev.ccpocket.app.desktop.DesktopShellHost(dev.ccpocket.app.desktop.SeedDesktopModel(), repo = repoWith(false))
            }
            shot("2f-desktop-terminal-1440.png", 1440, 900, 1f, big) {
                val m = dev.ccpocket.app.desktop.SeedDesktopModel()
                m.terminalPanel.openEmbedded(m.chatWorkdir, m.chatBranch)
                dev.ccpocket.app.desktop.DesktopShellHost(m, repo = repo)
            }
            shot("2f-desktop-diff-1440.png", 1440, 900, 1f, big) {
                val m = dev.ccpocket.app.desktop.SeedDesktopModel()
                m.showChanges = true
                dev.ccpocket.app.desktop.DesktopShellHost(m, repo = repo)
            }
            shot("2f-phone-composer-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) { ChatScreen(repoWith(true)) }
        } finally { scope.cancel() }
    }
}
