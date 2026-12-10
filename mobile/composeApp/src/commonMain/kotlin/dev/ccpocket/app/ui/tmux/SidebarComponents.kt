package dev.ccpocket.app.ui.tmux

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import dev.ccpocket.app.ui.LocalWideLayout
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.ui.AgentLogo
import androidx.compose.ui.input.pointer.isSecondaryPressed
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.home_new_session_cd
import dev.ccpocket.app.resources.proj_settings
import dev.ccpocket.app.resources.sb_age_days
import dev.ccpocket.app.resources.sb_age_hours
import dev.ccpocket.app.resources.sb_age_minutes
import dev.ccpocket.app.resources.sb_age_now
import dev.ccpocket.app.resources.sb_bottom_activity
import dev.ccpocket.app.resources.sb_bottom_refresh
import dev.ccpocket.app.resources.sb_bottom_usage
import dev.ccpocket.app.resources.sb_clear_filter
import dev.ccpocket.app.resources.sb_ctx_archive
import dev.ccpocket.app.resources.sb_ctx_copy_path
import dev.ccpocket.app.resources.sb_ctx_rename
import dev.ccpocket.app.resources.sb_new_project_cd
import dev.ccpocket.app.resources.sb_new_session_cd
import dev.ccpocket.app.resources.sb_picker_add_project
import dev.ccpocket.app.resources.sb_picker_all_projects
import dev.ccpocket.app.resources.sb_picker_empty
import dev.ccpocket.app.resources.sb_picker_search
import dev.ccpocket.app.resources.sb_search_placeholder
import dev.ccpocket.app.resources.sb_section_settled
import dev.ccpocket.app.resources.sb_section_working
import dev.ccpocket.app.resources.ses_conn_connecting
import dev.ccpocket.app.resources.ses_conn_offline
import dev.ccpocket.app.resources.ses_conn_online
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.agentColorForId
import dev.ccpocket.app.ui.agentShortBadgeForId
import dev.ccpocket.app.ui.fleet.MachineStatus
import dev.ccpocket.app.ui.sameDirPath
import dev.ccpocket.protocol.ProjectEntry
import dev.ccpocket.protocol.TmuxSession
import org.jetbrains.compose.resources.stringResource

/** One session row displayed in the sidebar (either Working or Settled). */
@Immutable
internal data class SidebarSessionUi(
    val id: String,
    val accountId: String,
    val title: String,
    val agentId: String,
    val workdir: String?,
    val projectName: String?,
    val working: Boolean,
    val online: Boolean,
    val selected: Boolean,
    val lastActivityMs: Long?,
    val subtitle: String? = null,
    val session: TmuxSession? = null,
    /** Phase 3B: an imported (old) conversation; tapping opens it as a read-only chat. */
    val thread: dev.ccpocket.protocol.ThreadEntry? = null,
    /** The Claude conversation id the daemon can rename/archive; null = this row has no such conversation. */
    val manageId: String? = null,
)

/** One computer group in the sidebar, with its Working and Settled sessions already split. */
@Immutable
internal data class SidebarMachineGroupUi(
    val accountId: String,
    val name: String,
    val status: MachineStatus,
    val current: Boolean,
    val supportsAgentLaunch: Boolean,
    val working: List<SidebarSessionUi>,
    val settled: List<SidebarSessionUi>,
)

/** Compact relative-age bucket, separated from string resources so pure logic can be unit-tested. */
internal sealed interface CompactAge {
    data object Now : CompactAge
    data class Minutes(val value: Long) : CompactAge
    data class Hours(val value: Long) : CompactAge
    data class Days(val value: Long) : CompactAge
}

/** Convert an epoch timestamp (ms or seconds) into a compact age bucket (`5m`, `3h`, `5d`). */
internal fun compactAgeBucket(epoch: Long, nowMs: Long = epochMillis()): CompactAge {
    val ms = if (epoch < 1_000_000_000_000L) epoch * 1000L else epoch
    val diffMin = ((nowMs - ms).coerceAtLeast(0L)) / 60_000L
    return when {
        diffMin < 1L -> CompactAge.Now
        diffMin < 60L -> CompactAge.Minutes(diffMin)
        diffMin < 24L * 60L -> CompactAge.Hours(diffMin / 60L)
        else -> CompactAge.Days(diffMin / (24L * 60L))
    }
}

