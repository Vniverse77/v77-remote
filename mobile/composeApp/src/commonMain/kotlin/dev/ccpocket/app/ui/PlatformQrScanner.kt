package dev.ccpocket.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Live camera QR scanner. Composing it starts the camera (and asks for the permission if needed); it reports
 * the first decoded text through [onScanned] and any "no camera / permission refused" problem through
 * [onFailure]. Android: CameraX + ZXing (no Google ML Kit). Desktop and iOS: qr-kit.
 */
@Composable
internal expect fun PlatformQrScanner(modifier: Modifier, onScanned: (String) -> Unit, onFailure: (String) -> Unit)
