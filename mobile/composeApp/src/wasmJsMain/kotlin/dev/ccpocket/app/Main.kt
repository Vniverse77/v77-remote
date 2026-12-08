@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.ccpocket.app

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.ComposeViewport
import dev.ccpocket.app.ui.App

fun main() {
    ComposeViewport(viewportContainerId = "ComposeTarget") {
        val scope = rememberCoroutineScope()
        App(scope)
    }
}
