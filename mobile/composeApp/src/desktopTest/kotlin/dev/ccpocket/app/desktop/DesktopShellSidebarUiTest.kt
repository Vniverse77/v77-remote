package dev.ccpocket.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.sb_picker_add_project
import dev.ccpocket.app.resources.sb_picker_all_projects
import dev.ccpocket.app.resources.sb_section_settled
import dev.ccpocket.app.resources.sb_section_working
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.LayoutDeviceClass
import dev.ccpocket.app.ui.WideLayoutPolicy
import dev.ccpocket.app.ui.WideLayoutScope
import dev.ccpocket.app.ui.fleet.MachineStatus
import dev.ccpocket.app.ui.tmux.CompactAge
import dev.ccpocket.app.ui.tmux.SessionsHomeScreen
import dev.ccpocket.app.ui.tmux.SidebarHomeContent
import dev.ccpocket.app.ui.tmux.SidebarMachineGroupUi
import dev.ccpocket.app.ui.tmux.SidebarSessionUi
import dev.ccpocket.app.ui.tmux.compactAgeBucket
import dev.ccpocket.app.ui.tmux.filterProjectEntries
import dev.ccpocket.app.ui.tmux.filterSidebarSessions
import dev.ccpocket.protocol.AGENT_LAUNCH_VERSION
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
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class DesktopShellSidebarUiTest {

    private fun sampleProjects(now: Long = epochMillis()): List<ProjectEntry> {
        val min = 60_000L
        val hour = 60 * min
        val day = 24 * hour
        return listOf(
            ProjectEntry("/home/alex/projects/cloud-api", "cloud-api", now - 5 * min, listOf("claude", "agy"), 14),
            ProjectEntry("/home/alex/projects/mobile-kit", "mobile-kit", now - 3 * hour, listOf("codex", "claude"), 8),
            ProjectEntry("/home/alex/projects/docs-site", "docs-site", now - 2 * day, listOf("agy"), 4),
            ProjectEntry("/home/alex/projects/cli-tools", "cli-tools", now - 5 * day, listOf("grok", "claude"), 3),
            ProjectEntry("/home/alex/projects/infra-scripts", "infra-scripts", now - 14 * day, listOf("codex"), 2),
        )
    }

    private fun sampleGroups(
        now: Long = epochMillis(),
        supportsAgentLaunch: Boolean = true,
    ): List<SidebarMachineGroupUi> {
        val min = 60_000L
        val hour = 60 * min
        val day = 24 * hour
        return listOf(
            SidebarMachineGroupUi(
                accountId = "acct-workstation",
                name = "workstation-linux",
                status = MachineStatus.ONLINE,
                current = true,
                supportsAgentLaunch = supportsAgentLaunch,
                working = listOf(
                    SidebarSessionUi(
                        id = "s-work-1",
                        accountId = "acct-workstation",
                        title = "Stream parser refactor",
                        agentId = "claude",
                        workdir = "/home/alex/projects/cloud-api",
                        projectName = "cloud-api",
                        working = true,
                        online = true,
                        selected = true,
                        lastActivityMs = now - 5 * min,
                    ),
                    SidebarSessionUi(
                        id = "s-work-2",
                        accountId = "acct-workstation",
                        title = "Update shader pipeline",
                        agentId = "agy",
                        workdir = "/home/alex/projects/mobile-kit",
                        projectName = "mobile-kit",
                        working = true,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 2 * min,
                    ),
                ),
                settled = listOf(
                    SidebarSessionUi(
                        id = "s-set-1",
                        accountId = "acct-workstation",
                        title = "Add websocket retry backoff",
                        agentId = "claude",
                        workdir = "/home/alex/projects/cloud-api",
                        projectName = "cloud-api",
                        working = false,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 3 * hour,
                    ),
                    SidebarSessionUi(
                        id = "s-set-2",
                        accountId = "acct-workstation",
                        title = "Generate OpenAPI client",
                        agentId = "codex",
                        workdir = "/home/alex/projects/mobile-kit",
                        projectName = "mobile-kit",
                        working = false,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 2 * day,
                    ),
                    SidebarSessionUi(
                        id = "s-set-3",
                        accountId = "acct-workstation",
                        title = "Audit CLI exit codes",
                        agentId = "grok",
                        workdir = "/home/alex/projects/cli-tools",
                        projectName = "cli-tools",
                        working = false,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 5 * day,
                    ),
                    SidebarSessionUi(
                        id = "s-set-4",
                        accountId = "acct-workstation",
                        title = "Docs landing page copy",
                        agentId = "agy",
                        workdir = "/home/alex/projects/docs-site",
                        projectName = "docs-site",
                        working = false,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 11 * day,
                    ),
                ),
            ),
            SidebarMachineGroupUi(
                accountId = "acct-laptop",
                name = "dev-laptop",
                status = MachineStatus.ONLINE,
                current = false,
                supportsAgentLaunch = supportsAgentLaunch,
                working = emptyList(),
                settled = listOf(
                    SidebarSessionUi(
                        id = "s-lap-1",
                        accountId = "acct-laptop",
                        title = "Fix systemd unit timer",
                        agentId = "codex",
                        workdir = "/home/alex/projects/infra-scripts",
                        projectName = "infra-scripts",
                        working = false,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 6 * hour,
                    ),
                    SidebarSessionUi(
                        id = "s-lap-2",
                        accountId = "acct-laptop",
                        title = "Check backup script logs",
                        agentId = "claude",
                        workdir = "/home/alex/projects/infra-scripts",
                        projectName = "infra-scripts",
                        working = false,
                        online = true,
                        selected = false,
                        lastActivityMs = now - 4 * day,
                    ),
                ),
            ),
            SidebarMachineGroupUi(
                accountId = "acct-buildbox",
                name = "build-server",
                status = MachineStatus.OFFLINE,
                current = false,
                supportsAgentLaunch = false,
                working = emptyList(),
                settled = emptyList(),
            ),
        )
    }

    @Test
    fun compactAgeAndFiltersWorkDeterministically() {
        val now = 1_800_000_000_000L
        assertEquals(CompactAge.Now, compactAgeBucket(now - 20_000L, now))
        assertEquals(CompactAge.Minutes(5), compactAgeBucket(now - 5 * 60_000L, now))
        assertEquals(CompactAge.Hours(3), compactAgeBucket(now - 3 * 3_600_000L, now))
        assertEquals(CompactAge.Days(5), compactAgeBucket(now - 5 * 86_400_000L, now))
        // Seconds epoch tolerated
        assertEquals(CompactAge.Minutes(10), compactAgeBucket((now - 10 * 60_000L) / 1000L, now))

        val projects = sampleProjects(now)
        assertEquals(listOf("mobile-kit"), filterProjectEntries(projects, "mobile").map { it.name })
        assertEquals(listOf("cli-tools"), filterProjectEntries(projects, "GR").map { it.name })

        val group = sampleGroups(now).first()
        assertEquals(
            listOf("s-set-3"),
            filterSidebarSessions(group.settled, "exit codes", null, group.name).map { it.id },
        )
        assertEquals(
            listOf("s-set-1"),
            filterSidebarSessions(group.settled, "", "/home/alex/projects/cloud-api", group.name).map { it.id },
        )
    }

    @Test
    fun desktopTitleBarHandlesPanelTogglesNavDoubleClickAndBreezeControls() = runComposeUiTest {
        var sidebarClicks = 0
        var backClicks = 0
        var forwardClicks = 0
        var mainToggles = 0
        var bottomToggles = 0
        var rightToggles = 0
        var minimized = 0
        var maximized = 0
        var closed = 0

        setContent {
            PocketTheme(dark = true) {
                DesktopTitleBarContent(
                    state = DesktopTitleBarState(
                        sidebarCollapsed = false,
                        canGoBack = true,
                        canGoForward = true,
                        mainPanelOpen = true,
                        bottomPanelOpen = false,
                        rightPanelOpen = false,
                        breadcrumbProject = "cloud-api",
                        breadcrumbTitle = "Stream parser refactor",
                        breadcrumbAgentId = "claude",
                    ),
                    onToggleSidebar = { sidebarClicks++ },
                    onBack = { backClicks++ },
                    onForward = { forwardClicks++ },
                    onToggleMainPanel = { mainToggles++ },
                    onToggleBottomPanel = { bottomToggles++ },
                    onToggleRightPanel = { rightToggles++ },
                    onMinimize = { minimized++ },
                    onToggleMax = { maximized++ },
                    onClose = { closed++ },
                )
            }
        }
        advanceFrameAndWait()

        assertPresent("V77")
        assertPresent("Remote")
        assertPresent("cloud-api")
        assertPresent("Stream parser refactor")

        onNodeWithTag("titlebar-toggle-sidebar").performClick()
        onNodeWithTag("titlebar-back").performClick()
        onNodeWithTag("titlebar-forward").performClick()
        onNodeWithTag("titlebar-toggle-main").performClick()
        onNodeWithTag("titlebar-toggle-bottom").performClick()
        onNodeWithTag("titlebar-toggle-right").performClick()
        onNodeWithTag("titlebar-minimize").performClick()
        onNodeWithTag("titlebar-maximize").performClick()
        onNodeWithTag("desktop-titlebar-drag").performMouseInput { doubleClick(center) }
        onNodeWithTag("titlebar-close").performClick()
        advanceFrameAndWait()

        assertEquals(1, sidebarClicks)
        assertEquals(1, backClicks)
        assertEquals(1, forwardClicks)
        assertEquals(1, mainToggles)
        assertEquals(1, bottomToggles)
        assertEquals(1, rightToggles)
        assertEquals(1, minimized)
        assertEquals(2, maximized) // click + double-click on draggable area
        assertEquals(1, closed)
    }

    @Test
    fun sidebarSearchProjectPickerCollapseAndBottomBarWork() = runComposeUiTest {
        var newSessionArgs: Pair<String, String?>? = null
        var settingsClicks = 0
        var usageClicks = 0
        var refreshClicks = 0

        setContent {
            PocketTheme(dark = true) {
                WideLayoutScope(policy = WideLayoutPolicy(LayoutDeviceClass.LARGE_SCREEN)) {
                    SidebarHomeContent(
                        groups = sampleGroups(),
                        projects = sampleProjects(),
                        onNewSession = { acc, dir -> newSessionArgs = acc to dir },
                        onSettings = { settingsClicks++ },
                        onUsage = { usageClicks++ },
                        onRefresh = { refreshClicks++ },
                    )
                }
            }
        }
        advanceFrameAndWait()

        // Both Working and Settled sections render with badges and computers
        assertPresent(str(Res.string.sb_section_working))
        assertPresent(str(Res.string.sb_section_settled))
        assertPresent("workstation-linux")
        assertPresent("dev-laptop")
        assertPresent("Stream parser refactor")
        assertPresent("Audit CLI exit codes")
        // agents are the real brand logos now (AgentLogo), not 2-letter text pills
        for (pill in listOf("CC", "AG", "CX", "GR")) assertFalse(present(pill), "no text pill $pill")

        // Phone/web sidebar never renders desktop window controls
        assertTrue(onAllNodes(hasTestTag("titlebar-close")).fetchSemanticsNodes().isEmpty())

        // Collapse Settled section on workstation -> hides its settled rows
        onNodeWithTag("sidebar-settled-toggle-acct-workstation").performClick()
        advanceFrameAndWait()
        assertFalse(present("Audit CLI exit codes"))
        // Expand back
        onNodeWithTag("sidebar-settled-toggle-acct-workstation").performClick()
        advanceFrameAndWait()
        assertPresent("Audit CLI exit codes")

        // Search filters sessions live
        onNodeWithTag("sidebar-search-trigger").performClick()
        advanceFrameAndWait()
        onNodeWithTag("projects-search").performTextInput("shader")
        advanceFrameAndWait()
        assertPresent("Update shader pipeline")
        assertFalse(present("Audit CLI exit codes"))
        onNodeWithTag("sidebar-search-clear").performClick()
        advanceFrameAndWait()
        assertPresent("Audit CLI exit codes")

        // Open project picker dropdown -> shows Add project, All projects, recent projects
        onNodeWithTag("sidebar-project-picker-btn").performClick()
        advanceFrameAndWait()
        assertPresent(str(Res.string.sb_picker_add_project))
        assertPresent(str(Res.string.sb_picker_all_projects))
        assertPresent("cloud-api")
        onNodeWithTag("project-picker-item-cloud-api").performClick()
        advanceFrameAndWait()
        assertPresent("Stream parser refactor")
        assertFalse(present("Audit CLI exit codes"))

        // New session opens with the active project's folder prefilled
        onNodeWithTag("sidebar-new-session-btn").performClick()
        advanceFrameAndWait()
        assertEquals("acct-workstation" to "/home/alex/projects/cloud-api", newSessionArgs)

        // Clear project filter
        onNodeWithTag("sidebar-clear-project-filter").performClick()
        advanceFrameAndWait()
        assertPresent("Audit CLI exit codes")

        // Bottom bar buttons work (including stub feedback)
        onNodeWithTag("sidebar-btn-source-control").performClick()
        advanceFrameAndWait()
        assertTrue(onAllNodes(hasTestTag("sidebar-stub-notice")).fetchSemanticsNodes().isNotEmpty())
        onNodeWithTag("sidebar-btn-settings").performClick()
        onNodeWithTag("sidebar-btn-usage").performClick()
        onNodeWithTag("sidebar-btn-refresh").performClick()
        advanceFrameAndWait()
        assertEquals(1, settingsClicks)
        assertEquals(1, usageClicks)
        assertEquals(1, refreshClicks)
    }

    @Test
    fun oldDaemonHidesProtocol04SidebarLaunchButtons() = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = PocketRepository(scope)
        try {
            repo.enterDemo()
            repo.daemonAgentLaunchVersion.value = 0
            setContent {
                PocketTheme(dark = true) {
                    SessionsHomeScreen(repo)
                }
            }
            advanceFrameAndWait()
            assertTrue(onAllNodes(hasTestTag("sidebar-new-session-btn")).fetchSemanticsNodes().isEmpty())
            assertTrue(onAllNodes(hasTestTag("machine-new-session-demo-mbp")).fetchSemanticsNodes().isEmpty())

            repo.daemonAgentLaunchVersion.value = AGENT_LAUNCH_VERSION
            advanceFrameAndWait()
            assertTrue(onAllNodes(hasTestTag("sidebar-new-session-btn")).fetchSemanticsNodes().isNotEmpty())
            assertTrue(onAllNodes(hasTestTag("machine-new-session-demo-mbp")).fetchSemanticsNodes().isNotEmpty())
            assertTrue(onAllNodes(hasTestTag("machine-new-session-demo-win")).fetchSemanticsNodes().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    /**
     * Opt-in headless PNG renderer for Phase 2A visual verification at 1440px desktop and 390px phone widths.
     *
     *   V77_04_2A_SCREENSHOT_OUT="/abs/path" \
     *     ./gradlew :mobile:composeApp:desktopTest --tests dev.ccpocket.app.desktop.DesktopShellSidebarUiTest.renderPhase2aScreenshots
     */
    @Test
    fun renderPhase2aScreenshots() {
        val outPath = System.getenv("V77_04_2A_SCREENSHOT_OUT") ?: return
        val outDir = File(outPath).apply { mkdirs() }
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)

        try {
            val now = epochMillis()
            val groups = sampleGroups(now)
            val projects = sampleProjects(now)

            fun capture(
                fileName: String,
                widthDp: Int,
                heightDp: Int,
                scale: Float,
                deviceClass: LayoutDeviceClass,
                content: @Composable () -> Unit,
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
                    val png = scene.render(16_000_000L).encodeToData(EncodedImageFormat.PNG)
                        ?: error("Failed to encode $fileName")
                    File(outDir, fileName).writeBytes(png.bytes)
                    println("rendered $fileName (${(widthDp * scale).toInt()}x${(heightDp * scale).toInt()})")
                } finally {
                    scene.close()
                }
            }

            // 1. Desktop shell at 1440px width (integrated KDE Breeze title bar + redesigned sidebar + chat area)
            capture("2a-desktop-shell-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN) {
                DesktopShellPreviewScene(groups = groups, projects = projects, pickerOpen = false)
            }

            // 2. Desktop shell at 1440px width with project picker dropdown open
            capture("2a-desktop-project-picker-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN) {
                DesktopShellPreviewScene(groups = groups, projects = projects, pickerOpen = true)
            }

            // 3. Phone home list at 390px width (no window controls)
            capture("2a-phone-home-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                SidebarHomeContent(
                    groups = groups,
                    projects = projects,
                    approvalCount = 2,
                )
            }

            // 4. Phone home list at 390px width with project picker dropdown open
            capture("2a-phone-project-picker-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                SidebarHomeContent(
                    groups = groups,
                    projects = projects,
                    approvalCount = 2,
                    initialProjectPickerOpen = true,
                )
            }
        } finally {
            Locale.setDefault(prevLocale)
        }
    }
}

