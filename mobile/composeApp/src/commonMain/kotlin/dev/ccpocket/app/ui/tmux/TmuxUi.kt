package dev.ccpocket.app.ui.tmux

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.data.VoiceBarMode
import dev.ccpocket.app.data.VoiceState
import dev.ccpocket.app.media.imagePasteReceiver
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Space
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.Sell
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.AttachTray
import dev.ccpocket.app.ui.ComposerState
import dev.ccpocket.app.ui.LandPendingWrites
import dev.ccpocket.app.ui.LiveTranscriptField
import dev.ccpocket.app.ui.MicIcon
import dev.ccpocket.app.ui.PendingFilesStrip
import dev.ccpocket.app.ui.PocketSheet
import dev.ccpocket.app.ui.RecordingBar
import dev.ccpocket.app.ui.SendArrowIcon
import dev.ccpocket.app.ui.VoiceBarWait
import dev.ccpocket.app.ui.VoiceTextPreview
import dev.ccpocket.app.ui.chat.AttachPaperclipButton
import dev.ccpocket.app.ui.chat.ComposerMicButton
import dev.ccpocket.app.ui.chat.RoundSendButton
import dev.ccpocket.app.ui.chat.RoundStopButton
import dev.ccpocket.app.ui.chat.TmuxInlineModelEffortPicker
import dev.ccpocket.app.ui.liveTranscriptText
import dev.ccpocket.app.ui.refinerDisplayName
import dev.ccpocket.app.ui.voiceCorrectionMark
import dev.ccpocket.app.ui.voicePreviewText
import dev.ccpocket.protocol.tmuxOffersSafeAuto
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.TMUX_MODE_ACCEPT_EDITS
import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TmuxDialog as ProtocolTmuxDialog
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Which modal bottom sheet is currently open in a tmux-bound chat. */
enum class TmuxSheet { NONE, ACTIONS, ATTACH, MODEL, EFFORT, MODE, COMMANDS }

/**
 * Live [TmuxLiveState] polled every 1.5 s while the chat is open. Uses the daemon's authoritative
 * `TmuxAgentState` (falling back to client-side pane parsing for older daemons) wrapped in [derivedStateOf]
 * so unchanged polls never trigger recomposition of ChatScreen.
 */
@Composable
fun rememberTmuxLiveState(repo: PocketRepository, session: TmuxSession): State<TmuxLiveState> {
    val id = session.id
    val agent = session.agent
    LaunchedEffect(id) {
        while (true) {
            repo.readTmux(id, 40)
            delay(1_500)
        }
    }
    return remember(id, agent) {
        derivedStateOf {
            val screen = repo.tmuxScreens[id]
            val agentState = repo.tmuxLiveStates[id] ?: screen?.state ?: session.state
            val parsed = if (agentState == null) TmuxPaneState.parse(screen?.text, agent) else null
            val refused = repo.tmuxDialogRefused[id]
            TmuxKnown.merge(id, buildTmuxLiveState(agent, agentState, parsed, refused?.dialog))
        }
    }
}

/**
 * Chat header trailing controls of an agent terminal: the context-usage ring and the more menu. Both are the
 * same round pill (36 dp raised circle in a 48 dp touch slot) so they line up and read as one family.
 * The ring is a grey full track with an accent arc for the used share; it spins only while the agent is
 * busy and the daemon has not reported any usage yet. Tap opens a small popover with what we really know.
 */
@Composable
fun TmuxHeaderActions(repo: PocketRepository, id: String, live: TmuxLiveState?, onDetails: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    HeaderUsageRing(live?.busy == true, live?.contextTokens, live?.contextWindow, live?.contextPercent, live?.model, onDetails)
    Box {
        HeaderPill(onClick = { open = true }, description = stringResource(Res.string.tmux_more)) {
            Icon(Icons.Rounded.MoreVert, null, tint = Tok.tx2, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.tmux_refresh)) },
                onClick = { open = false; repo.refreshTmux(); repo.readTmux(id, 40) },
            )
            if (dev.ccpocket.app.push.BackgroundNotify.platform != null) {
                val muted = id in dev.ccpocket.app.push.BackgroundNotifyPrefs.mutedSessions.value
                DropdownMenuItem(
                    text = { Text(stringResource(if (muted) Res.string.tmux_unmute_notifications else Res.string.tmux_mute_notifications)) },
                    onClick = { open = false; dev.ccpocket.app.push.BackgroundNotifyPrefs.setMuted(id, !muted) },
                )
            }
        }
    }
}

/**
 * The usage-ring pill shared by EVERY chat header (tmux and plain chat): grey track, accent arc for the used
 * share, spinner while busy with no usage reported yet, popover with what is known and a Details row.
 */
@Composable
fun HeaderUsageRing(busy: Boolean, tokens: Long?, window: Long?, percentIn: Int?, model: String?, onDetails: () -> Unit) {
    var usageOpen by remember { mutableStateOf(false) }
    val percent = percentIn
        ?: if (tokens != null && window != null && window > 0L) ((tokens * 100) / window).toInt() else null
    val frac = percent?.let { (it / 100f).coerceIn(0f, 1f) }
    Box {
        HeaderPill(onClick = { usageOpen = true }, description = stringResource(Res.string.header_usage_title)) {
            if (frac == null && busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Tok.accent)
            } else {
                val arc = dev.ccpocket.app.ui.contextColor(frac ?: 0f, Tok.accent)
                val track = Tok.tx2.copy(alpha = 0.38f)
                androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                    val stroke = 2.4.dp.toPx()
                    val d = size.minDimension - stroke
                    val box = androidx.compose.ui.geometry.Size(d, d)
                    val at = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                    drawArc(track, 0f, 360f, false, at, box, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                    if (frac != null && frac > 0f) {
                        drawArc(arc, -90f, 360f * frac, false, at, box, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                }
            }
        }
        DropdownMenu(expanded = usageOpen, onDismissRequest = { usageOpen = false }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(min = 180.dp)) {
                Text(stringResource(Res.string.header_usage_title), color = Tok.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (percent != null) stringResource(Res.string.header_usage_percent, percent) else stringResource(Res.string.header_usage_none),
                    color = Tok.tx, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp),
                )
                if (tokens != null) {
                    val used = dev.ccpocket.app.ui.contextUsedTokens(tokens)
                    Text(
                        if (window != null && window > 0) stringResource(Res.string.header_usage_tokens_of, used, dev.ccpocket.app.ui.formatTokens(window))
                        else used,
                        color = Tok.tx2, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                model?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Tok.tx2, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.header_usage_details)) },
                onClick = { usageOpen = false; onDetails() },
            )
        }
    }
}

