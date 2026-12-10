package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.agent_ob_headline_almost
import dev.ccpocket.app.resources.agent_ob_headline_prefix
import dev.ccpocket.app.resources.agent_ob_recent_projects
import dev.ccpocket.app.resources.agent_ob_start_session
import dev.ccpocket.app.resources.agent_ob_status_not_installed
import dev.ccpocket.app.resources.agent_ob_status_ready
import dev.ccpocket.app.resources.agent_ob_status_signin
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.tmux.SessionsHomeScreen
import dev.ccpocket.protocol.AGENT_LAUNCH_VERSION
import dev.ccpocket.protocol.AgentCatalog
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.DaemonInfo
import dev.ccpocket.protocol.ProjectEntry
import dev.ccpocket.protocol.ProjectHistory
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AgentLaunchUiTest {

    private fun sampleAgents(): List<AgentInfo> = listOf(
        AgentInfo(
            id = "grok",
            displayName = "Grok",
            installed = false,
            installHint = "npm install -g @xai/grok-cli",
        ),
        AgentInfo(
            id = "codex",
            displayName = "Codex",
            installed = true,
            version = "0.42.0",
            loggedIn = false,
            models = listOf("gpt-5.4", "gpt-5.3-codex", "o4-mini"),
            defaultModel = "gpt-5.4",
        ),
        AgentInfo(
            id = "claude",
            displayName = "Claude",
            installed = true,
            version = "2.1.4",
            loggedIn = true,
            account = "Claude Pro subscription",
            models = listOf("claude-opus-4-6", "claude-sonnet-4-6", "claude-haiku-4-5"),
            defaultModel = "claude-sonnet-4-6",
        ),
        AgentInfo(
            id = "agy",
            displayName = "Antigravity",
            installed = true,
            version = "1.8.0",
            loggedIn = true,
            account = "Google account",
            models = listOf("gemini-4-neon", "gemini-3.5-pro", "gemini-3.5-flash"),
            defaultModel = "gemini-4-neon",
        ),
    )

    private fun sampleProjects(): List<ProjectEntry> {
        val now = epochMillis()
        val min = 60_000L
        val hour = 60 * min
        val day = 24 * hour
        return listOf(
            ProjectEntry("/home/vniverse/projects/v77-remote", "v77-remote", now - 4 * min, listOf("claude", "agy"), 12),
            ProjectEntry("/home/vniverse/projects/relay-core", "relay-core", now - 48 * min, listOf("claude", "codex"), 5),
            ProjectEntry("/home/vniverse/projects/v77-web", "v77-web", now - 3 * hour, listOf("agy"), 3),
            ProjectEntry("/home/vniverse/projects/notes-cli", "notes-cli", now - 26 * hour, listOf("codex"), 2),
            ProjectEntry("/home/vniverse/dotfiles", "dotfiles", now - 4 * day, listOf("claude"), 1),
            ProjectEntry("/home/vniverse/archive/old-site", "old-site", now - 14 * day, listOf("claude"), 1),
        )
    }

    @Test
    fun sortHelpersOrderReadyFirstAndExcludeUninstalledFromPicker() {
        val agents = sampleAgents()
        val display = sortAgentsForDisplay(agents)
        assertEquals(listOf("claude", "agy", "codex", "grok"), display.map { it.id })

        val picker = installedAgentsForPicker(agents)
        assertEquals(listOf("claude", "agy", "codex"), picker.map { it.id })

        assertEquals("claude-sonnet-4-6", defaultModelForAgent(picker.first()))
        assertNull(defaultModelForAgent(AgentInfo("empty", "Empty", installed = true)))
    }

    @Test
    fun repositoryGatesCapabilityAndResetsOnDisconnect() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = PocketRepository(scope)
        try {
            // Default / old daemon: agentLaunchVersion == 0 -> unsupported
            assertFalse(repo.supportsAgentLaunch)
            repo.receiveForTest(DaemonInfo(agentLaunchVersion = 0))
            assertFalse(repo.supportsAgentLaunch)

            // Calling startAgentSession on an old daemon returns unsupported without crashing or hanging
            val rejected = runBlocking { repo.startAgentSession("claude", "/tmp") }
            assertFalse(rejected.ok)
            assertEquals("unsupported", rejected.error)

            // Daemon advertises 0.4 capability -> supported + accepts catalog & history frames
            repo.receiveForTest(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION))
            assertTrue(repo.supportsAgentLaunch)
            repo.receiveForTest(AgentCatalog(sampleAgents()))
            repo.receiveForTest(ProjectHistory(sampleProjects()))
            assertEquals(4, repo.agentCatalog.size)
            assertEquals(6, repo.projectHistory.size)

            // Disconnect clears per-daemon 0.4 state
            repo.disconnect()
            assertFalse(repo.supportsAgentLaunch)
            assertTrue(repo.agentCatalog.isEmpty())
            assertTrue(repo.projectHistory.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun onboardingShowsReadyAgentsSignInHintInstallHintAndTopFiveProjects() = runComposeUiTest {
        var startedWithDir: String? = "__unset__"
        setContent {
            PocketTheme(dark = true) {
                WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                    AgentOnboardingContent(
                        computerName = "v77-workstation",
                        agents = sampleAgents(),
                        projects = sampleProjects(),
                        onStartSession = { startedWithDir = it },
                    )
                }
            }
        }
        advanceFrameAndWait()
        assertPresent(str(Res.string.agent_ob_headline_prefix), substring = true)
        assertPresent("Claude")
        assertPresent("Claude Pro subscription")
        assertPresent(str(Res.string.agent_ob_status_ready))
        assertPresent("Codex")
        assertPresent(str(Res.string.agent_ob_status_signin))
        assertPresent("Grok")
        assertPresent(str(Res.string.agent_ob_status_not_installed))
        assertPresent("npm install -g @xai/grok-cli")
        assertPresent(str(Res.string.agent_ob_recent_projects))
        assertPresent("v77-remote")
        assertPresent("dotfiles")
        // Top 5 only: the 6th project must not appear
        assertFalse(present("old-site"))

        onNodeWithTag("agent-ob-start-btn").performClick()
        advanceFrameAndWait()
        assertNull(startedWithDir)
    }

    @Test
    fun onboardingShowsAlmostThereWhenNoAgentsReady() = runComposeUiTest {
        val noneReady = listOf(
            AgentInfo("claude", "Claude", installed = true, loggedIn = false),
            AgentInfo("grok", "Grok", installed = false, installHint = "npm install -g @xai/grok-cli"),
        )
        setContent {
            PocketTheme(dark = true) {
                AgentOnboardingContent(
                    computerName = "v77-workstation",
                    agents = noneReady,
                    projects = emptyList(),
                )
            }
        }
        advanceFrameAndWait()
        assertPresent(str(Res.string.agent_ob_headline_almost), substring = true)
        assertPresent(str(Res.string.agent_ob_start_session))
    }

    @Test
    fun newSessionPickerPreselectsDefaultModelSwitchesOnAgentTapAndSubmits() = runComposeUiTest {
        var submitted: Triple<String, String, String?>? = null
        setContent {
            PocketTheme(dark = true) {
                WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                    NewAgentSessionContent(
                        computerName = "v77-workstation",
                        agents = sampleAgents(),
                        projects = sampleProjects(),
                        onStart = { agent, dir, model, _ -> submitted = Triple(agent, dir, model) },
                    )
                }
            }
        }
        advanceFrameAndWait()
        // Uninstalled agent (Grok) must not be offered in the picker
        assertFalse(present("Grok"))
        assertPresent("Claude")
        assertPresent("Antigravity")
        assertPresent("Codex")
        assertPresent("claude-sonnet-4-6")

        // Switch to Antigravity -> models switch and preselect gemini-4-neon
        onNodeWithTag("agent-pick-agy").performClick()
        advanceFrameAndWait()
        assertPresent("gemini-4-neon")

        // Click Start -> submits agy, newest project path, gemini-4-neon
        onNodeWithTag("new-session-start-btn").performClick()
        advanceFrameAndWait()
        assertNotNull(submitted)
        assertEquals("agy", submitted!!.first)
        assertEquals("/home/vniverse/projects/v77-remote", submitted!!.second)
        assertEquals("gemini-4-neon", submitted!!.third)
    }

    @Test
    fun sessionsHomeHidesPlusButtonWhenDaemonDoesNotSupportAgentLaunch() = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = PocketRepository(scope)
        try {
            repo.enterDemo()
            // Simulate an older daemon (agentLaunchVersion == 0)
            repo.daemonAgentLaunchVersion.value = 0
            setContent {
                PocketTheme(dark = true) {
                    SessionsHomeScreen(repo)
                }
            }
            advanceFrameAndWait()
            assertTrue(onAllNodes(androidx.compose.ui.test.hasTestTag("machine-new-session-demo-mbp")).fetchSemanticsNodes().isEmpty())

            // Upgrade capability to v1 -> online machines show "+", offline win-desktop still hides "+"
            repo.daemonAgentLaunchVersion.value = AGENT_LAUNCH_VERSION
            advanceFrameAndWait()
            assertTrue(onAllNodes(androidx.compose.ui.test.hasTestTag("machine-new-session-demo-mbp")).fetchSemanticsNodes().isNotEmpty())
            assertTrue(onAllNodes(androidx.compose.ui.test.hasTestTag("machine-new-session-demo-win")).fetchSemanticsNodes().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    /**
     * Opt-in headless PNG renderer for Phase 1B visual verification.
     *
     *   V77_04_1B_SCREENSHOT_OUT="/abs/path" \
     *     ./gradlew :mobile:composeApp:desktopTest --tests dev.ccpocket.app.ui.AgentLaunchUiTest.renderPhase1bScreenshots
     */
    @Test
    fun renderPhase1bScreenshots() {
        val outPath = System.getenv("V77_04_1B_SCREENSHOT_OUT") ?: return
        val outDir = File(outPath).apply { mkdirs() }
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = PocketRepository(scope)
        try {
            repo.enterDemo()
            val agents = sampleAgents()
            val projects = sampleProjects()

            fun capture(
                fileName: String,
                widthDp: Int,
                heightDp: Int,
                scale: Float,
                deviceClass: LayoutDeviceClass,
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
                    // Render two ticks so remember/LaunchedEffect state settles cleanly
                    scene.render(0L)
                    Snapshot.sendApplyNotifications()
                    val png = scene.render(16_000_000L).encodeToData(EncodedImageFormat.PNG)
                        ?: error("Failed to encode $fileName")
                    File(outDir, fileName).writeBytes(png.bytes)
                    println("rendered $fileName (${(widthDp * scale).toInt()}x${(heightDp * scale).toInt()})")
                } finally {
                    scene.close()
                }
            }

            // 01: Onboarding desktop (1280 x 820, two-column sections)
            capture("01-onboarding-desktop.png", 1280, 820, 1.5f, LayoutDeviceClass.LARGE_SCREEN) {
                AgentOnboardingContent(
                    computerName = "Studio-MacBook",
                    agents = agents,
                    projects = projects,
                )
            }

            // 02: Onboarding phone (390 x 844)
            capture("02-onboarding-phone.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                AgentOnboardingContent(
                    computerName = "Studio-MacBook",
                    agents = agents,
                    projects = projects,
                )
            }

            // 03: New session dialog on desktop (two-pane background + centered dialog)
            capture("03-new-session-desktop.png", 1280, 820, 1.5f, LayoutDeviceClass.LARGE_SCREEN) {
                Box(Modifier.fillMaxSize()) {
                    ContentRouter(repo)
                    NewAgentSessionContent(
                        computerName = "Studio-MacBook",
                        agents = agents,
                        projects = projects,
                    )
                }
            }

            // 04: New session sheet on phone (390 x 844)
            capture("04-new-session-phone.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                Box(Modifier.fillMaxSize()) {
                    SessionsHomeScreen(repo)
                    NewAgentSessionContent(
                        computerName = "Studio-MacBook",
                        agents = agents,
                        projects = projects,
                    )
                }
            }

            // 05: Sessions home with "+" buttons next to online computers (two-pane desktop view)
            capture("05-sessions-plus-button.png", 1280, 820, 1.5f, LayoutDeviceClass.LARGE_SCREEN) {
                ContentRouter(repo)
            }
        } finally {
            scope.cancel()
            Locale.setDefault(prevLocale)
        }
    }
}
