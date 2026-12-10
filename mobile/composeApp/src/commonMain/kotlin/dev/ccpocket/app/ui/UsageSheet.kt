package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.localClock
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.header_usage_details
import dev.ccpocket.app.resources.header_usage_percent
import dev.ccpocket.app.resources.usage_card_all_models
import dev.ccpocket.app.resources.usage_card_context
import dev.ccpocket.app.resources.usage_card_session
import dev.ccpocket.app.resources.usage_close
import dev.ccpocket.app.resources.usage_pace
import dev.ccpocket.app.resources.usage_refresh
import dev.ccpocket.app.resources.usage_resets_at
import dev.ccpocket.app.resources.usage_resets_on
import dev.ccpocket.app.resources.usage_section_context
import dev.ccpocket.app.resources.usage_section_plan
import dev.ccpocket.app.resources.usage_section_weekly
import dev.ccpocket.app.resources.usage_sheet_title
import dev.ccpocket.app.resources.usage_tokens_of
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.protocol.ClaudeQuota
import dev.ccpocket.protocol.ClaudeQuotaLimit
import org.jetbrains.compose.resources.stringResource

// ===========================================================================
//  Usage sheet — what the chat header's ring opens. Context window on top, then the plan windows the
//  agent's CLI reports (5-hour session, weekly). A section with no real data is not drawn at all.
// ===========================================================================

private const val SESSION_WINDOW_MS = 5L * 60 * 60 * 1000
private const val WEEK_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

/** Everything the sheet draws, already reduced to what is real. Pure data so tests need no repository. */
data class UsageSheetData(
    val ctxUsed: Long?,
    val ctxWindow: Long?,
    val session: ClaudeQuotaLimit?,
    /** The account-wide weekly row first, then per-model rows. */
    val weekly: List<ClaudeQuotaLimit>,
    val now: Long,
) {
    val ctxPercent: Int? get() = if (ctxUsed != null && ctxWindow != null && ctxWindow > 0) ((ctxUsed * 100) / ctxWindow).toInt().coerceIn(0, 100) else null
    val hasPlan: Boolean get() = session != null || weekly.isNotEmpty()
}

/** Reduce a daemon reading to the sheet's rows. A null/failed reading yields no plan rows (sections hidden). */
fun usageSheetData(quota: ClaudeQuota?, ctxUsed: Long?, ctxWindow: Long?, now: Long): UsageSheetData {
    val rows = quotaRows(quota)
    val session = sessionWindow(rows)
    val weekly = rows.filter { isWeeklyWindow(it) }.sortedBy { if (it.modelDisplayName == null) 0 else 1 }
    return UsageSheetData(ctxUsed, ctxWindow, session, weekly, now)
}

/** "At this pace you run out at [runOutAt], before the window resets at [resetsAt]". */
data class PaceWarning(val runOutAt: Long, val resetsAt: Long, val weekly: Boolean)

/**
 * Linear projection from REAL numbers only: percent consumed so far over the time elapsed in the window.
 * No warning unless there is a reset time, enough of the window has passed to extrapolate (>= 10%), some
 * allowance is used, and the projected 100% lands before the reset. Account-wide windows only; the
 * earliest run-out wins.
 */
fun usagePace(data: UsageSheetData): PaceWarning? {
    val candidates = buildList {
        data.session?.takeIf { it.modelDisplayName == null }?.let { add(Triple(it, SESSION_WINDOW_MS, false)) }
        data.weekly.firstOrNull { it.modelDisplayName == null }?.let { add(Triple(it, WEEK_WINDOW_MS, true)) }
    }
    return candidates.mapNotNull { (l, windowMs, weekly) ->
        val reset = l.resetsAt ?: return@mapNotNull null
        val left = reset - data.now
        if (left <= 0 || left > windowMs || l.percent !in 1..99) return@mapNotNull null
        val elapsed = windowMs - left
        if (elapsed < windowMs / 10) return@mapNotNull null
        val runOut = data.now + ((100 - l.percent).toDouble() / l.percent * elapsed).toLong()
        if (runOut < reset) PaceWarning(runOut, reset, weekly) else null
    }.minByOrNull { it.runOutAt }
}

/** Token count with one decimal below 1M the way the official panel prints it: 179.6k, 400k, 1M. */
internal fun usageTokens(n: Long): String = when {
    n >= 1_000_000 -> trimZero((n / 100_000) / 10.0, "M")
    n >= 1_000 -> trimZero((n / 100) / 10.0, "k")
    else -> n.toString()
}

private fun trimZero(v: Double, unit: String): String =
    if (v == v.toLong().toDouble()) "${v.toLong()}$unit" else "$v$unit"

/** "23:49" when [ms] is today, otherwise "Tue 02:59" (weekday localized). */
@Composable
internal fun usageClock(ms: Long, now: Long): String {
    val r = localClock(ms)
    val n = localClock(now)
    val hhmm = r.hour.toString().padStart(2, '0') + ":" + r.minute.toString().padStart(2, '0')
    val same = r.year == n.year && r.monthOfYear == n.monthOfYear && r.dayOfMonth == n.dayOfMonth
    return if (same) hhmm else "${quotaWeekday(r.isoDayOfWeek)} $hhmm"
}

@Composable
private fun resetsLine(resetsAt: Long?, now: Long): String? {
    if (resetsAt == null || resetsAt <= now) return null
    val same = localClock(resetsAt).let { r -> localClock(now).let { n -> r.year == n.year && r.monthOfYear == n.monthOfYear && r.dayOfMonth == n.dayOfMonth } }
    val clock = usageClock(resetsAt, now)
    return stringResource(if (same) Res.string.usage_resets_at else Res.string.usage_resets_on, clock)
}