/** Short mode label for tight composers (never raw ids). Falls back to the full label where that is already short. */
@Composable
fun tmuxModeShortLabel(modeId: String?): String? = when (modeId) {
    TMUX_MODE_ACCEPT_EDITS -> stringResource(Res.string.tmux_mode_accept_edits_short)
    TMUX_MODE_BYPASS -> stringResource(Res.string.tmux_mode_bypass_short)
    else -> tmuxModeWireLabel(modeId)
}

/** The shared vertical "more" pill every chat header ends with. */
@Composable
fun HeaderMoreButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    HeaderPill(onClick = onClick, description = stringResource(Res.string.tmux_more), modifier = modifier) {
        Icon(Icons.Rounded.MoreVert, null, tint = Tok.tx2, modifier = Modifier.size(20.dp))
    }
}

/** One header button: 36 dp raised circle inside the 48 dp touch slot, content centred. */
@Composable
internal fun HeaderPill(
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    disabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.size(Metric.touch).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; if (disabled) this.disabled() },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Tok.raised), contentAlignment = Alignment.Center) { content() }
    }
}

/** Localized display label for a canonical `TMUX_MODE_*` wire id (never raw ids, never "Atla"). */
@Composable
fun tmuxModeWireLabel(modeId: String?): String? = when (modeId) {
    TMUX_MODE_ASK -> stringResource(Res.string.tmux_mode_ask)
    TMUX_MODE_ACCEPT_EDITS -> stringResource(Res.string.tmux_mode_accept_edits)
    TMUX_MODE_PLAN -> stringResource(Res.string.tmux_mode_plan)
    TMUX_MODE_AUTO -> stringResource(Res.string.tmux_mode_auto)
    TMUX_MODE_BYPASS -> stringResource(Res.string.tmux_mode_bypass)
    else -> null
}

/** Icon for each canonical `TMUX_MODE_*` wire id. */
fun tmuxModeWireIcon(modeId: String?): ImageVector = when (modeId) {
    TMUX_MODE_ACCEPT_EDITS -> Icons.Rounded.Edit
    TMUX_MODE_PLAN -> Icons.Rounded.Map
    TMUX_MODE_AUTO -> Icons.Rounded.Bolt
    TMUX_MODE_BYPASS -> Icons.Rounded.Warning
    else -> Icons.Outlined.Shield
}

/** Localized effort level label (`low`/`medium`/`high`/`xhigh`/`max`). */
@Composable
fun tmuxEffortLabel(level: String?): String? = when (level?.trim()?.lowercase()) {
    "low" -> stringResource(Res.string.tmux_effort_low)
    "medium" -> stringResource(Res.string.tmux_effort_medium)
    "high" -> stringResource(Res.string.tmux_effort_high)
    "xhigh" -> stringResource(Res.string.tmux_effort_xhigh)
    "max" -> stringResource(Res.string.tmux_effort_max)
    else -> null
}

private fun tmuxEffortDescRes(level: String): StringResource = when (level.lowercase()) {
    "low" -> Res.string.tmux_effort_low_desc
    "medium" -> Res.string.tmux_effort_medium_desc
    "high" -> Res.string.tmux_effort_high_desc
    "xhigh" -> Res.string.tmux_effort_xhigh_desc
    else -> Res.string.tmux_effort_max_desc
}

private fun tmuxModeWireCopy(modeId: String): Pair<StringResource, StringResource> = when (modeId) {
    TMUX_MODE_ASK -> Res.string.tmux_mode_ask to Res.string.tmux_mode_ask_desc
    TMUX_MODE_ACCEPT_EDITS -> Res.string.tmux_mode_accept_edits to Res.string.tmux_mode_accept_edits_desc
    TMUX_MODE_PLAN -> Res.string.tmux_mode_plan to Res.string.tmux_mode_plan_desc
    TMUX_MODE_AUTO -> Res.string.tmux_mode_auto to Res.string.tmux_mode_auto_desc
    TMUX_MODE_BYPASS -> Res.string.tmux_mode_bypass to Res.string.tmux_mode_bypass_desc
    else -> Res.string.tmux_mode_ask to Res.string.tmux_mode_ask_desc
}

/**
 * Claude-style rounded-pill composer for tmux-bound RC chats:
 *  - Dialog card above composer when `state.dialog != null` (with ↑ ↓ Enter Esc — the ONLY place these keys live)
 *  - Preserves/restores typed text when daemon refuses a send with "agent is showing a dialog"
 *  - Left 40dp circular "+" (opens [TmuxActionsSheet])
 *  - Multiline text field ("Reply…") with image paste receiver and scroll-on-focus
 *  - Mic button (dictation) & Send / Stop button
 *  - Two compact chips inside the bottom of the pill: Model ("Opus 5.5 · High") and Mode with icon
 */
