@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package dev.ccpocket.app.share

import kotlin.io.encoding.Base64

@JsFun("(name, b64, mime) => { const raw = atob(b64); const u8 = new Uint8Array(raw.length); for (let i = 0; i < raw.length; i++) u8[i] = raw.charCodeAt(i); const blob = new Blob([u8], { type: mime || 'application/octet-stream' }); const url = URL.createObjectURL(blob); const a = document.createElement('a'); a.href = url; a.download = name; document.body.appendChild(a); a.click(); document.body.removeChild(a); setTimeout(() => URL.revokeObjectURL(url), 10000); }")
private external fun jsDownloadFile(name: String, base64: String, mime: String)

actual val exportIsSaveDialog: Boolean = true

actual fun shareFile(name: String, bytes: ByteArray, mediaType: String?) {
    runCatching {
        jsDownloadFile(name, Base64.Default.encode(bytes), mediaType ?: "application/octet-stream")
    }
}

actual fun previewFile(name: String, bytes: ByteArray, mediaType: String?, onShown: () -> Unit): Boolean = false
