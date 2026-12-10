package dev.ccpocket.app.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints

/**
 * Longest `head…tail` form of [text] that fits [maxWidthPx] on one line, keeping the START and the END
 * (a path keeps its root and its leaf). Returns [text] itself when it already fits. Pure so it is testable.
 */
internal fun middleEllipsize(text: String, maxWidthPx: Int, fits: (String) -> Boolean): String {
    if (fits(text)) return text
    var lo = 0
    var hi = text.length - 1
    var best = "…"
    while (lo <= hi) {
        val keep = (lo + hi) / 2
        val tail = keep / 2
        val head = keep - tail
        val candidate = text.take(head).trimEnd() + "…" + text.takeLast(tail).trimStart()
        if (fits(candidate)) { best = candidate; lo = keep + 1 } else hi = keep - 1
    }
    return best
}

/** One-line text that truncates in the MIDDLE (the platform's own middle-ellipsis is not reliable on every target). */
@Composable
internal fun MiddleEllipsisText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val measurer: TextMeasurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxPx = constraints.maxWidth
        val shown = remember(text, style, maxPx) {
            if (maxPx == Constraints.Infinity) text
            else middleEllipsize(text, maxPx) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= maxPx }
        }
        Text(shown, color = color, style = style, maxLines = 1, softWrap = false)
    }
}
