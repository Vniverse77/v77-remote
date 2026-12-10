package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import dev.ccpocket.app.desktop.pickImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native AWT multi-select image dialog; the blocking dialog runs on IO. */
@Composable
actual fun rememberImageAttacher(onPicked: (List<ByteArray>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            val picked = withContext(Dispatchers.IO) { runCatching { pickImages() }.getOrDefault(emptyList()) }
            if (picked.isNotEmpty()) cb.value(picked)
        }
    }
}
