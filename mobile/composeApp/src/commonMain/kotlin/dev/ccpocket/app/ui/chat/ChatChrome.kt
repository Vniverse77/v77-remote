package dev.ccpocket.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.plan_status_approved
import dev.ccpocket.app.resources.plan_status_awaiting
import dev.ccpocket.app.resources.tmux_tool_running
import dev.ccpocket.app.resources.plan_status_rejected
import dev.ccpocket.app.resources.tool_process_unknown_one
import dev.ccpocket.app.resources.chat_copy_message
import dev.ccpocket.app.resources.chat_copy_message_done
import dev.ccpocket.app.resources.chat_copy_message_failed
import dev.ccpocket.app.resources.chat_tool_failed
import dev.ccpocket.app.resources.done
import dev.ccpocket.app.resources.new_session_title
import dev.ccpocket.app.resources.new_session_unavailable
import dev.ccpocket.app.resources.st_also_running
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.BackTarget
import dev.ccpocket.app.ui.CopyOutcome
import dev.ccpocket.app.ui.LocalWideLayout
import dev.ccpocket.app.ui.PulseDot
import dev.ccpocket.app.ui.rememberCopyOutcome
import dev.ccpocket.app.ui.session.Hairline
import dev.ccpocket.app.ui.session.StateMarkGlyph
import dev.ccpocket.app.ui.session.SurfaceState
import dev.ccpocket.app.ui.session.stateColor
import dev.ccpocket.app.ui.session.stateLabel
import org.jetbrains.compose.resources.stringResource

/** The one separator between header subtitle segments. */
const val CONTEXT_SEP = " · "

/** Test tag on the chat header breadcrumb row. */
const val CHAT_BREADCRUMB_TAG = "chat-header-breadcrumb"

/**
 * Clean single-row chat header: optional back button (hidden in two-pane wide mode),
 * breadcrumb `project / session title` (or plain title + subtitle when no project name is given),
 * and trailing actions (project menu, quick actions).
 */
@Composable
fun ChatHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    projectName: String? = null,
    showBack: Boolean = !LocalWideLayout.current,
    agentId: String? = null,
    routeChip: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                BackTarget(onBack)
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Column(
                Modifier.weight(1f).padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!projectName.isNullOrBlank()) {
                    Row(
                        Modifier.fillMaxWidth().testTag(CHAT_BREADCRUMB_TAG),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (agentId != null) dev.ccpocket.app.ui.AgentLogo(agentId, 18.dp) else ProjectInitialsBadge(projectName)
                        dev.ccpocket.app.ui.MiddleEllipsisText(
                            projectName,
                            style = tightCenter(13.5.sp).copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                            color = Tok.tx2,
                            // the project gets a bounded slot (middle-ellipsised) so the session title keeps the rest
                            modifier = Modifier.widthIn(max = if (LocalWideLayout.current) 220.dp else 104.dp),
                        )
                        Text(
                            "/",
                            color = Tok.muted,
                            fontSize = 13.5.sp,
                            style = tightCenter(13.5.sp),
                            maxLines = 1,
                        )
                        Text(
                            title,
                            color = Tok.tx,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = tightCenter(14.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                } else {
                    Text(
                        title,
                        color = Tok.tx,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!subtitle.isNullOrBlank() || routeChip != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                subtitle,
                                color = Tok.tx2,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        routeChip?.invoke()
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                trailing()
            }
        }
        Hairline()
    }
}

/**
 * The chat header's "+" (new-session-from-chat-v1): a new session from inside a chat.
 */
@Composable
fun NewSessionHeaderButton(available: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (available) Res.string.new_session_title else Res.string.new_session_unavailable)
    dev.ccpocket.app.ui.tmux.HeaderPill(onClick = onClick, description = label, modifier = modifier, disabled = !available) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = if (available) Tok.tx2 else Tok.muted, modifier = Modifier.size(20.dp))
    }
}

