@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.ccpocket.app.ui.chat

import androidx.compose.ui.text.withStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.attach_menu
import dev.ccpocket.app.resources.chat_model_effort_picker_cd
import dev.ccpocket.app.resources.chat_model_switch_failed
import dev.ccpocket.app.resources.chat_model_switching
import dev.ccpocket.app.resources.dictate
import dev.ccpocket.app.resources.label_effort
import dev.ccpocket.app.resources.qa_model
import dev.ccpocket.app.resources.retry_voice_input
import dev.ccpocket.app.resources.send
import dev.ccpocket.app.resources.stop
import dev.ccpocket.app.resources.tmux_effort_default
import dev.ccpocket.app.resources.value_model_default
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.AgentGlyph
import dev.ccpocket.app.ui.LocalWideLayout
import dev.ccpocket.app.ui.MicIcon
import dev.ccpocket.app.ui.SendArrowIcon
import dev.ccpocket.app.ui.agentColor
import dev.ccpocket.app.ui.modelAlias
import dev.ccpocket.app.ui.modelChipLabel
import dev.ccpocket.app.ui.modelChoicesFrom
import dev.ccpocket.app.ui.tmux.TmuxLiveState
import dev.ccpocket.app.ui.tmux.agyGroupMatches
import dev.ccpocket.app.ui.tmux.claudeModelAlias
import dev.ccpocket.app.ui.tmux.claudeSheetModels
import dev.ccpocket.app.ui.tmux.formatTmuxEffortDisplay
import dev.ccpocket.app.ui.tmux.formatTmuxModelOnly
import dev.ccpocket.app.ui.tmux.groupAgyModels
import dev.ccpocket.app.ui.tmux.supportedEffortsFor
import dev.ccpocket.app.ui.tmux.tmuxEffortLabel
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

const val INLINE_MODEL_PICKER_BTN_TAG = "composer-model-effort-btn"
const val INLINE_MODEL_PICKER_MENU_TAG = "composer-model-effort-menu"
const val COMPOSER_ATTACH_BTN_TAG = "composer-attach-btn"
const val COMPOSER_MIC_BTN_TAG = "composer-mic-btn"
const val COMPOSER_SEND_BTN_TAG = "composer-send-btn"
const val COMPOSER_STOP_BTN_TAG = "composer-stop-btn"
const val CHAT_TOAST_TAG = "chat-toast-banner"

/** One option in the inline model dropdown. */
data class InlineModelOption(
    val displayName: String,
    val wireModel: String,
    val badge: String? = null,
    val selected: Boolean = false,
)

/** Transient toast message shown in the chat overlay (model switch errors, stub actions). */
data class ChatToast(
    val message: String,
    val isError: Boolean = false,
    val seq: Long = 0L,
)

/** Map a wire agent string ("claude", "codex", "agy") to [AgentKind] for glyph/color. */
internal fun agentKindFromWire(agent: String?): AgentKind = when (agent?.trim()?.lowercase()) {
    "codex" -> AgentKind.CODEX
    "agy", "antigravity" -> AgentKind.AGY
    else -> AgentKind.CLAUDE
}

/** Touch-first on phones/Android (and any narrow window): every composer control gets a 48 dp hit slot. */
@Composable
internal fun composerTouchTargets(): Boolean = !(LocalWideLayout.current && !dev.ccpocket.app.platformCapabilities().touchFirst)