@Composable
internal fun compactAgeText(epoch: Long): String = when (val bucket = compactAgeBucket(epoch)) {
    CompactAge.Now -> stringResource(Res.string.sb_age_now)
    is CompactAge.Minutes -> stringResource(Res.string.sb_age_minutes, bucket.value)
    is CompactAge.Hours -> stringResource(Res.string.sb_age_hours, bucket.value)
    is CompactAge.Days -> stringResource(Res.string.sb_age_days, bucket.value)
}

/** Pure filter helper for sessions: matches search query and optional selected project path. */
internal fun filterSidebarSessions(
    sessions: List<SidebarSessionUi>,
    query: String,
    selectedProjectPath: String?,
    computerName: String,
): List<SidebarSessionUi> {
    val q = query.trim().lowercase()
    return sessions.filter { item ->
        val projectOk = selectedProjectPath == null ||
            (item.workdir != null && sameDirPath(item.workdir, selectedProjectPath))
        if (!projectOk) return@filter false
        if (q.isEmpty()) return@filter true
        item.title.lowercase().contains(q) ||
            item.projectName?.lowercase()?.contains(q) == true ||
            item.workdir?.lowercase()?.contains(q) == true ||
            item.agentId.lowercase().contains(q) ||
            agentShortBadgeForId(item.agentId).lowercase().contains(q) ||
            computerName.lowercase().contains(q)
    }
}

/** Pure filter helper for the project picker dropdown search. */
internal fun filterProjectEntries(projects: List<ProjectEntry>, query: String): List<ProjectEntry> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return projects
    return projects.filter { p ->
        p.name.lowercase().contains(q) ||
            p.path.lowercase().contains(q) ||
            p.agents.any { it.lowercase().contains(q) || agentShortBadgeForId(it).lowercase().contains(q) }
    }
}

/** Semantic accent color for any agent wire id in the sidebar (strictly within V77 palette — no pink). */
internal fun sidebarAgentColor(agentId: String): Color = when (agentId.lowercase()) {
    "grok" -> Tok.warn
    else -> agentColorForId(agentId)
}

/** Compact 2-letter agent badge (`CC`, `AG`, `CX`, `GR`) matching the sidebar density. */
@Composable
internal fun SidebarAgentBadge(
    agentId: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    AgentLogo(agentId, 18.dp, modifier = modifier, active = true)
}

/**
 * Top sidebar search bar + "projects/folders" button + "new session" button.
 *
 * At rest (`!searchActive && query.isEmpty()`), renders as a clickable placeholder row without a
 * [BasicTextField] node so wide-layout chat focus tests see only the active composer field.
 */