/**
 * The pinned state block.
 *
 * Approval/Answer lead; a genuinely streaming turn under them is demoted to a qualifying line, never the
 * headline — and streaming ALONE never reaches this block at all ([chatStateUi] pins nothing for it; the
 * composer note and Stop control own that fact). Deliberately actionless: an open approval already OWNS
 * the screen as a modal Secure Approval sheet and a question already docks its QuestionCard above the
 * composer, so a second "Review"/"Answer" control here would be a second path into a decision that must
 * have exactly one.
 */
@Composable
fun ChatStateBlock(ui: ChatStateUi, modifier: Modifier = Modifier) {
    val tint = stateColor(ui.tone)
    // #402: with no detail line to sit under (a question — its card carries the text), the qualifier rides
    // the label row, so the whole block is ONE row and the transcript keeps the rows it used to cost
    val inlineRunning = ui.alsoRunning && ui.detail == null
    Column(
        modifier.fillMaxWidth().background(Tok.surface)
            .padding(horizontal = Metric.gutter, vertical = Metric.gap),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (ui.state == SurfaceState.RUNNING) PulseDot(tint, size = 8.dp) else StateMarkGlyph(ui.mark, tint)
            // Tok.tx over the tone: the label has to clear contrast in both palettes, and the mark + the
            // block's own tinted rule already carry the colour half of the signal
            Text(
                stateLabel(ui.state), color = Tok.tx, fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold, style = tightCenter(15.sp), modifier = Modifier.weight(1f),
            )
            if (inlineRunning) AlsoRunning()
        }
        // the request's own title, verbatim — the sheet below still carries tool, payload and evidence
        ui.detail?.let { detail ->
            Text(
                detail, color = Tok.tx2, style = TypeRole.preview,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(start = 17.dp, top = 9.dp),
            )
        }
        if (ui.alsoRunning && !inlineRunning) AlsoRunning(Modifier.padding(start = 17.dp, top = 11.dp))
        Hairline(Modifier.padding(top = Metric.gap), color = tint.copy(alpha = 0.32f))
    }
}

/** The demoted qualifier — present only because a turn really is still producing tokens. */
@Composable
private fun AlsoRunning(modifier: Modifier = Modifier) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Metric.gapS),
    ) {
        PulseDot(Tok.ok, size = 7.dp)
        // TypeRole.caption's size and line box, centred in it: the text shares its row with the dot and,
        // inline, with the 15sp label
        Text(
            stringResource(Res.string.st_also_running), color = Tok.tx2,
            fontSize = 11.5.sp, lineHeight = 16.sp, style = tightCenter(11.5.sp),
        )
    }
}

/**
 * The quiet source label above an ordinary turn — the structure that tells User, Agent and Tool apart
 * without a permanent timeline rail or a card stack.
 */
@Composable
fun TurnSourceLabel(label: String, modifier: Modifier = Modifier, alignEnd: Boolean = false, color: Color = Tok.tx2) {
    Text(
        label.uppercase(), color = color, fontSize = 11.sp, lineHeight = 15.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 0.9.sp,
        modifier = modifier.then(if (alignEnd) Modifier.fillMaxWidth() else Modifier),
        textAlign = if (alignEnd) androidx.compose.ui.text.style.TextAlign.End else null,
    )
}

/** Chat Roles v1 source row. Callers align it to the trailing edge without forcing short bubbles wide. */
@Composable
fun UserTurnSourceLabel(label: String, modifier: Modifier = Modifier) {
    Text(
        label.uppercase(), color = Tok.userTurnLabel, fontSize = 11.sp, lineHeight = 15.sp,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 1.3.sp,
        textAlign = TextAlign.End, modifier = modifier,
    )
}

const val USER_TURN_CONTAINER_TAG = "user-turn-container"

/** Chat Roles v1 (#397): neutral raised surface and a closed hairline; Agent prose keeps the base.
 *  Shared by mobile and both desktop alignment preferences. Geometry and content behavior stay intact. */
