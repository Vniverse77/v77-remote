package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.ccpocket.app.resources.quota_reset_retry
import dev.ccpocket.app.resources.quota_reset_expires
import dev.ccpocket.app.resources.quota_reset_cards
import dev.ccpocket.app.resources.quota_reset_redeem
import dev.ccpocket.app.resources.quota_reset_confirm_title
import dev.ccpocket.app.resources.quota_reset_confirm_body
import dev.ccpocket.app.resources.quota_reset_cancel
import dev.ccpocket.app.resources.quota_reset_pending
import dev.ccpocket.app.resources.quota_reset_done
import dev.ccpocket.app.resources.quota_reset_none
import dev.ccpocket.app.resources.quota_reset_unneeded
import dev.ccpocket.app.resources.quota_reset_unknown
import dev.ccpocket.app.resources.quota_loading
import dev.ccpocket.app.resources.quota_unavailable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.ClaudeQuotaRefreshPolicy
import dev.ccpocket.app.data.ConnPhase
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.data.QuotaRefreshTrigger
import dev.ccpocket.app.epochMillis
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ClaudeQuota
import dev.ccpocket.protocol.ClaudeQuotaLimit
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.quota_title
import dev.ccpocket.app.resources.quota_label_5h
import dev.ccpocket.app.resources.quota_label_7d
import dev.ccpocket.app.resources.usage_title
import dev.ccpocket.app.resources.quota_title_generic
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * The phone's allowance entry: a strip docked to the bottom edge of Home and the session list.
 *
 * Design of record: `docs/design/claude-design-handoff/mobile-quota-entry/` direction **B**. The desktop
 * solved this with a footer status strip in its sidebar chrome; a phone has no persistent chrome, so this
 * borrows the weight of the window's bottom edge instead. It is the only one of the three explored
 * directions that survives into the session list — the earlier top-bar pill and machine-state-line pill
 * (direction A) were replaced by it and are gone.
 *
 * Pixel contract, taken from the handoff's DOM/CSS rather than restated here in prose: 48dp min height,
 * `0 20 8` padding (the 8dp bottom lifts the reading clear of the home indicator), 18dp between segments,
 * a hairline top rule and NO fill of its own — the page's own base shows through. Per segment: a 12.5sp
 * mono label, a 40×2dp track with a 1dp radius, and a 12.5sp mono percentage. On the right, the tightest
 * window's reset countdown at 12sp.
 *
 * Two things worth knowing before touching the numbers:
 *  1. **The bar fills with what is LEFT, not with what is spent** — it drains as you work. That is the
 *     handoff's `bar(left, …)` contract, and it is deliberately the opposite of the desktop strip and of
 *     the shared [QuotaLimitRow], which fill by consumption. See the deviation note in the report.
 *  2. Both windows warn independently and nothing more happens when both do at once — an explicitly
 *     closed open question on the board, not an oversight.
 *
 * No snapshot / a non-OK status / no rows → renders NOTHING, and the layout collapses back to exactly
 * what it is today (the handoff's third state). Callers must therefore give it zero-height tolerance:
 * it is a plain sibling in a Column, never an overlay.
 *
 * Safe area: the strip OWNS the bottom edge it docks to. The app root reserves only the top/horizontal
 * system bars, so on a full-bleed phone the nav-bar/home-indicator band would otherwise sit under the
 * strip as dead space. The inset goes INSIDE the row's 48dp minimum via `union(navigationBars, 8dp)`
 * (max, not sum — inset-less desktops keep the handoff's plain 8dp box): the row grows to inset +
 * reading and the text rides just above the home indicator, tab-bar style, rather than centring in a
 * full 48dp band stacked on top of an untouched inset. The whole band down to the physical edge is
 * one tap target. Inset padding is consumption-aware: on Sessions, where the new-session dock is the
 * true bottom band, the caller marks the inset consumed and the strip falls back to the plain box.
 */
@Composable
fun QuotaStrip(repo: PocketRepository, onOpen: () -> Unit) {
    val sections = quotaSections(repo)
    if (sections.isEmpty()) return

    // ONE tap target for the whole card, whichever backend the finger lands on: the sheet behind it lists
    // every backend in order (Claude, then Codex) with every reset moment.
    val shape = RoundedCornerShape(Space.card)
    Box(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets(bottom = 8.dp)))
            .padding(horizontal = Space.gutter).padding(top = 4.dp, bottom = 8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Tok.surface).border(1.dp, Tok.hair, shape)
                .clickable(onClick = onOpen).padding(Space.cardPad),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(Res.string.usage_title), color = Tok.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                style = tightCenter(14.sp),
            )
            QuotaStripRow(sections)
        }
    }
}

