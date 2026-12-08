package dev.ccpocket.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar

@Composable
actual fun rememberPlatformTextToolbar(): TextToolbar = LocalTextToolbar.current
