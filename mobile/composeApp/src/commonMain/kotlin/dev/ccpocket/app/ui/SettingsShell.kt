package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.ThemeMode
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.session.Hairline
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.PermissionMode
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** One searchable setting: the page it lives on, its title, and an optional description. */
internal data class SettingsEntry(val page: SettingsPage, val title: StringResource, val desc: StringResource? = null)

internal val SETTINGS_ENTRIES: List<SettingsEntry> = listOf(
    SettingsEntry(SettingsPage.NOTIFICATIONS, Res.string.bg_notify_title, Res.string.bg_notify_sub),
    SettingsEntry(SettingsPage.NOTIFICATIONS, Res.string.bg_notify_agent, Res.string.bg_notify_agent_sub),
    SettingsEntry(SettingsPage.NOTIFICATIONS, Res.string.bg_notify_finished, Res.string.bg_notify_finished_sub),
    SettingsEntry(SettingsPage.NOTIFICATIONS, Res.string.set2_in_app_toasts),
    SettingsEntry(SettingsPage.CONFIRMATIONS, Res.string.approval_no_auto_deny, Res.string.approval_no_auto_deny_sub),
    SettingsEntry(SettingsPage.CONFIRMATIONS, Res.string.full_control_expiry, Res.string.full_control_expiry_sub),
    SettingsEntry(SettingsPage.CONFIRMATIONS, Res.string.security_section),
    SettingsEntry(SettingsPage.APPEARANCE, Res.string.appearance_section, Res.string.appearance_hint),
    SettingsEntry(SettingsPage.APPEARANCE, Res.string.text_size_section),
    SettingsEntry(SettingsPage.CHAT, Res.string.settings_default_agent, Res.string.settings_default_agent_sub),
    SettingsEntry(SettingsPage.CHAT, Res.string.default_mode_section, Res.string.settings_default_mode_sub),
    SettingsEntry(SettingsPage.CHAT, Res.string.default_model_section),
    SettingsEntry(SettingsPage.CHAT, Res.string.default_effort_section),
    SettingsEntry(SettingsPage.CHAT, Res.string.fast_mode),
    SettingsEntry(SettingsPage.CHAT, Res.string.context_window_section, Res.string.settings_context_window_sub),
    SettingsEntry(SettingsPage.CHAT, Res.string.per_model_section),
    SettingsEntry(SettingsPage.CHAT, Res.string.af_show_from),
    SettingsEntry(SettingsPage.VOICE, Res.string.voice_use_whisper, Res.string.voice_use_whisper_sub),
    SettingsEntry(SettingsPage.VOICE, Res.string.settings_after_dictation),
    SettingsEntry(SettingsPage.VOICE, Res.string.memo_host_experimental_section),
    SettingsEntry(SettingsPage.COMPUTERS, Res.string.settings_paired_computers),
    SettingsEntry(SettingsPage.SUPPORT, Res.string.settings_manual_title, Res.string.settings_manual_sub),
    SettingsEntry(SettingsPage.SUPPORT, Res.string.settings_troubleshooting, Res.string.settings_troubleshooting_sub),
    SettingsEntry(SettingsPage.SUPPORT, Res.string.updates_section),
    SettingsEntry(SettingsPage.SUPPORT, Res.string.about_section),
    SettingsEntry(SettingsPage.SUPPORT, Res.string.settings_privacy_title, Res.string.settings_privacy_sub),
)

/** A resolved search hit. */
internal data class SettingsHit(val page: SettingsPage, val title: String, val desc: String?)

/** Pure matcher so it is testable: case-insensitive substring over title and description. */
internal fun matchSettings(query: String, items: List<SettingsHit>): List<SettingsHit> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return items.filter { it.title.contains(q, ignoreCase = true) || it.desc?.contains(q, ignoreCase = true) == true }
        .distinctBy { it.page to it.title }
}