@Composable
fun TmuxComposer(
    repo: PocketRepository,
    session: TmuxSession,
    state: TmuxLiveState,
    composer: ComposerState,
    focusRequester: FocusRequester,
    draftKey: String,
    onFocused: () -> Unit,
    onOpenSheet: (TmuxSheet) -> Unit,
    modifier: Modifier = Modifier,
    onToast: (String, Boolean) -> Unit = { _, _ -> },
) {
    val voiceState = repo.voice.value
    val failed = voiceState as? VoiceState.Failed
    val capturing = voiceState is VoiceState.Recording || voiceState is VoiceState.Transcribing ||
        voiceState is VoiceState.Refining || voiceState is VoiceState.Preview
    var recElapsed by remember { mutableStateOf(0L) }
    if (voiceState is VoiceState.Recording) recElapsed = voiceState.elapsedMs

    // Restore typed text if the daemon refused SendTmux because a dialog popped open.
    val refusal = repo.tmuxDialogRefused[session.id]
    LaunchedEffect(refusal?.seq) {
        val text = refusal?.refusedText
        if (!text.isNullOrBlank() && composer.text.isBlank()) {
            composer.setText(text)
        }
    }

    LaunchedEffect(failed) {
        if (failed != null) {
            delay(3_500)
            repo.dismissVoiceError()
        }
    }

    val transientText = when {
        repo.voiceNotice.value != null -> stringResource(repo.voiceNotice.value!!)
        failed != null -> failed.detail ?: stringResource(failed.res)
        voiceState is VoiceState.StillWaiting -> stringResource(Res.string.voice_still_waiting)
        else -> null
    }

    val hasReady = repo.hasReadyImages()
    val hasLanded = repo.hasLandedFiles()
    val uploadsBusy = repo.uploadsBusy()
    val compressing = repo.imagesCompressing()

    val modelName = formatTmuxModelOnly(session.agent, state.model, state.modelId, repo.tmuxModelRaw(session.id))
    val effortLabel = tmuxEffortLabel(state.effort)
    val modelChipLabel = formatTmuxModelChip(modelName, effortLabel)
    // Keep the last mode seen for this session: a dialog can hide the footer, but the chip must never fall back to the placeholder.
    var lastMode by remember(session.id) { mutableStateOf<String?>(null) }
    state.mode?.let { lastMode = it }
    val shownMode = state.mode ?: lastMode
    val modeLabel = tmuxModeWireLabel(shownMode)

    Column(
        modifier.fillMaxWidth().background(Tok.base).windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        AnimatedVisibility(
            visible = transientText != null,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) + expandVertically(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(150, easing = FastOutSlowInEasing)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing)),
        ) {
            transientText?.let { TmuxTransientSnackbar(it) }
        }

        AnimatedVisibility(
            visible = state.dialog != null && !capturing,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) + expandVertically(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(150, easing = FastOutSlowInEasing)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing)),
        ) {
            state.dialog?.let { d ->
                TmuxDialogCard(
                    repo = repo,
                    id = session.id,
                    dialog = d,
                    refusedSend = state.dialogRefusedSend,
                )
            }
        }

        PendingFilesStrip(repo.pendingFiles, onCancel = repo::removePendingFile, onRetry = repo::retryPendingFile)
        AttachTray(repo.pendingImages, repo::removePendingImage)

        if (capturing) {
            val barMode = repo.voiceBarMode.value
            when {
                voiceState is VoiceState.Refining -> VoiceTextPreview(AnnotatedString(voiceState.original))
                voiceState is VoiceState.Preview ->
                    VoiceTextPreview(voicePreviewText(voiceState.text, voiceState.ranges, voiceCorrectionMark()))
                repo.liveDictation.value && voiceState is VoiceState.Recording ->
                    LiveTranscriptField(repo.liveFinal.value, repo.livePartial.value)
                barMode != VoiceBarMode.LEGACY && repo.liveDictation.value && voiceState is VoiceState.Transcribing &&
                    (repo.liveFinal.value + repo.livePartial.value).isNotBlank() ->
                    VoiceTextPreview(liveTranscriptText(repo.liveFinal.value, repo.livePartial.value))
            }
            RecordingBar(
                elapsedMs = recElapsed,
                transcribing = voiceState is VoiceState.Transcribing,
                levels = repo.voiceLevels,
                onCancel = repo::cancelVoice,
                onDone = repo::stopVoice,
                uploading = voiceState is VoiceState.Transcribing && repo.voiceUploading.value,
                mode = barMode,
                onFinishEdit = repo::finishAndEditVoice,
                onFinishSend = repo::finishAndSendVoice,
                wait = when (voiceState) {
                    is VoiceState.Refining -> VoiceBarWait.Correcting(refinerDisplayName(voiceState.agent))
                    is VoiceState.Preview -> VoiceBarWait.Sending
                    else -> null
                },
            )
            return
        }

        val pillShape = RoundedCornerShape(16.dp)
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = Space.gutter, vertical = 8.dp)
                .clip(pillShape)
                .background(Tok.surface)
                .border(1.dp, Tok.hair, pillShape)
                .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
        ) {
            // ── Top: multiline prompt field ──
            Box(
                Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(horizontal = 2.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                LandPendingWrites(composer)
                BasicTextField(
                    state = composer.state,
                    textStyle = TextStyle(color = Tok.tx, fontSize = 15.sp, lineHeight = 21.sp),
                    cursorBrush = SolidColor(Tok.accent),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                    modifier = Modifier.fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .imagePasteReceiver(repo::attachImages),
                )
                if (composer.text.isEmpty()) {
                    Text(
                        stringResource(Res.string.chat_composer_placeholder),
                        color = Tok.muted,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // ── Bottom row: [📎] [Mode ▾]   [✦ Model · Effort ▾] [🎙] (↑) ──
            // Both chips get their intrinsic width whenever the pair fits. Only when it truly does not:
            // the mode label shortens first, then the effort suffix goes, then the mode drops to icon + tone.
            // The model name itself is never cut while there is free space.
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                // every 48 dp slot carries ~6 dp of empty touch margin per side around its 36 dp circle: the chip
                // pair may sit over that margin (drawn above it, so it wins the touch there) instead of wasting it
                horizontalArrangement = Arrangement.spacedBy((-6).dp),
            ) {
                AttachPaperclipButton(
                    active = repo.pendingImages.isNotEmpty() || repo.pendingFiles.isNotEmpty(),
                    onClick = { onOpenSheet(TmuxSheet.ACTIONS) },
                )
                val modeTone = when (shownMode) {
                    TMUX_MODE_BYPASS -> ChipTone.WARN
                    TMUX_MODE_PLAN, TMUX_MODE_AUTO -> ChipTone.ACCENT
                    else -> ChipTone.NEUTRAL
                }
                val fullLabel = modeLabel ?: stringResource(Res.string.tmux_mode)
                val shortLabel = tmuxModeShortLabel(shownMode) ?: fullLabel
                AdaptiveChipPair(
                    Modifier.weight(1f),
                    hasMode = shownMode != null,
                    mode = { form ->
                        PillSelectorChip(
                            label = when (form) { ModeForm.FULL -> fullLabel; ModeForm.SHORT -> shortLabel; ModeForm.ICON -> null },
                            a11yLabel = fullLabel,
                            icon = tmuxModeWireIcon(shownMode),
                            tone = modeTone,
                            showArrow = form == ModeForm.FULL,
                            onClick = { onOpenSheet(TmuxSheet.MODE) },
                        )
                    },
                    model = { showEffort ->
                        TmuxInlineModelEffortPicker(
                            repo = repo,
                            session = session,
                            state = state,
                            onToast = onToast,
                            showEffort = showEffort,
                        )
                    },
                )

                if (dev.ccpocket.app.platformCapabilities().voiceInput) {
                    ComposerMicButton(
                        retry = failed != null || voiceState is VoiceState.StillWaiting,
                        onClick = { if (failed != null || voiceState is VoiceState.StillWaiting) repo.retryVoice() else repo.startVoice() },
                    )
                }

                val canSend = (composer.text.isNotBlank() || hasReady || hasLanded) && !uploadsBusy && !compressing
                when {
                    state.busy -> RoundStopButton(onClick = { repo.sendTmux(session.id, key = "Escape") })
                    uploadsBusy || compressing -> Box(
                        Modifier.size(dev.ccpocket.app.ui.chat.composerSlotSize(34.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Tok.raised), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Tok.accent)
                        }
                    }
                    else -> RoundSendButton(
                        enabled = canSend,
                        onClick = {
                            val t = composer.text.trim()
                            if ((t.isNotBlank() || hasReady || hasLanded) && repo.sendPrompt(t)) {
                                composer.clear()
                                repo.clearDraft(draftKey)
                            }
                        },
                    )
                }
            }
        }
    }
}

