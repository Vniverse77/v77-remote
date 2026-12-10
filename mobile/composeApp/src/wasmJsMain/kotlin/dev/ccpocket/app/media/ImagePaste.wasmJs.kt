@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

// Installs a document-level `paste` listener. When the focused composer is the target and the clipboard
// carries image items it reads them (FileReader -> base64), swallows the event and reports them; pure text
// pastes are left completely alone (no preventDefault) so Compose's own text paste keeps working.
@JsFun("(isFocused, onItem, onDone) => { const h = (e) => { if (!isFocused()) return; const items = Array.from((e.clipboardData && e.clipboardData.items) || []).filter(i => i.kind === 'file' && (i.type || '').startsWith('image/')); if (items.length === 0) return; e.preventDefault(); const files = items.map(i => i.getAsFile()).filter(f => f); let remaining = files.length; if (remaining === 0) return; for (const f of files) { const r = new FileReader(); r.onload = () => { const url = String(r.result || ''); const idx = url.indexOf(','); onItem(f.type || 'image/png', idx >= 0 ? url.slice(idx + 1) : ''); if (--remaining === 0) onDone(); }; r.onerror = () => { if (--remaining === 0) onDone(); }; r.readAsDataURL(f); } }; document.addEventListener('paste', h, true); return h; }")
private external fun jsInstallPasteListener(
    isFocused: () -> Boolean,
    onItem: (mime: String, base64: String) -> Unit,
    onDone: () -> Unit,
): JsAny

@JsFun("(h) => { document.removeEventListener('paste', h, true); }")
private external fun jsRemovePasteListener(handler: JsAny)

/** Ctrl+V / context-menu paste of a clipboard image while the composer is focused attaches it. */
@Composable
actual fun Modifier.imagePasteReceiver(onImages: (List<ByteArray>) -> Unit): Modifier {
    val cb = rememberUpdatedState(onImages)
    var focused by remember { mutableStateOf(false) }
    val focusedNow = rememberUpdatedState(focused)
    DisposableEffect(Unit) {
        val collected = mutableListOf<PastedItem>()
        val handler = jsInstallPasteListener(
            isFocused = { focusedNow.value },
            onItem = { mime, b64 -> collected += PastedItem(mime, b64) },
            onDone = {
                val images = pastedImageBytes(collected.toList())
                collected.clear()
                if (images.isNotEmpty()) cb.value(images)
            },
        )
        onDispose { jsRemovePasteListener(handler) }
    }
    return onFocusChanged { focused = it.isFocused }
}
