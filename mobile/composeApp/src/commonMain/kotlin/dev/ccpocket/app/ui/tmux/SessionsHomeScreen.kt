package dev.ccpocket.app.ui.tmux

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.tmux_context_pct
import dev.ccpocket.app.resources.value_model_default
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.resources.home_machine_offline
import dev.ccpocket.app.resources.home_new_session_cd
import dev.ccpocket.app.resources.home_no_sessions
import dev.ccpocket.app.resources.home_sessions_title
import dev.ccpocket.app.resources.proj_machine_line
import dev.ccpocket.app.resources.proj_settings
import dev.ccpocket.app.resources.ses_conn_connecting
import dev.ccpocket.app.resources.ses_conn_offline
import dev.ccpocket.app.resources.ses_conn_online
import dev.ccpocket.app.resources.tmux_unresolved
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.AddComputerButton
import dev.ccpocket.app.ui.AgentGlyph
import dev.ccpocket.app.ui.QuotaSheet
import dev.ccpocket.app.ui.QuotaStrip
import dev.ccpocket.app.ui.SettingsScreen
import dev.ccpocket.app.ui.agentColor
import dev.ccpocket.app.ui.fleet.MachineStatus
import dev.ccpocket.app.ui.fleet.fleetAttention
import dev.ccpocket.app.ui.fleet.fleetMachines
import dev.ccpocket.app.ui.fleet.fleetSupportsAgentLaunch
import dev.ccpocket.app.ui.fleet.fleetTmuxSessions
import dev.ccpocket.app.ui.fleet.openFleetTmux
import dev.ccpocket.app.ui.fleet.refreshFleetTmux
import dev.ccpocket.app.ui.quotaSections
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Immutable
internal data class HomeSessionCardUi(
    val id: String,
    val accountId: String,
    val label: String,
    val agentKind: AgentKind,
    val modelName: String?,
    val effort: String?,
    val modeId: String?,
    val busy: Boolean,
    val contextPercent: Int?,
    val online: Boolean,
    val session: TmuxSession,
)

@Immutable
internal data class HomeMachineSectionUi(
    val accountId: String,
    val name: String,
    val status: MachineStatus,
    val current: Boolean,
    val supportsAgentLaunch: Boolean,
    val cards: List<HomeSessionCardUi>,
)