internal enum class ModeForm { FULL, SHORT, ICON }

/**
 * The composer's mode chip + model chip in one slot. Tries, in order, the forms below and takes the first whose
 * measured intrinsic widths fit; the last (icon, no effort) lets the model text ellipsise as a final resort.
 * The mode chip sits left, the model chip right.
 */
@Composable
private fun AdaptiveChipPair(
    modifier: Modifier,
    hasMode: Boolean,
    mode: @Composable (ModeForm) -> Unit,
    model: @Composable (showEffort: Boolean) -> Unit,
) {
    val tries = listOf(
        ModeForm.FULL to true, ModeForm.SHORT to true, ModeForm.SHORT to false, ModeForm.ICON to true, ModeForm.ICON to false,
    )
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { constraints ->
        val maxW = constraints.maxWidth
        val gap = 2.dp.roundToPx()
        val loose = androidx.compose.ui.unit.Constraints(maxWidth = 2000.dp.roundToPx()) // finite: weight(fill=false) children ignore Infinity
        var pick = tries.last()
        var fits = false
        var modeProbeW = 0
        for ((i, t) in tries.withIndex()) {
            // probes: measured only (never placed) and hidden from semantics, so tests and TalkBack see one chip each
            val mw = if (hasMode) subcompose("pm$i") { Box(Modifier.clearAndSetSemantics {}) { mode(t.first) } }.maxOf { it.measure(loose).width } else 0
            val dw = subcompose("pd$i") { Box(Modifier.clearAndSetSemantics {}) { model(t.second) } }.maxOf { it.measure(loose).width }
            val need = mw + (if (mw > 0 && dw > 0) gap else 0) + dw
            pick = t; modeProbeW = mw
            if (need <= maxW) { fits = true; break }
        }
        val modeP = if (hasMode) subcompose("mode") { mode(pick.first) }.map { it.measure(loose) } else emptyList()
        val modeW = modeP.maxOfOrNull { it.width } ?: 0
        val modelC = if (fits) loose else androidx.compose.ui.unit.Constraints(maxWidth = (maxW - modeW - gap).coerceAtLeast(0))
        val modelP = subcompose("model") { model(pick.second) }.map { it.measure(modelC) }
        val h = maxOf(modeP.maxOfOrNull { it.height } ?: 0, modelP.maxOfOrNull { it.height } ?: 0)
        layout(maxW, h) {
            modeP.forEach { it.placeRelative(0, (h - it.height) / 2) }
            modelP.forEach { it.placeRelative(maxW - it.width, (h - it.height) / 2) }
        }
    }
}

private enum class ChipTone { NEUTRAL, ACCENT, WARN }