@Composable
private fun DesktopShellPreviewScene(
    groups: List<SidebarMachineGroupUi>,
    projects: List<ProjectEntry>,
    pickerOpen: Boolean,
) {
    Column(Modifier.fillMaxSize().background(Tok.base)) {
        DesktopTitleBarContent(
            state = DesktopTitleBarState(
                sidebarCollapsed = false,
                canGoBack = true,
                canGoForward = false,
                mainPanelOpen = true,
                bottomPanelOpen = false,
                rightPanelOpen = false,
                maximized = false,
                breadcrumbProject = "cloud-api",
                breadcrumbTitle = "Stream parser refactor",
                breadcrumbAgentId = "claude",
            ),
        )
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Box(Modifier.width(300.dp).fillMaxHeight()) {
                SidebarHomeContent(
                    groups = groups,
                    projects = projects,
                    approvalCount = 1,
                    initialProjectPickerOpen = pickerOpen,
                )
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Tok.hair))
            // Calm generic preview of the main chat pane beside the sidebar
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Tok.base)
                    .padding(horizontal = 48.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Tok.raised)
                        .border(1.dp, Tok.hair, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        "Refactor the frame decoder in /home/alex/projects/cloud-api to stream chunks incrementally.",
                        color = Tok.tx,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }
                Text(
                    "Worked for 1m 24s ›",
                    color = Tok.muted,
                    fontSize = 12.5.sp,
                    style = tightCenter(12.5.sp),
                )
                Text(
                    "Updated `FrameDecoder.kt` to parse length-prefixed chunks without buffering full payloads in memory. All 42 decoder unit tests pass.",
                    color = Tok.tx,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Tok.surface)
                        .border(1.dp, Tok.hair, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        "Ask anything. @ files, \$ skills, / commands",
                        color = Tok.muted,
                        fontSize = 13.5.sp,
                        style = tightCenter(13.5.sp),
                    )
                    Text(
                        "Claude Sonnet · Medium",
                        color = Tok.tx2,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        style = tightCenter(12.sp),
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
        }
    }
}
