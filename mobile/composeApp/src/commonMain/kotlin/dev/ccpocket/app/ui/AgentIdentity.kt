package dev.ccpocket.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.protocol.AgentKind

/**
 * Agent identity — the consistent visual language for "which backend drives this session".
 * Claude keeps the app accent (terracotta); Codex gets a calm teal. Per the design, the common Claude
 * case stays unmarked and ONLY Codex is tagged in lists/headers; the agent is always explicit in session info.
 */
fun agentColor(agent: AgentKind): Color = when (agent) {
    AgentKind.CODEX -> Tok.codex
    AgentKind.AGY -> Tok.agy
    AgentKind.GROK -> Tok.grok
    AgentKind.CLAUDE -> Tok.accent
}
fun agentName(agent: AgentKind): String = when (agent) {
    AgentKind.CODEX -> "Codex"
    AgentKind.AGY -> "Antigravity"
    AgentKind.GROK -> "Grok"
    AgentKind.CLAUDE -> "Claude"
}
/** A 2-letter code for the compact list-row badge (#211) — keeps the agent legible where the full
 *  name-pill ("OpenCode") crowded the session title out. Color still carries the identity. */
fun agentAbbrev(agent: AgentKind): String = when (agent) {
    AgentKind.CODEX -> "CX"
    AgentKind.AGY -> "AG"
    AgentKind.GROK -> "GK"
    AgentKind.CLAUDE -> "CC"
}

/** The two standard agent-color tints — a 12% fill + a 42% border — shared by the chip and the selection cards. */
internal fun Color.agentTintFill(): Color = copy(alpha = 0.12f)
internal fun Color.agentTintBorder(): Color = copy(alpha = 0.42f)

/**
 * A simple monochrome mark per agent, drawn in a 20×20 grid with one stroke colour: Claude = the radiating
 * asterisk burst, Antigravity = a double arch, Codex = a cloud holding a shell prompt, Grok = an open ring cut by a
 * slash.
 */