@Composable
internal fun SidebarSearchRow(
    query: String,
    searchActive: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    projectPickerOpen: Boolean,
    hasActiveProjectFilter: Boolean,
    showProjectPickerButton: Boolean,
    showNewSessionButton: Boolean,
    onToggleProjectPicker: () -> Unit,
    onNewSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val fieldShape = RoundedCornerShape(8.dp)
        Row(
            Modifier
                .weight(1f)
                .height(32.dp)
                .clip(fieldShape)
                .background(if (searchActive || query.isNotEmpty()) Tok.surface else Color.Transparent)
                .then(
                    if (searchActive || query.isNotEmpty()) Modifier.border(1.dp, Tok.hair, fieldShape)
                    else Modifier,
                )
                .then(
                    if (!searchActive && query.isEmpty()) {
                        Modifier
                            .clickable(role = Role.Button) { onSearchActiveChange(true) }
                            .testTag("sidebar-search-trigger")
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = Tok.muted,
                modifier = Modifier.size(16.dp),
            )
            if (searchActive || query.isNotEmpty()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(Res.string.sb_search_placeholder),
                            color = Tok.muted,
                            fontSize = 13.sp,
                            style = tightCenter(13.sp),
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Tok.tx,
                            fontSize = 13.sp,
                        ),
                        cursorBrush = SolidColor(Tok.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("projects-search"),
                    )
                }
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            onQueryChange("")
                            onSearchActiveChange(false)
                        }
                        .testTag("sidebar-search-clear"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, null, tint = Tok.muted, modifier = Modifier.size(13.dp))
                }
            } else {
                Text(
                    stringResource(Res.string.sb_search_placeholder),
                    color = Tok.muted,
                    fontSize = 13.5.sp,
                    style = tightCenter(13.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (showProjectPickerButton) {
            val folderCd = stringResource(Res.string.sb_new_project_cd)
            // phone: the same round raised pill as the chat header buttons; wide layouts keep the dense square
            val phone = !LocalWideLayout.current
            val btnShape = if (phone) CircleShape else RoundedCornerShape(7.dp)
            Box(
                Modifier
                    .size(if (phone) 36.dp else 30.dp)
                    .clip(btnShape)
                    .background(if (projectPickerOpen || hasActiveProjectFilter || phone) Tok.raised else Color.Transparent)
                    .then(
                        if (projectPickerOpen || hasActiveProjectFilter) {
                            Modifier.border(1.dp, if (hasActiveProjectFilter) Tok.accent.copy(alpha = 0.55f) else Tok.hair, btnShape)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(role = Role.Button, onClick = onToggleProjectPicker)
                    .semantics { contentDescription = folderCd }
                    .testTag("sidebar-project-picker-btn"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = if (hasActiveProjectFilter) Tok.accent else Tok.tx2,
                    modifier = Modifier.size(if (phone) 20.dp else 17.dp),
                )
            }
        }

        if (showNewSessionButton) {
            val newSessionCd = stringResource(Res.string.sb_new_session_cd)
            val phone = !LocalWideLayout.current
            val btnShape = if (phone) CircleShape else RoundedCornerShape(7.dp)
            Box(
                Modifier
                    .size(if (phone) 36.dp else 30.dp)
                    .clip(btnShape)
                    .then(if (phone) Modifier.background(Tok.raised) else Modifier)
                    .clickable(role = Role.Button, onClick = onNewSession)
                    .semantics { contentDescription = newSessionCd }
                    .testTag("sidebar-new-session-btn"),
                contentAlignment = Alignment.Center,
            ) {
                NewSessionSquareGlyph(color = Tok.tx2, glyph = if (phone) 20.dp else 16.dp)
            }
        }
    }
}

/** Thin square-with-pencil icon matching the sidebar's "New session" action. */
@Composable
private fun NewSessionSquareGlyph(color: Color, glyph: androidx.compose.ui.unit.Dp = 16.dp) {
    Canvas(Modifier.size(glyph)) {
        val s = 1.4.dp.toPx()
        val p = 1.4.dp.toPx()
        val w = size.width - p * 2
        val h = size.height - p * 2
        // Open top-right rounded box
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(p + w * 0.55f, p)
            lineTo(p + 2.5.dp.toPx(), p)
            quadraticTo(p, p, p, p + 2.5.dp.toPx())
            lineTo(p, p + h - 2.5.dp.toPx())
            quadraticTo(p, p + h, p + 2.5.dp.toPx(), p + h)
            lineTo(p + w - 2.5.dp.toPx(), p + h)
            quadraticTo(p + w, p + h, p + w, p + h - 2.5.dp.toPx())
            lineTo(p + w, p + h * 0.45f)
        }
        drawPath(path, color, style = Stroke(width = s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Diagonal pen stroke
        drawLine(
            color,
            Offset(p + w * 0.45f, p + h * 0.55f),
            Offset(size.width - p, p),
            strokeWidth = s,
            cap = StrokeCap.Round,
        )
    }
}

/** Active project filter chip shown below the search row when a single project is selected. */
@Composable
internal fun ActiveProjectFilterChip(
    projectName: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(7.dp)
    Row(
        modifier
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(shape)
            .background(Tok.accent.copy(alpha = 0.14f))
            .border(1.dp, Tok.accent.copy(alpha = 0.4f), shape)
            .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            .testTag("sidebar-active-project-chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Folder, null, tint = Tok.accent, modifier = Modifier.size(13.dp))
        Text(
            projectName,
            color = Tok.tx,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val clearCd = stringResource(Res.string.sb_clear_filter)
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClear)
                .semantics { contentDescription = clearCd }
                .testTag("sidebar-clear-project-filter"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Close, null, tint = Tok.tx2, modifier = Modifier.size(12.dp))
        }
    }
}

/**
 * Project picker dropdown with search: Add project, All projects, and recent projects with agent badges
 * from [ProjectHistory].
 */
@Composable
internal fun ProjectPickerDropdown(
    projects: List<ProjectEntry>,
    selectedProjectPath: String?,
    canAddProject: Boolean,
    onAddProject: () -> Unit,
    onSelectAllProjects: () -> Unit,
    onSelectProject: (ProjectEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickerQuery by remember { mutableStateOf("") }
    val filtered = remember(projects, pickerQuery) { filterProjectEntries(projects, pickerQuery) }
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier
            .fillMaxWidth()
            .shadow(16.dp, shape)
            .clip(shape)
            .background(Tok.raised)
            .border(1.dp, Tok.hair, shape)
            .testTag("project-picker-dropdown"),
    ) {
        // ── Search input ──
        Row(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Search, null, tint = Tok.muted, modifier = Modifier.size(15.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (pickerQuery.isEmpty()) {
                    Text(
                        stringResource(Res.string.sb_picker_search),
                        color = Tok.muted,
                        fontSize = 13.sp,
                        style = tightCenter(13.sp),
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = pickerQuery,
                    onValueChange = { pickerQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Tok.tx, fontSize = 13.sp),
                    cursorBrush = SolidColor(Tok.accent),
                    modifier = Modifier.fillMaxWidth().testTag("project-picker-search"),
                )
            }
            if (pickerQuery.isNotEmpty()) {
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { pickerQuery = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, null, tint = Tok.muted, modifier = Modifier.size(13.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tok.hair))

        // ── Actions: Add project + All projects ──
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (canAddProject) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onAddProject)
                        .padding(horizontal = 10.dp)
                        .testTag("project-picker-add"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.CreateNewFolder, null, tint = Tok.tx2, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(Res.string.sb_picker_add_project),
                        color = Tok.tx,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = tightCenter(13.sp),
                        maxLines = 1,
                    )
                }
            }

            val allSelected = selectedProjectPath == null
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (allSelected) Tok.surface else Color.Transparent)
                    .clickable(role = Role.Button, onClick = onSelectAllProjects)
                    .padding(horizontal = 10.dp)
                    .testTag("project-picker-all"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.Folder,
                        null,
                        tint = if (allSelected) Tok.tx else Tok.tx2,
                        modifier = Modifier.size(16.dp),
                    )
                    if (allSelected) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Tok.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Check, null, tint = Tok.base, modifier = Modifier.size(7.dp))
                        }
                    }
                }
                Text(
                    stringResource(Res.string.sb_picker_all_projects),
                    color = if (allSelected) Tok.tx else Tok.tx2,
                    fontSize = 13.sp,
                    fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Normal,
                    style = tightCenter(13.sp),
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // ── Recent projects list ──
        if (filtered.isNotEmpty() || pickerQuery.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Tok.hair))
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp, horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (filtered.isEmpty()) {
                    Text(
                        stringResource(Res.string.sb_picker_empty),
                        color = Tok.muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                } else {
                    filtered.forEach { entry ->
                        val selected = selectedProjectPath != null && sameDirPath(selectedProjectPath, entry.path)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) Tok.surface else Color.Transparent)
                                .clickable(role = Role.Button) { onSelectProject(entry) }
                                .padding(horizontal = 10.dp)
                                .testTag("project-picker-item-${entry.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val primaryAgent = entry.agents.firstOrNull()
                            if (primaryAgent != null) {
                                SidebarAgentBadge(primaryAgent, highlighted = true)
                            } else {
                                Icon(Icons.Outlined.Folder, null, tint = Tok.muted, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                entry.name,
                                color = if (selected) Tok.tx else Tok.tx2,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                style = tightCenter(13.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            entry.agents.drop(1).distinct().take(2).forEach { extraAgent ->
                                SidebarAgentBadge(extraAgent, highlighted = false)
                            }
                            if (selected) {
                                Icon(Icons.Rounded.Check, null, tint = Tok.accent, modifier = Modifier.size(14.dp))
                            } else {
                                entry.lastUsedEpochMs?.takeIf { it > 0L }?.let { ts ->
                                    Text(
                                        compactAgeText(ts),
                                        color = Tok.muted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        style = tightCenter(11.sp),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Computer header row with status dot, name, status label, and the existing "+" new-session button. */
@Composable
internal fun SidebarComputerHeader(
    group: SidebarMachineGroupUi,
    onOpenFleet: () -> Unit,
    onNewSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = when (group.status) {
        MachineStatus.ONLINE -> Tok.ok
        MachineStatus.RECONNECTING -> Tok.warn
        MachineStatus.OFFLINE -> Tok.muted
    }
    val statusText = stringResource(
        when (group.status) {
            MachineStatus.ONLINE -> Res.string.ses_conn_online
            MachineStatus.RECONNECTING -> Res.string.ses_conn_connecting
            MachineStatus.OFFLINE -> Res.string.ses_conn_offline
        },
    )
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onOpenFleet)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Text(
                group.name,
                color = if (group.status == MachineStatus.OFFLINE) Tok.muted else Tok.tx,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                style = tightCenter(12.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                statusText,
                color = if (group.status == MachineStatus.ONLINE) Tok.muted else dotColor,
                fontSize = 11.sp,
                style = tightCenter(11.sp),
                maxLines = 1,
            )
        }
        if (group.status == MachineStatus.ONLINE && group.supportsAgentLaunch) {
            val newSessionCd = stringResource(Res.string.home_new_session_cd, group.name)
            val phone = !LocalWideLayout.current
            val btnShape = if (phone) CircleShape else RoundedCornerShape(7.dp)
            Box(
                Modifier
                    .size(if (phone) 36.dp else 26.dp)
                    .clip(btnShape)
                    .background(Tok.raised)
                    .then(if (phone) Modifier else Modifier.border(1.dp, Tok.hair, btnShape))
                    .clickable(role = Role.Button, onClick = onNewSession)
                    .semantics { contentDescription = newSessionCd }
                    .testTag("machine-new-session-${group.accountId}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = null,
                    tint = Tok.tx,
                    modifier = Modifier.size(if (phone) 20.dp else 15.dp),
                )
            }
        }
    }
}

/** "Working" section header. */
@Composable
internal fun WorkingSectionHeader(
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Tok.ok))
        Text(
            stringResource(Res.string.sb_section_working),
            color = Tok.tx2,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp),
            modifier = Modifier.weight(1f),
        )
        Text(
            count.toString(),
            color = Tok.muted,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            style = tightCenter(11.5.sp),
        )
    }
}

/** Highlighted Working session row (busy / running right now). */
@Composable
internal fun WorkingSessionRow(
    item: SidebarSessionUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onContextAction: (SessionContextAction) -> Unit = {},
) {
    val shape = RoundedCornerShape(10.dp)
    val accent = sidebarAgentColor(item.agentId)
    val desk = rememberSessionRowDesktop(item, onContextAction)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .alpha(if (item.online) 1f else 0.45f)
            .clip(shape)
            .then(desk.modifier)
            .background(if (item.selected) Tok.raised else if (desk.hovered) Tok.raised.copy(alpha = 0.6f) else Tok.surface)
            .border(
                width = 1.dp,
                color = if (item.selected) accent.copy(alpha = 0.55f) else accent.copy(alpha = 0.25f),
                shape = shape,
            )
            .clickable(enabled = item.online, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag("sidebar-session-${item.id}"),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        desk.Menu()
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            SidebarAgentBadge(item.agentId, highlighted = true)
            if (!item.projectName.isNullOrBlank()) {
                Text(
                    item.projectName,
                    color = Tok.tx2,
                    fontSize = 11.5.sp,
                    style = tightCenter(11.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            val age = item.lastActivityMs?.let { compactAgeText(it) } ?: stringResource(Res.string.sb_age_now)
            Text(
                age,
                color = Tok.muted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                style = tightCenter(11.sp),
                maxLines = 1,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                item.title,
                color = Tok.tx,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                style = tightCenter(13.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Collapsible "Settled" section header with count and animated chevron. */
@Composable
internal fun SettledSectionHeader(
    count: Int,
    collapsed: Boolean,
    tag: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val arrowRot by animateFloatAsState(
        targetValue = if (collapsed) -90f else 0f,
        animationSpec = tween(150),
        label = "settled-arrow",
    )
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 5.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(Res.string.sb_section_settled),
            color = Tok.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp),
            modifier = Modifier.weight(1f),
        )
        Text(
            count.toString(),
            color = Tok.muted,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            style = tightCenter(11.5.sp),
        )
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = Tok.muted,
            modifier = Modifier.size(16.dp).rotate(arrowRot),
        )
    }
}

/** Compact Settled session row: agent badge · title · relative age on the right. */
@Composable
internal fun SettledSessionRow(
    item: SidebarSessionUi,
    note: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onContextAction: (SessionContextAction) -> Unit = {},
) {
    val shape = RoundedCornerShape(8.dp)
    val desk = rememberSessionRowDesktop(item, onContextAction)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .alpha(if (item.online) 1f else 0.45f)
            .clip(shape)
            .then(desk.modifier)
            .background(if (item.selected) Tok.raised else if (desk.hovered) Tok.raised.copy(alpha = 0.55f) else Color.Transparent)
            .clickable(enabled = item.online, role = Role.Button, onClick = onClick)
            .heightIn(min = if (dev.ccpocket.app.ui.chat.composerTouchTargets()) 48.dp else 0.dp)
            .padding(horizontal = 8.dp, vertical = 7.dp)
            .testTag("sidebar-session-${item.id}"),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        desk.Menu()
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SidebarAgentBadge(item.agentId, highlighted = item.selected)
            Text(
                item.title,
                color = if (item.selected) Tok.tx else Tok.tx2,
                fontSize = 13.5.sp,
                fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Normal,
                style = tightCenter(13.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            item.lastActivityMs?.takeIf { it > 0L }?.let { ts ->
                Text(
                    compactAgeText(ts),
                    color = Tok.muted,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    style = tightCenter(11.5.sp),
                    maxLines = 1,
                )
            }
        }
        if (note != null) {
            Text(
                note,
                color = Tok.warn,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(start = 30.dp),
            )
        }
    }
}

/**
 * Bottom icon bar: settings, activity (stub / inbox), usage, and right-aligned refresh.
 */
@Composable
internal fun SidebarBottomBar(
    approvalCount: Int,
    versionBehind: Boolean,
    refreshing: Boolean,
    onSettings: () -> Unit,
    onActivity: () -> Unit,
    onUsage: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Tok.base)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("sidebar-bottom-bar"),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tok.hair))
        Row(
            Modifier
                .fillMaxWidth()
                .height(42.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // 1. Settings
            val settingsCd = stringResource(Res.string.proj_settings)
            SidebarBottomIconButton(
                description = settingsCd,
                tag = "sidebar-btn-settings",
                onClick = onSettings,
            ) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Settings, null, tint = Tok.tx2, modifier = Modifier.size(17.dp))
                    if (versionBehind) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Tok.accent),
                        )
                    }
                }
            }

            // 3. Activity (stub / approvals inbox)
            SidebarBottomIconButton(
                description = stringResource(Res.string.sb_bottom_activity),
                tag = "sidebar-btn-activity",
                onClick = onActivity,
            ) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    ActivityGlyph(color = if (approvalCount > 0) Tok.warn else Tok.tx2)
                    if (approvalCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(5.5.dp)
                                .clip(CircleShape)
                                .background(Tok.warn),
                        )
                    }
                }
            }

            // 4. Usage
            SidebarBottomIconButton(
                description = stringResource(Res.string.sb_bottom_usage),
                tag = "sidebar-btn-usage",
                onClick = onUsage,
            ) {
                UsageBarsGlyph(color = Tok.tx2)
            }

            Spacer(Modifier.weight(1f))

            // 5. Refresh (right-aligned)
            SidebarBottomIconButton(
                description = stringResource(Res.string.sb_bottom_refresh),
                tag = "sidebar-btn-refresh",
                onClick = onRefresh,
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    null,
                    tint = if (refreshing) Tok.accent else Tok.tx2,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun SidebarBottomIconButton(
    description: String,
    tag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val slot = if (dev.ccpocket.app.ui.chat.composerTouchTargets()) 48.dp else 32.dp
    Box(
        Modifier
            .size(slot)
            .clip(RoundedCornerShape(7.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ActivityGlyph(color: Color) {
    Canvas(Modifier.size(16.dp)) {
        val s = 1.4.dp.toPx()
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color, radius = 6.dp.toPx(), center = c, style = Stroke(width = s))
        drawCircle(color, radius = 1.7.dp.toPx(), center = c)
    }
}

@Composable
private fun UsageBarsGlyph(color: Color) {
    Canvas(Modifier.size(16.dp)) {
        val s = 1.5.dp.toPx()
        val bot = 13.dp.toPx()
        drawLine(color, Offset(3.5.dp.toPx(), bot), Offset(3.5.dp.toPx(), 7.5.dp.toPx()), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(8.dp.toPx(), bot), Offset(8.dp.toPx(), 3.dp.toPx()), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(12.5.dp.toPx(), bot), Offset(12.5.dp.toPx(), 6.dp.toPx()), strokeWidth = s, cap = StrokeCap.Round)
    }
}

// ── desktop/web only: hover + right-click context menu on session rows ─────────────────────────────

internal enum class SessionContextAction { RENAME, ARCHIVE, COPY_PATH }

/** Hover state, right-click detection and the menu for one row. All inert on the phone layout. */
internal class SessionRowDesktop(
    val modifier: Modifier,
    val hovered: Boolean,
    private val menu: @Composable () -> Unit,
) {
    @Composable fun Menu() = menu()
}

@Composable
internal fun rememberSessionRowDesktop(
    item: SidebarSessionUi,
    onAction: (SessionContextAction) -> Unit,
): SessionRowDesktop {
    if (!dev.ccpocket.app.ui.LocalWideLayout.current) return remember { SessionRowDesktop(Modifier, false) {} }
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    var menuOpen by remember { mutableStateOf(false) }
    var menuAt by remember { mutableStateOf(Offset.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val mod = Modifier
        .hoverable(src)
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press && e.buttons.isSecondaryPressed) {
                        menuAt = e.changes.first().position
                        menuOpen = true
                    }
                }
            }
        }
        .testTag("sidebar-row-hoverable")
    val menu: @Composable () -> Unit = {
        androidx.compose.material3.DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            offset = with(density) { androidx.compose.ui.unit.DpOffset(menuAt.x.toDp(), (menuAt.y).toDp() - 40.dp) },
            containerColor = Tok.surface,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Tok.hair),
            tonalElevation = 0.dp,
            shadowElevation = 6.dp,
        ) {
            // only real actions: a row the daemon cannot rename/archive has no such entries (no greyed-out items)
            val items = listOfNotNull(
                (SessionContextAction.RENAME to Res.string.sb_ctx_rename).takeIf { item.manageId != null },
                (SessionContextAction.ARCHIVE to Res.string.sb_ctx_archive).takeIf { item.manageId != null },
                (SessionContextAction.COPY_PATH to Res.string.sb_ctx_copy_path).takeIf { !item.workdir.isNullOrBlank() },
            )
            items.forEach { (act, label) ->
                // own row (M3's DropdownMenuItem enforces a 48dp pitch): 36dp rows like the app's other popovers
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minWidth = 160.dp).heightIn(min = 36.dp)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { menuOpen = false; onAction(act) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("sidebar-ctx-${act.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(stringResource(label), color = Tok.tx, fontSize = 13.sp) }
            }
        }
    }
    return SessionRowDesktop(mod, hovered, menu)
}
