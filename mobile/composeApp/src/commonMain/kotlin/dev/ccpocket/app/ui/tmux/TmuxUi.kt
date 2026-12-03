package dev.ccpocket.app.ui.tmux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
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
import dev.ccpocket.app.ui.liveTranscriptText
import dev.ccpocket.app.ui.refinerDisplayName
import dev.ccpocket.app.ui.voiceCorrectionMark
import dev.ccpocket.app.ui.voicePreviewText
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Which modal bottom sheet is currently open in a tmux-bound chat. */
enum class TmuxSheet { NONE, ACTIONS, ATTACH, MODEL, MODE, COMMANDS }

/** The agent terminals (claude-rc, agy-rc) at the top of the project list. Nothing when the daemon has none. */
@Composable
fun TmuxSection(repo: PocketRepository) {
    val items = repo.tmuxSessions.toList()
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.tmux_section), color = Tok.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
        )
        items.forEach { s ->
            TmuxRow(s) { repo.openTmux(s) }
            if (repo.tmuxUnresolved.value == s.id) {
                Text(stringResource(Res.string.tmux_unresolved), color = Tok.tx2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

@Composable
private fun TmuxRow(s: TmuxSession, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tok.surface)
            .clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.Terminal, null, tint = Tok.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(s.label, color = Tok.tx, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(
                "tmux -L ${s.socket}" + (s.cwd?.let { " · " + it.substringAfterLast('/') } ?: ""),
                color = Tok.tx2, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
        }
        Box(Modifier.size(8.dp).clip(CircleShape).background(Tok.ok))
    }
}

/**
 * The pane's parsed state, polled every 1.5 s while the chat is open. Wrapped in [derivedStateOf] so raw
 * terminal redraws whose parsed (busy, mode, model, effort, dialog) did not change never recompose ChatScreen.
 */
@Composable
fun rememberTmuxPane(repo: PocketRepository, id: String, agent: String?): State<TmuxPaneState> {
    LaunchedEffect(id) { while (true) { repo.readTmux(id, 40); delay(1_500) } }
    return remember(id, agent) {
        derivedStateOf { TmuxPaneState.parse(repo.tmuxScreens[id]?.text, agent) }
    }
}

/** Chat header trailing controls of an agent terminal: a subtle spinner while busy and a ⋮ menu. */
@Composable
fun TmuxHeaderActions(repo: PocketRepository, id: String, busy: Boolean, onDetails: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Tok.accent)
    Box {
        Box(Modifier.size(Metric.touch).clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreVert, stringResource(Res.string.tmux_more), tint = Tok.tx2, modifier = Modifier.size(22.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(Res.string.tmux_refresh)) }, onClick = { open = false; repo.refreshTmux(); repo.readTmux(id, 40) })
            DropdownMenuItem(text = { Text(stringResource(Res.string.tmux_details)) }, onClick = { open = false; onDetails() })
        }
    }
}

/** Short localized label of a parsed [TmuxMode]. */
@Composable
fun tmuxModeLabel(mode: TmuxMode?): String? = when (mode) {
    TmuxMode.MANUAL -> stringResource(Res.string.tmux_mode_manual)
    TmuxMode.DEFAULT -> stringResource(Res.string.tmux_mode_default)
    TmuxMode.ACCEPT_EDITS -> stringResource(Res.string.tmux_mode_accept_edits)
    TmuxMode.PLAN -> stringResource(Res.string.tmux_mode_plan)
    TmuxMode.AUTO -> stringResource(Res.string.tmux_mode_auto)
    TmuxMode.BYPASS -> stringResource(Res.string.tmux_mode_bypass)
    null -> null
}

/**
 * Claude-style rounded-pill composer for tmux-bound RC chats:
 *  - Left 40dp circular "+" (opens [TmuxActionsSheet])
 *  - Multiline text field ("Reply…") with rich-content image paste receiver and scroll-on-focus
 *  - Mic button (dictation)
 *  - Send button that morphs into a square Stop button while the agent is busy (Stop = Escape)
 *  - Compact Model and Mode chips inside the bottom of the pill (tap opens their modal sheets)
 *  - Zero stray borders, zero black gaps, transient snackbar for voice permission / errors (never sticky)
 */