@Composable
private fun PillSelectorChip(
    label: String?,
    a11yLabel: String,
    icon: ImageVector?,
    tone: ChipTone,
    showArrow: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val targetBg = when (tone) {
        ChipTone.WARN -> Tok.warn.copy(alpha = 0.16f)
        ChipTone.ACCENT -> Tok.accent.copy(alpha = 0.14f)
        ChipTone.NEUTRAL -> Tok.raised
    }
    val targetFg = when (tone) {
        ChipTone.WARN -> Tok.warn
        ChipTone.ACCENT -> Tok.accent
        ChipTone.NEUTRAL -> Tok.tx2
    }
    val bg by animateColorAsState(targetBg, tween(180, easing = FastOutSlowInEasing), label = "chipBg")
    val fg by animateColorAsState(targetFg, tween(180, easing = FastOutSlowInEasing), label = "chipFg")
    Row(
        Modifier.height(28.dp).clip(shape).background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = a11yLabel }
            .then(if (label == null) Modifier.widthIn(min = 30.dp) else Modifier)
            .padding(start = if (icon != null) 8.dp else 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp))
        }
        if (label != null) Text(
            label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            
        )
        if (showArrow) Icon(
            Icons.Rounded.KeyboardArrowDown,
            null,
            tint = if (tone == ChipTone.NEUTRAL) Tok.muted else fg,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun TmuxTransientSnackbar(text: String) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(shape).background(Tok.raised).border(1.dp, Tok.hair, shape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Tok.tx, fontSize = 13.sp, style = tightCenter(13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Root-overlay host for all tmux modal bottom sheets (rendered inside ChatScreen's top-level Box). */
@Composable
fun TmuxSheetsHost(
    sheet: TmuxSheet,
    repo: PocketRepository,
    session: TmuxSession,
    state: TmuxLiveState,
    onSheetChange: (TmuxSheet) -> Unit,
    onPickPhoto: () -> Unit,
    onPickFile: () -> Unit,
) {
    val dismiss = { onSheetChange(TmuxSheet.NONE) }
    val modelName = formatTmuxModelOnly(session.agent, state.model, state.modelId, repo.tmuxModelRaw(session.id))
    val effortLabel = tmuxEffortLabel(state.effort)
    val modelValue = formatTmuxModelChip(modelName, effortLabel)
    val modeLabel = tmuxModeWireLabel(state.mode)

    when (sheet) {
        TmuxSheet.NONE -> {}
        TmuxSheet.ACTIONS -> TmuxActionsSheet(
            modelValue = modelValue,
            modeValue = modeLabel,
            onAttach = { onSheetChange(TmuxSheet.ATTACH) },
            onModel = { onSheetChange(TmuxSheet.MODEL) },
            onMode = { onSheetChange(TmuxSheet.MODE) },
            onCommands = { onSheetChange(TmuxSheet.COMMANDS) },
            onInterrupt = { repo.sendTmux(session.id, key = "C-c"); dismiss() },
            onDismiss = dismiss,
        )
        TmuxSheet.ATTACH -> TmuxAttachSheet(
            onPhoto = { dismiss(); onPickPhoto() },
            onFile = { dismiss(); onPickFile() },
            onDismiss = dismiss,
        )
        TmuxSheet.MODEL -> TmuxModelSheet(
            repo = repo,
            session = session,
            state = state,
            onOpenEffort = { onSheetChange(TmuxSheet.EFFORT) },
            onDismiss = dismiss,
        )
        TmuxSheet.EFFORT -> TmuxEffortSheet(
            repo = repo,
            session = session,
            state = state,
            onDismiss = dismiss,
        )
        TmuxSheet.MODE -> TmuxModeSheet(
            repo = repo,
            session = session,
            state = state,
            onDismiss = dismiss,
        )
        TmuxSheet.COMMANDS -> TmuxCommandsSheet(
            agent = session.agent,
            onRun = { cmd -> repo.sendTmux(session.id, text = cmd, enter = true); dismiss() },
            onDismiss = dismiss,
        )
    }
}

/** Real modal bottom sheet for the "+" composer button (no dialog nav keys here). */
@Composable
private fun TmuxActionsSheet(
    modelValue: String?,
    modeValue: String?,
    onAttach: () -> Unit,
    onModel: () -> Unit,
    onMode: () -> Unit,
    onCommands: () -> Unit,
    onInterrupt: () -> Unit,
    onDismiss: () -> Unit,
) {
    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            SheetActionRow(Icons.Rounded.Image, stringResource(Res.string.tmux_photo_or_file), null, chevron = true, onClick = onAttach)
            SheetActionRow(Icons.Rounded.AutoAwesome, stringResource(Res.string.tmux_model), modelValue, chevron = true, onClick = onModel)
            SheetActionRow(Icons.Outlined.Shield, stringResource(Res.string.tmux_mode), modeValue, chevron = true, onClick = onMode)
            SheetActionRow(Icons.Rounded.Terminal, stringResource(Res.string.tmux_commands), null, chevron = true, onClick = onCommands)
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).height(1.dp).background(Tok.hair))
            SheetActionRow(
                Icons.Rounded.StopCircle,
                stringResource(Res.string.tmux_interrupt),
                "Ctrl+C",
                danger = true,
                chevron = false,
                onClick = onInterrupt,
            )
        }
    }
}

