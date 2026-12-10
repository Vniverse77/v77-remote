package dev.ccpocket.app.ui.tmux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.home_machine_offline
import dev.ccpocket.app.resources.home_no_sessions
import dev.ccpocket.app.resources.sb_bottom_activity
import dev.ccpocket.app.resources.sb_search_empty
import dev.ccpocket.app.resources.archive_toast_archived
import dev.ccpocket.app.resources.cancel
import dev.ccpocket.app.resources.device_save
import dev.ccpocket.app.resources.session_rename
import dev.ccpocket.app.resources.session_rename_hint
import dev.ccpocket.app.resources.sb_ctx_rename
import dev.ccpocket.app.resources.sb_ctx_archive
import dev.ccpocket.app.ui.AppShortcut
import dev.ccpocket.app.ui.AppShortcutBus
import dev.ccpocket.app.resources.ses_conn_connecting
import dev.ccpocket.app.resources.thread_row_held
import dev.ccpocket.app.resources.tmux_unresolved
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.AddComputerButton
import dev.ccpocket.app.ui.LocalWideLayout
import dev.ccpocket.app.ui.QuotaSheet
import dev.ccpocket.app.ui.QuotaStrip
import dev.ccpocket.app.ui.SettingsScreen
import dev.ccpocket.app.ui.fleet.MachineStatus
import dev.ccpocket.app.ui.fleet.fleetAttention
import dev.ccpocket.app.ui.fleet.fleetMachines
import dev.ccpocket.app.ui.fleet.fleetRepoFor
import dev.ccpocket.app.ui.fleet.fleetSupportsAgentLaunch
import dev.ccpocket.app.ui.fleet.fleetTmuxSessions
import dev.ccpocket.app.ui.fleet.openFleetTmux
import dev.ccpocket.app.ui.fleet.refreshFleetTmux
import dev.ccpocket.app.ui.sameDirPath
import dev.ccpocket.protocol.ProjectEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Redesigned sidebar (two-pane desktop/web) and home session list (phone) for V77 Remote 0.4.
 *
 * Features search filtering, project picker dropdown (backed by [ProjectHistory]), Working + collapsible
 * Settled sections with compact agent badges and relative ages, per-computer online status + "+" launch
 * buttons (grouped by computer when >1), and a compact bottom icon bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsHomeScreen(
    repo: PocketRepository,
    onOpenFleet: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    onNewSession: (accountId: String) -> Unit = {},
    onNewSessionWithDir: ((accountId: String, initialDir: String?) -> Unit)? = null,
    /** Desktop/web: the router opens Settings over the whole window; null = open it in place (phone). */
    onOpenSettings: (() -> Unit)? = null,
) {
    var showSettings by remember { mutableStateOf(false) }
    var searchFocusSignal by remember { mutableStateOf(0) }
    val shortcutNewSession by rememberUpdatedState(
        { id: String? -> id?.let { (onNewSessionWithDir?.invoke(it, null)) ?: onNewSession(it) } },
    )
    if (showSettings) {
        Box(Modifier.fillMaxSize().background(Tok.base).windowInsetsPadding(WindowInsets.navigationBars)) {
            SettingsScreen(repo, onBack = { showSettings = false })
        }
        return
    }
    var showQuota by remember { mutableStateOf(false) }
    var manualRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(repo.supportsAgentLaunch) {
        if (repo.supportsAgentLaunch && !repo.projectHistoryLoaded.value && !repo.projectHistoryLoading.value) {
            repo.refreshProjectHistory()
        }
    }

    val groups by remember(repo) {
        derivedStateOf { buildSidebarMachineGroups(repo) }
    }
    LaunchedEffect(Unit) {
        AppShortcutBus.events.collect { sc ->
            when (sc) {
                AppShortcut.SEARCH -> searchFocusSignal++
                AppShortcut.NEW_SESSION -> shortcutNewSession(
                    groups.firstOrNull { it.current && it.supportsAgentLaunch }?.accountId
                        ?: groups.firstOrNull { it.supportsAgentLaunch }?.accountId,
                )
                AppShortcut.SETTINGS -> Unit
            }
        }
    }
    val projects by remember(repo) {
        derivedStateOf { repo.projectHistory.toList() }
    }
    val approvalCount by remember(repo) {
        derivedStateOf { repo.fleetAttention().size }
    }
    val unresolvedId = repo.tmuxUnresolved.value

    val launchNewSession: (String, String?) -> Unit = { accountId, initialDir ->
        if (onNewSessionWithDir != null) onNewSessionWithDir(accountId, initialDir)
        else onNewSession(accountId)
    }

    Box(Modifier.fillMaxSize().background(Tok.base)) {
        SidebarHomeContent(
            groups = groups,
            projects = projects,
            approvalCount = approvalCount,
            versionBehind = repo.versionStatus.value.anyBehind,
            refreshing = manualRefreshing || repo.refreshing.value,
            unresolvedSessionId = unresolvedId,
            onOpenSession = { item ->
                if (item.thread != null) {
                    repo.openImportedThread(item.thread)
                } else if (item.online && item.session != null) {
                    repo.openFleetTmux(item.accountId, item.session)
                }
            },
            onProjectFilter = { path -> if (path != null) repo.refreshThreads(path, 100) },
            onOpenFleet = onOpenFleet,
            onOpenInbox = onOpenInbox,
            onNewSession = launchNewSession,
            onAddComputer = { repo.beginAddDevice() },
            onSettings = { if (onOpenSettings != null) onOpenSettings() else showSettings = true },
            onRenameSession = { item, title ->
                val id = item.manageId; val wd = item.workdir
                if (id != null && wd != null && title.isNotBlank()) {
                    repo.renameSession(id, title, wd)
                    repo.refreshFleetTmux(); repo.refreshThreads(wd, 100)
                }
            },
            onArchiveSession = { item ->
                val id = item.manageId; val wd = item.workdir
                if (id != null && wd != null) {
                    // fromArchiveView: the daemon must not answer with Sessions(wd), which would repoint the home list
                    repo.setSessionArchived(wd, id, archived = true, fromArchiveView = true, title = item.title, running = item.working)
                    repo.refreshFleetTmux(); repo.refreshThreads(wd, 100)
                }
            },
            searchFocusSignal = searchFocusSignal,
            onUsage = { showQuota = true },
            onRefresh = {
                manualRefreshing = true
                repo.refreshFleetTmux()
                repo.refreshDirectories()
                if (repo.supportsAgentLaunch) {
                    repo.refreshProjectHistory()
                    repo.refreshAgentCatalog()
                }
                scope.launch { delay(500); manualRefreshing = false }
            },
            quotaStripSlot = { QuotaStrip(repo) { showQuota = true } },
        )

        if (showQuota) QuotaSheet(repo) { showQuota = false }
    }
}