/**
 * One row per backend inside the usage card: its name, then its windows as `label ▬▬ 10%` (a thin track filled
 * with what is USED, the percentage in the quiet text colour, amber only when it warns). Window labels are
 * full words ("5 hours", "Weekly") now that the card owns the width. The reset moments live in the sheet
 * behind the tap.
 */
@Composable
private fun QuotaStripRow(sections: List<QuotaSection>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        sections.forEach { sec ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    agentName(sec.agent), color = Tok.tx2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    style = tightCenter(13.sp), maxLines = 1, modifier = Modifier.width(64.dp),
                )
                sec.segments.forEach { QuotaStripSegment(it, Modifier.weight(1f)) }
                // a backend with one window keeps the two-column grid, so its bar is as wide as the others
                if (sec.segments.size < 2) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * One backend's readable allowance: the snapshot, its full row list, and the (at most two) windows the
 * compact surfaces show. Built once and shared by the strip, the sheet and the desktop bar so "which
 * backends have something to say" cannot be answered differently on two surfaces of the same app.
 */
data class QuotaSection(
    val agent: AgentKind,
    val quota: ClaudeQuota,
    /** Every window, for the detail surfaces. */
    val rows: List<ClaudeQuotaLimit>,
    /** The session + weekly pair the strip/bar draws; never empty (a section with neither is dropped). */
    val segments: List<ClaudeQuotaLimit>,
)

/** Claude first, then the rest of the vocabulary in its declared order — a stable reading order that does
 *  not depend on which backend's reply happened to land first. */
val QUOTA_AGENT_ORDER: List<AgentKind> = listOf(AgentKind.CLAUDE) + AgentKind.entries.filter { it != AgentKind.CLAUDE }

/**
 * The backends with something to show, in [QUOTA_AGENT_ORDER]. Empty for every "nothing to say" state —
 * no snapshot, a transient failure before the first success, a signed-out/API-key machine, a daemon that
 * predates the frame — and the callers then render NOTHING at all, exactly as before #348.
 *
 * Not a `@Composable`, but it READS snapshot state and is meant to be called from one: the read is what
 * subscribes the caller to the next reply.
 */
fun quotaSections(repo: PocketRepository): List<QuotaSection> = QUOTA_AGENT_ORDER.mapNotNull { agent ->
    val q = repo.quotaByAgent[agent] ?: return@mapNotNull null
    val all = quotaRows(q)
    // Owner decision (09-07): a non-Claude backend shows ONE number — its account-wide weekly window —
    // and nothing else. Codex reports per-model scoped caps too (gpt-reserve, a Spark 5h window…), and
    // they read as noise next to the one figure the user plans against. Claude keeps its 5h + 7d pair.
    val rows = if (agent == AgentKind.CLAUDE) all else all.filter { isWeeklyWindow(it) && it.modelDisplayName == null }.take(1)
    if (rows.isEmpty()) return@mapNotNull null
    val segments = if (agent == AgentKind.CLAUDE) listOfNotNull(sessionWindow(rows), worstWeekly(rows)) else rows
    if (segments.isEmpty()) null else QuotaSection(agent, q, rows, segments)
}

/** One `5 hours ▬▬ 64%` segment. Only the fill and the percentage take the warning colour; the label stays quiet. */
@Composable
private fun QuotaStripSegment(limit: ClaudeQuotaLimit, modifier: Modifier = Modifier) {
    val warn = isWarn(limit)
    // USED percent + used-fill, mirroring the official claude.ai panel so its numbers compare 1:1
    val used = limit.percent.coerceIn(0, 100)
    val label = when {
        limit.modelDisplayName == null && isSessionWindow(limit) -> stringResource(Res.string.quota_label_5h)
        limit.modelDisplayName == null && isWeeklyWindow(limit) -> stringResource(Res.string.quota_label_7d)
        else -> quotaShortLabel(limit)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label, color = Tok.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Tok.hair)) {
            // fraction of the TRACK; an untouched window draws nothing rather than a stray dot at the left edge
            if (used > 0) Box(Modifier.fillMaxWidth(used / 100f).fillMaxHeight().background(if (warn) Tok.warn else Tok.tx2))
        }
        Text(
            "$used%", color = if (warn) Tok.warn else Tok.tx, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            style = tightCenter(12.sp).copy(fontFeatureSettings = "tnum"), maxLines = 1,
        )
    }
}

/** The strip's sheet: every window in full, plus how old the numbers are and a manual refresh. Renders the
 *  SAME components as the desktop popover ([QuotaLimitRow] / [QuotaFreshnessRow]) — one implementation of
 *  "what a limit row looks like", wearing the phone's default faces. */
