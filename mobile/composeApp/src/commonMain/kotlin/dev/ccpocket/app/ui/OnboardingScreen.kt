package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.CLAUDE_CLI_SETUP_URL
import dev.ccpocket.app.GITHUB_REPO_URL
import dev.ccpocket.app.PRIVACY_POLICY_URL
import dev.ccpocket.app.SETUP_GUIDE_URL
import dev.ccpocket.app.openWebUrl
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.supportChatUrl
import dev.ccpocket.app.telemetry.TelEvent
import dev.ccpocket.app.telemetry.TelKey
import dev.ccpocket.app.telemetry.Telemetry
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.entry.CopyableCommand
import dev.ccpocket.app.ui.entry.EntryPrimaryButton
import dev.ccpocket.app.ui.entry.EntryQuietAction
import dev.ccpocket.app.ui.entry.EntryRouteRow
import dev.ccpocket.app.ui.session.Hairline
import org.jetbrains.compose.resources.stringResource

/**
 * The REAL install commands (Linux only), from the repository's own distribution scripts.
 *
 * The design mock carries package-manager one-liners (`brew install …`, `winget install …`) as PLACEHOLDERS —
 * its own notes say so. Substituting them would print a command that does not exist, on the one screen whose
 * entire job is a command the user must type on another machine. These are the shipped ones.
 */
private const val INSTALL_ONELINER =
    "curl -fsSL https://raw.githubusercontent.com/Vniverse77/v77-remote/main/scripts/install.sh | bash"

/** The manual route: the release tarball, verbatim. Linux only — V77 Remote publishes no other desktop build. */
private const val INSTALL_MANUAL =
    "# download the tarball\n" +
        "# from GitHub Releases\n" +
        "tar -xzf v77-remote-daemon-*-linux-x86_64.tar.gz\n" +
        "cd v77-remote-daemon-*\n" +
        "bin/v77-remote service-install --apply\n" +
        "bin/v77-remote pair"

/** Stable `onboarding_cta` target names. Not derived from labels — a label is localised and would drift. */
private const val CTA_PAIR_NOW = "pair_now"
private const val CTA_ENTER_CODE = "enter_code"
private const val CTA_DEMO = "demo"
private const val CTA_GUIDE = "guide"
private const val CTA_SUPPORT = "support"
private const val CTA_CLOSE = "close"
private const val CTA_WHAT_IS_CLI = "what_is_cli"
private const val CTA_COPY_INSTALL = "copy_install"
private const val CTA_INSTALL_METHOD = "install_method"
private const val CTA_GITHUB = "github"
private const val CTA_PRIVACY = "privacy"

/** One event for the whole screen, named by [target] — see [TelEvent.OnboardingCta]. [value] is the single
 *  categorical qualifier a few targets carry (the OS picked, the install method copied), never a label. */
private fun cta(target: String, value: String? = null) = Telemetry.track(
    TelEvent.OnboardingCta,
    if (value == null) mapOf(TelKey.Target to target) else mapOf(TelKey.Target to target, TelKey.Value to value),
)

/** The install method's wire value: which of the two shipped routes a command came from. */
private fun installMethodValue(manual: Boolean): String = if (manual) "manual" else "script"

/** Scroll offset (px) over which the compact top bar fades in. Continuous, never a layout switch. */
private const val FADE_START = 40f
private const val FADE_END = 140f

/**
 * "Connect your computer" — the FIRST screen of a first run (issue #278 batch 2).
 *
 * The activation funnel's largest single drop-off was the pairing wall: a new install opened on a field
 * asking for six digits that nothing was printing yet, because the daemon was not installed on any computer.
 * Nothing on that screen said so above the fold. This screen states the precondition first and hands over
 * the command that satisfies it — the pairing code is step 2, not the front door.
 *
 * Two steps, one filled action, then quiet routes in falling weight: enter a code directly (for the user who
 * already installed it), the demo (which needs no computer at all), then the caption pair. Nothing is
 * illustrated; the copy carries it.
 *
 * [onBack] is null when this screen IS the root (a genuine first run) — a back arrow to nothing is worse
 * than no arrow. [onEnterDemo] is null wherever the demo is not offered from here.
 */
