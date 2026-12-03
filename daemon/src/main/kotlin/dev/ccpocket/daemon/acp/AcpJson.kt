package dev.ccpocket.daemon.acp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

// Lenient JSON accessors for the ACP client layer .
internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

/** Text of an ACP ContentBlock (`{type:"text",text:...}`) or a list of them joined. */
internal fun contentBlockText(el: kotlinx.serialization.json.JsonElement?): String? = when (el) {
    is JsonPrimitive -> el.contentOrNull
    is JsonObject -> if (el.str("type") == "text") el.str("text") else null
    is JsonArray -> el.mapNotNull { contentBlockText(it) }.joinToString("").takeIf { it.isNotEmpty() }
    else -> null
}

/** Text of an ACP ToolCallContent array (`[{type:"content", content:{type:"text", text:...}}]`). */
internal fun toolCallContentText(el: kotlinx.serialization.json.JsonElement?): String? = when (el) {
    is JsonArray -> el.mapNotNull { item ->
        ((item as? JsonObject)?.obj("content"))?.let { contentBlockText(it) } ?: contentBlockText(item)
    }.joinToString("").takeIf { it.isNotEmpty() }
    else -> contentBlockText(el)
}