/** The slot (hit area) of a composer control: 48 dp when touch targets apply, the compact visual size otherwise. */
@Composable
internal fun composerSlotSize(visual: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    if (composerTouchTargets()) maxOf(visual, 48.dp) else visual

/**
 * One composer control: the clickable semantics node is the whole slot (>= 48 dp on touch, compact on wide
 * desktop/web), the coloured circle inside keeps the compact 34-36 dp look either way.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ComposerSlot(
    visual: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
    onClick: () -> Unit,
    tag: String,
    label: String,
    background: Color,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val slot = composerSlotSize(visual)
    Box(
        modifier
            .size(slot)
            .clip(CircleShape)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                },
            )
            .testTag(tag)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(visual).clip(CircleShape).background(background), contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * Paperclip attach button inside the bottom row of the composer.
 */
@Composable
fun AttachPaperclipButton(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(Res.string.attach_menu)
    ComposerSlot(
        visual = 36.dp,
        modifier = modifier,
        onClick = onClick,
        tag = COMPOSER_ATTACH_BTN_TAG,
        label = label,
        background = if (active) Tok.accent.copy(alpha = 0.14f) else Color.Transparent,
    ) {
        Icon(
            Icons.Rounded.AttachFile,
            contentDescription = null,
            tint = if (active) Tok.accent else Tok.tx2,
            modifier = Modifier.size(19.dp).rotate(35f),
        )
    }
}

/**
 * Voice input mic button inside the composer bottom row (preserves existing voice recording/retry flow).
 */
@Composable
fun ComposerMicButton(
    retry: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (retry) Res.string.retry_voice_input else Res.string.dictate)
    ComposerSlot(
        visual = 36.dp,
        modifier = modifier,
        onClick = onClick,
        tag = COMPOSER_MIC_BTN_TAG,
        label = label,
        background = if (retry) Tok.danger.copy(alpha = 0.14f) else Color.Transparent,
    ) {
        Icon(
            MicIcon,
            contentDescription = null,
            tint = if (retry) Tok.danger else Tok.tx2,
            modifier = Modifier.size(19.dp),
        )
    }
}

/**
 * Circular send button (`↑`) inside the composer bottom row.
 * Filled in [Tok.accent] when ready to send, subtle [Tok.raised] when empty.
 */
@Composable
fun RoundSendButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val label = stringResource(Res.string.send)
    val bg by animateColorAsState(
        targetValue = if (enabled) Tok.accent else Tok.raised,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "roundSendBg",
    )
    val fg by animateColorAsState(
        targetValue = if (enabled) Tok.base else Tok.muted,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "roundSendFg",
    )
    ComposerSlot(
        visual = 34.dp,
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        tag = COMPOSER_SEND_BTN_TAG,
        label = label,
        background = bg,
    ) {
        Icon(SendArrowIcon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
    }
}

/** Circular stop button (`■`) shown while an agent turn is streaming. */
@Composable
fun RoundStopButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(Res.string.stop)
    ComposerSlot(
        visual = 34.dp,
        modifier = modifier,
        onClick = onClick,
        tag = COMPOSER_STOP_BTN_TAG,
        label = label,
        background = Tok.tx,
    ) {
        Box(Modifier.size(11.dp).clip(RoundedCornerShape(2.5.dp)).background(Tok.base))
    }
}

/**
 * Inline model + effort picker inside the composer for a **standard (non-tmux)** session.
 * Reuses [PocketRepository.switchModel], [PocketRepository.switchEffort], [modelChoicesFrom], and
 * [PocketRepository.effortOptions]. Never builds a parallel switching path.
 */
