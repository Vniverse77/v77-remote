package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.attach_sheet_photo
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import org.jetbrains.compose.resources.stringResource

/** Test tag of one "Photo" chip standing in for an uploaded image path in a user turn. */
const val INBOX_IMAGE_CHIP_TAG = "inbox-image-chip"

/** A user prompt split into the uploaded-image references it carried and the human text. */
data class InboxImageSplit(val imageCount: Int, val text: String)

// optional @ or quote, any path ending in .v77-remote/inbox/<id>/image-<n>.<ext> (or the pre-0.4.3 .ccpocket/inbox), optional closing quote
private val INBOX_IMAGE_REF = Regex("""["']?@?[^\s"']*\.(?:v77-remote|ccpocket)/inbox/[^\s/"']+/image-\d+\.(?:jpe?g|png|webp|heic)["']?""", RegexOption.IGNORE_CASE)

/**
 * The prompt sent for an image upload is `<abs path>/.v77-remote/inbox/<id>/image-N.jpg <text>` (the agent
 * reads the file by path). The user's own turn must show the picture, not the path: pull the references
 * out and count them. The text that was sent to the agent is untouched; this is display only.
 */
fun splitInboxImageRefs(text: String): InboxImageSplit {
    if (!text.contains(".v77-remote/inbox/") && !text.contains(".ccpocket/inbox/")) return InboxImageSplit(0, text)
    var count = 0
    val rest = INBOX_IMAGE_REF.replace(text) { count++; "" }
    if (count == 0) return InboxImageSplit(0, text)
    val cleaned = rest.lines().joinToString("\n") { it.trim() }.trim()
    return InboxImageSplit(count, cleaned)
}

/** Compact "Photo" chip with the image glyph, one per uploaded image whose bytes this client does not hold. */
@Composable
fun InboxImageChips(count: Int) {
    if (count <= 0) return
    val label = stringResource(Res.string.attach_sheet_photo)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count.coerceAtMost(6)) {
            val shape = RoundedCornerShape(999.dp)
            Row(
                Modifier.testTag(INBOX_IMAGE_CHIP_TAG).clip(shape).background(Tok.raised).border(1.dp, Tok.hair, shape)
                    .semantics { contentDescription = label }
                    .padding(start = 9.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(AttachImageIcon, null, tint = Tok.tx2, modifier = Modifier.size(16.dp))
                Text(label, color = Tok.tx, fontSize = 12.5.sp, style = tightCenter(12.5.sp), maxLines = 1)
            }
        }
    }
}
