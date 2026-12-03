package dev.ccpocket.app.media

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun Modifier.imagePasteReceiver(onImages: (List<ByteArray>) -> Unit): Modifier {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnImages by rememberUpdatedState(onImages)
    val listener = remember(context, scope) {
        object : ReceiveContentListener {
            override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
                if (!transferableContent.hasMediaType(MediaType.Image)) {
                    return transferableContent
                }
                val uris = ArrayList<Uri>()
                val remaining = transferableContent.consume { item ->
                    val uri = item.uri ?: return@consume false
                    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                    if (mime == null || mime.startsWith("image/", ignoreCase = true)) {
                        uris += uri
                        true
                    } else {
                        false
                    }
                }
                if (uris.isNotEmpty()) {
                    scope.launch {
                        val bytesList = withContext(Dispatchers.IO) {
                            uris.mapNotNull { uri ->
                                runCatching {
                                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                }.getOrNull()?.takeIf { it.isNotEmpty() }
                            }
                        }
                        if (bytesList.isNotEmpty()) currentOnImages(bytesList)
                    }
                }
                return remaining
            }
        }
    }
    return this.contentReceiver(listener)
}