@Composable
fun TmuxComposer(
    repo: PocketRepository,
    session: TmuxSession,
    pane: TmuxPaneState,
    composer: ComposerState,
    focusRequester: FocusRequester,
    draftKey: String,
    onFocused: () -> Unit,
    onOpenSheet: (TmuxSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val voiceState = repo.voice.value
    val failed = voiceState as? VoiceState.Failed
    val capturing = voiceState is VoiceState.Recording || voiceState is VoiceState.Transcribing ||
        voiceState is VoiceState.Refining || voiceState is VoiceState.Preview
    var recElapsed by remember { mutableStateOf(0L) }
    if (voiceState is VoiceState.Recording) recElapsed = voiceState.elapsedMs

    // Never leave a sticky red banner in tmux RC chats: auto-dismiss transient voice errors after 3.5 s.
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
    val modelLabel = formatTmuxModelName(session.agent, repo.tmuxModelRaw(session.id), pane.model, pane.effort)
    val modeLabel = tmuxModeLabel(pane.normalizedMode)

    Column(
        modifier.fillMaxWidth().background(Tok.base).windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (transientText != null) {
            TmuxTransientSnackbar(transientText)
        }
        pane.dialog?.let { d ->
            if (!capturing) TmuxDialogCard(repo, session.id, d)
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

        val pillShape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(pillShape)
                .background(Tok.surface)
                .border(1.dp, Tok.hair, pillShape)
                .padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
        ) {
            // ── Primary input row: [+] [Reply… multiline field] [Mic] [Send / Stop] ──
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val actionsDesc = stringResource(Res.string.tmux_actions)
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Tok.raised)
                        .clickable { onOpenSheet(TmuxSheet.ACTIONS) }
                        .semantics { contentDescription = actionsDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Add, null, tint = Tok.tx, modifier = Modifier.size(22.dp))
                }

                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    LandPendingWrites(composer)
                    BasicTextField(
                        state = composer.state,
                        textStyle = TextStyle(color = Tok.tx, fontSize = 15.sp, lineHeight = 21.sp),
                        cursorBrush = SolidColor(Tok.accent),
                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                        modifier = Modifier.fillMaxWidth()
                            .padding(vertical = 9.dp)
                            .focusRequester(focusRequester)
                            .onFocusChanged { if (it.isFocused) onFocused() }
                            .imagePasteReceiver(repo::attachImages),
                    )
                    if (composer.text.isEmpty()) {
                        Text(
                            stringResource(Res.string.tmux_reply_hint),
                            color = Tok.muted,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val voiceDesc = stringResource(Res.string.tmux_voice_input)
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .clickable { repo.startVoice() }
                        .semantics { contentDescription = voiceDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MicIcon, null, tint = Tok.tx2, modifier = Modifier.size(20.dp))
                }

                val canSend = (composer.text.isNotBlank() || hasReady || hasLanded) && !uploadsBusy && !compressing
                val stopDesc = stringResource(Res.string.stop)
                val sendDesc = stringResource(Res.string.send)
                when {
                    pane.busy -> {
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(Tok.tx)
                                .clickable { repo.sendTmux(session.id, key = "Escape") }
                                .semantics { contentDescription = stopDesc },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(2.5.dp)).background(Tok.base))
                        }
                    }
                    uploadsBusy || compressing -> {
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(Tok.raised),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Tok.accent)
                        }
                    }
                    else -> {
                        Box(
                            Modifier.size(38.dp).clip(CircleShape)
                                .background(if (canSend) Tok.accent else Tok.raised)
                                .clickable(enabled = canSend) {
                                    val t = composer.text.trim()
                                    if ((t.isNotBlank() || hasReady || hasLanded) && repo.sendPrompt(t)) {
                                        composer.clear()
                                        repo.clearDraft(draftKey)
                                    }
                                }
                                .semantics { contentDescription = sendDesc },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                SendArrowIcon, null,
                                tint = if (canSend) Tok.base else Tok.muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            // ── Compact chip row inside the pill: Model · Mode ──
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillSelectorChip(
                    label = modelLabel ?: stringResource(Res.string.tmux_model),
                    highlighted = false,
                    onClick = { onOpenSheet(TmuxSheet.MODEL) },
                )
                PillSelectorChip(
                    label = modeLabel ?: stringResource(Res.string.tmux_mode),
                    highlighted = pane.normalizedMode == TmuxMode.PLAN || pane.normalizedMode == TmuxMode.AUTO,
                    onClick = { onOpenSheet(TmuxSheet.MODE) },
                )
            }
        }
    }
}