@Composable
fun StandardInlineModelEffortPicker(
    repo: PocketRepository,
    enabled: Boolean,
    onToast: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val agent = repo.sessionAgent.value ?: AgentKind.CLAUDE
    val claude = agent == AgentKind.CLAUDE
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(expanded, agent) {
        if (expanded) repo.fetchModels(agent)
    }

    val choices = modelChoicesFrom(agent, repo.modelListFor(agent))
    val selectedModel = if (claude) modelAlias(repo.model.value) else repo.model.value
    val options = remember(choices, selectedModel, repo.model.value, repo.supportsAgentLaunch, repo.agentCatalog.toList(), agent) {
        val base = choices.filterNot { it.unavailable }.map { c ->
            InlineModelOption(
                displayName = c.name,
                wireModel = c.pick,
                badge = c.ctx.takeIf { it.isNotEmpty() },
                selected = c.pick.equals(selectedModel, ignoreCase = true) || c.pick.equals(repo.model.value, ignoreCase = true),
            )
        }
        if (base.isNotEmpty() || !repo.supportsAgentLaunch) {
            base
        } else {
            val agentWire = when (agent) {
                AgentKind.CODEX -> "codex"
                AgentKind.AGY -> "agy"
                AgentKind.CLAUDE -> "claude"
            }
            repo.agentCatalog.firstOrNull { it.id == agentWire }?.models.orEmpty().map { m ->
                InlineModelOption(
                    displayName = modelChipLabel(m).ifBlank { m },
                    wireModel = m,
                    selected = m.equals(repo.model.value, ignoreCase = true),
                )
            }
        }
    }

    val effortLevels = repo.effortOptions()
    val agentWire = when (agent) {
        AgentKind.CODEX -> "codex"
        AgentKind.AGY -> "agy"
        AgentKind.CLAUDE -> "claude"
    }
    val modelLabel = formatTmuxModelOnly(agentWire, null, repo.model.value)
        ?: modelChipLabel(repo.model.value).ifBlank { stringResource(Res.string.value_model_default) }
    val effortLabel = tmuxEffortLabel(repo.effort.value) ?: formatTmuxEffortDisplay(repo.effort.value)

    InlineModelEffortControl(
        agent = agent,
        modelLabel = modelLabel,
        effortLabel = effortLabel,
        options = options,
        effortLevels = effortLevels,
        selectedEffort = repo.effort.value,
        busy = repo.switching.value,
        enabled = enabled,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        onSelectModel = { pick ->
            expanded = false
            repo.switchModel(pick)
        },
        onSelectEffort = { level ->
            expanded = false
            repo.switchEffort(level)
        },
        modifier = modifier,
    )
}

/**
 * Inline model + effort picker inside the composer for a **tmux-hosted** session.
 *
 * - On daemons advertising protocol 0.4 ([PocketRepository.supportsAgentLaunch]): choosing a model calls
 *   [PocketRepository.setSessionModel] (`SessionSetModel`); on error surfaces a toast via [onToast].
 * - On older daemons (`agentLaunchVersion < 1`): never sends `SessionSetModel`; reuses existing
 *   [PocketRepository.switchTmuxModel] for legacy claude/agy sessions and hides for other agents.
 * - Effort reuses [PocketRepository.switchTmuxEffort].
 */