@Composable
private fun TmuxAttachSheet(onPhoto: () -> Unit, onFile: () -> Unit, onDismiss: () -> Unit) {
    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text(
                stringResource(Res.string.tmux_photo_or_file),
                color = Tok.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            SheetActionRow(Icons.Rounded.Image, stringResource(Res.string.tmux_attach_photo), null, chevron = false, onClick = onPhoto)
            SheetActionRow(Icons.Rounded.Description, stringResource(Res.string.tmux_attach_file), null, chevron = false, onClick = onFile)
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    value: String?,
    danger: Boolean = false,
    chevron: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (danger) Tok.danger else Tok.tx2
    val textColor = if (danger) Tok.danger else Tok.tx
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            label, color = textColor, fontSize = 15.5.sp, fontWeight = FontWeight.Medium,
            style = tightCenter(15.5.sp), modifier = Modifier.weight(1f),
        )
        if (!value.isNullOrBlank()) {
            Text(
                value, color = if (danger) Tok.muted else Tok.tx2, fontSize = 13.sp,
                style = tightCenter(13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
        }
        if (chevron) {
            Icon(Icons.Rounded.ChevronRight, null, tint = Tok.muted, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Shared switch lifecycle helper for Model, Effort and Mode sheets:
 * tracks the chosen row's spinner while [PocketRepository.tmuxSwitching] is active,
 * closes the sheet on `TmuxStateReply(ok = true)`, and reveals the error inline on failure.
 */
@Composable
private fun rememberTmuxSwitchTracker(
    repo: PocketRepository,
    sessionId: String,
    onSuccess: () -> Unit,
): TmuxSwitchTracker {
    var pendingKey by remember(sessionId) { mutableStateOf<String?>(null) }
    var armedSeq by remember(sessionId) { mutableStateOf(-1) }
    var inlineError by remember(sessionId) { mutableStateOf<String?>(null) }
    val currentSeq = repo.tmuxSwitchSeq[sessionId] ?: 0
    val switching = repo.tmuxSwitching[sessionId] == true

    LaunchedEffect(currentSeq, pendingKey) {
        if (pendingKey != null && armedSeq >= 0 && currentSeq > armedSeq) {
            val reply = repo.tmuxSwitchResult[sessionId]
            pendingKey = null
            armedSeq = -1
            if (reply?.ok == true) {
                inlineError = null
                onSuccess()
            } else {
                inlineError = reply?.error?.takeIf { it.isNotBlank() } ?: "Switch failed"
            }
        }
    }

    return TmuxSwitchTracker(
        pendingKey = pendingKey,
        switching = switching || pendingKey != null,
        inlineError = inlineError,
        begin = { key, action ->
            if (!switching && pendingKey == null) {
                inlineError = null
                armedSeq = repo.tmuxSwitchSeq[sessionId] ?: 0
                pendingKey = key
                action()
            }
        },
    )
}

private class TmuxSwitchTracker(
    val pendingKey: String?,
    val switching: Boolean,
    val inlineError: String?,
    val begin: (key: String, action: () -> Unit) -> Unit,
)

@Composable
private fun SheetInlineError(error: String?) {
    AnimatedVisibility(
        visible = !error.isNullOrBlank(),
        enter = fadeIn(tween(160, easing = FastOutSlowInEasing)) + expandVertically(tween(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(140, easing = FastOutSlowInEasing)) + shrinkVertically(tween(160, easing = FastOutSlowInEasing)),
    ) {
        if (!error.isNullOrBlank()) {
            val shape = RoundedCornerShape(12.dp)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp)
                    .clip(shape)
                    .background(Tok.warn.copy(alpha = 0.14f))
                    .border(1.dp, Tok.warn.copy(alpha = 0.35f), shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Warning, null, tint = Tok.warn, modifier = Modifier.size(16.dp))
                Text(error, color = Tok.tx, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Claude-app-style "Select model" modal sheet:
 *  - Claude: Opus, Sonnet, Haiku (never paid-usage-credit models) with description & checkmark
 *  - Antigravity: grouped base models from daemon's `agy models` list with description & checkmark
 *  - Below the list: hairline + "Effort" row showing trailing current effort that opens [TmuxEffortSheet]
 *  - Inline spinner on chosen row while `tmuxSwitching`, auto-close on success, inline error on failure
 */
@Composable
private fun TmuxModelSheet(
    repo: PocketRepository,
    session: TmuxSession,
    state: TmuxLiveState,
    onOpenEffort: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isAgy = session.agent == "agy"
    if (isAgy) {
        LaunchedEffect(Unit) {
            if (repo.modelListFor(AgentKind.AGY) == null) repo.fetchModels(AgentKind.AGY)
        }
    }
    val tracker = rememberTmuxSwitchTracker(repo, session.id, onSuccess = onDismiss)
    val effortValue = tmuxEffortLabel(state.effort) ?: stringResource(Res.string.tmux_effort_default)

    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            Text(
                stringResource(Res.string.tmux_select_model),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 6.dp),
            )

            SheetInlineError(tracker.inlineError)

            if (!isAgy) {
                val activeAlias = claudeModelAlias(state.modelId ?: state.model ?: repo.tmuxModelRaw(session.id))
                val rows = remember(state.models, state.model) { claudeSheetModels(state.models, state.model) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    rows.forEach { name ->
                        val alias = claudeModelAlias(name) ?: return@forEach
                        SelectListRow(
                            title = name,
                            subtitle = stringResource(
                                when (alias) {
                                    "opus" -> Res.string.tmux_model_opus_desc
                                    "sonnet" -> Res.string.tmux_model_sonnet_desc
                                    else -> Res.string.tmux_model_haiku_desc
                                },
                            ),
                            icon = Icons.Rounded.AutoAwesome,
                            selected = activeAlias == alias,
                            loading = tracker.pendingKey == alias,
                            enabled = !tracker.switching,
                            onClick = { tracker.begin(alias) { repo.switchTmuxModel(session.id, name) } },
                        )
                    }
                }
            } else {
                val catalog = repo.modelListFor(AgentKind.AGY)
                val groups = remember(catalog) {
                    val caps = catalog?.modelCapabilities.orEmpty()
                    val pairs = if (caps.isNotEmpty()) {
                        caps.map { it.model to (it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.model) }
                    } else {
                        catalog?.models.orEmpty().map { it to it }
                    }
                    groupAgyModels(pairs)
                }
                when {
                    catalog == null -> Row(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Tok.accent)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(Res.string.tmux_models_loading), color = Tok.tx2, style = tightCenter(14.sp))
                    }
                    groups.isEmpty() -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(catalog.error ?: stringResource(Res.string.tmux_models_empty), color = Tok.tx2, fontSize = 13.5.sp)
                        Box(
                            Modifier.clip(RoundedCornerShape(10.dp)).background(Tok.surface)
                                .border(1.dp, Tok.hair, RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { repo.refreshModels(AgentKind.AGY) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Text(stringResource(Res.string.tmux_models_retry), color = Tok.tx, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    else -> Box(Modifier.fillMaxWidth().padding(top = 8.dp)) { Column(
                        Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        groups.forEach { group ->
                            val selected = agyGroupMatches(group, state.model)
                            val desc = group.efforts.takeIf { it.isNotEmpty() }
                                ?.mapNotNull { tmuxEffortLabel(it) }
                                ?.joinToString(" · ")
                            SelectListRow(
                                title = group.baseName,
                                subtitle = desc,
                                icon = Icons.Rounded.AutoAwesome,
                                selected = selected,
                                loading = tracker.pendingKey == group.wireModel,
                                enabled = !tracker.switching,
                                onClick = { tracker.begin(group.wireModel) { repo.switchTmuxModel(session.id, group.wireModel) } },
                            )
                        }
                    }
                        // a 24dp fade where the list runs under the Effort row, so a cut-off row reads as "more below"
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Tok.raised))),
                        )
                    }
                }
            }

            // ── Hairline + Effort row (opens small Effort sheet, exactly like Claude mobile) ──
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(1.dp).background(Tok.hair))
            val effortRowShape = RoundedCornerShape(Space.row)
            Row(
                Modifier.fillMaxWidth()
                    .clip(effortRowShape)
                    .background(Tok.surface)
                    .alpha(if (tracker.switching) 0.5f else 1f)
                    .clickable(enabled = !tracker.switching, role = Role.Button, onClick = onOpenEffort)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Tune, null, tint = Tok.tx2, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(Res.string.tmux_effort),
                    color = Tok.tx,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = tightCenter(15.sp),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    effortValue,
                    color = Tok.tx2,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    style = tightCenter(14.sp),
                )
                Icon(Icons.Rounded.ChevronRight, null, tint = Tok.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Small Effort sub-sheet opened from the Effort row in [TmuxModelSheet]. */
@Composable
private fun TmuxEffortSheet(
    repo: PocketRepository,
    session: TmuxSession,
    state: TmuxLiveState,
    onDismiss: () -> Unit,
) {
    val tracker = rememberTmuxSwitchTracker(repo, session.id, onSuccess = onDismiss)
    val agyGroups = remember(repo.modelListFor(AgentKind.AGY)) {
        val cat = repo.modelListFor(AgentKind.AGY)
        val caps = cat?.modelCapabilities.orEmpty()
        val pairs = if (caps.isNotEmpty()) {
            caps.map { it.model to (it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.model) }
        } else {
            cat?.models.orEmpty().map { it to it }
        }
        groupAgyModels(pairs)
    }
    val levels = remember(session.agent, state.model, agyGroups, state.effort) {
        supportedEffortsFor(session.agent, state.model, agyGroups, state.effort)
    }

    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            Text(
                stringResource(Res.string.tmux_effort),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            SheetInlineError(tracker.inlineError)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                levels.forEach { level ->
                    val label = tmuxEffortLabel(level) ?: formatTmuxEffortDisplay(level) ?: level
                    val desc = stringResource(tmuxEffortDescRes(level))
                    val selected = state.effort.equals(level, ignoreCase = true)
                    SelectListRow(
                        title = label,
                        subtitle = desc,
                        icon = Icons.Rounded.Tune,
                        selected = selected,
                        loading = tracker.pendingKey == level,
                        enabled = !tracker.switching,
                        onClick = { tracker.begin(level) { repo.switchTmuxEffort(session.id, level) } },
                    )
                }
            }
        }
    }
}

/**
 * Modal sheet listing `state.modes` with icon + one-line description + checkmark.
 * `bypass` renders in amber warning color (never red/pink) with its warning description.
 * Sends `SetTmuxMode`; shows inline spinner while switching, closes on success, shows error inline on failure.
 */
@Composable
private fun TmuxModeSheet(
    repo: PocketRepository,
    session: TmuxSession,
    state: TmuxLiveState,
    onDismiss: () -> Unit,
) {
    val tracker = rememberTmuxSwitchTracker(repo, session.id, onSuccess = onDismiss)
    val modes = remember(state.modes, session.agent, state.mode) {
        state.modes.ifEmpty { defaultModesFor(session.agent, state.mode) }
            // "auto" is only the safe classifier on Claude; Antigravity's is skip-permissions, so it is not offered
            .filter { it != TMUX_MODE_AUTO || tmuxOffersSafeAuto(session.agent) || it == state.mode }
    }

    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            Text(
                stringResource(Res.string.tmux_mode),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            SheetInlineError(tracker.inlineError)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                modes.forEach { modeId ->
                    val (titleRes, descRes) = tmuxModeWireCopy(modeId)
                    val isBypass = modeId == TMUX_MODE_BYPASS
                    SelectListRow(
                        title = stringResource(titleRes),
                        subtitle = stringResource(descRes),
                        icon = tmuxModeWireIcon(modeId),
                        warning = isBypass,
                        selected = state.mode == modeId,
                        loading = tracker.pendingKey == modeId,
                        enabled = !tracker.switching,
                        onClick = { tracker.begin(modeId) { repo.switchTmuxModeId(session.id, modeId) } },
                    )
                }
            }
        }
    }
}

/** Modal sheet listing safe human-initiated slash commands for the active agent. */
@Composable
private fun TmuxCommandsSheet(
    agent: String?,
    onRun: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val commands = if (agent == "agy") AGY_COMMANDS else CLAUDE_COMMANDS
    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
            Text(
                stringResource(Res.string.tmux_commands),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                commands.forEach { (cmd, descRes) ->
                    SelectListRow(
                        title = cmd,
                        subtitle = stringResource(descRes),
                        titleMono = true,
                        icon = Icons.Rounded.Terminal,
                        selected = false,
                        onClick = { onRun(cmd) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectListRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    icon: ImageVector? = null,
    warning: Boolean = false,
    loading: Boolean = false,
    enabled: Boolean = true,
    titleMono: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Space.row)
    val accentColor = if (warning) Tok.warn else Tok.accent
    val bg = when {
        selected -> accentColor.copy(alpha = 0.14f)
        warning -> Tok.warn.copy(alpha = 0.08f)
        else -> Tok.surface
    }
    val titleColor = when {
        warning -> Tok.warn
        selected -> Tok.accent
        else -> Tok.tx
    }
    val iconTint = when {
        warning -> Tok.warn
        selected -> Tok.accent
        else -> Tok.tx2
    }
    Row(
        Modifier.fillMaxWidth()
            .alpha(if (enabled || loading) 1f else 0.55f)
            .clip(shape)
            .background(bg)
            .then(
                if (warning) Modifier.border(1.dp, Tok.warn.copy(alpha = 0.28f), shape)
                else Modifier,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Space.cardPad, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = titleColor,
                fontSize = 15.sp,
                fontFamily = if (titleMono) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = if (warning) Tok.warn.copy(alpha = 0.85f) else Tok.tx2,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = accentColor,
            )
            selected -> Icon(Icons.Rounded.Check, null, tint = accentColor, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Dialog card shown above the composer when `state.dialog` is active (or when the daemon refused a send with
 * "agent is showing a dialog"). A parsed numbered dialog is the question plus one full-width tappable row per
 * option (the DAEMON moves the cursor and presses Enter, then re-reads the pane); keyboard-hint lines of the
 * terminal are never shown. Arrow/Enter keys exist only as the fallback for a dialog that could not be parsed.
 */
@Composable
fun TmuxDialogCard(
    repo: PocketRepository,
    id: String,
    dialog: ProtocolTmuxDialog,
    refusedSend: Boolean = false,
) {
    val shape = RoundedCornerShape(Space.card)
    val clean = remember(dialog) { cleanDialog(dialog) }
    val parsed = dialog.options.size >= 2
    val title = clean.title ?: stringResource(if (parsed) Res.string.tmux_dialog_choose else Res.string.tmux_asking)
    val tracker = rememberTmuxSwitchTracker(repo, id, onSuccess = {})

    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = 6.dp)
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .padding(Space.cardPad)
            .testTag("tmux-dialog-card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (refusedSend) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Space.row)).background(Tok.warn.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = Tok.warn, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(Res.string.tmux_dialog_refused_hint),
                        color = Tok.tx, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                }
            }
            Text(
                title,
                color = Tok.tx,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            clean.tag?.let { tag ->
                Row(
                    Modifier.clip(RoundedCornerShape(Space.row)).background(Tok.raised).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.Sell, null, tint = Tok.tx2, modifier = Modifier.size(14.dp))
                    Text(tag, color = Tok.tx2, fontSize = 13.sp, fontWeight = FontWeight.Medium, style = tightCenter(13.sp))
                }
            }
            clean.command?.let { cmd ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Space.row)).background(Tok.raised).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(Res.string.tmux_dialog_command), color = Tok.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(
                        cmd, color = Tok.tx, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace,
                        maxLines = 8, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            clean.body?.let { b ->
                Text(
                    b, color = Tok.tx2, fontSize = 13.sp, lineHeight = 18.sp,
                    maxLines = if (parsed) 6 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                )
            }
            if (parsed) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    clean.options.forEach { opt ->
                        DialogOptionRow(
                            option = opt,
                            loading = tracker.pendingKey == opt.index.toString(),
                            enabled = !tracker.switching,
                            onClick = { tracker.begin(opt.index.toString()) { repo.chooseTmuxOption(id, opt.index) } },
                        )
                    }
                }
                SheetInlineError(tracker.inlineError)
            }
        }
        if (parsed) {
            DialogCancelButton { repo.sendTmux(id, key = "Escape") }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogKeyButton("\u2191", Modifier.weight(1f)) { repo.sendTmux(id, key = "Up") }
                DialogKeyButton("\u2193", Modifier.weight(1f)) { repo.sendTmux(id, key = "Down") }
                DialogKeyButton(stringResource(Res.string.tmux_opt_yes), Modifier.weight(1.2f), primary = true) { repo.sendTmux(id, key = "Enter") }
                DialogKeyButton(stringResource(Res.string.cancel), Modifier.weight(1f)) { repo.sendTmux(id, key = "Escape") }
            }
        }
    }
}

/** The one dismiss control of a dialog: an outlined button as tall as an option row (never raw "Esc" text). */
@Composable
private fun DialogCancelButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(Space.row)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).border(1.dp, Tok.hair, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(Res.string.cancel), color = Tok.tx, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, style = tightCenter(14.5.sp))
    }
}

