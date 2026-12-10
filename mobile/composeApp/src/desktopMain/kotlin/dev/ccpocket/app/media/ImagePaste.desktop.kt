package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import dev.ccpocket.app.desktop.clipboardImages

/** Ctrl/Cmd+V with an image (or copied image files) on the clipboard attaches it; plain text paste falls through. */
@Composable
actual fun Modifier.imagePasteReceiver(onImages: (List<ByteArray>) -> Unit): Modifier {
    val cb = rememberUpdatedState(onImages)
    return onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown && e.key == Key.V && (e.isMetaPressed || e.isCtrlPressed)) {
            val imgs = clipboardImages()
            if (imgs.isEmpty()) false else { cb.value(imgs); true }
        } else false
    }
}
