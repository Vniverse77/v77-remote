package dev.ccpocket.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.agent_logo_antigravity
import dev.ccpocket.app.resources.agent_logo_claude
import dev.ccpocket.app.resources.agent_logo_generic
import dev.ccpocket.app.resources.agent_logo_github
import dev.ccpocket.app.resources.agent_logo_grok
import dev.ccpocket.app.resources.agent_logo_openai
import dev.ccpocket.app.theme.Tok
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Official-mark brand colors (docs/third-party-logos.md). Monochrome marks (OpenAI, xAI, GitHub) use the theme's light text tint. */
private val ClaudeBrand = Color(0xFFD97757)
private val AntigravityBrand = Color(0xFF3186FF)

private class LogoSpec(val res: DrawableResource, val tint: Color?)

@Composable
private fun specFor(agentId: String): LogoSpec = when (agentId.trim().lowercase()) {
    "claude", "claude-code", "anthropic" -> LogoSpec(Res.drawable.agent_logo_claude, ClaudeBrand)
    "codex", "openai" -> LogoSpec(Res.drawable.agent_logo_openai, Tok.tx)
    "agy", "antigravity" -> LogoSpec(Res.drawable.agent_logo_antigravity, AntigravityBrand)
    "grok", "xai" -> LogoSpec(Res.drawable.agent_logo_grok, Tok.tx)
    "github", "gh" -> LogoSpec(Res.drawable.agent_logo_github, Tok.tx)
    else -> LogoSpec(Res.drawable.agent_logo_generic, Tok.tx2)
}

/**
 * The real brand mark for an agent or service id inside a consistent rounded container.
 * Unknown ids get a neutral terminal-prompt glyph. [active] false greys it out (not installed).
 */
@Composable
fun AgentLogo(agentId: String, size: Dp, modifier: Modifier = Modifier, active: Boolean = true) {
    val spec = specFor(agentId)
    val tint = if (active) (spec.tint ?: Tok.tx) else Tok.muted
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier.size(size)
            .clip(shape)
            .background(if (active) Tok.raised else Tok.raised.copy(alpha = 0.6f))
            .border(1.dp, if (active) tint.copy(alpha = 0.28f) else Tok.hair, shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(spec.res),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(size * 0.56f),
        )
    }
}
