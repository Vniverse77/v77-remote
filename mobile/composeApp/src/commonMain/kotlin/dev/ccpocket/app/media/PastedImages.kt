@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package dev.ccpocket.app.media

import kotlin.io.encoding.Base64

/** One clipboard item as the browser hands it over: its MIME type and the base64 payload (no data-URL prefix). */
class PastedItem(val mime: String, val base64: String)

/**
 * Turns pasted clipboard items into image bytes for the composer's attach pipeline. Non-image items
 * (text, html) and undecodable/empty payloads are skipped, so a plain text paste yields an empty list
 * and the caller leaves the browser's normal text paste alone.
 */
fun pastedImageBytes(items: List<PastedItem>): List<ByteArray> =
    items.filter { it.mime.startsWith("image/", ignoreCase = true) }
        .mapNotNull { runCatching { Base64.Default.decode(it.base64) }.getOrNull() }
        .filter { it.isNotEmpty() }
