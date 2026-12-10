@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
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
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.gitflow_err_branch_exists
import dev.ccpocket.app.resources.gitflow_err_not_repo_start
import dev.ccpocket.app.resources.gitflow_err_worktree_failed
import dev.ccpocket.app.resources.gitflow_new_worktree
import dev.ccpocket.app.resources.gitflow_new_worktree_hint
import dev.ccpocket.app.resources.agent_ob_status_signin
import dev.ccpocket.app.resources.cancel
import dev.ccpocket.app.resources.close
import dev.ccpocket.app.resources.new_agent_session_agent
import dev.ccpocket.app.resources.new_agent_session_err_dir_not_found
import dev.ccpocket.app.resources.new_agent_session_err_launch_failed
import dev.ccpocket.app.resources.new_agent_session_err_model_unsupported
import dev.ccpocket.app.resources.new_agent_session_err_not_installed
import dev.ccpocket.app.resources.new_agent_session_err_not_logged_in
import dev.ccpocket.app.resources.new_agent_session_err_timeout
import dev.ccpocket.app.resources.new_agent_session_folder
import dev.ccpocket.app.resources.new_agent_session_folder_hint
import dev.ccpocket.app.resources.new_agent_session_model
import dev.ccpocket.app.resources.new_agent_session_model_default
import dev.ccpocket.app.resources.new_agent_session_no_agents
import dev.ccpocket.app.resources.new_agent_session_recent_folders
import dev.ccpocket.app.resources.new_agent_session_start
import dev.ccpocket.app.resources.new_agent_session_starting
import dev.ccpocket.app.resources.new_agent_session_title
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.fleet.fleetMachineName
import dev.ccpocket.app.ui.fleet.fleetRepoFor
import dev.ccpocket.app.ui.fleet.startFleetAgentSession
import dev.ccpocket.app.ui.session.Hairline
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.ProjectEntry
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private val NEW_SESSION_DIALOG_MAX_WIDTH = 540.dp
private const val NEW_SESSION_RECENT_LIMIT = 5

/** Resolve the initial model for [agent]: its [AgentInfo.defaultModel] when valid, else the first offered model. */
internal fun defaultModelForAgent(agent: AgentInfo?): String? {
    if (agent == null || agent.models.isEmpty()) return null
    val def = agent.defaultModel?.takeIf { it.isNotBlank() }
    return if (def != null && def in agent.models) def else agent.models.first()
}

/**
 * "+ New session" modal (V77 Remote 0.4, Phase 1B).
 *
 * Renders as a centered dialog on wide desktop/web viewports and as a bottom [PocketSheet] on phones.
 * Picks an installed agent (Ready ones first), a folder (recent projects + free text path), and a model
 * (preselecting [AgentInfo.defaultModel]), then sends `SessionStart`, refreshes tmux sessions, and opens
 * the new session's chat.
 */
@Composable
fun NewAgentSessionSheet(
    repo: PocketRepository,
    accountId: String,
    initialDir: String? = null,
    onDismiss: () -> Unit,
) {
    val targetRepo = repo.fleetRepoFor(accountId) ?: repo
    val computerName = repo.fleetMachineName(accountId)
    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, targetRepo) {
        if (!targetRepo.agentCatalogLoaded.value) targetRepo.refreshAgentCatalog()
        if (!targetRepo.projectHistoryLoaded.value) targetRepo.refreshProjectHistory()
    }

    var starting by remember { mutableStateOf(false) }
    var rawError by remember { mutableStateOf<String?>(null) }

    NewAgentSessionContent(
        computerName = computerName,
        agents = targetRepo.agentCatalog.toList(),
        projects = targetRepo.projectHistory.toList(),
        initialDir = initialDir,
        starting = starting,
        errorMessage = rawError?.let { localizedStartError(it) },
        onClearError = { rawError = null },
        onDismiss = { if (!starting) onDismiss() },
        worktreeSupported = targetRepo.supportsGitFlow,
        onStart = { agentId, dir, model, newWorktree ->
            if (starting) return@NewAgentSessionContent
            starting = true
            rawError = null
            scope.launch {
                val res = repo.startFleetAgentSession(
                    accountId = accountId,
                    agent = agentId,
                    dir = dir,
                    model = model,
                    newWorktree = newWorktree,
                )
                starting = false
                if (res.ok) {
                    onDismiss()
                } else {
                    rawError = res.error ?: "launch failed"
                }
            }
        },
    )
}

