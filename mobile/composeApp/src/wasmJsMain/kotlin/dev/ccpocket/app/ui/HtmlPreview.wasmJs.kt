package dev.ccpocket.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier

@Composable
internal actual fun HtmlPreview(document: String, modifier: Modifier, onError: () -> Unit) {
    LaunchedEffect(document) { onError() }
}