/**
 * Pure presentation for the redesigned sidebar / phone home list.
 *
 * Used by [SessionsHomeScreen] and directly by UI tests and 1440px/390px screenshot renders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SidebarHomeContent(
    groups: List<SidebarMachineGroupUi>,
    projects: List<ProjectEntry>,
    approvalCount: Int = 0,
    versionBehind: Boolean = false,
    refreshing: Boolean = false,
    unresolvedSessionId: String? = null,
    initialProjectPickerOpen: Boolean = false,
    initialSelectedProjectPath: String? = null,
    onOpenSession: (SidebarSessionUi) -> Unit = {},
    /** The sidebar's project filter changed (null = all projects): the host loads that project's threads. */
    onProjectFilter: (String?) -> Unit = {},
    onOpenFleet: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    onNewSession: (accountId: String, initialDir: String?) -> Unit = { _, _ -> },
    onAddComputer: () -> Unit = {},
    onSettings: () -> Unit = {},
    /** Rename / archive a session row (only offered for rows with a [SidebarSessionUi.manageId]). */
    onRenameSession: (SidebarSessionUi, String) -> Unit = { _, _ -> },
    onArchiveSession: (SidebarSessionUi) -> Unit = {},
    searchFocusSignal: Int = 0,
    onUsage: () -> Unit = {},
    onRefresh: () -> Unit = {},
    quotaStripSlot: @Composable () -> Unit = {},
) {
    val wide = LocalWideLayout.current
    var searchQuery by remember { mutableStateOf("") }
    var searchActive by remember { mutableStateOf(false) }
    var projectPickerOpen by remember { mutableStateOf(initialProjectPickerOpen) }
    var selectedProjectPath by remember { mutableStateOf(initialSelectedProjectPath) }
    val settledCollapsed = remember { mutableStateMapOf<String, Boolean>() }
    var stubNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(searchFocusSignal) { if (searchFocusSignal > 0) searchActive = true }
    LaunchedEffect(selectedProjectPath) { onProjectFilter(selectedProjectPath) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var renameTarget by remember { mutableStateOf<SidebarSessionUi?>(null) }
    val archivedNotice = stringResource(Res.string.archive_toast_archived)
    LaunchedEffect(stubNotice) {
        if (stubNotice != null) {
            delay(2400)
            stubNotice = null
        }
    }

    val defaultLaunchAccountId = remember(groups) {
        groups.firstOrNull { it.current && it.supportsAgentLaunch }?.accountId
            ?: groups.firstOrNull { it.supportsAgentLaunch }?.accountId
    }
    val anySupportsAgentLaunch = defaultLaunchAccountId != null
    val selectedProjectName = remember(selectedProjectPath, projects) {
        selectedProjectPath?.let { path ->
            projects.firstOrNull { sameDirPath(it.path, path) }?.name
                ?: path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifBlank { path }
        }
    }
    val filteredGroups = remember(groups, searchQuery, selectedProjectPath) {
        groups.map { g ->
            g.copy(
                working = filterSidebarSessions(g.working, searchQuery, selectedProjectPath, g.name),
                settled = filterSidebarSessions(g.settled, searchQuery, selectedProjectPath, g.name),
            )
        }
    }
    val multiComputer = filteredGroups.size > 1
    val anyFilterActive = searchQuery.isNotBlank() || selectedProjectPath != null
    val allFilteredEmpty = anyFilterActive && filteredGroups.all { it.working.isEmpty() && it.settled.isEmpty() }

    renameTarget?.let { target ->
        RenameSessionDialog(
            initial = target.title,
            onSave = { title -> onRenameSession(target, title); renameTarget = null },
            onDismiss = { renameTarget = null },
        )
    }

    Column(Modifier.fillMaxSize().background(Tok.base).testTag("sidebar-home-root")) {
        // ── Compact phone header (no window controls on phone/web) ──
        if (!wide) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 2.dp)
                    .heightIn(min = 34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        "V77",
                        color = Tok.tx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        style = tightCenter(18.sp),
                    )
                    Text(
                        "Remote",
                        color = Tok.tx2,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Normal,
                        style = tightCenter(18.sp),
                    )
                }
                if (approvalCount > 0) {
                    val pillShape = RoundedCornerShape(999.dp)
                    Row(
                        Modifier
                            .height(28.dp)
                            .clip(pillShape)
                            .background(Tok.warn.copy(alpha = 0.16f))
                            .border(1.dp, Tok.warn.copy(alpha = 0.4f), pillShape)
                            .clickable(role = Role.Button, onClick = onOpenInbox)
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Outlined.Shield, null, tint = Tok.warn, modifier = Modifier.size(13.dp))
                        Text(
                            approvalCount.toString(),
                            color = Tok.warn,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = tightCenter(12.sp),
                        )
                    }
                }
            }
        }

        // ── Search row + folder/project picker button + new session button ──
        SidebarSearchRow(
            query = searchQuery,
            searchActive = searchActive,
            onSearchActiveChange = { searchActive = it },
            onQueryChange = { searchQuery = it },
            projectPickerOpen = projectPickerOpen,
            hasActiveProjectFilter = selectedProjectPath != null,
            showProjectPickerButton = anySupportsAgentLaunch || projects.isNotEmpty(),
            showNewSessionButton = anySupportsAgentLaunch,
            onToggleProjectPicker = { projectPickerOpen = !projectPickerOpen },
            onNewSession = {
                defaultLaunchAccountId?.let { accId ->
                    onNewSession(accId, selectedProjectPath)
                }
            },
        )

        if (selectedProjectName != null) {
            ActiveProjectFilterChip(
                projectName = selectedProjectName,
                onClear = { selectedProjectPath = null },
            )
        }

        // ── Scrollable list + anchored project picker dropdown overlay ──
        Box(Modifier.fillMaxWidth().weight(1f)) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    Modifier.fillMaxSize().testTag("sessions-home-list"),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                ) {
                    if (allFilteredEmpty) {
                        item(key = "search-empty") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    stringResource(Res.string.sb_search_empty),
                                    color = Tok.muted,
                                    fontSize = 13.sp,
                                    style = tightCenter(13.sp),
                                )
                            }
                        }
                    } else {
                        filteredGroups.forEachIndexed { idx, group ->
                            // Always keep computers visible (online dot + "+" launch button).
                            // When >1 computer, add clearer top separation between computer groups.
                            item(key = "machine:${group.accountId}", contentType = "machine_header") {
                                if (idx > 0) {
                                    Spacer(Modifier.height(10.dp))
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .height(1.dp)
                                            .background(Tok.hair.copy(alpha = 0.6f)),
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                                SidebarComputerHeader(
                                    group = group,
                                    onOpenFleet = onOpenFleet,
                                    onNewSession = { onNewSession(group.accountId, selectedProjectPath) },
                                )
                            }

                            if (group.working.isEmpty() && group.settled.isEmpty()) {
                                if (!anyFilterActive || !multiComputer) {
                                    item(key = "empty:${group.accountId}", contentType = "machine_empty") {
                                        EmptyMachineRow(group.status)
                                    }
                                }
                            } else {
                                if (group.working.isNotEmpty()) {
                                    item(key = "working-hdr:${group.accountId}", contentType = "working_header") {
                                        WorkingSectionHeader(count = group.working.size)
                                    }
                                    items(
                                        items = group.working,
                                        key = { "work:${it.accountId}:${it.id}" },
                                        contentType = { "working_row" },
                                    ) { item ->
                                        WorkingSessionRow(
                                            item = item,
                                            onClick = { onOpenSession(item) },
                                            onContextAction = { act ->
                                                when (act) {
                                                    SessionContextAction.RENAME -> renameTarget = item
                                                    SessionContextAction.ARCHIVE -> { onArchiveSession(item); stubNotice = "$archivedNotice · ${item.title}" }
                                                    SessionContextAction.COPY_PATH -> item.workdir?.let { clipboard.setText(androidx.compose.ui.text.AnnotatedString(it)) }
                                                }
                                            },
                                        )
                                    }
                                }

                                if (group.settled.isNotEmpty()) {
                                    val isCollapsed = settledCollapsed[group.accountId] == true
                                    item(key = "settled-hdr:${group.accountId}", contentType = "settled_header") {
                                        SettledSectionHeader(
                                            count = group.settled.size,
                                            collapsed = isCollapsed,
                                            tag = "sidebar-settled-toggle-${group.accountId}",
                                            onToggle = {
                                                settledCollapsed[group.accountId] = !isCollapsed
                                            },
                                        )
                                    }
                                    if (!isCollapsed) {
                                        items(
                                            items = group.settled,
                                            key = { "settled:${it.accountId}:${it.id}" },
                                            contentType = { "settled_row" },
                                        ) { item ->
                                            val unresolved = unresolvedSessionId != null && unresolvedSessionId == item.id
                                            SettledSessionRow(
                                                item = item,
                                                note = if (unresolved) stringResource(Res.string.tmux_unresolved)
                                                else item.thread?.heldBy?.let { stringResource(Res.string.thread_row_held, it) },
                                                onClick = { onOpenSession(item) },
                                                onContextAction = { act ->
                                                    when (act) {
                                                        SessionContextAction.RENAME -> renameTarget = item
                                                        SessionContextAction.ARCHIVE -> { onArchiveSession(item); stubNotice = "$archivedNotice · ${item.title}" }
                                                        SessionContextAction.COPY_PATH -> item.workdir?.let { clipboard.setText(androidx.compose.ui.text.AnnotatedString(it)) }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "add_computer", contentType = "add_computer") {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            AddComputerButton(onClick = onAddComputer)
                        }
                    }
                }
            }

            // ── Floating project picker dropdown ──
            if (projectPickerOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0x55000000))
                        .pointerInput(Unit) { detectTapGestures { projectPickerOpen = false } },
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .align(Alignment.TopCenter),
                ) {
                    ProjectPickerDropdown(
                        projects = projects,
                        selectedProjectPath = selectedProjectPath,
                        canAddProject = anySupportsAgentLaunch,
                        onAddProject = {
                            projectPickerOpen = false
                            defaultLaunchAccountId?.let { accId ->
                                onNewSession(accId, null)
                            }
                        },
                        onSelectAllProjects = {
                            selectedProjectPath = null
                            projectPickerOpen = false
                        },
                        onSelectProject = { entry ->
                            selectedProjectPath = entry.path
                            projectPickerOpen = false
                        },
                    )
                }
            }

            // ── Subtle stub notice pill above the bottom bar ──
            stubNotice?.let { notice ->
                val pillShape = RoundedCornerShape(8.dp)
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(pillShape)
                        .background(Tok.raised)
                        .border(1.dp, Tok.hair, pillShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("sidebar-stub-notice"),
                ) {
                    Text(
                        notice,
                        color = Tok.tx2,
                        fontSize = 12.sp,
                        style = tightCenter(12.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // ── Optional docked quota strip (zero height when no quota snapshot) ──
        quotaStripSlot()

        // ── Bottom icon bar: settings · activity · usage · refresh ──
        SidebarBottomBar(
            approvalCount = approvalCount,
            versionBehind = versionBehind,
            refreshing = refreshing,
            onSettings = onSettings,
            onActivity = onOpenInbox,
            onUsage = onUsage,
            onRefresh = onRefresh,
        )
    }
}

@Composable
private fun EmptyMachineRow(status: MachineStatus) {
    val text = stringResource(
        when (status) {
            MachineStatus.ONLINE -> Res.string.home_no_sessions
            MachineStatus.RECONNECTING -> Res.string.ses_conn_connecting
            MachineStatus.OFFLINE -> Res.string.home_machine_offline
        },
    )
    Text(
        text,
        color = Tok.muted,
        fontSize = 12.sp,
        style = tightCenter(12.sp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (status == MachineStatus.OFFLINE) 0.6f else 0.85f)
            .padding(horizontal = 18.dp, vertical = 6.dp),
    )
}

private fun buildSidebarMachineGroups(repo: PocketRepository): List<SidebarMachineGroupUi> {
    val machines = repo.fleetMachines()
    val openTmux = repo.tmuxBoundId
    val activeSessionKey = repo.sessionKey.value
    return machines.map { m ->
        val online = m.status == MachineStatus.ONLINE
        val machineRepo = repo.fleetRepoFor(m.accountId)
        val projectHistoryByPath = (machineRepo?.projectHistory ?: repo.projectHistory).toList()
        val dirs = (machineRepo?.directories ?: repo.directories).toList()
        val sessionsList = (machineRepo?.sessions ?: repo.sessions).toList()
        val tmuxSessions = repo.fleetTmuxSessions(m.accountId)

        val rows = tmuxSessions.map { s ->
            val live = if (m.current) repo.tmuxStateFor(s.id) ?: s.state else s.state
            val workdir = s.workdir ?: s.cwd
            val projectName = workdir
                ?.trimEnd('/', '\\')
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.takeIf { it.isNotBlank() }
            val matchedSummary = s.sessionId?.let { sid -> sessionsList.firstOrNull { it.sessionId == sid } }
            val matchedProject = workdir?.let { wd -> projectHistoryByPath.firstOrNull { sameDirPath(it.path, wd) } }
            val matchedDir = workdir?.let { wd -> dirs.firstOrNull { sameDirPath(it.path, wd) } }
            // the session's REAL last activity: tmux's own clock, or the transcript's mtime if that is newer. The
            // project/folder times below are only a last resort for an older daemon (they are other sessions' times).
            val lastActivityMs = listOfNotNull(s.activityEpochMs?.takeIf { it > 0L }, matchedSummary?.lastModified?.takeIf { it > 0L }).maxOrNull()
                ?: s.activityEpochMs?.takeIf { it > 0L }
                ?: matchedProject?.lastUsedEpochMs?.takeIf { it > 0L }
                ?: matchedDir?.lastModified?.takeIf { it > 0L }
            val known = TmuxKnown.merge(
                s.id,
                TmuxLiveState(model = live?.model, modelId = live?.modelId, effort = live?.effort, mode = live?.mode),
            )
            val modelName = formatTmuxModelOnly(s.agent, known.model, known.modelId)
            val selected = openTmux == s.id || (s.sessionId != null && activeSessionKey == s.sessionId)
            SidebarSessionUi(
                id = s.id,
                accountId = m.accountId,
                title = repo.tmuxTitle(s).ifBlank { s.label },
                agentId = s.agent ?: "claude",
                workdir = workdir,
                projectName = projectName,
                working = live?.busy == true,
                online = online,
                selected = selected,
                lastActivityMs = lastActivityMs,
                subtitle = modelName,
                session = s,
                manageId = s.sessionId.takeIf { m.current && repo.supportsAgentLaunch && workdir != null && (s.agent ?: "claude") == "claude" },
            )
        }
        val (working, settledTmux) = rows.partition { it.working }
        // phase 3B: old conversations of this computer's projects as threads (the machine this app talks to)
        val settled = if (m.current && repo.supportsThreadHistory.value && repo.importedThreads.isNotEmpty()) {
            val known = rows.mapNotNull { it.session?.sessionId }.toSet()
            val threadRows = repo.importedThreads.filter { it.threadId !in known }.take(100).map { t ->
                SidebarSessionUi(
                    id = "thread:${t.agent}:${t.threadId}", accountId = m.accountId, title = t.title, agentId = t.agent,
                    workdir = t.path,
                    projectName = t.path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').takeIf { it.isNotBlank() },
                    working = false, online = online,
                    selected = repo.importedThread.value?.entry?.let { it.agent == t.agent && it.threadId == t.threadId } == true,
                    lastActivityMs = t.lastActiveEpochMs, thread = t,
                    manageId = t.threadId.takeIf { repo.supportsAgentLaunch && t.agent == "claude" && t.path.isNotBlank() },
                )
            }
            (settledTmux + threadRows).sortedByDescending { it.lastActivityMs ?: 0L }
        } else settledTmux
        SidebarMachineGroupUi(
            accountId = m.accountId,
            name = m.name,
            status = m.status,
            current = m.current,
            supportsAgentLaunch = online && repo.fleetSupportsAgentLaunch(m.accountId),
            working = working,
            settled = settled,
        )
    }
}

/** Themed rename prompt for one session title. */
@Composable
internal fun RenameSessionDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(0, initial.length))) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tok.surface,
        title = { Text(stringResource(Res.string.session_rename), color = Tok.tx, fontSize = 16.sp) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                field, { field = it }, singleLine = true,
                label = { Text(stringResource(Res.string.session_rename_hint)) },
                modifier = Modifier.fillMaxWidth().testTag("sidebar-rename-field"),
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { val t = field.text.trim(); if (t.isNotEmpty()) onSave(t) },
                modifier = Modifier.testTag("sidebar-rename-save"),
            ) { Text(stringResource(Res.string.device_save), color = Tok.accent) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel), color = Tok.tx2) }
        },
    )
}