@Composable
private fun localizedStartError(wireError: String): String = when (wireError.trim().lowercase()) {
    "agent not installed" -> stringResource(Res.string.new_agent_session_err_not_installed)
    "not logged in" -> stringResource(Res.string.new_agent_session_err_not_logged_in)
    "dir not found" -> stringResource(Res.string.new_agent_session_err_dir_not_found)
    "model not supported" -> stringResource(Res.string.new_agent_session_err_model_unsupported)
    "timeout" -> stringResource(Res.string.new_agent_session_err_timeout)
    "launch failed" -> stringResource(Res.string.new_agent_session_err_launch_failed)
    "not a git repository" -> stringResource(Res.string.gitflow_err_not_repo_start)
    "worktree failed" -> stringResource(Res.string.gitflow_err_worktree_failed)
    else -> {
        val w = wireError.trim().lowercase()
        when {
            w.startsWith("branch ") && w.endsWith("already exists") -> stringResource(Res.string.gitflow_err_branch_exists)
            w.startsWith("worktree add failed") || w == "worktree folder already exists" || w == "worktree would be outside home" ->
                stringResource(Res.string.gitflow_err_worktree_failed)
            else -> wireError
        }
    }
}

/**
 * Pure presentation for the "+ New session" dialog / sheet. Used by [NewAgentSessionSheet] and directly
 * by UI tests and screenshot renders.
 */