/** One option of a dialog card: full width, 48dp+ tall, short localized label; long-press reveals the CLI's full wording. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DialogOptionRow(
    option: CleanDialogOption,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Space.row)
    val hot = option.selected
    var showFull by remember(option.full) { mutableStateOf(false) }
    val label = when (option.kind) {
        DialogOptionKind.YES -> stringResource(Res.string.tmux_opt_yes)
        DialogOptionKind.NO -> stringResource(Res.string.tmux_opt_no)
        DialogOptionKind.ALWAYS_CHAT -> stringResource(Res.string.tmux_opt_always_chat)
        DialogOptionKind.ALWAYS -> stringResource(Res.string.tmux_opt_always)
        DialogOptionKind.OTHER -> option.text
    }
    val secondary = if (showFull) option.full else option.description
    Row(
        Modifier.fillMaxWidth()
            .alpha(if (enabled || loading) 1f else 0.55f)
            .clip(shape)
            .background(if (hot) Tok.accent.copy(alpha = 0.12f) else Tok.raised)
            .border(1.dp, if (hot) Tok.accent.copy(alpha = 0.5f) else Color.Transparent, shape)
            .combinedClickable(enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = { showFull = !showFull })
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "${option.index + 1}",
            color = if (hot) Tok.accent else Tok.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            style = tightCenter(13.sp),
            modifier = Modifier.width(14.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = Tok.tx, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
            secondary?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = Tok.tx2, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        when {
            loading -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Tok.accent)
            option.current -> Icon(Icons.Rounded.Check, null, tint = Tok.accent, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun DialogKeyButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    val bg = if (primary) Tok.accent.copy(alpha = 0.16f) else Tok.raised
    val border = if (primary) Tok.accent.copy(alpha = 0.45f) else Tok.hair
    val fg = if (primary) Tok.accent else Tok.tx
    Box(
        modifier.height(if (dev.ccpocket.app.ui.chat.composerTouchTargets()) 48.dp else 38.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
            style = tightCenter(13.sp),
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

private val CLAUDE_COMMANDS = listOf(
    "/compact" to Res.string.tmux_cmd_compact_desc,
    "/clear" to Res.string.tmux_cmd_clear_desc,
    "/status" to Res.string.tmux_cmd_status_desc,
    "/cost" to Res.string.tmux_cmd_cost_desc,
    "/context" to Res.string.tmux_cmd_context_desc,
    "/resume" to Res.string.tmux_cmd_resume_desc,
    "/help" to Res.string.tmux_cmd_help_desc,
)

// Human-initiated utility commands only (never autonomous runners like /goal, /schedule, /swarm, /teamwork).
private val AGY_COMMANDS = listOf(
    "/compact" to Res.string.tmux_cmd_compact_desc,
    "/clear" to Res.string.tmux_cmd_clear_desc,
    "/plan" to Res.string.tmux_cmd_plan_desc,
    "/status" to Res.string.tmux_cmd_status_desc,
    "/resume" to Res.string.tmux_cmd_resume_desc,
    "/help" to Res.string.tmux_cmd_help_desc,
)
