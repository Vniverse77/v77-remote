package dev.ccpocket.app.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import dev.ccpocket.app.desktop.pickAttachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native AWT file dialog for the shared composer (the desktop ChatPane has its own combined dialog).
 *  Only non-image picks are returned here; images belong to the image attacher. */
@Composable
actual fun rememberFileAttacher(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            val picked = withContext(Dispatchers.IO) { runCatching { pickAttachments() }.getOrNull() }
            val files = picked?.files.orEmpty()
            if (files.isNotEmpty()) cb.value(files)
        }
    }
}
