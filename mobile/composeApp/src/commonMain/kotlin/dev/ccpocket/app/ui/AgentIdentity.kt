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
    AgentKind.CLAUDE -> Tok.accent
}
fun agentName(agent: AgentKind): String = when (agent) {
    AgentKind.CODEX -> "Codex"
    AgentKind.AGY -> "Antigravity"
    AgentKind.CLAUDE -> "Claude"
}

/** The two standard agent-color tints — a 12% fill + a 42% border — shared by the chip and the selection cards. */
internal fun Color.agentTintFill(): Color = copy(alpha = 0.12f)
internal fun Color.agentTintBorder(): Color = copy(alpha = 0.42f)

/**
 * A simple monochrome mark per agent, drawn in a 20×20 grid with one stroke colour: Claude = the radiating
 * asterisk burst, Antigravity = a double arch, Codex = a cloud holding a shell prompt.
 */
@Composable
fun AgentGlyph(agent: AgentKind, color: Color = agentColor(agent), size: Int = 18) {
    // the real brand mark (AgentLogo); [color] is kept for source compatibility, the logo carries its own tint
    AgentLogo(agent.name.lowercase(), size.dp)
}

/** The agent mark used app-wide: the real brand logo ([AgentLogo]) — never a text pill. [small] picks the size. */
@Composable
fun AgentTag(agent: AgentKind, small: Boolean = true) {
    AgentLogo(agent.name.lowercase(), if (small) 18.dp else 24.dp)
}

/**
 * The compact list-row badge (#211): the agent's brand logo ([AgentLogo]) at list-row size.
 */
@Composable
fun AgentTagCompact(agent: AgentKind) {
    AgentLogo(agent.name.lowercase(), 16.dp)
}

/** Header / list-row badge: the DEFAULT Claude stays unmarked; every other agent shows its brand logo, with a leading [gap]. */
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