@Composable
private fun PillSelectorChip(label: String, highlighted: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val bg = if (highlighted) Tok.accent.copy(alpha = 0.14f) else Tok.raised
    val fg = if (highlighted) Tok.accent else Tok.tx2
    Row(
        Modifier.height(28.dp).clip(shape).background(bg)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp),
        )
        Icon(Icons.Rounded.KeyboardArrowDown, null, tint = if (highlighted) Tok.accent else Tok.muted, modifier = Modifier.size(15.dp))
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
    pane: TmuxPaneState,
    onSheetChange: (TmuxSheet) -> Unit,
    onPickPhoto: () -> Unit,
    onPickFile: () -> Unit,
) {
    val dismiss = { onSheetChange(TmuxSheet.NONE) }
    val modelLabel = formatTmuxModelName(session.agent, repo.tmuxModelRaw(session.id), pane.model, pane.effort)
    val modeLabel = tmuxModeLabel(pane.normalizedMode)
    when (sheet) {
        TmuxSheet.NONE -> {}
        TmuxSheet.ACTIONS -> TmuxActionsSheet(
            modelValue = modelLabel,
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
            pane = pane,
            onDismiss = dismiss,
        )
        TmuxSheet.MODE -> TmuxModeSheet(
            agent = session.agent,
            current = pane.normalizedMode,
            onSelect = { target -> repo.switchTmuxMode(session.id, session.agent, target); dismiss() },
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
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = textColor, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, style = tightCenter(15.5.sp), modifier = Modifier.weight(1f))
        if (!value.isNullOrBlank()) {
            Text(
                value, color = if (danger) Tok.muted else Tok.tx2, fontSize = 13.sp,
                style = tightCenter(13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp),
            )
        }
        if (chevron) {
            Icon(Icons.Rounded.ChevronRight, null, tint = Tok.muted, modifier = Modifier.size(20.dp))
        }
    }
}

