package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.data.DemoData
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.desktop.ChangesPanel
import dev.ccpocket.app.desktop.SeedDesktopModel
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.git.GitFlowContent
import dev.ccpocket.app.ui.git.GitFlowSheet
import dev.ccpocket.app.ui.git.GitFlowUi
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.ChangedFile
import dev.ccpocket.protocol.GitFlowResult
import dev.ccpocket.protocol.ProjectEntry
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

/** Phase 3A UI: the "new worktree" toggle, the commit flow, and (opt-in) the headless screenshots. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class GitFlowUiTest {

    private val agents = listOf(
        AgentInfo("claude", "Claude", installed = true, loggedIn = true, models = listOf("claude-sonnet-4-6"), defaultModel = "claude-sonnet-4-6"),
        AgentInfo("codex", "Codex", installed = true, loggedIn = true, models = listOf("gpt-5.4"), defaultModel = "gpt-5.4"),
    )
    private val projects = listOf(ProjectEntry("/home/alex/projects/demo-app", "demo-app", 1L, listOf("claude"), 3))

    private fun result(files: Int = 3, ahead: Int = 0, upstream: String? = "origin/v77/claude-demo-a1b2") = GitFlowResult(
        "r", "summary", ok = true, branch = "v77/claude-demo-a1b2", upstream = upstream, ahead = ahead, worktree = true,
        files = DemoData.gitFlowFiles().take(files),
    )

    @Test
    fun worktreeToggleIsHiddenOnAnOldDaemonAndSendsTheFlagWhenOn() = runComposeUiTest {
        var started: List<Any?>? = null
        var supported by mutableStateOf(false)
        setContent {
            PocketTheme(dark = true) {
                NewAgentSessionContent(
                    computerName = "workstation", agents = agents, projects = projects, worktreeSupported = supported,
                    onStart = { a, d, m, wt -> started = listOf(a, d, m, wt) },
                )
            }
        }
        advanceFrameAndWait()
        onNodeWithTag("new-session-worktree-toggle").assertDoesNotExist()
        onNodeWithTag("new-session-start-btn").performClick()
        advanceFrameAndWait()
        assertEquals(false, started!![3], "an unsupported daemon must never be asked for a worktree")

        supported = true
        advanceFrameAndWait()
        onNodeWithTag("new-session-worktree-toggle").assertExists()
        onNodeWithTag("new-session-worktree-toggle").performClick()
        advanceFrameAndWait()
        onNodeWithTag("new-session-start-btn").performClick()
        advanceFrameAndWait()
        assertEquals(listOf("claude", "/home/alex/projects/demo-app", "claude-sonnet-4-6", true), started)
    }

    @Test
    fun commitNeedsAMessageThenFiresWithTheTickedFiles() = runComposeUiTest {
        var ui by mutableStateOf(GitFlowUi(result = result()))
        var commits = 0
        setContent {
            PocketTheme(dark = true) {
                GitFlowContent(
                    ui = ui, wide = false,
                    onMessage = { ui = ui.copy(message = it) },
                    onToggle = { p -> ui = ui.copy(selected = if (p in ui.selected) ui.selected - p else ui.selected + p) },
                    onCommit = { commits++ },
                )
            }
        }
        advanceFrameAndWait()
        onNodeWithTag("gitflow-commit").assertIsNotEnabled()
        onNodeWithTag("gitflow-message").performTextInput("Fix the router")
        advanceFrameAndWait()
        onNodeWithTag("gitflow-commit").assertIsEnabled()
        onNodeWithTag("gitflow-file-docs/notes.md").performClick()
        advanceFrameAndWait()
        assertEquals(setOf("docs/notes.md"), ui.selected)
        onNodeWithTag("gitflow-commit").performClick()
        assertEquals(1, commits)
        // push is offered only while ahead or without upstream; PR only once pushed
        onNodeWithTag("gitflow-push").assertIsNotEnabled()
        onNodeWithTag("gitflow-pr").assertIsEnabled()
        ui = GitFlowUi(result = result(files = 0, ahead = 1))
        advanceFrameAndWait()
        onNodeWithTag("gitflow-commit").assertIsNotEnabled() // nothing to commit
        onNodeWithTag("gitflow-push").assertIsEnabled()
        onNodeWithTag("gitflow-pr").assertIsNotEnabled()
    }

    @Test
    fun dirtyWorktreeRemovalOffersForceAfterTheRefusal() = runComposeUiTest {
        var forced: Boolean? = null
        var ui by mutableStateOf(GitFlowUi(result = result()))
        setContent { PocketTheme(dark = true) { GitFlowContent(ui = ui, wide = false, onRemove = { forced = it }) } }
        advanceFrameAndWait()
        onNodeWithTag("gitflow-remove").performClick()
        assertEquals(false, forced)
        ui = ui.copy(error = "uncommitted changes, commit them or force the removal")
        advanceFrameAndWait()
        onNodeWithTag("gitflow-remove").performClick()
        assertEquals(true, forced)
    }

    /**
     * Opt-in headless screenshots (phase 3A):
     *   V77_04_3A_SCREENSHOT_OUT=/abs/dir ./gradlew --no-daemon :mobile:composeApp:desktopTest --tests '*GitFlowUiTest.renderPhase3aScreenshots'
     */
    @Test
    fun renderPhase3aScreenshots() {
        val outDir = File(System.getenv("V77_04_3A_SCREENSHOT_OUT") ?: return).apply { mkdirs() }
        Locale.setDefault(Locale.ENGLISH)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = PocketRepository(scope)
        try {
            repo.enterDemo()
            repo.workdir.value = "/home/alex/projects/demo-app"

            fun capture(name: String, w: Int, h: Int, wide: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
                val scene = ImageComposeScene(width = w, height = h, density = Density(1f)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(if (wide) LayoutDeviceClass.LARGE_SCREEN else LayoutDeviceClass.PHONE)) { content() }
                    }
                }
                try {
                    repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
                    val png = scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("encode $name")
                    File(outDir, name).writeBytes(png.bytes)
                    println("rendered $name")
                } finally { scene.close() }
            }

            val model = object : SeedDesktopModel() {
                override val usageRepo get() = repo
                override val changedFiles = listOf(
                    ChangedFile("/home/alex/projects/demo-app/src/main/App.kt", "write", 24, 6),
                    ChangedFile("/home/alex/projects/demo-app/src/main/Router.kt", "write", 9, 2),
                )
            }
            capture("3a-diff-commit-desktop-1440.png", 1440, 900, wide = true) { ChangesPanel(model, onDismiss = {}, modifier = Modifier.width(1440.dp)) }
            capture("3a-git-sheet-phone-390.png", 390, 844, wide = false) { GitFlowSheet(repo, "/home/alex/projects/demo-app", "claude", onDismiss = {}) }
            capture("3a-newsession-worktree-1440.png", 1440, 900, wide = true) {
                NewAgentSessionContent(computerName = "workstation-01", agents = agents, projects = projects, worktreeSupported = true)
            }
        } finally {
            scope.cancel()
        }
    }
}