/**
 * Per-machine agent sessions home screen (Claude mobile app aesthetic: calm dark surfaces,
 * rounded cards, status dots, slim context bars, bottom usage strip, and "+ Add computer").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsHomeScreen(
    repo: PocketRepository,
    onOpenFleet: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    onNewSession: (accountId: String) -> Unit = {},
) {
    var showSettings by remember { mutableStateOf(false) }
    if (showSettings) {
        Box(Modifier.fillMaxSize().background(Tok.base).windowInsetsPadding(WindowInsets.navigationBars)) {
            SettingsScreen(repo, onBack = { showSettings = false })
        }
        return
    }
    var showQuota by remember { mutableStateOf(false) }
    var manualRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val sections by remember(repo) {
        derivedStateOf { buildHomeSections(repo) }
    }
    val approvalCount by remember(repo) {
        derivedStateOf { repo.fleetAttention().size }
    }
    val hasQuotaStrip by remember(repo) {
        derivedStateOf { quotaSections(repo).isNotEmpty() }
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(Tok.base)) {
        Column(Modifier.fillMaxSize()) {
            // ── Top header: "Sessions" + optional approval pill + Settings ──
            Row(
                Modifier.fillMaxWidth()
                    .padding(start = Space.gutter, end = 4.dp)
                    .padding(top = 12.dp, bottom = 8.dp)
                    .heightIn(min = Space.iconTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.home_sessions_title),
                    color = Tok.tx,
                    style = TypeRole.screenTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (approvalCount > 0) {
                    val pillShape = RoundedCornerShape(999.dp)
                    Row(
                        Modifier.height(34.dp)
                            .clip(pillShape)
                            .background(Tok.warn.copy(alpha = 0.16f))
                            .border(1.dp, Tok.warn.copy(alpha = 0.4f), pillShape)
                            .clickable(role = Role.Button, onClick = onOpenInbox)
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Outlined.Shield, null, tint = Tok.warn, modifier = Modifier.size(15.dp))
                        Text(
                            approvalCount.toString(),
                            color = Tok.warn,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = tightCenter(12.5.sp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                val settingsDesc = stringResource(Res.string.proj_settings)
                Box(
                    Modifier.size(Space.iconTarget).clip(CircleShape)
                        .clickable(role = Role.Button) { showSettings = true }
                        .semantics { contentDescription = settingsDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Settings, null, tint = Tok.tx2, modifier = Modifier.size(22.dp))
                    if (repo.versionStatus.value.anyBehind) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 11.dp)
                                .size(7.dp).clip(CircleShape).background(Tok.accent),
                        )
                    }
                }
            }

            // ── Per-machine sessions list ──
            PullToRefreshBox(
                isRefreshing = manualRefreshing || repo.refreshing.value,
                onRefresh = {
                    manualRefreshing = true
                    repo.refreshFleetTmux()
                    repo.refreshDirectories()
                    scope.launch { delay(500); manualRefreshing = false }
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                LazyColumn(
                    Modifier.fillMaxSize().testTag("sessions-home-list"),
                    contentPadding = PaddingValues(
                        start = Space.gutter,
                        end = Space.gutter,
                        top = 6.dp,
                        bottom = 20.dp + if (hasQuotaStrip) 0.dp else navBottom,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    sections.forEachIndexed { idx, section ->
                        item(key = "machine:${section.accountId}", contentType = "machine_header") {
                            MachineSectionHeader(
                                section = section,
                                topPadding = if (idx == 0) 4.dp else 14.dp,
                                onClick = onOpenFleet,
                                onNewSession = { onNewSession(section.accountId) },
                            )
                        }
                        if (section.cards.isEmpty()) {
                            item(key = "empty:${section.accountId}", contentType = "machine_empty") {
                                EmptyMachineCard(section.status)
                            }
                        } else {
                            items(
                                items = section.cards,
                                key = { "session:${it.accountId}:${it.id}" },
                                contentType = { "session_card" },
                            ) { card ->
                                val unresolved = repo.tmuxUnresolved.value == card.id
                                SessionCard(
                                    card = card,
                                    note = if (unresolved) stringResource(Res.string.tmux_unresolved) else null,
                                    onClick = {
                                        if (card.online) repo.openFleetTmux(card.accountId, card.session)
                                    },
                                )
                            }
                        }
                    }

                    item(key = "add_computer", contentType = "add_computer") {
                        AddComputerButton(
                            modifier = Modifier.padding(top = 12.dp),
                            onClick = { repo.beginAddDevice() },
                        )
                    }
                }
            }

            // ── Bottom Claude 5h / 7d usage strip ──
            QuotaStrip(repo) { showQuota = true }
        }

        if (showQuota) QuotaSheet(repo) { showQuota = false }
    }
}

private fun buildHomeSections(repo: PocketRepository): List<HomeMachineSectionUi> {
    val machines = repo.fleetMachines()
    return machines.map { m ->
        val online = m.status == MachineStatus.ONLINE
        val sessions = repo.fleetTmuxSessions(m.accountId)
        val cards = sessions.map { s ->
            val live = if (m.current) repo.tmuxStateFor(s.id) ?: s.state else s.state
            val agentKind = when (s.agent) {
                "agy" -> AgentKind.AGY
                "codex" -> AgentKind.CODEX
                else -> AgentKind.CLAUDE
            }
            val known = TmuxKnown.merge(s.id, TmuxLiveState(model = live?.model, modelId = live?.modelId, effort = live?.effort, mode = live?.mode))
            val modelName = formatTmuxModelOnly(s.agent, known.model, known.modelId)
            HomeSessionCardUi(
                id = s.id,
                accountId = m.accountId,
                label = s.label,
                agentKind = agentKind,
                modelName = modelName,
                effort = known.effort,
                modeId = known.mode,
                busy = live?.busy == true,
                contextPercent = live?.contextPercent,
                online = online,
                session = s,
            )
        }
        HomeMachineSectionUi(
            accountId = m.accountId,
            name = m.name,
            status = m.status,
            current = m.current,
            supportsAgentLaunch = online && repo.fleetSupportsAgentLaunch(m.accountId),
            cards = cards,
        )
    }
}

@Composable
private fun MachineSectionHeader(
    section: HomeMachineSectionUi,
    topPadding: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onNewSession: () -> Unit,
) {
    val dotColor = when (section.status) {
        MachineStatus.ONLINE -> Tok.ok
        MachineStatus.RECONNECTING -> Tok.warn
        MachineStatus.OFFLINE -> Tok.muted
    }
    val statusText = stringResource(
        when (section.status) {
            MachineStatus.ONLINE -> Res.string.ses_conn_online
            MachineStatus.RECONNECTING -> Res.string.ses_conn_connecting
            MachineStatus.OFFLINE -> Res.string.ses_conn_offline
        },
    )
    Row(
        Modifier.fillMaxWidth()
            .padding(top = topPadding, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Text(
                stringResource(Res.string.proj_machine_line, section.name, statusText),
                color = if (section.status == MachineStatus.OFFLINE) Tok.muted else Tok.tx2,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = tightCenter(13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (section.status == MachineStatus.ONLINE && section.supportsAgentLaunch) {
            val newSessionCd = stringResource(Res.string.home_new_session_cd, section.name)
            val btnShape = RoundedCornerShape(9.dp)
            Box(
                Modifier
                    .size(30.dp)
                    .clip(btnShape)
                    .background(Tok.raised)
                    .border(1.dp, Tok.hair, btnShape)
                    .clickable(role = Role.Button, onClick = onNewSession)
                    .semantics { contentDescription = newSessionCd }
                    .testTag("machine-new-session-${section.accountId}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = null,
                    tint = Tok.tx,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun SessionCard(
    card: HomeSessionCardUi,
    note: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Space.card)
    val effortLabel = tmuxEffortLabel(card.effort)
    val modeLabel = tmuxModeWireLabel(card.modeId)
    // model · effort · mode is always the whole line: a part the agent has not reported yet reads "Default"
    val summary = listOfNotNull(
        card.modelName ?: stringResource(Res.string.value_model_default),
        effortLabel,
        modeLabel,
    ).joinToString(" · ")

    Column(
        Modifier.fillMaxWidth()
            .alpha(if (card.online) 1f else 0.45f)
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .clickable(enabled = card.online, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.cardPad, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Agent icon badge
            Box(
                Modifier.size(40.dp)
                    .clip(RoundedCornerShape(Space.row))
                    .background(Tok.raised),
                contentAlignment = Alignment.Center,
            ) {
                AgentGlyph(card.agentKind, color = Tok.tx, size = 22)
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    card.label,
                    color = Tok.tx,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    summary,
                    color = Tok.tx2,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Busy spinner or quiet chevron
            if (card.busy && card.online) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Tok.accent,
                )
            } else {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Tok.muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        // the context row is always reserved (an unknown fill is an empty track), so a card never changes height
        val pct = (card.contextPercent ?: 0).coerceIn(0, 100)
        val animatedFill by animateFloatAsState(
            targetValue = pct / 100f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "ctxBar_${card.id}",
        )
        val warn = pct >= 80
        Row(
            Modifier.fillMaxWidth().heightIn(min = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.weight(1f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(if (card.contextPercent != null) Tok.hair else Color.Transparent),
            ) {
                if (animatedFill > 0f) {
                    Box(
                        Modifier.fillMaxWidth(animatedFill.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(if (warn) Tok.warn else Tok.accent.copy(alpha = 0.85f)),
                    )
                }
            }
            Text(
                if (card.contextPercent != null) stringResource(Res.string.tmux_context_pct, pct) else "",
                color = if (warn) Tok.warn else Tok.tx2,
                fontSize = 12.sp,
                style = tightCenter(12.sp),
                maxLines = 1,
            )
        }
        if (note != null) Text(note, color = Tok.tx2, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun EmptyMachineCard(status: MachineStatus) {
    val shape = RoundedCornerShape(Space.card)
    val text = stringResource(
        when (status) {
            MachineStatus.ONLINE -> Res.string.home_no_sessions
            MachineStatus.RECONNECTING -> Res.string.ses_conn_connecting
            MachineStatus.OFFLINE -> Res.string.home_machine_offline
        },
    )
    Box(
        Modifier.fillMaxWidth()
            .alpha(if (status == MachineStatus.OFFLINE) 0.55f else 0.85f)
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .padding(horizontal = Space.cardPad, vertical = 14.dp),
    ) {
        Text(
            text,
            color = Tok.muted,
            fontSize = 13.5.sp,
            style = tightCenter(13.5.sp),
        )
    }
}