@Composable
private fun rememberHits(wide: Boolean): List<SettingsHit> {
    val pages = SettingsPage.entries.filter { wide || !it.desktopOnly }
    val pageHits = pages.map { SettingsHit(it, stringResource(it.title), stringResource(it.desc)) }
    val entryHits = SETTINGS_ENTRIES.filter { wide || !it.page.desktopOnly }
        .map { SettingsHit(it.page, stringResource(it.title), it.desc?.let { d -> stringResource(d) }) }
    return pageHits + entryHits
}

/** Pages that are whole screens of their own; inline on desktop/web, a full-screen route on the phone. */
private val SettingsPage.embedded: Boolean
    get() = this == SettingsPage.USAGE || this == SettingsPage.SCHEDULED ||
        this == SettingsPage.SESSIONS || this == SettingsPage.WORKTREES

@Composable
internal fun SettingsShell(
    repo: PocketRepository,
    onBack: () -> Unit,
    initialPage: SettingsPage? = null,
    initialQuery: String = "",
) {
    LaunchedEffect(repo.sessionDefaultAgent) { repo.fetchModels(repo.sessionDefaultAgent) }
    LaunchedEffect(Unit) { repo.fetchApprovalPrefs() }

    val wide = LocalWideLayout.current
    var page by remember { mutableStateOf<SettingsPage?>(initialPage ?: if (wide) SettingsPage.NOTIFICATIONS else null) }
    var overlay by remember { mutableStateOf<SettingsPage?>(null) } // phone: embedded page as a full screen
    var query by remember { mutableStateOf(initialQuery) }
    var showHelp by remember { mutableStateOf(false) }
    var restoreAsk by remember { mutableStateOf(false) }
    var voiceSheet by remember { mutableStateOf<AfterDictationSheet?>(null) }

    if (showHelp) {
        HelpCenterScreen(HelpEntryPoint.SETTINGS, onBack = { showHelp = false })
        return
    }
    val ov = overlay
    if (!wide && ov != null) {
        dev.ccpocket.app.SystemBackHandler(enabled = true) { overlay = null }
        EmbeddedPage(ov, repo, onBack = { overlay = null }, onLeave = onBack)
        return
    }
    dev.ccpocket.app.SystemBackHandler(enabled = true) {
        when {
            query.isNotEmpty() -> query = ""
            !wide && page != null -> page = null
            else -> onBack()
        }
    }

    val hits = rememberHits(wide)
    val results = matchSettings(query, hits)
    fun open(p: SettingsPage) {
        query = ""
        if (!wide && p.embedded) overlay = p else page = p
    }

    val body: @Composable (SettingsPage) -> Unit = { p ->
        SettingsPageBody(
            p, repo, onLeave = onBack, onHelp = { showHelp = true },
            onAfterDictation = { voiceSheet = AfterDictationSheet.CHOICE },
        )
    }

    Box(Modifier.fillMaxSize()) {
        if (wide) {
            SettingsWide(
                repo = repo, page = page ?: SettingsPage.NOTIFICATIONS, query = query, onQuery = { query = it },
                results = results, onOpen = ::open, onClose = onBack, onRestore = { restoreAsk = true },
                content = body, onLeave = onBack,
            )
        } else {
            SettingsPhone(
                repo = repo, page = page, query = query, onQuery = { query = it }, results = results,
                onOpen = ::open, onBack = { if (page != null) page = null else onBack() }, content = body,
            )
        }
        AfterDictationSheets(repo, voiceSheet) { voiceSheet = it }
    }
    if (restoreAsk) RestoreDefaultsDialog(
        onConfirm = {
            repo.setThemeMode(ThemeMode.SYSTEM); repo.setFontScale(1.0f); repo.setDefaultMode(PermissionMode.DEFAULT)
            restoreAsk = false
        },
        onDismiss = { restoreAsk = false },
    )
}

