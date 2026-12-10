package dev.ccpocket.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter

/** Two-letter uppercase monogram for a project folder name (e.g. "v77-remote" -> "VR", "scratchpad" -> "SC"). */
internal fun projectInitials(name: String): String {
    val clean = name.trim()
    if (clean.isEmpty()) return "PR"
    val parts = clean.split('-', '_', ' ', '.').filter { it.isNotEmpty() }
    val letters = if (parts.size >= 2) {
        "${parts[0].first()}${parts[1].first()}"
    } else {
        clean.filter { it.isLetterOrDigit() }.take(2)
    }
    return letters.uppercase().ifEmpty { clean.take(2).uppercase() }
}

/** Compact project badge shown at the start of the chat header breadcrumb. */
@Composable
fun ProjectInitialsBadge(projectName: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .size(22.dp)
            .clip(shape)
            .background(Tok.raised)
            .border(1.dp, Tok.hair, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            projectInitials(projectName),
            color = Tok.accent,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            style = tightCenter(9.5.sp),
            maxLines = 1,
        )
    }
}