@Composable
fun TmuxInlineModelEffortPicker(
    repo: PocketRepository,
    session: TmuxSession,
    state: TmuxLiveState,
    onToast: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showEffort: Boolean = true,
) {
    val isLegacySupported = session.agent == null || session.agent == "claude" || session.agent == "agy"
    if (!repo.supportsAgentLaunch && !isLegacySupported) return

    val agentKind = agentKindFromWire(session.agent)
    val isAgy = session.agent == "agy"
    var expanded by remember(session.id) { mutableStateOf(false) }
    var switching by remember(session.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(expanded, isAgy) {
        if (expanded && isAgy && repo.modelListFor(AgentKind.AGY) == null) {
            repo.fetchModels(AgentKind.AGY)
        }
    }

    val agyGroups = remember(repo.modelListFor(AgentKind.AGY), isAgy) {
        if (!isAgy) emptyList() else {
            val cat = repo.modelListFor(AgentKind.AGY)
            val caps = cat?.modelCapabilities.orEmpty()
            val pairs = if (caps.isNotEmpty()) {
                caps.map { it.model to (it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.model) }
            } else {
                cat?.models.orEmpty().map { it to it }
            }
            groupAgyModels(pairs)
        }
    }

    val options = remember(
        session.agent, state.models, state.model, state.modelId, agyGroups,
        repo.supportsAgentLaunch, repo.agentCatalog.toList(), repo.tmuxModelRaw(session.id),
    ) {
        when (session.agent) {
            "agy" -> {
                val fromGroups = agyGroups.map { g ->
                    InlineModelOption(
                        displayName = g.baseName,
                        wireModel = g.wireModel,
                        selected = agyGroupMatches(g, state.model),
                    )
                }
                if (fromGroups.isNotEmpty() || !repo.supportsAgentLaunch) fromGroups
                else repo.agentCatalog.firstOrNull { it.id == "agy" }?.models.orEmpty().map { m ->
                    InlineModelOption(m, m, selected = m.equals(state.model, ignoreCase = true) || m.equals(state.modelId, ignoreCase = true))
                }
            }
            "claude", null -> {
                val activeAlias = claudeModelAlias(state.modelId ?: state.model ?: repo.tmuxModelRaw(session.id))
                claudeSheetModels(state.models, state.model).mapNotNull { name ->
                    val alias = claudeModelAlias(name) ?: return@mapNotNull null
                    InlineModelOption(
                        displayName = name,
                        wireModel = alias,
                        selected = activeAlias == alias,
                    )
                }
            }
            else -> {
                val catalogModels = if (repo.supportsAgentLaunch) {
                    repo.agentCatalog.firstOrNull { it.id == session.agent }?.models.orEmpty()
                } else emptyList()
                val rawModels = catalogModels.ifEmpty { state.models }
                rawModels.map { m ->
                    InlineModelOption(
                        displayName = modelChipLabel(m).ifBlank { m },
                        wireModel = m,
                        selected = m.equals(state.model, ignoreCase = true) || m.equals(state.modelId, ignoreCase = true),
                    )
                }
            }
        }
    }

    val effortLevels = remember(session.agent, state.model, agyGroups, state.effort) {
        if (session.agent == "claude" || session.agent == "agy" || session.agent == null) {
            supportedEffortsFor(session.agent, state.model, agyGroups, state.effort)
        } else {
            emptyList()
        }
    }

    val modelName = formatTmuxModelOnly(session.agent, state.model, state.modelId, repo.tmuxModelRaw(session.id))
        ?: stringResource(Res.string.value_model_default)
    val effortLabel = if (showEffort) tmuxEffortLabel(state.effort) ?: formatTmuxEffortDisplay(state.effort) else null
    val failFmt = stringResource(Res.string.chat_model_switch_failed, "%s")
    val tmuxBusy = switching || repo.tmuxSwitching[session.id] == true

    InlineModelEffortControl(
        agent = agentKind,
        modelLabel = modelName,
        effortLabel = effortLabel,
        options = options,
        effortLevels = effortLevels,
        selectedEffort = state.effort,
        busy = tmuxBusy,
        enabled = !tmuxBusy,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        onSelectModel = { pick ->
            expanded = false
            if (repo.supportsAgentLaunch) {
                switching = true
                scope.launch {
                    val res = repo.setSessionModel(sessionRef = session.id, model = pick)
                    switching = false
                    if (res.ok) {
                        repo.noteTmuxModelPicked(session.id, pick)
                        repo.readTmux(session.id, 40)
                    } else {
                        val reason = res.error?.takeIf { it.isNotBlank() } ?: "failed"
                        onToast(failFmt.replace("%s", reason), true)
                    }
                }
            } else {
                repo.switchTmuxModel(session.id, pick)
            }
        },
        onSelectEffort = { level ->
            expanded = false
            if (level != null) repo.switchTmuxEffort(session.id, level)
        },
        modifier = modifier,
    )
}

/**
 * Shared visual implementation of the inline `✦ Opus 5.5 · Medium` composer chip + dropdown menu.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun InlineModelEffortControl(
    agent: AgentKind,
    modelLabel: String,
    effortLabel: String?,
    options: List<InlineModelOption>,
    effortLevels: List<String>,
    selectedEffort: String?,
    busy: Boolean,
    enabled: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectEffort: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pickerCd = stringResource(Res.string.chat_model_effort_picker_cd)
    val switchingLabel = stringResource(Res.string.chat_model_switching)
    val chipShape = RoundedCornerShape(8.dp)

    Box(modifier) {
        Row(
            Modifier
                .heightIn(min = if (composerTouchTargets()) 48.dp else 32.dp)
                .clip(chipShape)
                .background(if (expanded) Tok.raised else Color.Transparent)
                .then(if (expanded) Modifier.border(1.dp, Tok.hair, chipShape) else Modifier)
                .alpha(if (enabled || busy) 1f else 0.45f)
                .clickable(enabled = enabled && !busy, role = Role.Button) { onExpandedChange(!expanded) }
                .testTag(INLINE_MODEL_PICKER_BTN_TAG)
                .semantics { contentDescription = pickerCd }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.6.dp, color = Tok.accent)
                Text(
                    switchingLabel,
                    color = Tok.tx2,
                    fontSize = 12.5.sp,
                    style = tightCenter(12.5.sp),
                    maxLines = 1,
                )
            } else {
                dev.ccpocket.app.ui.AgentLogo(agent.name.lowercase(), 16.dp)
                // one text so the effort suffix is what gets ellipsised first; the model name always keeps its place
                val effortSuffix = effortLabel?.takeIf { it.isNotBlank() }
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Tok.tx, fontWeight = FontWeight.Medium)) { append(modelLabel) }
                        if (effortSuffix != null) {
                            withStyle(androidx.compose.ui.text.SpanStyle(color = Tok.muted)) { append(" · ") }
                            withStyle(androidx.compose.ui.text.SpanStyle(color = Tok.tx2, fontWeight = FontWeight.Normal)) { append(effortSuffix) }
                        }
                    },
                    fontSize = 12.5.sp,
                    style = tightCenter(12.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Tok.muted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            containerColor = Tok.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Tok.hair),
        ) {
            Column(
                Modifier
                    .widthIn(min = 228.dp, max = 280.dp)
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
                    .testTag(INLINE_MODEL_PICKER_MENU_TAG),
            ) {
                Text(
                    stringResource(Res.string.qa_model).uppercase(),
                    color = Tok.muted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    style = tightCenter(10.5.sp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
                options.forEach { opt ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .background(if (opt.selected) Tok.raised else Color.Transparent)
                            .clickable(role = Role.Button) { onSelectModel(opt.wireModel) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            opt.displayName,
                            color = if (opt.selected) Tok.tx else Tok.tx2,
                            fontSize = 13.5.sp,
                            fontWeight = if (opt.selected) FontWeight.SemiBold else FontWeight.Normal,
                            style = tightCenter(13.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!opt.badge.isNullOrBlank()) {
                            Text(
                                opt.badge,
                                color = Tok.muted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                style = tightCenter(10.5.sp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, Tok.hair, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        if (opt.selected) {
                            Icon(Icons.Rounded.Check, null, tint = Tok.accent, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                if (effortLevels.isNotEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .height(1.dp)
                            .background(Tok.hair),
                    )
                    Text(
                        stringResource(Res.string.label_effort).uppercase(),
                        color = Tok.muted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        style = tightCenter(10.5.sp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        effortLevels.forEach { level ->
                            val isSel = selectedEffort.equals(level, ignoreCase = true)
                            val label = tmuxEffortLabel(level) ?: formatTmuxEffortDisplay(level) ?: level
                            val pillShape = RoundedCornerShape(8.dp)
                            Box(
                                Modifier
                                    .clip(pillShape)
                                    .background(if (isSel) Tok.accent.copy(alpha = 0.16f) else Tok.raised)
                                    .border(1.dp, if (isSel) Tok.accent.copy(alpha = 0.5f) else Tok.hair, pillShape)
                                    .clickable(role = Role.Button) { onSelectEffort(level) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    color = if (isSel) Tok.accent else Tok.tx2,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                    style = tightCenter(12.sp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (selectedEffort != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onSelectEffort(null) }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(Res.string.tmux_effort_default),
                                color = Tok.muted,
                                fontSize = 12.sp,
                                style = tightCenter(12.sp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating toast banner for transient chat feedback (model-switch errors, project menu stubs).
 */
@Composable
fun ChatToastBanner(
    toast: ChatToast?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(toast?.seq) {
        if (toast != null) {
            delay(3_500)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 2 },
        modifier = modifier,
    ) {
        toast?.let { t ->
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 420.dp)
                    .clip(shape)
                    .background(Tok.raised)
                    .border(1.dp, if (t.isError) Tok.danger.copy(alpha = 0.55f) else Tok.hair, shape)
                    .clickable(onClick = onDismiss)
                    .testTag(CHAT_TOAST_TAG)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (t.isError) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = Tok.danger, modifier = Modifier.size(16.dp))
                }
                Text(
                    t.message,
                    color = if (t.isError) Tok.tx else Tok.tx2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    style = tightCenter(13.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
