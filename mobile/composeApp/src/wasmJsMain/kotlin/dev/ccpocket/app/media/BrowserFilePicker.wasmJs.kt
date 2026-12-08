@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import kotlin.io.encoding.Base64

@JsFun("(accept, onFile, onDone) => { const input = document.createElement('input'); input.type = 'file'; input.multiple = true; if (accept) input.accept = accept; input.style.display = 'none'; document.body.appendChild(input); input.onchange = () => { const files = Array.from(input.files || []); document.body.removeChild(input); if (files.length === 0) return; let remaining = files.length; for (const f of files) { const reader = new FileReader(); reader.onload = () => { const url = String(reader.result || ''); const idx = url.indexOf(','); const b64 = idx >= 0 ? url.slice(idx + 1) : ''; onFile(f.name || 'file', Number(f.size || 0), f.type || '', b64); if (--remaining === 0) onDone(); }; reader.onerror = () => { if (--remaining === 0) onDone(); }; reader.readAsDataURL(f); } }; input.click(); }")
private external fun jsPickFiles(
    accept: String,
    onFile: (name: String, size: Double, mime: String, base64: String) -> Unit,
    onDone: () -> Unit,
)

internal fun launchBrowserFilePicker(accept: String, onPicked: (List<PickedFile>) -> Unit) {
    val collected = mutableListOf<PickedFile>()
    jsPickFiles(
        accept = accept,
        onFile = { name, size, mime, base64 ->
            val bytes = runCatching { Base64.Default.decode(base64) }.getOrNull() ?: return@jsPickFiles
            val mediaType = mime.ifBlank { mediaTypeFor(name) }
            collected += PickedFile(name = name, size = size.toLong().coerceAtLeast(bytes.size.toLong()), bytes = bytes, mediaType = mediaType)
        },
        onDone = {
            if (collected.isNotEmpty()) onPicked(collected.toList())
        },
    )
}

@Composable
actual fun rememberFileAttacher(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    return { launchBrowserFilePicker("") { cb.value(it) } }
}

@Composable
actual fun rememberImageAttacher(onPicked: (List<ByteArray>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    return { launchBrowserFilePicker("image/*") { files -> cb.value(files.map { it.bytes }) } }
}

@Composable
actual fun rememberVideoAttacher(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    return { launchBrowserFilePicker("video/*") { cb.value(it) } }
}

@Composable
actual fun rememberLocalVideoOpener(): (String) -> Unit = {}