@Composable
fun UserTurnContainer(
    modifier: Modifier = Modifier,
    radius: Dp = 12.dp,
    horizontalPadding: Dp = 12.dp,
    verticalPadding: Dp = 10.dp,
    /** Chat Rhythm v1 phone: the source row's copy target reaches above the container into the gap before the
     *  turn, so the phone draws the rounded fill and hairline WITHOUT clipping (the padding keeps content off
     *  the corners either way). Desktop keeps the clip. */
    clipContent: Boolean = true,
    topPadding: Dp = verticalPadding,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    // The source label and message body are separate children on mobile. Give each its own
    // vertical space; a Box would paint the first body row over the label.
    Column(
        modifier
            .testTag(USER_TURN_CONTAINER_TAG)
            .then(if (clipContent) Modifier.clip(shape) else Modifier)
            .background(Tok.userTurnBg, shape)
            .border(1.dp, Tok.userTurnBorder, shape)
            .padding(start = horizontalPadding, end = horizontalPadding, top = topPadding, bottom = verticalPadding),
    ) { content() }
}

/** Test handles for the Chat Rhythm v1 source row and its whole-turn copy target. */
/** Test handle on the right-aligned user bubble. */
const val USER_BUBBLE_TAG = "user-bubble"
const val TURN_SOURCE_ROW_TAG = "turn-source-row"
const val TURN_COPY_TAG = "turn-copy"
const val TURN_COPY_FOOTER_TAG = "turn-copy-footer"

/** The source row's visual height (Chat Rhythm v1). The body starts [TURN_SOURCE_BODY_GAP] below it. */
val TURN_SOURCE_ROW_HEIGHT = 28.dp
val TURN_SOURCE_BODY_GAP = 2.dp

/** The copy glyph's visual disc and the touch square around it. */
private val TurnCopySlot = 28.dp
private val TurnCopyTarget = 44.dp

/**
 * Chat Rhythm v1 source row: the turn's source label and — at its trailing end, for a USER turn — the one-tap copy
 * of the whole turn. An agent turn passes no [copyText]: its copy sits at the END of the reply ([TurnCopyFooter]),
 * where a reader who has just finished it decides what to do next.
 *
 * [copyText] is the turn's raw text (Markdown included) exactly as received so far; null when there is nothing to
 * copy. [user] switches to the user-turn grammar (mono, trailing-aligned label on the neutral container). Both
 * labels sit beside a geometric control, so they use [tightCenter] (AGENTS.md).
 */
@Composable
fun TurnSourceRow(
    label: String,
    copyText: String?,
    modifier: Modifier = Modifier,
    user: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = TURN_SOURCE_ROW_HEIGHT).testTag(TURN_SOURCE_ROW_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (user) {
            Text(
                label.uppercase(), color = Tok.userTurnLabel, fontSize = 11.sp, style = tightCenter(11.sp),
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 1.3.sp,
                textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                label.uppercase(), color = Tok.tx2, fontSize = 11.sp, style = tightCenter(11.sp),
                fontWeight = FontWeight.Medium, letterSpacing = 0.9.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        }
        if (copyText != null) {
            Spacer(Modifier.width(4.dp))
            TurnCopyButton(copyText)
        }
    }
}

/**
 * The agent reply's whole-turn copy, at the END of the reply: a 28dp row under the body whose trailing end holds
 * [TurnCopyButton]. Its 44dp square grows DOWN from the row's top edge — never up — so it stays [TURN_SOURCE_BODY_GAP]
 * clear of the reply's last line, where a long press has to start a text selection; the list leaves at least 16dp
 * under an agent reply for the part that reaches past the row (see the phone list's spacing and its bottom padding).
 *
 * Shown while the reply streams too: a tap copies everything received so far, so a step the agent took mid-turn
 * can be copied the moment it is on screen (the button reads [text] at tap time).
 */
@Composable
fun TurnCopyFooter(text: String, modifier: Modifier = Modifier, alignStart: Boolean = false) {
    Row(
        modifier.fillMaxWidth().padding(top = TURN_SOURCE_BODY_GAP).heightIn(min = TURN_SOURCE_ROW_HEIGHT)
            .testTag(TURN_COPY_FOOTER_TAG),
        horizontalArrangement = if (alignStart) Arrangement.Start else Arrangement.End,
        verticalAlignment = Alignment.Top,
    ) {
        TurnCopyButton(text, growDown = true, alignStart = alignStart)
    }
}