@Composable
fun AgentGlyph(agent: AgentKind, color: Color = agentColor(agent), size: Int = 18) {
    Canvas(Modifier.size(size.dp)) {
        val s = this.size.minDimension / 20f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        // exhaustive on purpose: an `else` here used to draw any backend it did not know as Claude's chevron
        when (agent) {
            AgentKind.CODEX -> {
                val w = 1.5f * s
                val cloud = androidx.compose.ui.graphics.Path().apply {
                    moveTo(5.6f * s, 15.6f * s)
                    cubicTo(3.2f * s, 15.6f * s, 1.9f * s, 13.7f * s, 2.4f * s, 11.9f * s)
                    cubicTo(2.8f * s, 10.5f * s, 4f * s, 9.7f * s, 5.3f * s, 9.7f * s)
                    cubicTo(5.5f * s, 6.8f * s, 7.8f * s, 4.4f * s, 10.6f * s, 4.4f * s)
                    cubicTo(13f * s, 4.4f * s, 14.9f * s, 5.9f * s, 15.4f * s, 8.1f * s)
                    cubicTo(17.5f * s, 8.5f * s, 18.6f * s, 10.2f * s, 18.2f * s, 12.4f * s)
                    cubicTo(17.9f * s, 14.5f * s, 16.4f * s, 15.6f * s, 14.5f * s, 15.6f * s)
                    close()
                }
                drawPath(cloud, color, style = Stroke(width = w, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawLine(color, p(7.4f, 8.6f), p(9.4f, 10.6f), strokeWidth = w, cap = StrokeCap.Round)
                drawLine(color, p(9.4f, 10.6f), p(7.4f, 12.6f), strokeWidth = w, cap = StrokeCap.Round)
                drawLine(color, p(11f, 12.8f), p(13.6f, 12.8f), strokeWidth = w, cap = StrokeCap.Round)
            }
            AgentKind.AGY -> {
                val w = 1.7f * s
                val outer = androidx.compose.ui.graphics.Path().apply {
                    moveTo(3.2f * s, 16.4f * s)
                    cubicTo(3.2f * s, 8.6f * s, 6.6f * s, 3.6f * s, 10f * s, 3.6f * s)
                    cubicTo(13.4f * s, 3.6f * s, 16.8f * s, 8.6f * s, 16.8f * s, 16.4f * s)
                }
                drawPath(outer, color, style = Stroke(width = w, cap = StrokeCap.Round))
                val inner = androidx.compose.ui.graphics.Path().apply {
                    moveTo(7.2f * s, 16.4f * s)
                    cubicTo(7.2f * s, 12.4f * s, 8.4f * s, 10.2f * s, 10f * s, 10.2f * s)
                    cubicTo(11.6f * s, 10.2f * s, 12.8f * s, 12.4f * s, 12.8f * s, 16.4f * s)
                }
                drawPath(inner, color, style = Stroke(width = w, cap = StrokeCap.Round))
            }
            AgentKind.GROK -> {
                val w = 1.7f * s
                // an open ring (gap to the upper right) and one diagonal slash through it, lower left to upper right
                drawArc(
                    color, startAngle = -10f, sweepAngle = 280f, useCenter = false,
                    topLeft = p(3.4f, 3.4f), size = androidx.compose.ui.geometry.Size(13.2f * s, 13.2f * s),
                    style = Stroke(width = w, cap = StrokeCap.Round),
                )
                drawLine(color, p(4.2f, 16.6f), p(16.8f, 3.6f), strokeWidth = w, cap = StrokeCap.Round)
            }
            AgentKind.CLAUDE -> {
                val w = 1.8f * s
                // eight rays of alternating length around a common centre: the radiating burst
                val lengths = floatArrayOf(7.8f, 6.0f, 7.4f, 6.2f, 7.8f, 6.0f, 7.4f, 6.2f)
                for (i in 0 until 8) {
                    val a = (i * 45f - 90f) * (kotlin.math.PI.toFloat() / 180f)
                    val dx = kotlin.math.cos(a); val dy = kotlin.math.sin(a)
                    drawLine(color, p(10f + dx * 1.6f, 10f + dy * 1.6f), p(10f + dx * lengths[i], 10f + dy * lengths[i]), strokeWidth = w, cap = StrokeCap.Round)
                }
            }
        }
    }
}

/** The agent chip used app-wide: a rounded tinted pill with the glyph + name in the agent's color. */
@Composable
fun AgentTag(agent: AgentKind, small: Boolean = true) {
    val c = agentColor(agent)
    Row(
        Modifier
            // hard ceiling so the chip can never crowd a weighted title out of a list row (#179): the longest
            // name ("OpenCode") fits comfortably under this cap, so it only bites an extreme-narrow row.
            .widthIn(max = if (small) 96.dp else 116.dp)
            .background(c.agentTintFill(), RoundedCornerShape(999.dp))
            .border(1.dp, c.agentTintBorder(), RoundedCornerShape(999.dp))
            .padding(horizontal = if (small) 7.dp else 9.dp, vertical = if (small) 2.dp else 3.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentGlyph(agent, c, if (small) 12 else 14)
        // trim the text's asymmetric ascent/descent so the glyph optically centers against the letters;
        // single-line + ellipsis so a squeezed chip degrades gracefully instead of wrapping the name
        Text(agentName(agent), color = c, fontSize = if (small) 10.5.sp else 12.sp, fontWeight = FontWeight.SemiBold, style = tightCenter(if (small) 10.5.sp else 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The compact list-row badge (#211): just the agent's 2-letter code in its tint, no name. In dense
 * sidebar rows the full "OpenCode" name-pill crowded the session title to unreadable; the code + color
 * still say which backend drives the row, while the full [AgentTag] stays in headers / session info.
 */
@Composable
fun AgentTagCompact(agent: AgentKind) {
    val c = agentColor(agent)
    Text(
        agentAbbrev(agent), color = c, fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
        style = tightCenter(9.5.sp), maxLines = 1,
        modifier = Modifier
            .background(c.agentTintFill(), RoundedCornerShape(5.dp))
            .border(1.dp, c.agentTintBorder(), RoundedCornerShape(5.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** Header / list-row badge: the DEFAULT Claude stays unmarked; every other agent (Codex, OpenCode, …) shows its tag, with a leading [gap]. Pass [compact] in dense rows to swap the name-pill for the 2-letter code (#211). */
@Composable
fun AgentBadge(agent: AgentKind?, gap: Dp = 6.dp, compact: Boolean = false) {
    if (agent != null && agent != AgentKind.CLAUDE) {
        Spacer(Modifier.width(gap))
        if (compact) AgentTagCompact(agent) else AgentTag(agent)
    }
}

private const val AUTOSIZE_STEP_SP = 0.5f

/**
 * A single-line label that shrinks its font — never wraps, never ellipsizes — to fit the width it's
 * handed, then holds [fontSize] once it fits. The New-session agent picker is three equal columns, and
 * the longest name ("OpenCode") overflowed its third: it wrapped to "OpenCod / e" on phones and, with
 * Windows' wider UI font, in the desktop Open-folder popover too (#178). CMP 1.7.3 has no BasicText
 * autoSize, so we measure-then-shrink — render with softWrap off + maxLines 1, and on every layout that
 * still overflows, step the size down by 0.5sp until it fits or reaches [minFontSize] (the readable
 * floor). Drawing is gated until the size settles so the oversized first pass never flashes. Shorter
 * names (Claude/Codex) already fit at [fontSize] and never shrink; keying the state on the width ceiling
 * lets a card that regained room (e.g. its check mark went away) grow back to base rather than stay small.
 */
@Composable
fun AutoSizeSingleLineText(
    text: String,
    fontSize: TextUnit,
    minFontSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    style: TextStyle = LocalTextStyle.current,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    BoxWithConstraints(modifier) {
        val ceiling = maxWidth
        var size by remember(text, fontSize, minFontSize, ceiling) { mutableStateOf(fontSize) }
        var settled by remember(text, fontSize, minFontSize, ceiling) { mutableStateOf(false) }
        Text(
            text = text,
            color = color,
            fontSize = size,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip, // shrink to fit — an ellipsis "OpenCo…" is not acceptable (#178)
            style = style,
            modifier = Modifier.drawWithContent { if (settled) drawContent() },
            onTextLayout = { result ->
                if (result.hasVisualOverflow && size.value - AUTOSIZE_STEP_SP >= minFontSize.value) {
                    size = (size.value - AUTOSIZE_STEP_SP).sp
                } else {
                    settled = true
                }
                onTextLayout(result)
            },
        )
    }
}
