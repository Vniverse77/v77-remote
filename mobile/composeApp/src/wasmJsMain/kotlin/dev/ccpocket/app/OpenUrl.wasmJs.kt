@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app

@JsFun("(url) => { window.open(url, '_blank', 'noopener,noreferrer'); }")
private external fun jsOpenUrl(url: String)

actual fun openWebUrl(url: String) {
    runCatching { jsOpenUrl(url) }
}
