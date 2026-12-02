package dev.ccpocket.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import qrscanner.CameraLens
import qrscanner.QrScanner

@Composable
internal actual fun PlatformQrScanner(modifier: Modifier, onScanned: (String) -> Unit, onFailure: (String) -> Unit) {
    QrScanner(
        modifier = modifier,
        flashlightOn = false,
        cameraLens = CameraLens.Back,
        openImagePicker = false,
        onCompletion = onScanned,
        imagePickerHandler = {},
        onFailure = onFailure,
        overlayColor = Color.Transparent,      // suppress qr-kit's own dimming; the caller draws the frame
        overlayBorderColor = Color.Transparent,
    )
}
