package dev.ccpocket.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun TailscaleInstallQr(description: String, modifier: Modifier) = Unit

internal actual fun tailscaleInstallQrAvailable(): Boolean = false