@Composable
private fun RestoreDefaultsDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.set2_restore_title)) },
        text = { Text(stringResource(Res.string.set2_restore_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.set2_restore_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.set2_cancel)) } },
        modifier = Modifier.testTag("settings-restore-dialog"),
    )
}

// ══ Desktop / web: left nav + content ═════════════════════════════════════════════════════════════

@Composable
private fun SettingsWide(
    repo: PocketRepository,
    page: SettingsPage,
    query: String,
    onQuery: (String) -> Unit,
    results: List<SettingsHit>,
    onOpen: (SettingsPage) -> Unit,
    onClose: () -> Unit,
    onRestore: () -> Unit,
    onLeave: () -> Unit,
    content: @Composable (SettingsPage) -> Unit,
) {
    val rootFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    Row(
        Modifier.fillMaxSize().background(Tok.base)
            .focusRequester(rootFocus).focusTarget()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    e.key == Key.Slash && !searchFocused -> { runCatching { searchFocus.requestFocus() }; true }
                    e.key == Key.Escape -> { if (query.isNotEmpty()) onQuery("") else onClose(); true }
                    else -> false
                }
            }.testTag("settings-wide"),
    ) {
        // left nav
        Column(
            Modifier.width(264.dp).fillMaxHeight().background(Tok.surface).padding(horizontal = 10.dp, vertical = 12.dp),
        ) {
            SearchField(
                query, onQuery, compact = true, modifier = Modifier.focusRequester(searchFocus)
                    .onFocusChanged { searchFocused = it.isFocused },
                showSlashHint = true,
            )
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SettingsGroup.entries.forEach { g ->
                    val pages = settingsPagesOf(g, wide = true)
                    if (pages.isEmpty()) return@forEach
                    Text(
                        stringResource(settingsGroupTitleRes(g)), color = Tok.muted, fontSize = 11.sp,
                        fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp),
                    )
                    pages.forEach { p ->
                        NavItem(stringResource(p.title), selected = p == page && query.isBlank(), tag = "nav-${p.name}", icon = settingsPageIcon(p)) { onOpen(p) }
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Tok.hair))
        // right: header + page
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.settings_title), color = Tok.tx2, fontSize = 13.sp)
                Text("  /  ", color = Tok.muted, fontSize = 13.sp)
                Text(
                    stringResource(page.title), color = Tok.tx, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                HoverText(stringResource(Res.string.set2_restore), "settings-restore", onRestore)
                Spacer(Modifier.size(8.dp))
                HoverIcon(stringResource(Res.string.set2_close), "settings-close", onClose)
            }
            Hairline()
            if (query.isNotBlank()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
                        SearchResults(results, onOpen)
                    }
                }
            } else if (page.embedded) {
                Box(Modifier.fillMaxSize()) {
                    EmbeddedPage(page, repo, onBack = { onOpen(SettingsPage.NOTIFICATIONS) }, onLeave = onLeave, inline = true)
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 32.dp)) {
                        content(page)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean, tag: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    Box(
        Modifier.fillMaxWidth().heightIn(min = 32.dp).clip(RoundedCornerShape(7.dp))
            .background(if (selected) Tok.raised else if (hover) Tok.raised.copy(alpha = 0.55f) else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(src).clickable(interactionSource = src, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp).testTag(tag),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (icon != null) Icon(icon, null, tint = if (selected) Tok.tx else Tok.muted, modifier = Modifier.size(15.dp))
            Text(
                label, color = if (selected) Tok.tx else Tok.tx2, fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HoverText(text: String, tag: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    Text(
        text, color = if (hover) Tok.tx else Tok.tx2, fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (hover) Tok.raised else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(src).clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp).testTag(tag),
    )
}

@Composable
private fun HoverIcon(description: String, tag: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    Box(
        Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(if (hover) Tok.raised else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(src).semantics { contentDescription = description }
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Close, contentDescription = null, tint = Tok.tx2, modifier = Modifier.size(16.dp)) }
}

// ══ Phone: grouped list that drills down ══════════════════════════════════════════════════════════

@Composable
private fun SettingsPhone(
    repo: PocketRepository,
    page: SettingsPage?,
    query: String,
    onQuery: (String) -> Unit,
    results: List<SettingsHit>,
    onOpen: (SettingsPage) -> Unit,
    onBack: () -> Unit,
    content: @Composable (SettingsPage) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Tok.base)) {
        FirstHopHeader(
            title = stringResource(page?.title ?: Res.string.settings_title),
            summary = if (page != null) null else connectedToSummary(repo),
            onBack = onBack,
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = Space.gutter).padding(top = 8.dp, bottom = 28.dp),
        ) {
            if (page != null) {
                content(page)
            } else {
                SearchField(query, onQuery, compact = false, modifier = Modifier, showSlashHint = false)
                if (query.isNotBlank()) {
                    SearchResults(results, onOpen)
                } else {
                    SettingsGroup.entries.forEach { g ->
                        val pages = settingsPagesOf(g, wide = false)
                        FirstHopSectionLabel(stringResource(settingsGroupTitleRes(g)))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Tok.surface)) {
                            pages.forEachIndexed { i, p ->
                                if (i > 0) Hairline(Modifier.padding(horizontal = 14.dp))
                                FirstHopRow(
                                    title = stringResource(p.title), subtitle = stringResource(p.desc),
                                    minHeight = 64.dp, horizontalPadding = 14.dp, onClick = { onOpen(p) },
                                    modifier = Modifier.testTag("page-${p.name}"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ══ Shared: search, results, page bodies ══════════════════════════════════════════════════════════

@Composable
private fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    compact: Boolean,
    modifier: Modifier,
    showSlashHint: Boolean,
) {
    val shape = RoundedCornerShape(if (compact) 8.dp else 12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 34.dp else 48.dp).clip(shape).background(Tok.base)
            .border(1.dp, Tok.hair, shape).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = Tok.muted, modifier = Modifier.size(if (compact) 15.dp else 18.dp))
        Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(stringResource(Res.string.set2_search), color = Tok.muted, fontSize = if (compact) 13.sp else 15.sp)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = TextStyle(color = Tok.tx, fontSize = if (compact) 13.sp else 15.sp),
                cursorBrush = SolidColor(Tok.accent),
                modifier = modifier.fillMaxWidth().testTag("settings-search"),
            )
        }
        if (showSlashHint) Text(
            "/", color = Tok.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).border(1.dp, Tok.hair, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun SearchResults(results: List<SettingsHit>, onOpen: (SettingsPage) -> Unit) {
    if (results.isEmpty()) {
        Text(
            stringResource(Res.string.set2_no_results), color = Tok.muted, fontSize = 13.sp,
            modifier = Modifier.padding(vertical = 18.dp).testTag("settings-no-results"),
        )
        return
    }
    Column(Modifier.padding(top = 8.dp)) {
        results.forEach { h ->
            val src = remember { MutableInteractionSource() }
            val hover by src.collectIsHoveredAsState()
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (hover) Tok.raised else androidx.compose.ui.graphics.Color.Transparent)
                    .hoverable(src).clickable(interactionSource = src, indication = null, role = Role.Button) { onOpen(h.page) }
                    .padding(horizontal = 10.dp, vertical = 8.dp).heightIn(min = 40.dp),
            ) {
                Text(h.title, color = Tok.tx, fontSize = 14.sp)
                Text(
                    stringResource(Res.string.set2_result_in, stringResource(h.page.title)),
                    color = Tok.muted, fontSize = 11.5.sp,
                )
            }
        }
    }
}

@Composable
internal fun ComingSoon(text: String? = null) {
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Tok.surface)
            .border(1.dp, Tok.hair, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag("coming-soon"),
    ) {
        Text(text ?: stringResource(Res.string.set2_coming_soon), color = Tok.muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun SettingsPageBody(
    page: SettingsPage,
    repo: PocketRepository,
    onLeave: () -> Unit,
    onHelp: () -> Unit,
    onAfterDictation: () -> Unit,
) {
    when (page) {
        SettingsPage.NOTIFICATIONS -> NotificationsPage(repo)
        SettingsPage.CONFIRMATIONS -> SecurityPage(repo)
        SettingsPage.LANGUAGE -> {
            Text(stringResource(Res.string.set2_lang_note), color = Tok.tx2, fontSize = 13.sp, lineHeight = 19.sp)
            ComingSoon()
        }
        SettingsPage.APPEARANCE -> AppearancePage(repo)
        SettingsPage.CHAT -> AgentDefaultsPage(repo)
        SettingsPage.VOICE -> VoicePage(repo, LocalHostsVoiceSendBar.current, onAfterDictation)
        SettingsPage.PROVIDERS -> ProvidersPage(repo, onLeave)
        SettingsPage.PROJECTS -> ProjectsPage(repo)
        SettingsPage.COMPUTERS -> ConnectionsPage(
            repo,
            // switching and pairing both tear this screen down, so they leave Settings first
            onSwitch = { target -> onLeave(); repo.switchDaemon(target) },
            onAdd = { onLeave(); repo.beginAddDevice() },
        )
        SettingsPage.SUPPORT -> SupportPage(repo, onHelp = onHelp, onExit = { onLeave(); repo.disconnect() })
        SettingsPage.SIDEBAR, SettingsPage.DIFFS, SettingsPage.KEYBINDINGS, SettingsPage.DEVICES,
        SettingsPage.SOURCE_CONTROL, SettingsPage.SHARING -> ComingSoon()
        SettingsPage.USAGE, SettingsPage.SCHEDULED, SettingsPage.SESSIONS, SettingsPage.WORKTREES -> Unit // embedded
    }
}

/** The pages that are whole screens already. [inline] = inside the desktop content pane. */
@Composable
private fun EmbeddedPage(
    page: SettingsPage,
    repo: PocketRepository,
    onBack: () -> Unit,
    onLeave: () -> Unit,
    inline: Boolean = false,
) {
    when (page) {
        SettingsPage.USAGE -> UsageScreen(repo, onBack = onBack, embedded = inline)
        SettingsPage.SCHEDULED -> ScheduleScreen(repo, onBack = onBack, embedded = inline)
        SettingsPage.SESSIONS -> ArchivedSessionsScreen(repo, onBack = onBack, embedded = inline)
        SettingsPage.WORKTREES -> dev.ccpocket.app.ui.git.WorktreesScreen(
            repo, onOpenSessionHere = { path -> onLeave(); repo.openSession(path) }, onBack = onBack, embedded = inline,
        )
        else -> Unit
    }
}

// ══ Agents ▸ Providers, Code ▸ Projects ═══════════════════════════════════════════════════════════

@Composable
private fun ProvidersPage(repo: PocketRepository, onLeave: () -> Unit) {
    if (!repo.supportsAgentLaunch) {
        ComingSoon(stringResource(Res.string.set2_providers_need_daemon))
        return
    }
    LaunchedEffect(Unit) { repo.refreshAgentCatalog() }
    val agents = sortAgentsForDisplay(repo.agentCatalog.toList())
    if (agents.isEmpty()) {
        Text(stringResource(Res.string.set2_providers_empty), color = Tok.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Tok.surface)) {
        agents.forEachIndexed { i, a ->
            if (i > 0) Hairline(Modifier.padding(horizontal = 14.dp))
            ProviderRow(a)
        }
    }
    FirstHopRow(
        title = stringResource(Res.string.agent_ob_menu_entry), subtitle = stringResource(Res.string.agent_ob_menu_entry_sub),
        modifier = Modifier.padding(top = 12.dp),
        onClick = { onLeave(); repo.openAgentOnboarding() },
    )
}

@Composable
private fun ProviderRow(a: AgentInfo) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val needsSignIn = a.installed && a.loggedIn == false
    Row(
        Modifier.fillMaxWidth().background(if (hover) Tok.raised.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(src).padding(horizontal = 14.dp, vertical = 12.dp).testTag("provider-${a.id}"),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AgentIconBadge(a.id, a.displayName, active = a.isReady || needsSignIn, boxSize = 32.dp, glyphSize = 17)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(a.displayName, color = Tok.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                a.version?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Tok.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                }
            }
            val (label, color) = when {
                a.isReady -> stringResource(Res.string.agent_ob_status_ready) to Tok.ok
                needsSignIn -> stringResource(Res.string.agent_ob_status_signin) to Tok.accent
                else -> stringResource(Res.string.agent_ob_status_not_installed) to Tok.muted
            }
            Text(label, color = color, fontSize = 12.5.sp)
            a.account?.takeIf { it.isNotBlank() }?.let { Text(it, color = Tok.tx2, fontSize = 12.sp) }
            if (!a.installed) a.installHint?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = Tok.tx2, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun ProjectsPage(repo: PocketRepository) {
    if (!repo.supportsAgentLaunch) {
        ComingSoon(stringResource(Res.string.set2_providers_need_daemon))
        return
    }
    LaunchedEffect(Unit) { repo.refreshProjectHistory() }
    val projects = repo.projectHistory.toList()
    if (projects.isEmpty()) {
        Text(stringResource(Res.string.agent_ob_recent_projects_empty), color = Tok.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Tok.surface)) {
        projects.forEachIndexed { i, p ->
            if (i > 0) Hairline(Modifier.padding(horizontal = 14.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).testTag("project-${p.name}"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Tok.tx, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.path, color = Tok.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                p.agents.forEach { WireAgentBadge(it) }
                p.lastUsedEpochMs?.let { Text(relativeTime(it), color = Tok.muted, fontSize = 11.5.sp) }
            }
        }
    }
}

/** One small outline icon per settings page, for the desktop/web left nav. */
private fun settingsPageIcon(p: SettingsPage): androidx.compose.ui.graphics.vector.ImageVector = when (p) {
    SettingsPage.NOTIFICATIONS -> Icons.Outlined.Notifications
    SettingsPage.SIDEBAR -> Icons.Outlined.ViewSidebar
    SettingsPage.CONFIRMATIONS -> Icons.Outlined.Shield
    SettingsPage.LANGUAGE -> Icons.Outlined.Language
    SettingsPage.APPEARANCE -> Icons.Outlined.Palette
    SettingsPage.CHAT -> Icons.Outlined.ChatBubbleOutline
    SettingsPage.DIFFS -> Icons.Outlined.Difference
    SettingsPage.KEYBINDINGS -> Icons.Outlined.Keyboard
    SettingsPage.VOICE -> Icons.Outlined.Mic
    SettingsPage.PROVIDERS -> Icons.Outlined.SmartToy
    SettingsPage.SESSIONS -> Icons.Outlined.Inventory2
    SettingsPage.DEVICES -> Icons.Outlined.Devices
    SettingsPage.SCHEDULED -> Icons.Outlined.Schedule
    SettingsPage.PROJECTS -> Icons.Outlined.Folder
    SettingsPage.SOURCE_CONTROL -> Icons.Outlined.AccountTree
    SettingsPage.WORKTREES -> Icons.Outlined.CallSplit
    SettingsPage.COMPUTERS -> Icons.Outlined.Computer
    SettingsPage.SHARING -> Icons.Outlined.Share
    SettingsPage.USAGE -> Icons.Outlined.BarChart
    SettingsPage.SUPPORT -> Icons.Outlined.HelpOutline
}
