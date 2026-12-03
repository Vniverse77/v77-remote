package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun Modifier.imagePasteReceiver(onImages: (List<ByteArray>) -> Unit): Modifier = this