@Composable
fun NewAgentSessionContent(
    computerName: String,
    agents: List<AgentInfo>,
    projects: List<ProjectEntry>,
    initialDir: String? = null,
    starting: Boolean = false,
    errorMessage: String? = null,
    onClearError: () -> Unit = {},
    onDismiss: () -> Unit = {},
    /** Phase 3A: show the "Run in a new worktree" toggle (daemon contract >= 2). */
    worktreeSupported: Boolean = false,
    onStart: (agentId: String, dir: String, model: String?, newWorktree: Boolean) -> Unit = { _, _, _, _ -> },
) {
    var newWorktree by remember { mutableStateOf(false) }
    val wide = LocalWideLayout.current
    val installedAgents = remember(agents) { installedAgentsForPicker(agents) }
    val recentProjects = remember(projects) { projects.take(NEW_SESSION_RECENT_LIMIT) }

    var selectedAgentId by remember(installedAgents) {
        mutableStateOf(installedAgents.firstOrNull()?.id)
    }
    // Keep selection valid if the catalog refreshes while the sheet is open.
    val selectedAgent = installedAgents.firstOrNull { it.id == selectedAgentId } ?: installedAgents.firstOrNull()
    var selectedModel by remember(selectedAgent?.id, selectedAgent?.models, selectedAgent?.defaultModel) {
        mutableStateOf(defaultModelForAgent(selectedAgent))
    }
    var dirText by remember(initialDir) {
        mutableStateOf(initialDir?.takeIf { it.isNotBlank() } ?: recentProjects.firstOrNull()?.path.orEmpty())
    }
    // If history arrives shortly after opening and user hasn't typed anything yet, prefill the newest project.
    LaunchedEffect(recentProjects) {
        if (dirText.isBlank() && recentProjects.isNotEmpty()) {
            dirText = recentProjects.first().path
        }
    }

    val canStart = !starting && selectedAgent != null && dirText.trim().isNotEmpty()

    val body: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (wide) Modifier.heightIn(max = 760.dp) else Modifier.fillMaxHeight(0.88f))
                .testTag("new-agent-session-sheet"),
        ) {
            // ── Header ──
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = if (wide) 18.dp else 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(Res.string.new_agent_session_title),
                        color = Tok.tx,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        style = tightCenter(19.sp),
                    )
                    if (computerName.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Tok.ok))
                            Text(
                                computerName,
                                color = Tok.tx2,
                                fontSize = 12.5.sp,
                                style = tightCenter(12.5.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                val closeCd = stringResource(Res.string.close)
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !starting, role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = closeCd },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, null, tint = Tok.tx2, modifier = Modifier.size(19.dp))
                }
            }
            Hairline()

            // ── Scrollable form body ──
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                // ── 1. Agent ──
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        stringResource(Res.string.new_agent_session_agent).uppercase(),
                        color = Tok.tx2,
                        style = TypeRole.label,
                    )
                    if (installedAgents.isEmpty()) {
                        Text(
                            stringResource(Res.string.new_agent_session_no_agents),
                            color = Tok.muted,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                        )
                    } else {
                        if (wide) {
                            // desktop/web: one compact segmented control instead of big touch cards
                            val segShape = RoundedCornerShape(8.dp)
                            Row(
                                Modifier.clip(segShape).border(1.dp, Tok.hair, segShape).background(Tok.surface),
                            ) {
                                installedAgents.forEachIndexed { i, agent ->
                                    val picked = agent.id == selectedAgent?.id
                                    if (i > 0) Box(Modifier.width(1.dp).height(30.dp).background(Tok.hair))
                                    Row(
                                        Modifier
                                            .background(if (picked) agentColorForId(agent.id).copy(alpha = 0.16f) else Color.Transparent)
                                            .clickable(enabled = !starting, role = Role.RadioButton) {
                                                selectedAgentId = agent.id
                                                selectedModel = defaultModelForAgent(agent)
                                                onClearError()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                            .testTag("agent-pick-${agent.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        AgentLogo(agent.id, 18.dp)
                                        Text(
                                            agent.displayName,
                                            color = if (picked) Tok.tx else Tok.tx2,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Medium,
                                            style = tightCenter(12.5.sp),
                                            maxLines = 1,
                                        )
                                        if (!agent.isReady) {
                                            Box(Modifier.size(5.dp).clip(CircleShape).background(Tok.warn))
                                        }
                                    }
                                }
                            }
                        } else FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            installedAgents.forEach { agent ->
                                val picked = agent.id == selectedAgent?.id
                                val accent = agentColorForId(agent.id)
                                val chipShape = RoundedCornerShape(12.dp)
                                Row(
                                    Modifier
                                        .clip(chipShape)
                                        .background(if (picked) accent.copy(alpha = 0.14f) else Tok.surface)
                                        .border(
                                            width = if (picked) 1.5.dp else 1.dp,
                                            color = if (picked) accent else Tok.hair,
                                            shape = chipShape,
                                        )
                                        .clickable(enabled = !starting, role = Role.RadioButton) {
                                            selectedAgentId = agent.id
                                            selectedModel = defaultModelForAgent(agent)
                                            onClearError()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                        .testTag("agent-pick-${agent.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AgentIconBadge(
                                        agentId = agent.id,
                                        displayName = agent.displayName,
                                        active = true,
                                        boxSize = 24.dp,
                                        glyphSize = 14,
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Text(
                                                agent.displayName,
                                                color = Tok.tx,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Medium,
                                                style = tightCenter(13.5.sp),
                                                maxLines = 1,
                                            )
                                            if (agent.isReady) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = Tok.ok,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                            }
                                        }
                                        if (!agent.isReady) {
                                            Text(
                                                stringResource(Res.string.agent_ob_status_signin),
                                                color = Tok.warn,
                                                fontSize = 10.5.sp,
                                                style = tightCenter(10.5.sp),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 2. Model ──
                if (selectedAgent != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            stringResource(Res.string.new_agent_session_model).uppercase(),
                            color = Tok.tx2,
                            style = TypeRole.label,
                        )
                        val models = selectedAgent.models
                        if (models.isEmpty()) {
                            Text(
                                stringResource(Res.string.new_agent_session_model_default),
                                color = Tok.muted,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        } else if (wide) {
                            // desktop/web: a compact dropdown selector instead of a wall of touch chips
                            var modelMenu by remember { mutableStateOf(false) }
                            val ddShape = RoundedCornerShape(8.dp)
                            Box {
                                Row(
                                    Modifier.clip(ddShape).background(Tok.surface).border(1.dp, Tok.hair, ddShape)
                                        .clickable(enabled = !starting, role = Role.DropdownList) { modelMenu = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp).testTag("model-dropdown"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        selectedModel ?: models.first(), color = Tok.tx, fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace, style = tightCenter(12.5.sp), maxLines = 1,
                                    )
                                    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Tok.muted, modifier = Modifier.size(16.dp))
                                }
                                androidx.compose.material3.DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                                    models.forEach { modelId ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(modelId, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp) },
                                            onClick = { selectedModel = modelId; onClearError(); modelMenu = false },
                                            modifier = Modifier.testTag("model-pick-$modelId"),
                                        )
                                    }
                                }
                            }
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                models.forEach { modelId ->
                                    val picked = selectedModel == modelId
                                    val pillShape = RoundedCornerShape(10.dp)
                                    Box(
                                        Modifier
                                            .clip(pillShape)
                                            .background(if (picked) Tok.accent.copy(alpha = 0.16f) else Tok.surface)
                                            .border(
                                                width = if (picked) 1.5.dp else 1.dp,
                                                color = if (picked) Tok.accent else Tok.hair,
                                                shape = pillShape,
                                            )
                                            .clickable(enabled = !starting, role = Role.RadioButton) {
                                                selectedModel = modelId
                                                onClearError()
                                            }
                                            .padding(horizontal = 11.dp, vertical = 7.dp)
                                            .testTag("model-pick-$modelId"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            modelId,
                                            color = if (picked) Tok.tx else Tok.tx2,
                                            fontSize = 12.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                                            style = tightCenter(12.5.sp),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 3. Folder (free text + recent projects) ──
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        stringResource(Res.string.new_agent_session_folder).uppercase(),
                        color = Tok.tx2,
                        style = TypeRole.label,
                    )
                    FolderPathField(
                        value = dirText,
                        enabled = !starting,
                        onValueChange = {
                            dirText = it
                            onClearError()
                        },
                    )
                    if (recentProjects.isNotEmpty()) {
                        Text(
                            stringResource(Res.string.new_agent_session_recent_folders),
                            color = Tok.muted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        val listShape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(listShape)
                                .background(Tok.surface)
                                .border(1.dp, Tok.hair, listShape),
                        ) {
                            recentProjects.forEachIndexed { idx, entry ->
                                if (idx > 0) Hairline()
                                val selected = dirText.trim() == entry.path
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(if (selected) Tok.accent.copy(alpha = 0.08f) else Color.Transparent)
                                        .clickable(enabled = !starting, role = Role.Button) {
                                            dirText = entry.path
                                            onClearError()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = if (selected) Tok.accent else Tok.tx2,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                entry.name,
                                                color = Tok.tx,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                style = tightCenter(13.5.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            entry.agents.distinct().take(3).forEach { aid ->
                                                WireAgentBadge(aid)
                                            }
                                        }
                                        Text(
                                            tilde(entry.path),
                                            color = Tok.muted,
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Tok.accent,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    } else {
                                        entry.lastUsedEpochMs?.takeIf { it > 0L }?.let { ts ->
                                            Text(
                                                relativeTime(ts),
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

                // ── 4. Run in a new worktree (phase 3A) ──
                if (worktreeSupported) {
                    val toggleShape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (wide) 40.dp else Metric.touch)
                            .clip(toggleShape)
                            .background(if (newWorktree) Tok.accent.copy(alpha = 0.10f) else Tok.surface)
                            .border(1.dp, if (newWorktree) Tok.accent.copy(alpha = 0.5f) else Tok.hair, toggleShape)
                            .clickable(enabled = !starting, role = Role.Switch) { newWorktree = !newWorktree; onClearError() }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("new-session-worktree-toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(Res.string.gitflow_new_worktree),
                                color = Tok.tx, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, style = tightCenter(13.5.sp),
                            )
                            Text(
                                stringResource(Res.string.gitflow_new_worktree_hint),
                                color = Tok.muted, fontSize = 11.5.sp, lineHeight = 15.sp,
                            )
                        }
                        val trackShape = RoundedCornerShape(999.dp)
                        Box(
                            Modifier.size(width = 40.dp, height = 24.dp).clip(trackShape)
                                .background(if (newWorktree) Tok.accent else Tok.hair),
                            contentAlignment = if (newWorktree) Alignment.CenterEnd else Alignment.CenterStart,
                        ) {
                            Box(Modifier.padding(3.dp).size(18.dp).clip(CircleShape).background(if (newWorktree) Tok.base else Tok.muted))
                        }
                    }
                }

                // ── Inline error ──
                if (!errorMessage.isNullOrBlank()) {
                    val errShape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(errShape)
                            .background(Tok.danger.copy(alpha = 0.12f))
                            .border(1.dp, Tok.danger.copy(alpha = 0.42f), errShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("new-session-error"),
                    ) {
                        Text(
                            errorMessage,
                            color = Tok.danger,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }

            // ── Footer ──
            Hairline()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (wide) {
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(Metric.radiusS))
                            .clickable(enabled = !starting, role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(Res.string.cancel),
                            color = Tok.tx2,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            style = tightCenter(14.sp),
                        )
                    }
                }
                val startShape = RoundedCornerShape(Metric.radiusS)
                Row(
                    Modifier
                        .then(if (wide) Modifier else Modifier.fillMaxWidth())
                        .heightIn(min = 46.dp)
                        .clip(startShape)
                        .background(if (canStart || starting) Tok.accent else Tok.surface)
                        .then(
                            if (canStart || starting) Modifier else Modifier.border(1.dp, Tok.hair, startShape),
                        )
                        .clickable(enabled = canStart, role = Role.Button) {
                            val agent = selectedAgent ?: return@clickable
                            onStart(agent.id, dirText.trim(), selectedModel, worktreeSupported && newWorktree)
                        }
                        .padding(horizontal = 24.dp, vertical = 11.dp)
                        .testTag("new-session-start-btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (starting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Tok.base,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        stringResource(
                            if (starting) Res.string.new_agent_session_starting
                            else Res.string.new_agent_session_start,
                        ),
                        color = if (canStart || starting) Tok.base else Tok.muted,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = tightCenter(14.5.sp),
                    )
                }
            }
        }
    }

    if (wide) {
        dev.ccpocket.app.SystemBackHandler(enabled = !starting) { onDismiss() }
        // desktop/web: Esc closes the dialog
        val escFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { runCatching { escFocus.requestFocus() } }
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(escFocus)
                .focusTarget()
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Escape && !starting) { onDismiss(); true } else false
                }
                .background(Color(0x94000000))
                .pointerInput(starting) { detectTapGestures { if (!starting) onDismiss() } }
                .imePadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val cardShape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .widthIn(max = NEW_SESSION_DIALOG_MAX_WIDTH)
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Tok.raised)
                    .border(1.dp, Tok.hair, cardShape)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                body()
            }
        }
    } else {
        PocketSheet(
            onDismiss = { if (!starting) onDismiss() },
            dropKeyboard = false,
        ) {
            body()
        }
    }
}

@Composable
private fun FolderPathField(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(Tok.surface)
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) Tok.accent else Tok.hair,
                shape = shape,
            )
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    stringResource(Res.string.new_agent_session_folder_hint),
                    color = Tok.muted,
                    fontSize = 13.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    color = Tok.tx,
                    fontSize = 13.5.sp,
                    fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(Tok.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .testTag("new-session-folder-input"),
            )
        }
        if (value.isNotEmpty() && enabled) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = Tok.muted, modifier = Modifier.size(15.dp))
            }
        }
    }
}