@Composable
fun QuotaSheet(repo: PocketRepository, onDismiss: () -> Unit) {
    val sections = quotaSections(repo)
    // "Claude plan allowance" is the pre-#348 title and stays for a lone Claude sheet; any other
    // composition is titled neutrally and named per section, so a Codex sheet never reads as Claude's.
    val loneClaude = sections.size == 1 && sections[0].agent == AgentKind.CLAUDE
    val now by rememberQuotaClock()
    // one footer for the whole sheet, aged from the OLDEST reading on it: with two backends fetched
    // independently the honest headline age is the stalest number the user is looking at, not the freshest
    val fetchedAt = sections.mapNotNull { it.quota.fetchedAt.takeIf { t -> t > 0 } }.minOrNull()
        ?: repo.claudeQuota.value?.fetchedAt ?: 0
    PocketSheet(onDismiss) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 16.dp)) {
            val title = when {
                loneClaude -> stringResource(Res.string.quota_title)
                sections.size == 1 -> "${stringResource(Res.string.quota_title_generic)} · ${sectionHeading(sections[0])}"
                else -> stringResource(Res.string.quota_title_generic)
            }
            Text(title, color = Tok.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            for (sec in sections) {
                // The brand/plan header is suppressed when the title already names the backend (a lone
                // section). Two sections get named, because an unattributed percentage is the number a
                // multi-backend user cannot act on.
                if (sections.size > 1) {
                    Text(
                        sectionHeading(sec), color = Tok.muted, fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp, style = tightCenter(11.sp), maxLines = 1,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                for (l in sec.rows) {
                    QuotaLimitRow(l, now, labelWidth = 116.dp, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (sections.isEmpty()) {
                val agent = repo.sessionAgent.value ?: repo.defaultAgent.value
                Text(stringResource(if (repo.quotaLoading(agent)) Res.string.quota_loading else Res.string.quota_unavailable), color = Tok.muted, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
            }
            CodexResetCards(repo, now)
            Spacer(Modifier.height(2.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Tok.hair))
            Spacer(Modifier.height(10.dp))
            QuotaFreshnessRow(
                fetchedAt = fetchedAt,
                now = now,
                // refreshes EVERY backend on the sheet: the button sits under all of them, and refreshing
                // only one would leave the other's "updated N min ago" pinned while the header moved
                onRefresh = { repo.fetchAllQuotas(forceRefresh = true) },
                fontSize = 12.sp,
            )
        }
    }
}

/** "Codex · pro" — the brand, plus the plan the backend names when it names one (Codex reports
 *  `planType`; Claude's endpoint does not, so its heading stays the bare brand). */
fun sectionHeading(sec: QuotaSection): String {
    val plan = sec.quota.planType?.takeIf { it.isNotBlank() } ?: return agentName(sec.agent)
    return "${agentName(sec.agent)} · $plan"
}

/**
 * The phone's half of the refresh wiring — the same [ClaudeQuotaRefreshPolicy] the desktop drives, fed by
 * phone-shaped events. Mount ONCE at the app root, not per screen: two instances would mean two policies,
 * two in-flight latches, and therefore double the traffic the de-duplication exists to prevent.
 *
 * The one real difference from the desktop driver is the "came back" signal. Desktop watches
 * `LocalWindowInfo.isWindowFocused`; on a phone that is meaningless (and the desktop actual of
 * `OnAppForeground` is a deliberate no-op), so here it is [foreground], the root's existing
 * `OnAppForeground` / `OnAppBackground` state. It also GATES the tick: a suspended phone must not hold a
 * timer, and iOS would kill the socket underneath it anyway.
 */
@Composable
fun ClaudeQuotaRefreshEffect(repo: PocketRepository, foreground: Boolean) {
    val policy = androidx.compose.runtime.remember(repo) {
        ClaudeQuotaRefreshPolicy(now = { epochMillis() }, fetch = { force -> repo.fetchAllQuotas(force) })
    }
    // the in-flight latch opens on ANY reply, success or failure
    DisposableEffect(repo, policy) {
        val mine: () -> Unit = { policy.replied() }
        repo.onClaudeQuotaReply = mine
        onDispose { if (repo.onClaudeQuotaReply === mine) repo.onClaudeQuotaReply = null }
    }
    // rule 1: a ready link — including every reconnect and every machine switch (a different account
    // entirely, whose allowance the previous snapshot says nothing about)
    val ready = repo.phase.value == ConnPhase.Ready
    LaunchedEffect(policy, ready) { if (ready) policy.event(QuotaRefreshTrigger.CONNECTED) else policy.reset() }
    // rule 3: back in the foreground, gated on staleness inside the policy
    LaunchedEffect(policy, foreground) { if (foreground) policy.event(QuotaRefreshTrigger.FOCUSED) }
    // rule 4: a finished turn anywhere on this machine, debounced inside the policy
    val turns = repo.turnCompletions.value
    LaunchedEffect(policy, turns) { if (turns > 0) policy.event(QuotaRefreshTrigger.TURN_DONE) }
    // rule 2 + the turn debounce, pumped only while visible
    LaunchedEffect(policy, foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) { delay(QUOTA_TICK_MS); policy.tick() }
    }
    // the staleness basis is the DAEMON's own fetch moment, not our request moment — and with several
    // backends it is the OLDEST of them, so one backend refreshing cannot mark the other one fresh
    val fetchedAt = repo.quotaByAgent.values.mapNotNull { it.fetchedAt.takeIf { t -> t > 0 } }.minOrNull()
    LaunchedEffect(policy, fetchedAt) { policy.snapshotFetchedAt(fetchedAt) }
}

/** Coarse on purpose: the shortest deadline the policy has to resolve is the 60s turn debounce. */
private const val QUOTA_TICK_MS = 10_000L

@Composable
private fun CodexResetCards(repo: PocketRepository, now: Long) {
    val quota = repo.quotaByAgent[AgentKind.CODEX] ?: return
    val summary = quota.resetCredits ?: return
    if (quota.status != dev.ccpocket.protocol.CLAUDE_QUOTA_OK) return
    var confirming by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val busy = repo.quotaResetBusy.value
    val cards = summary.credits.orEmpty().filter {
        it.status == "available" && it.resetType == "codexRateLimits" && (it.expiresAt?.let { expiry -> expiry > now } != false)
    }
    Text(stringResource(Res.string.quota_reset_cards, summary.availableCount), color = Tok.tx, fontSize = 13.sp)
    cards.forEach { card ->
        card.title?.let { Text(it, color = Tok.tx2, fontSize = 12.sp) }
        card.description?.let { Text(it, color = Tok.muted, fontSize = 12.sp) }
        card.expiresAt?.let { expiry ->
            val date = dev.ccpocket.app.localClock(expiry)
            val stamp = "${date.year}-${date.monthOfYear.toString().padStart(2, '0')}-${date.dayOfMonth.toString().padStart(2, '0')} " +
                "${date.hour.toString().padStart(2, '0')}:${date.minute.toString().padStart(2, '0')}"
            Text(stringResource(Res.string.quota_reset_expires, stamp), color = Tok.muted, fontSize = 11.sp)
        }
        TextButton(onClick = { selectedId = card.id; confirming = true }, enabled = repo.canRedeemQuotaReset) {
            Text(stringResource(Res.string.quota_reset_redeem), style = tightCenter(12.sp))
        }
    }
    // Null details means only the count is known. Let the backend select the next available card.
    if (summary.availableCount > 0 && summary.credits.isNullOrEmpty()) {
        TextButton(onClick = { selectedId = null; confirming = true }, enabled = repo.canRedeemQuotaReset) {
            Text(stringResource(Res.string.quota_reset_redeem), style = tightCenter(12.sp))
        }
    }
    val outcome = repo.quotaResetOutcome.value
    val message = when {
        busy -> Res.string.quota_reset_pending
        outcome == "reset" || outcome == "alreadyRedeemed" -> Res.string.quota_reset_done
        outcome == "noCredit" -> Res.string.quota_reset_none
        outcome == "nothingToReset" -> Res.string.quota_reset_unneeded
        outcome != null -> Res.string.quota_reset_unknown
        summary.availableCount == 0L -> Res.string.quota_reset_none
        else -> null
    }
    message?.let { Text(stringResource(it), color = Tok.muted, fontSize = 12.sp) }
    if (repo.quotaResetPending && !busy) TextButton(
        onClick = { repo.retryQuotaReset() }, enabled = repo.canRetryQuotaReset,
    ) {
        Text(stringResource(Res.string.quota_reset_retry), style = tightCenter(12.sp))
    }
    Spacer(Modifier.height(10.dp))
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(stringResource(Res.string.quota_reset_confirm_title)) },
        text = { Text(stringResource(Res.string.quota_reset_confirm_body)) },
        confirmButton = { TextButton(onClick = {
            confirming = false
            repo.redeemQuotaReset(selectedId)
        }, enabled = repo.canRedeemQuotaReset) { Text(stringResource(Res.string.quota_reset_redeem)) } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(Res.string.quota_reset_cancel)) } },
    )
}