/**
 * The whole-turn copy: a 16dp glyph on a 28dp disc (shown only while pressed/hovered), resting in tx2.
 *
 * The TOUCH square is 44 × 44 but the row only budgets the 28dp disc. In a user turn's source row the square shares
 * the disc's bottom-trailing corner and grows UP and toward the label, never down or outward — so it ends on the
 * source row's bottom edge and cannot reach the body's first line 2dp below, where a long press has to start a text
 * selection, and it never leaves the text column (the list clips at its sides). Toward the label it only covers the
 * label's inert tail. The rows above a source row leave at least 16dp of gap for the part that rises out of it (see
 * the phone list's spacing and its top content padding), so it covers no other control either. Under an agent reply
 * ([growDown], [TurnCopyFooter]) the same square mirrors: top-trailing corner, growing DOWN, away from the reply.
 *
 * Feedback swaps the glyph in place (✓ in ok / ✕ in danger) — nothing appears beside it, so nothing moves. The ✓
 * is shown only when the clipboard write returned; a write that throws says it failed instead.
 */
@Composable
fun TurnCopyButton(text: String, modifier: Modifier = Modifier, growDown: Boolean = false, alignStart: Boolean = false) {
    // the click reads the text at TAP time: a streaming turn copies everything received so far
    val latest by rememberUpdatedState(text)
    val (outcome, copy) = rememberCopyOutcome()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val description = stringResource(
        when (outcome) {
            CopyOutcome.IDLE -> Res.string.chat_copy_message
            CopyOutcome.COPIED -> Res.string.chat_copy_message_done
            CopyOutcome.FAILED -> Res.string.chat_copy_message_failed
        },
    )
    Box(
        modifier.turnCopyTarget(growDown, alignStart)
            .testTag(TURN_COPY_TAG)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) { copy(latest) }
            .semantics {
                contentDescription = description
                if (outcome != CopyOutcome.IDLE) liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = if (growDown) (if (alignStart) Alignment.TopStart else Alignment.TopEnd) else Alignment.BottomEnd,
    ) {
        Box(
            Modifier.size(TurnCopySlot).clip(CircleShape).background(if (pressed || hovered) Tok.raised else Color.Transparent),
            // under a reply the glyph's ink starts at the text column's edge
            contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center,
        ) {
            Icon(
                when (outcome) {
                    CopyOutcome.IDLE -> Icons.Rounded.ContentCopy
                    CopyOutcome.COPIED -> Icons.Rounded.Check
                    CopyOutcome.FAILED -> Icons.Rounded.Close
                },
                contentDescription = null,
                tint = when (outcome) {
                    CopyOutcome.IDLE -> Tok.tx2
                    CopyOutcome.COPIED -> Tok.ok
                    CopyOutcome.FAILED -> Tok.danger
                },
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Reports the 28dp slot to the row but lays out (and hit-tests) a 44dp square sharing the slot's bottom-end corner
 *  — or, [growDown], its top-end corner. */
private fun Modifier.turnCopyTarget(growDown: Boolean, alignStart: Boolean = false) = layout { measurable, _ ->
    val slot = TurnCopySlot.roundToPx()
    val hit = TurnCopyTarget.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(hit, hit))
    layout(slot, slot) { placeable.placeRelative(if (alignStart) 0 else slot - hit, if (growDown) 0 else slot - hit) }
}

/**
 * A generic tool call: a hairline-bounded band, never a card.
 *
 * The tool token and the literal payload are shown as the daemon sent them — a wrapped long command is
 * strictly better than a short one that misrepresents what will run. [status] renders only when the
 * transcript actually carries an outcome; absence stays absence.
 */
@Composable
fun ToolTurnBand(
    tool: String,
    preview: String,
    status: Boolean?,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    previewSlot: (@Composable () -> Unit)? = null,
    /** Rendered INSIDE the band, under the payload (issue #332: the pictures the result returned).
     *  A slot rather than an images parameter so the band keeps knowing nothing about image decoding —
     *  and so it stays exactly as it was for the ~all tools that return only text. */
    footerSlot: (@Composable () -> Unit)? = null,
    /** false inside a process fold's card (Tool Process Live v1): the card's own hairlines and padding
     *  bound the member, so the band drops its rules and vertical padding. */
    framed: Boolean = true,
    /** With no [status]: the fold's verdict that this call's outcome will never arrive — said as "No result",
     *  the same words the fold's header counts it under. Never set for a call that may still be running. */
    unknownOutcome: Boolean = false,
    /** Replaces the Done/Failed marker (a plan's own approval states). */
    statusSlot: (@Composable () -> Unit)? = null,
    /** Tool result text shown when the band is expanded. */
    output: String? = null,
    /** false for the sole member of an opened fold: the fold's own header already names the tool, so the
     *  member shows only its outcome, its full payload and its output (no second "Bash <command>" header). */
    showToolChip: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        if (framed) Hairline()
        Column(
            Modifier.fillMaxWidth()
                .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
                .padding(vertical = if (framed) 11.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(Metric.gapS),
        ) {
            if (showToolChip || statusSlot != null || status != null || unknownOutcome) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showToolChip) Text(
                    tool, color = Tok.tx, style = TypeRole.captionMono.merge(tightCenter(TypeRole.captionMono.fontSize)).copy(letterSpacing = 0.sp), fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Tok.raised)
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                )
                Spacer(Modifier.weight(1f))
                if (statusSlot != null) statusSlot() else if (status != null) ToolStatus(status) else if (unknownOutcome) UnknownOutcome()
            }
            if (previewSlot != null) previewSlot()
            else if (preview.isNotBlank()) {
                // Preserve the transcript's compact scan rhythm: a production tool band owns an expand
                // toggle, so its literal payload wraps within a two-line preview and opens in full on tap.
                // A standalone band with no toggle must never hide unreachable content.
                val showFullPayload = expanded || onToggle == null
                Text(
                    dev.ccpocket.app.ui.toolInputDisplay(tool, preview, showFullPayload), color = Tok.tx2, style = TypeRole.bodyMono,
                    maxLines = if (showFullPayload) Int.MAX_VALUE else 1,
                    overflow = if (showFullPayload) TextOverflow.Clip else TextOverflow.Ellipsis,
                )
            }
            if (expanded && !output.isNullOrBlank()) {
                val outShape = RoundedCornerShape(8.dp)
                Text(
                    output.trimEnd(),
                    color = Tok.tx2,
                    style = TypeRole.bodyMono,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(outShape)
                        .background(Tok.base)
                        .border(1.dp, Tok.hair, outShape)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            footerSlot?.invoke()
        }
        if (framed) Hairline()
    }
}

/** A plan is not "Failed" when it was merely not approved: Awaiting approval / Approved / Rejected from the real outcome. */
@Composable
fun PlanStatus(ok: Boolean?) {
    val (label, tint) = when (ok) {
        true -> stringResource(Res.string.plan_status_approved) to Tok.ok
        false -> stringResource(Res.string.plan_status_rejected) to Tok.warn
        null -> stringResource(Res.string.plan_status_awaiting) to Tok.muted
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (ok) {
            null -> StateRing(tint)
            else -> StateMarkGlyph(dev.ccpocket.app.ui.session.StateMark.DOT, tint, 7.dp)
        }
        Text(
            label,
            color = Tok.tx2, fontSize = 13.sp, style = tightCenter(13.sp), fontWeight = FontWeight.Medium,
        )
    }
}

/** A call whose outcome has not arrived: a small spinner and "Running" (never the developer wording "Not returned"). */
@Composable
private fun UnknownOutcome() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Tok.muted)
        Text(
            stringResource(Res.string.tmux_tool_running),
            color = Tok.tx2, fontSize = 13.sp, style = tightCenter(13.sp), fontWeight = FontWeight.Medium,
        )
    }
}

/** Done / Failed from the transcript's real `ok`. Never a synthesized count or a green "probably fine". */
@Composable
private fun ToolStatus(ok: Boolean) {
    val tint = if (ok) Tok.ok else Tok.danger
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StateMarkGlyph(dev.ccpocket.app.ui.session.StateMark.DOT, tint, 7.dp)
        Text(
            stringResource(if (ok) Res.string.done else Res.string.chat_tool_failed),
            color = Tok.tx2, fontSize = 13.sp, style = tightCenter(13.sp), fontWeight = FontWeight.Medium,
        )
    }
}