/** Claude-style "Select model" modal sheet: included Opus/Sonnet/Haiku (+ Effort) for Claude RC; `agy models` for Antigravity RC. */
@Composable
private fun TmuxModelSheet(
    repo: PocketRepository,
    session: TmuxSession,
    pane: TmuxPaneState,
    onDismiss: () -> Unit,
) {
    val isAgy = session.agent == "agy"
    if (isAgy) {
        LaunchedEffect(Unit) {
            if (repo.modelListFor(AgentKind.AGY) == null) repo.fetchModels(AgentKind.AGY)
        }
    }
    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Text(
                stringResource(Res.string.tmux_select_model),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            if (!isAgy) {
                val activeAlias = claudeModelAlias(repo.tmuxModelRaw(session.id))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    SelectListRow(
                        title = "Opus",
                        subtitle = stringResource(Res.string.tmux_model_opus_desc),
                        selected = activeAlias == "opus",
                        onClick = { repo.switchTmuxModel(session.id, "opus"); onDismiss() },
                    )
                    SelectListRow(
                        title = "Sonnet",
                        subtitle = stringResource(Res.string.tmux_model_sonnet_desc),
                        selected = activeAlias == "sonnet",
                        onClick = { repo.switchTmuxModel(session.id, "sonnet"); onDismiss() },
                    )
                    SelectListRow(
                        title = "Haiku",
                        subtitle = stringResource(Res.string.tmux_model_haiku_desc),
                        selected = activeAlias == "haiku",
                        onClick = { repo.switchTmuxModel(session.id, "haiku"); onDismiss() },
                    )
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(1.dp).background(Tok.hair))
                Text(
                    stringResource(Res.string.tmux_effort),
                    color = Tok.tx2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
                val efforts = listOf(
                    "low" to Res.string.tmux_effort_low,
                    "medium" to Res.string.tmux_effort_medium,
                    "high" to Res.string.tmux_effort_high,
                    "max" to Res.string.tmux_effort_max,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    efforts.forEach { (level, labelRes) ->
                        val active = pane.effort.equals(level, ignoreCase = true)
                        val chipShape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier.weight(1f).height(38.dp).clip(chipShape)
                                .background(if (active) Tok.accent.copy(alpha = 0.16f) else Tok.surface)
                                .border(1.dp, if (active) Tok.accent else Tok.hair, chipShape)
                                .clickable { repo.switchTmuxEffort(session.id, level); onDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(labelRes),
                                color = if (active) Tok.accent else Tok.tx,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                style = tightCenter(13.sp),
                            )
                        }
                    }
                }
            } else {
                val catalog = repo.modelListFor(AgentKind.AGY)
                val entries = remember(catalog) {
                    val caps = catalog?.modelCapabilities.orEmpty()
                    if (caps.isNotEmpty()) {
                        caps.map { it.model to (it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.model) }
                    } else {
                        catalog?.models.orEmpty().map { it to it }
                    }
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
                    entries.isEmpty() -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(catalog.error ?: stringResource(Res.string.tmux_models_empty), color = Tok.tx2, fontSize = 13.5.sp)
                        Box(
                            Modifier.clip(RoundedCornerShape(10.dp)).background(Tok.surface)
                                .border(1.dp, Tok.hair, RoundedCornerShape(10.dp))
                                .clickable { repo.refreshModels(AgentKind.AGY) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Text(stringResource(Res.string.tmux_models_retry), color = Tok.tx, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    else -> Column(
                        Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        entries.forEach { (id, name) ->
                            val selected = agyModelMatches(id, name, pane.model, pane.effort)
                            SelectListRow(
                                title = name,
                                subtitle = if (name != id) id else null,
                                subtitleMono = true,
                                selected = selected,
                                onClick = { repo.switchTmuxModel(session.id, id); onDismiss() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Modal sheet listing the execution modes for this agent with checkmark on the current mode. */
@Composable
private fun TmuxModeSheet(
    agent: String?,
    current: TmuxMode?,
    onSelect: (TmuxMode) -> Unit,
    onDismiss: () -> Unit,
) {
    PocketSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Text(
                stringResource(Res.string.tmux_mode),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                modesForAgent(agent).forEach { m ->
                    val (titleRes, descRes) = modeCopy(m)
                    SelectListRow(
                        title = stringResource(titleRes),
                        subtitle = stringResource(descRes),
                        selected = current == m,
                        onClick = { onSelect(m) },
                    )
                }
            }
        }
    }
}

private fun modeCopy(m: TmuxMode): Pair<StringResource, StringResource> = when (m) {
    TmuxMode.MANUAL -> Res.string.tmux_mode_manual to Res.string.tmux_mode_manual_desc
    TmuxMode.DEFAULT -> Res.string.tmux_mode_default to Res.string.tmux_mode_default_desc
    TmuxMode.ACCEPT_EDITS -> Res.string.tmux_mode_accept_edits to Res.string.tmux_mode_accept_edits_desc
    TmuxMode.PLAN -> Res.string.tmux_mode_plan to Res.string.tmux_mode_plan_desc
    TmuxMode.AUTO -> Res.string.tmux_mode_auto to Res.string.tmux_mode_auto_desc
    TmuxMode.BYPASS -> Res.string.tmux_mode_bypass to Res.string.tmux_mode_auto_desc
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
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Text(
                stringResource(Res.string.tmux_commands),
                color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                commands.forEach { (cmd, descRes) ->
                    SelectListRow(
                        title = cmd,
                        subtitle = stringResource(descRes),
                        titleMono = true,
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
    titleMono: Boolean = false,
    subtitleMono: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) Tok.accent.copy(alpha = 0.12f) else Tok.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = if (selected) Tok.accent else Tok.tx,
                fontSize = 15.sp,
                fontFamily = if (titleMono) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = Tok.tx2,
                    fontSize = 12.5.sp,
                    fontFamily = if (subtitleMono) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = Tok.accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun NavKeys(repo: PocketRepository, id: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("↑" to "Up", "↓" to "Down", "Enter" to "Enter", "Esc" to "Escape").forEach { (l, k) ->
            KeyChip(l) { repo.sendTmux(id, key = k) }
        }
    }
}

/** "The agent is asking something": the dialog's question with its options as buttons, plus dialog nav keys. */
@Composable
fun TmuxDialogCard(repo: PocketRepository, id: String, dialog: TmuxDialog) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
            .background(Tok.surface).border(1.dp, Tok.accent, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.tmux_asking), color = Tok.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (dialog.text.isNotBlank()) Text(dialog.text, color = Tok.tx2, fontSize = 13.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
        dialog.options.forEach { o ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(RoundedCornerShape(12.dp)).background(Tok.raised)
                    .clickable { repo.sendTmux(id, text = o.key) }.padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(o.label, color = Tok.tx, fontSize = 14.sp) }
        }
        NavKeys(repo, id)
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

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(Tok.raised)
            .border(1.dp, Tok.hair, RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Tok.tx, fontSize = 13.sp, style = tightCenter(13.sp)) }
}
