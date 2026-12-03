package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Rich content receiver for pasting images from the clipboard / soft keyboard directly into the composer.
 * Android implements this via Compose's `Modifier.contentReceiver`; other targets pass through unchanged.
 */
@Composable
expect fun Modifier.imagePasteReceiver(onImages: (List<ByteArray>) -> Unit): Modifier
