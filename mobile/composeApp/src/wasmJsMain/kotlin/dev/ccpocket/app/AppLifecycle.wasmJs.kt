@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState

@JsFun("(onVisible, onHidden) => { const h = () => { if (document.visibilityState === 'visible') onVisible(); else onHidden(); }; document.addEventListener('visibilitychange', h); return () => document.removeEventListener('visibilitychange', h); }")
private external fun jsWatchVisibility(onVisible: () -> Unit, onHidden: () -> Unit): () -> Unit

@Composable
actual fun OnAppForeground(action: () -> Unit) {
    val current = rememberUpdatedState(action)
    DisposableEffect(Unit) {
        val cleanup = jsWatchVisibility(onVisible = { current.value() }, onHidden = {})
        onDispose { cleanup() }
    }
}

@Composable
actual fun OnAppBackground(action: () -> Unit) {
    val current = rememberUpdatedState(action)
    DisposableEffect(Unit) {
        val cleanup = jsWatchVisibility(onVisible = {}, onHidden = { current.value() })
        onDispose { cleanup() }
    }
}

@Composable
actual fun OnAppObscured(action: () -> Unit) = Unit