@Composable
fun OnboardingScreen(
    onPairNow: () -> Unit,
    onBack: (() -> Unit)? = null,
    onEnterDemo: (() -> Unit)? = null,
) {
    if (onBack != null) dev.ccpocket.app.SystemBackHandler(enabled = true) { onBack() }
    // install-guide exposure (issue #278): how many of the users who never pair even open these steps
    LaunchedEffect(Unit) {
        dev.ccpocket.app.telemetry.Telemetry.track(
            dev.ccpocket.app.telemetry.TelEvent.OnboardingShown,
            // first | return | return_many (issue #342): did they come back after going to the computer?
            mapOf(dev.ccpocket.app.telemetry.TelKey.Value to dev.ccpocket.app.telemetry.OnboardingVisits.next()),
        )
    }
    // Which install route is on screen: the one-liner or the manual tarball steps.
    var manual by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    // The compact bar is an OVERLAY on a fixed-height header strip: its alpha follows the scroll offset
    // continuously, and the large title never leaves the scrolling content. Nothing changes the content's
    // height, so scrolling can never feed back into the scroll position (the old latch flipped layouts,
    // shrank the range and made the content jump ~150 px in one frame).
    val barAlpha by remember {
        derivedStateOf { ((scroll.value - FADE_START) / (FADE_END - FADE_START)).coerceIn(0f, 1f) }
    }

    // With a back arrow the content starts below the 44 dp strip; as the root screen (no arrow) there is nothing
    // to reserve and the label sits right under the status bar. Either way the strip is a constant, drawn as an
    // overlay, so its fade never changes the content height.
    val headInset = if (onBack != null) 44.dp + Metric.gapS else 0.dp

    Box(Modifier.fillMaxSize().background(Tok.base), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.entryMeasure().fillMaxSize().background(Tok.base)) {
      Box(Modifier.weight(1f).fillMaxWidth()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll)
                .padding(horizontal = Metric.gutter).padding(top = headInset),
        ) {
            Text(
                WORDMARK, color = Tok.muted,
                style = TypeRole.label.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.9.sp),
            )
            Text(
                stringResource(Res.string.ob_title), color = Tok.tx,
                style = TypeRole.screenTitle.copy(fontSize = 33.sp, lineHeight = 35.sp),
                modifier = Modifier.padding(top = 24.dp),
            )
            Text(
                stringResource(Res.string.ob_sub), color = Tok.tx2,
                style = TypeRole.preview.copy(fontSize = 15.5.sp, lineHeight = 23.sp),
                modifier = Modifier.padding(top = 14.dp),
            )

            // ── STEP 1 · install on the computer ──
            Spacer(Modifier.height(30.dp))
            StepHead(1, stringResource(Res.string.fr_step_install))
            MethodSwitch(manual) { cta(CTA_INSTALL_METHOD, installMethodValue(it)); manual = it }
            CopyableCommand(
                if (manual) INSTALL_MANUAL else INSTALL_ONELINER,
                Modifier.padding(top = Metric.gap),
            ) { cta(CTA_COPY_INSTALL, installMethodValue(manual)) }
            Text(
                stringResource(Res.string.fr_tailscale_note), color = Tok.tx2,
                style = TypeRole.caption.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                modifier = Modifier.padding(top = Metric.gapS),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = Metric.gapS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.fr_prereq), color = Tok.muted,
                    style = TypeRole.caption.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                    modifier = Modifier.weight(1f, fill = false),
                )
                EntryQuietAction(
                    stringResource(Res.string.fr_prereq_what), color = Tok.accent,
                ) { cta(CTA_WHAT_IS_CLI); openWebUrl(CLAUDE_CLI_SETUP_URL) }
            }

            // ── STEP 2 · pair ──
            Spacer(Modifier.height(26.dp))
            StepHead(2, stringResource(Res.string.ob_step_pair))
            Text(
                monoInline(stringResource(Res.string.fr_step_pair_body), PAIR_COMMAND),
                color = Tok.tx2, style = TypeRole.preview.copy(lineHeight = 23.sp),
                modifier = Modifier.padding(top = Metric.gap),
            )

            Spacer(Modifier.height(20.dp))
            EntryRouteRow(stringResource(Res.string.fr_enter_code)) { cta(CTA_ENTER_CODE); onPairNow() }
            if (onEnterDemo != null) EntryRouteRow(
                stringResource(Res.string.pair_demo),
                sub = stringResource(Res.string.fr_demo_sub), quiet = true,
            ) { cta(CTA_DEMO); onEnterDemo() }
            Hairline()

            TrustBlock()

            Row(
                Modifier.fillMaxWidth().padding(top = Metric.gapXs),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EntryQuietAction(stringResource(Res.string.ob_guide), color = Tok.muted) {
                    cta(CTA_GUIDE); openWebUrl(SETUP_GUIDE_URL)
                }
                Text("·", color = Tok.hair, style = TypeRole.caption)
                EntryQuietAction(stringResource(Res.string.support_title), color = Tok.muted) {
                    cta(CTA_SUPPORT); openWebUrl(supportChatUrl())
                }
            }
            // the pinned CTA sits below this scroll box, so the privacy card ends above it; the extra room just
            // keeps the last card (and the quiet links) from touching the button hairline at full scroll
            Spacer(Modifier.height(Metric.gutter + Metric.gapL))
        }
        CollapsedHead(onBack) { barAlpha }
      }

        // the one filled action: always pinned, never moved between inline and docked.
        Column(Modifier.fillMaxWidth().background(Tok.base)) {
            Hairline()
            EntryPrimaryButton(
                stringResource(Res.string.fr_cta),
                Modifier.padding(horizontal = Metric.gutter).padding(top = Metric.gapS, bottom = Metric.gap),
            ) { cta(CTA_PAIR_NOW); onPairNow() }
        }
    }
    }
}

