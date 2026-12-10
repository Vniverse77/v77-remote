package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.agent_ob_checking_agents
import dev.ccpocket.app.resources.agent_ob_copied
import dev.ccpocket.app.resources.agent_ob_copy_cmd
import dev.ccpocket.app.resources.agent_ob_headline_almost
import dev.ccpocket.app.resources.agent_ob_headline_none
import dev.ccpocket.app.resources.agent_ob_headline_prefix
import dev.ccpocket.app.resources.agent_ob_headline_ready_many
import dev.ccpocket.app.resources.agent_ob_headline_ready_one
import dev.ccpocket.app.resources.agent_ob_no_agents_found
import dev.ccpocket.app.resources.agent_ob_recent_projects
import dev.ccpocket.app.resources.agent_ob_recent_projects_empty
import dev.ccpocket.app.resources.agent_ob_refresh
import dev.ccpocket.app.resources.agent_ob_section_agents
import dev.ccpocket.app.resources.agent_ob_section_projects
import dev.ccpocket.app.resources.agent_ob_signin_hint
import dev.ccpocket.app.resources.agent_ob_skip
import dev.ccpocket.app.resources.agent_ob_start_session
import dev.ccpocket.app.resources.agent_ob_status_not_installed
import dev.ccpocket.app.resources.agent_ob_status_ready
import dev.ccpocket.app.resources.agent_ob_status_signin
import dev.ccpocket.app.resources.agent_ob_threads_many
import dev.ccpocket.app.resources.agent_ob_threads_one
import dev.ccpocket.app.resources.ts_step_title
import dev.ccpocket.app.resources.ts_headline_install
import dev.ccpocket.app.resources.ts_headline_signin
import dev.ccpocket.app.resources.action_back
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.entry.EntryPrimaryButton
import dev.ccpocket.app.ui.fleet.fleetMachineName
import dev.ccpocket.app.ui.fleet.fleetRepoFor
import dev.ccpocket.app.ui.session.Hairline
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ProjectEntry
import dev.ccpocket.protocol.TailscaleStatus
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

private val ONBOARDING_MAX_WIDTH = 680.dp
private val ONBOARDING_LABEL_RAIL_WIDTH = 132.dp
private const val RECENT_PROJECTS_LIMIT = 5

/** True when this agent is installed and not known to be signed out. */
internal val AgentInfo.isReady: Boolean
    get() = installed && loggedIn != false

/** Display sort order: Ready first, then installed needing sign-in, then not installed. */
internal fun sortAgentsForDisplay(agents: List<AgentInfo>): List<AgentInfo> =
    agents.sortedBy {
        when {
            it.isReady -> 0
            it.installed -> 1
            else -> 2
        }
    }

/** Picker sort order: only installed agents, Ready ones first. */
internal fun installedAgentsForPicker(agents: List<AgentInfo>): List<AgentInfo> =
    agents.filter { it.installed }.sortedBy { if (it.isReady) 0 else 1 }

internal fun agentKindForId(id: String): AgentKind? = when (id.lowercase()) {
    "claude" -> AgentKind.CLAUDE
    "codex" -> AgentKind.CODEX
    "agy", "antigravity" -> AgentKind.AGY
    else -> null
}

/** Semantic tint for any wire agent id (strictly within the V77 palette — no pink/magenta/rose/fuchsia). */
internal fun agentColorForId(id: String): Color = when (agentKindForId(id)) {
    AgentKind.CLAUDE -> Tok.accent
    AgentKind.CODEX -> Tok.codex
    AgentKind.AGY -> Tok.agy
    null -> Tok.info
}

internal fun agentShortBadgeForId(id: String): String = when (agentKindForId(id)) {
    AgentKind.CLAUDE -> "CC"
    AgentKind.CODEX -> "CX"
    AgentKind.AGY -> "AG"
    null -> id.trim().take(2).uppercase().ifEmpty { "?" }
}

/**
 * Icon badge for any wire [AgentInfo] id: the real brand mark via [AgentLogo], neutral glyph for unknown agents.
 */
