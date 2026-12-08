@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect

@JsFun("(bg, dark) => { document.documentElement.style.colorScheme = dark ? 'dark' : 'light'; document.body.style.backgroundColor = bg; const m = document.querySelector('meta[name=\"theme-color\"]'); if (m) m.setAttribute('content', bg); }")
private external fun jsSetThemeColor(bg: String, dark: Boolean)

@Composable
actual fun SystemBarAppearance(mode: ThemeMode, darkTheme: Boolean) {
    SideEffect {
        val bg = if (darkTheme) "#0b111b" else "#f6f8fb"
        runCatching { jsSetThemeColor(bg, darkTheme) }
    }
}