private const val WORDMARK = "V77 Remote"

/** The compact head: back target (always visible) plus wordmark and screen name, faded in by [alpha]. */
@Composable
private fun CollapsedHead(onBack: (() -> Unit)?, alpha: () -> Float) {
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha() }.background(Tok.base)) {
            Spacer(Modifier.height(44.dp))
            Hairline()
        }
        Row(
            Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else Metric.gutter, end = Metric.gutter)
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) BackTarget({ cta(CTA_CLOSE); onBack() })
            Row(Modifier.weight(1f).graphicsLayer { this.alpha = alpha() }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    WORDMARK, color = Tok.muted,
                    style = TypeRole.label.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.7.sp)
                        .merge(tightCenter(TypeRole.label.fontSize)),
                    modifier = Modifier.padding(end = Metric.gap),
                )
                Text(
                    stringResource(Res.string.ob_title), color = Tok.tx,
                    style = TypeRole.rowTitle.copy(fontSize = 16.sp).merge(tightCenter(16.sp)), modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** A numbered step head: the accent-subtle circle and the step's own sentence. */
@Composable
private fun StepHead(n: Int, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Metric.gap)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(Tok.accent.copy(alpha = 0.14f))
                .border(Metric.hairline, Tok.accent.copy(alpha = 0.52f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                n.toString(), color = Tok.accent,
                style = TypeRole.captionMono.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold).merge(tightCenter(12.sp)),
            )
        }
        Text(title, color = Tok.tx, style = TypeRole.rowTitle.merge(tightCenter(TypeRole.rowTitle.fontSize)), modifier = Modifier.weight(1f))
    }
}

/**
 * The install-route switch: the one-liner script, or the manual tarball steps.
 *
 * Deliberately narrower and quieter than [PlatformSegment] above it. The platform is a fact about the
 * reader's machine; this is a preference about how they want to install. Two selectors of equal weight
 * stacked on each other would read as one four-way control instead of two independent choices.
 */
