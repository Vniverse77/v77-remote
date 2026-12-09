package dev.ccpocket.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.LaptopWindows
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Where a chat column sits in the row — which one carries the window's chrome. The default is BOTH: a single
 * chat column is the leftmost and the rightmost one (the retired split-pane shell narrowed it per column).
 */
@Immutable
data class PaneEdge(val leftmost: Boolean = true, val rightmost: Boolean = true)

val LocalPaneEdge = staticCompositionLocalOf { PaneEdge() }

/** One clock for the sidebar slide and everything choreographed against it. */
internal const val SIDEBAR_ANIM_MS = 200

/** A dismiss-on-scrim overlay that anchors [content] at [alignment]; clicks on the content are swallowed.
 *  Content height is bounded to the window's visible area minus [padding] (issue #209): a modal/popover taller
 *  than the window is clamped rather than spilling its bottom off-screen. */
@Composable
internal fun Overlay(
    onDismiss: () -> Unit,
    alignment: Alignment,
    padding: PaddingValues,
    scrim: Boolean = false,
    content: @Composable () -> Unit,
) {
    val base = Modifier.fillMaxSize()
    Box((if (scrim) base.background(Dk.backdrop.copy(alpha = 0.5f)) else base).noRippleClick(onDismiss)) {
        BoxWithConstraints(Modifier.align(alignment).padding(padding)) {
            Box(Modifier.heightIn(max = maxHeight).noRippleClick {}) { content() }
        }
    }
}

@Composable
private fun Modifier.noRippleClick(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return clickable(interactionSource = src, indication = null, onClick = onClick)
}

/** The OS glyph shown next to a computer's name (switcher, palette, settings, tray). */
internal fun osIcon(os: DkOs): ImageVector = when (os) {
    DkOs.MAC -> Icons.Rounded.LaptopMac
    DkOs.LINUX -> Icons.Rounded.Terminal
    DkOs.WIN -> Icons.Rounded.LaptopWindows
}