/** The sheet body: header row, sections, cards. Used by both the phone sheet and the wide dialog. */
@Composable
fun UsageSheetContent(
    data: UsageSheetData,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onDetails: (() -> Unit)? = null,
) {
    val pace = usagePace(data)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.usage_sheet_title), color = Tok.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                style = tightCenter(18.sp), modifier = Modifier.weight(1f), maxLines = 1,
            )
            UsageIconButton(Icons.Rounded.Refresh, stringResource(Res.string.usage_refresh), onRefresh)
            UsageIconButton(Icons.Rounded.Close, stringResource(Res.string.usage_close), onClose)
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val pct = data.ctxPercent
            if (data.ctxUsed != null) {
                SectionTitle(stringResource(Res.string.usage_section_context))
                UsageCard(
                    title = stringResource(Res.string.usage_card_context),
                    percent = pct,
                    fraction = pct?.let { it / 100f },
                    footer = if (data.ctxWindow != null && data.ctxWindow > 0)
                        stringResource(Res.string.usage_tokens_of, usageTokens(data.ctxUsed), usageTokens(data.ctxWindow))
                    else usageTokens(data.ctxUsed),
                    tag = "usage-card-context",
                )
            }
            if (data.session != null) {
                SectionTitle(stringResource(Res.string.usage_section_plan))
                UsageCard(
                    title = stringResource(Res.string.usage_card_session),
                    percent = data.session.percent.coerceIn(0, 100),
                    fraction = data.session.percent.coerceIn(0, 100) / 100f,
                    footer = resetsLine(data.session.resetsAt, data.now),
                    tag = "usage-card-session",
                )
                if (pace != null && !pace.weekly) PaceLine(pace, data.now)
            }
            if (data.weekly.isNotEmpty()) {
                SectionTitle(stringResource(Res.string.usage_section_weekly))
                for (w in data.weekly) {
                    UsageCard(
                        title = w.modelDisplayName ?: stringResource(Res.string.usage_card_all_models),
                        percent = w.percent.coerceIn(0, 100),
                        fraction = w.percent.coerceIn(0, 100) / 100f,
                        footer = resetsLine(w.resetsAt, data.now),
                        tag = "usage-card-weekly",
                    )
                    if (pace != null && pace.weekly && w.modelDisplayName == null) PaceLine(pace, data.now)
                }
            }
            if (onDetails != null) Text(
                stringResource(Res.string.header_usage_details), color = Tok.tx2, fontSize = 13.5.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onDetails).padding(horizontal = 2.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun PaceLine(p: PaceWarning, now: Long) {
    Text(
        stringResource(Res.string.usage_pace, usageClock(p.runOutAt, now), usageClock(p.resetsAt, now)),
        color = Tok.warn, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 2.dp),
    )
}

@Composable
private fun UsageIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(Metric.touch).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Tok.tx2, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), color = Tok.muted, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 0.8.sp, modifier = Modifier.padding(start = 2.dp, top = 12.dp))
}

@Composable
private fun UsageCard(title: String, percent: Int?, fraction: Float?, footer: String?, tag: String) {
    val shape = RoundedCornerShape(12.dp)
    val warn = (percent ?: 0) >= QUOTA_WARN_PCT
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Tok.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { contentDescription = tag },
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(title, color = Tok.tx2, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
            if (percent != null) Text(
                stringResource(Res.string.header_usage_percent, percent),
                color = if (warn) Tok.warn else Tok.tx, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            )
        }
        UsageBar(fraction ?: 0f, if (warn) Tok.warn else Tok.accent)
        if (footer != null) Text(footer, color = Tok.muted, fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
}

@Composable
private fun UsageBar(fraction: Float, fill: Color) {
    val f = fraction.coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(1.dp)).background(Tok.hair)) {
        if (f > 0f) Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(fill))
    }
}

/**
 * The Usage sheet: a bottom [PocketSheet] on phones, a centred dialog on wide desktop/web layouts.
 * [onRefresh] re-requests the plan windows from the daemon.
 */
@Composable
fun UsageSheet(data: UsageSheetData, onRefresh: () -> Unit, onDismiss: () -> Unit, onDetails: (() -> Unit)? = null) {
    if (LocalWideLayout.current) {
        // A window-level Dialog, not inline content: the quota strip lives in the 380dp list column, and an inline
        // overlay would be clipped to it. The Dialog covers the whole window; Escape and a scrim tap close it.
        androidx.compose.ui.window.Dialog(
            onDismissRequest = onDismiss,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true),
        ) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Box(
                Modifier.fillMaxSize().background(Color(0x94000000)).pointerInput(Unit) { detectTapGestures { onDismiss() } }.padding(24.dp)
                    .focusRequester(focus).focusTarget()
                    .onPreviewKeyEvent { e ->
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.Escape) { onDismiss(); true } else false
                    },
                contentAlignment = Alignment.CenterEnd,
            ) {
                val cardShape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.testTag("usage-card").widthIn(max = 460.dp).fillMaxWidth().clip(cardShape).background(Tok.raised).border(1.dp, Tok.hair, cardShape)
                        .pointerInput(Unit) { detectTapGestures { } }.padding(top = 8.dp),
                ) { UsageSheetContent(data, onDismiss, onRefresh, onDetails = onDetails) }
            }
        }
    } else {
        PocketSheet(onDismiss) { UsageSheetContent(data, onDismiss, onRefresh, onDetails = onDetails) }
    }
}
