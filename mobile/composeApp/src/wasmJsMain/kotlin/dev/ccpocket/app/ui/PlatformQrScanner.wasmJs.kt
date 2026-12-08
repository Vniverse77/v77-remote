package dev.ccpocket.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier

@Composable
internal actual fun PlatformQrScanner(
    modifier: Modifier,
    onScanned: (String) -> Unit,
    onFailure: (String) -> Unit,
) {
    LaunchedEffect(Unit) {
        onFailure("QR camera scanning is not available in the browser. Enter the host and 6-digit code instead.")
    }
}