@Composable
internal fun AgentIconBadge(
    agentId: String,
    displayName: String,
    active: Boolean = true,
    boxSize: Dp = 36.dp,
    glyphSize: Int = 19,
) {
    AgentLogo(agentId, boxSize, active = active)
}

/** Compact tinted pill for a wire agent id (used on recent project rows). */
@Composable
internal fun WireAgentBadge(agentId: String) {
    AgentLogo(agentId, 18.dp)
}

/**
 * Post-pairing onboarding screen (V77 Remote 0.4, Phase 1B).
 *
 * Shown once per paired computer right after pairing (when the daemon advertises
 * `agentLaunchVersion >= 1`), and reachable again from Settings or the computer's menu.
 */
@Composable
fun AgentOnboardingScreen(
    repo: PocketRepository,
    accountId: String,
    canNavigateBack: Boolean = false,
    onStartSession: (initialDir: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val targetRepo = repo.fleetRepoFor(accountId) ?: repo
    val computerName = repo.fleetMachineName(accountId)

    val tailscaleSupported = targetRepo.supportsTailscaleWizard.value && targetRepo.supportsAgentLaunch
    LaunchedEffect(accountId, targetRepo, tailscaleSupported) {
        if (!targetRepo.agentCatalogLoaded.value) targetRepo.refreshAgentCatalog()
        if (!targetRepo.projectHistoryLoaded.value) targetRepo.refreshProjectHistory()
        if (tailscaleSupported && targetRepo.tailscaleStatus.value == null) targetRepo.refreshTailscaleStatus()
    }

    dev.ccpocket.app.SystemBackHandler(enabled = true) {
        repo.markAgentOnboardingSeen(accountId)
        onDismiss()
    }

    AgentOnboardingContent(
        computerName = computerName,
        agents = targetRepo.agentCatalog.toList(),
        agentsLoading = targetRepo.agentCatalogLoading.value,
        projects = targetRepo.projectHistory.toList(),
        projectsLoading = targetRepo.projectHistoryLoading.value,
        showBackArrow = canNavigateBack,
        tailscale = if (tailscaleSupported) targetRepo.tailscaleStatus.value else null,
        tailscaleLoading = tailscaleSupported && targetRepo.tailscaleLoading.value,
        onRecheckTailscale = { targetRepo.refreshTailscaleStatus() },
        onRefresh = {
            targetRepo.refreshAgentCatalog()
            targetRepo.refreshProjectHistory()
            if (tailscaleSupported) targetRepo.refreshTailscaleStatus()
        },
        onStartSession = { initialDir ->
            repo.markAgentOnboardingSeen(accountId)
            onStartSession(initialDir)
        },
        onSkip = {
            repo.markAgentOnboardingSeen(accountId)
            onDismiss()
        },
    )
}

/**
 * Pure presentation for the 0.4 agent onboarding screen (desktop/web wide two-column sections and
 * 390px phone stacked layout). Kept stateless for deterministic tests and screenshots.
 */
@Composable
fun AgentOnboardingContent(
    computerName: String,
    agents: List<AgentInfo>,
    agentsLoading: Boolean = false,
    projects: List<ProjectEntry>,
    projectsLoading: Boolean = false,
    showBackArrow: Boolean = false,
    tailscale: TailscaleStatus? = null,
    tailscaleLoading: Boolean = false,
    onRecheckTailscale: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onStartSession: (initialDir: String?) -> Unit = {},
    onSkip: () -> Unit = {},
) {
    val wide = LocalWideLayout.current
    val sortedAgents = remember(agents) { sortAgentsForDisplay(agents) }
    val readyCount = remember(sortedAgents) { sortedAgents.count { it.isReady } }
    val hasInstalledAgent = remember(sortedAgents) { sortedAgents.any { it.installed } }
    val recentProjects = remember(projects) { projects.take(RECENT_PROJECTS_LIMIT) }
    val horizontalPad = if (wide) 32.dp else Metric.gutter

    Column(
        Modifier.fillMaxSize()
            .background(Tok.base)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("agent-onboarding-screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ── Top chrome: optional back arrow, computer chip, quiet refresh ──
        Row(
            Modifier
                .widthIn(max = ONBOARDING_MAX_WIDTH)
                .fillMaxWidth()
                .padding(start = if (showBackArrow) 4.dp else horizontalPad, end = if (wide) 20.dp else 8.dp)
                .padding(top = 12.dp, bottom = 4.dp)
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showBackArrow) {
                val backCd = stringResource(Res.string.action_back)
                Box(
                    Modifier.size(Space.iconTarget).clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onSkip)
                        .semantics { contentDescription = backCd },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Tok.tx2, modifier = Modifier.size(21.dp))
                }
            }
            if (computerName.isNotBlank()) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Tok.surface)
                        .border(1.dp, Tok.hair, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Tok.ok))
                    Text(
                        computerName,
                        color = Tok.tx2,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        style = tightCenter(12.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            val refreshCd = stringResource(Res.string.agent_ob_refresh)
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRefresh)
                    .semantics { contentDescription = refreshCd },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Refresh, null, tint = Tok.tx2, modifier = Modifier.size(19.dp))
            }
        }

        // ── Scrollable body ──
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = ONBOARDING_MAX_WIDTH)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPad),
        ) {
            Spacer(Modifier.height(if (wide) 14.dp else 10.dp))

            // ── Headline ──
            val tsState = tailscale?.state?.let(::tailscaleWizardKind)
            val tsPending = tsState != null && tsState != dev.ccpocket.protocol.TAILSCALE_READY
            val headlinePrimary = if (readyCount > 0 && !tsPending) {
                stringResource(Res.string.agent_ob_headline_prefix)
            } else {
                stringResource(Res.string.agent_ob_headline_almost)
            }
            val headlineSecondary = if (tsPending) {
                stringResource(
                    if (tsState == dev.ccpocket.protocol.TAILSCALE_MISSING) Res.string.ts_headline_install
                    else Res.string.ts_headline_signin,
                )
            } else when (readyCount) {
                0 -> stringResource(Res.string.agent_ob_headline_none)
                1 -> stringResource(Res.string.agent_ob_headline_ready_one)
                else -> stringResource(Res.string.agent_ob_headline_ready_many, readyCount)
            }
            val headlineSize = if (wide) 28.sp else 24.sp
            val headlineLine = if (wide) 35.sp else 30.sp
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Tok.tx, fontWeight = FontWeight.Bold)) {
                        append(headlinePrimary)
                    }
                    append(" ")
                    withStyle(SpanStyle(color = Tok.tx2, fontWeight = FontWeight.SemiBold)) {
                        append(headlineSecondary)
                    }
                },
                fontSize = headlineSize,
                lineHeight = headlineLine,
                letterSpacing = (-0.4).sp,
                modifier = Modifier.testTag("agent-ob-headline"),
            )

            Spacer(Modifier.height(if (wide) 20.dp else 18.dp))
            Hairline()

            if (tailscale != null || tailscaleLoading) {
                OnboardingSectionBlock(
                    label = stringResource(Res.string.ts_step_title),
                    wide = wide,
                ) {
                    TailscaleWizardBody(
                        status = tailscale,
                        loading = tailscaleLoading,
                        wide = wide,
                        onRecheck = onRecheckTailscale,
                    )
                }
                Hairline()
            }

            // ── Section 1: Agents ──
            OnboardingSectionBlock(
                label = stringResource(Res.string.agent_ob_section_agents),
                wide = wide,
            ) {
                when {
                    agentsLoading && sortedAgents.isEmpty() -> {
                        Row(
                            Modifier.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Tok.accent,
                            )
                            Text(
                                stringResource(Res.string.agent_ob_checking_agents),
                                color = Tok.tx2,
                                fontSize = 14.sp,
                                style = tightCenter(14.sp),
                            )
                        }
                    }
                    sortedAgents.isEmpty() -> {
                        Text(
                            stringResource(Res.string.agent_ob_no_agents_found),
                            color = Tok.muted,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            sortedAgents.forEach { agent ->
                                AgentStatusRow(agent)
                            }
                        }
                    }
                }
            }

            Hairline()

            // ── Section 2: Projects ──
            OnboardingSectionBlock(
                label = stringResource(Res.string.agent_ob_section_projects),
                wide = wide,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(Res.string.agent_ob_recent_projects),
                        color = Tok.tx,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp,
                    )
                    when {
                        projectsLoading && recentProjects.isEmpty() -> {
                            Row(
                                Modifier.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Tok.tx2,
                                )
                                Text("…", color = Tok.muted, fontSize = 13.sp, style = tightCenter(13.sp))
                            }
                        }
                        recentProjects.isEmpty() -> {
                            Text(
                                stringResource(Res.string.agent_ob_recent_projects_empty),
                                color = Tok.muted,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                            )
                        }
                        else -> {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Metric.radius))
                                    .background(Tok.surface)
                                    .border(1.dp, Tok.hair, RoundedCornerShape(Metric.radius)),
                            ) {
                                recentProjects.forEachIndexed { idx, entry ->
                                    if (idx > 0) Hairline()
                                    RecentProjectRow(
                                        entry = entry,
                                        enabled = hasInstalledAgent,
                                        onClick = { onStartSession(entry.path) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        // ── Pinned footer action bar ──
        Column(Modifier.fillMaxWidth().background(Tok.base), horizontalAlignment = Alignment.CenterHorizontally) {
            Hairline()
            if (wide) {
                Row(
                    Modifier
                        .widthIn(max = ONBOARDING_MAX_WIDTH)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(Metric.radiusS))
                            .clickable(role = Role.Button, onClick = onSkip)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(Res.string.agent_ob_skip),
                            color = Tok.tx2,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            style = tightCenter(14.sp),
                        )
                    }
                    val btnShape = RoundedCornerShape(Metric.radiusS)
                    Box(
                        Modifier
                            .heightIn(min = 44.dp)
                            .clip(btnShape)
                            .background(if (hasInstalledAgent) Tok.accent else Tok.surface)
                            .then(
                                if (hasInstalledAgent) Modifier else Modifier.border(1.dp, Tok.hair, btnShape),
                            )
                            .clickable(enabled = hasInstalledAgent, role = Role.Button) { onStartSession(null) }
                            .padding(horizontal = 22.dp, vertical = 11.dp)
                            .testTag("agent-ob-start-btn"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(Res.string.agent_ob_start_session),
                            color = if (hasInstalledAgent) Tok.base else Tok.muted,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = tightCenter(14.5.sp),
                        )
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EntryPrimaryButton(
                        label = stringResource(Res.string.agent_ob_start_session),
                        enabled = hasInstalledAgent,
                        modifier = Modifier.testTag("agent-ob-start-btn"),
                    ) { onStartSession(null) }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(Metric.radiusS))
                            .clickable(role = Role.Button, onClick = onSkip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(Res.string.agent_ob_skip),
                            color = Tok.tx2,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            style = tightCenter(14.sp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Responsive section container: side-by-side label rail + content on wide desktop/web screens
 * (like the editorial reference layout), stacked label-over-content on narrow phones.
 */
@Composable
private fun OnboardingSectionBlock(
    label: String,
    wide: Boolean,
    content: @Composable () -> Unit,
) {
    if (wide) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                label,
                color = Tok.tx2,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 20.sp,
                modifier = Modifier.width(ONBOARDING_LABEL_RAIL_WIDTH).padding(top = 2.dp, end = 16.dp),
            )
            Box(Modifier.weight(1f)) { content() }
        }
    } else {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                label.uppercase(),
                color = Tok.tx2,
                style = TypeRole.label,
            )
            content()
        }
    }
}

@Composable
private fun AgentStatusRow(agent: AgentInfo) {
    val ready = agent.isReady
    val needsSignIn = agent.installed && agent.loggedIn == false
    Row(
        Modifier.fillMaxWidth().alpha(if (agent.installed) 1f else 0.78f),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AgentIconBadge(
            agentId = agent.id,
            displayName = agent.displayName,
            active = ready || needsSignIn,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    agent.displayName,
                    color = if (agent.installed) Tok.tx else Tok.tx2,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = tightCenter(15.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                agent.version?.takeIf { it.isNotBlank() }?.let { v ->
                    Text(
                        v,
                        color = Tok.muted,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        style = tightCenter(11.5.sp),
                        maxLines = 1,
                    )
                }
            }
            when {
                ready -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Tok.ok,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            stringResource(Res.string.agent_ob_status_ready),
                            color = Tok.ok,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            style = tightCenter(13.sp),
                            maxLines = 1,
                        )
                        agent.account?.takeIf { it.isNotBlank() }?.let { acc ->
                            Text(
                                "·",
                                color = Tok.muted,
                                fontSize = 13.sp,
                                style = tightCenter(13.sp),
                            )
                            Text(
                                acc,
                                color = Tok.tx2,
                                fontSize = 13.sp,
                                style = tightCenter(13.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                needsSignIn -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Tok.warn))
                        Text(
                            stringResource(Res.string.agent_ob_status_signin),
                            color = Tok.warn,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            style = tightCenter(13.sp),
                            maxLines = 1,
                        )
                    }
                    val signInCmd = agent.id
                    Text(
                        monoInline(stringResource(Res.string.agent_ob_signin_hint, signInCmd), signInCmd),
                        color = Tok.muted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                else -> {
                    Text(
                        stringResource(Res.string.agent_ob_status_not_installed),
                        color = Tok.muted,
                        fontSize = 13.sp,
                        style = tightCenter(13.sp),
                        maxLines = 1,
                    )
                    agent.installHint?.takeIf { it.isNotBlank() }?.let { hint ->
                        InstallHintCopyRow(hint, Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallHintCopyRow(command: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            command,
            color = Tok.tx2,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f),
        )
        val btnShape = RoundedCornerShape(7.dp)
        Row(
            Modifier
                .clip(btnShape)
                .background(Tok.raised)
                .border(1.dp, if (copied) Tok.ok.copy(alpha = 0.45f) else Tok.hair, btnShape)
                .clickable(role = Role.Button) {
                    clipboard.setText(AnnotatedString(command))
                    copied = true
                }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = if (copied) Tok.ok else Tok.tx2,
                modifier = Modifier.size(13.dp),
            )
            Text(
                stringResource(if (copied) Res.string.agent_ob_copied else Res.string.agent_ob_copy_cmd),
                color = if (copied) Tok.ok else Tok.tx2,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                style = tightCenter(11.5.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecentProjectRow(
    entry: ProjectEntry,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Outlined.Folder,
            contentDescription = null,
            tint = Tok.tx2,
            modifier = Modifier.size(18.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    entry.name,
                    color = Tok.tx,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = tightCenter(14.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                entry.agents.distinct().take(4).forEach { agentId ->
                    WireAgentBadge(agentId)
                }
            }
            Text(
                tilde(entry.path),
                color = Tok.muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            entry.lastUsedEpochMs?.takeIf { it > 0L }?.let { ts ->
                Text(
                    relativeTime(ts),
                    color = Tok.muted,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    style = tightCenter(11.5.sp),
                    maxLines = 1,
                )
            }
            entry.threadCount?.takeIf { it > 0 }?.let { count ->
                Text(
                    if (count == 1) stringResource(Res.string.agent_ob_threads_one)
                    else stringResource(Res.string.agent_ob_threads_many, count),
                    color = Tok.muted,
                    fontSize = 11.sp,
                    style = tightCenter(11.sp),
                    maxLines = 1,
                )
            }
        }
    }
}
