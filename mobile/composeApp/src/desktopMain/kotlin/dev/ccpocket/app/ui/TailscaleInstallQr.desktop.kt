package dev.ccpocket.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.ccpocket.app.desktop.SafeQrImage
import dev.ccpocket.protocol.TAILSCALE_INSTALL_PAGE

@Composable
internal actual fun TailscaleInstallQr(description: String, modifier: Modifier) {
    SafeQrImage(
        payloadKey = TAILSCALE_INSTALL_PAGE,
        contentDescription = description,
        modifier = modifier,
    ) { TAILSCALE_INSTALL_PAGE }
}

internal actual fun tailscaleInstallQrAvailable(): Boolean = true