@Composable
private fun MethodSwitch(viaPackage: Boolean, onPick: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Row(
        Modifier.padding(top = Metric.gapS),
        horizontalArrangement = Arrangement.spacedBy(Metric.gapXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (isPkg in listOf(false, true)) {
            val on = isPkg == viaPackage
            Box(
                Modifier.clip(shape)
                    .then(if (on) Modifier.background(Tok.raised).border(Metric.hairline, Tok.hair, shape) else Modifier)
                    .clickable(role = Role.Tab) { onPick(isPkg) }
                    .heightIn(min = if (dev.ccpocket.app.ui.chat.composerTouchTargets()) Metric.touch else 0.dp)
                    .padding(horizontal = Metric.gapS, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                // text inside a background box: the line box must come from the FONT SIZE, not the font's own
                // metrics, or the label sits off-centre on whichever platform's fallback face differs
                Text(
                    stringResource(if (isPkg) Res.string.fr_install_pkg else Res.string.fr_install_script),
                    color = if (on) Tok.tx else Tok.muted,
                    fontSize = 12.5.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    style = tightCenter(12.5.sp),
                )
            }
        }
    }
}

/**
 * "How it stays private" — the three claims a first run has to be able to CHECK, on the screen that asks the
 * user to paste a command into their own shell (issue #342).
 *
 * It replaces a single reassuring sentence. A sentence is an assertion; these three lines each hand over the
 * artefact behind the assertion — the source, the encryption boundary, and the policy — so the reader can
 * verify rather than believe. The wording tracks the consent gate's, which is the same promise stated once.
 */
@Composable
private fun TrustBlock() {
    val shape = RoundedCornerShape(Metric.radiusS)
    Column(
        Modifier.fillMaxWidth().padding(top = Metric.gapS).clip(shape).background(Tok.surface)
            .border(Metric.hairline, Tok.hair, shape)
            .padding(horizontal = Metric.gapL, vertical = Metric.gap),
    ) {
        Text(stringResource(Res.string.fr_trust_title), color = Tok.muted, style = TypeRole.label)
        TrustLine(stringResource(Res.string.fr_trust_open), stringResource(Res.string.fr_trust_github)) {
            cta(CTA_GITHUB); openWebUrl(GITHUB_REPO_URL)
        }
        TrustLine(stringResource(Res.string.fr_trust_e2e), null, null)
        TrustLine(stringResource(Res.string.fr_trust_policy), stringResource(Res.string.privacy_gate_policy)) {
            cta(CTA_PRIVACY); openWebUrl(PRIVACY_POLICY_URL)
        }
    }
}

/**
 * One trust line: a hairline mark, the claim, and (where there is one) the link that proves it.
 *
 * The mark is a glyph sitting beside prose at a different size — CLAUDE.md's alignment rule, and adding
 * [tightCenter] to only one side of such a pair still leaves them off. Both take the SAME line box here, so
 * the mark lands on the claim's first line whatever fallback face each of them resolves to. That box is
 * [tightCenter]'s (centred, `Trim.None`) with the height raised off its 1.15× default, because the claim is
 * prose that wraps and 1.15× would set it solid. [Alignment.Top] keeps the mark on that first line.
 */
@Composable
private fun TrustLine(body: String, link: String?, onLink: (() -> Unit)?) {
    val lineBox = tightCenter(12.5.sp).copy(lineHeight = 18.sp)
    Row(
        Modifier.fillMaxWidth().padding(top = Metric.gapS),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Metric.gapS),
    ) {
        Text("◇", color = Tok.muted, fontSize = 10.sp, style = lineBox)
        Column(Modifier.weight(1f)) {
            Text(body, color = Tok.tx2, fontSize = 12.5.sp, style = lineBox)
            if (link != null && onLink != null) Text(
                link, color = Tok.accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                style = tightCenter(12.5.sp),
                modifier = Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(Metric.radiusS))
                    .clickable(role = Role.Button, onClick = onLink)
                    .padding(top = 10.dp, bottom = 8.dp),
            )
        }
    }
}

/**
 * [text] with every occurrence of [command] set in monospace.
 *
 * A command quoted inside prose has to LOOK like a command — a user retyping "pairlet pair" from a
 * proportional sentence has no way to see where it starts and stops. Localisations keep the command literal,
 * so this works unchanged in both languages; if a translation drops it, the sentence simply renders plain
 * rather than throwing.
 */
internal fun monoInline(text: String, command: String): AnnotatedString = buildAnnotatedString {
    val mono = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    if (command.isEmpty()) { append(text); return@buildAnnotatedString }  // indexOf("") never advances
    var i = 0
    while (true) {
        val at = text.indexOf(command, i)
        if (at < 0) { append(text.substring(i)); break }
        append(text.substring(i, at))
        withStyle(mono) { append(command) }
        i = at + command.length
    }
}
