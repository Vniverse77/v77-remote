package dev.ccpocket.daemon.disk

import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class ToolInputReplayTest {
    private fun replay(command: String): String {
        val file = Files.createTempFile("tool-input", ".jsonl")
        try {
            val cmd = Json.encodeToString(kotlinx.serialization.serializer<String>(), command)
            file.writeText(listOf(
                """{"type":"user","uuid":"u1","message":{"content":"run it"}}""",
                """{"type":"assistant","uuid":"a1","message":{"content":[{"type":"tool_use","id":"t1","name":"Bash","input":{"command":$cmd,"description":"demo"}}]}}""",
            ).joinToString("\n"))
            return TranscriptReplay.read(file).first { it.tool == "Bash" }.text
        } finally { Files.deleteIfExists(file) }
    }

    @Test fun multiLineCommandReplaysAsFullValidJson() {
        val cmd = "set -e\ncd /tmp\necho one\necho two"
        val obj = Json.parseToJsonElement(replay(cmd)).jsonObject
        assertEquals(cmd, obj["command"]!!.jsonPrimitive.content)
    }

    @Test fun oversizedCommandStaysValidJsonWithinCap() {
        val cmd = (1..2000).joinToString("\n") { "echo line $it" }
        val text = replay(cmd)
        assertTrue(text.length <= TranscriptReplay.MAX_TOOL_INPUT)
        val c = (Json.parseToJsonElement(text) as JsonObject)["command"]!!.jsonPrimitive.content
        assertTrue(c.startsWith("echo line 1\necho line 2"))
    }

    @Test fun nestedAndNonObjectInputsStayValidJsonWithinCap() {
        val big = "x".repeat(50_000)
        val nested = kotlinx.serialization.json.buildJsonObject {
            put("edits", kotlinx.serialization.json.buildJsonArray {
                add(kotlinx.serialization.json.buildJsonObject { put("old", big); put("new", big) })
                add(kotlinx.serialization.json.JsonPrimitive(big))
            })
        }
        val t1 = TranscriptReplay.capToolInput(nested)!!
        assertTrue(t1.length <= TranscriptReplay.MAX_TOOL_INPUT)
        val edits = Json.parseToJsonElement(t1).jsonObject["edits"] as kotlinx.serialization.json.JsonArray
        assertEquals(2, edits.size)
        val arr = kotlinx.serialization.json.JsonArray(List(5000) { kotlinx.serialization.json.JsonPrimitive("item $it " + "y".repeat(40)) })
        val t2 = TranscriptReplay.capToolInput(arr)!!
        assertTrue(t2.length <= TranscriptReplay.MAX_TOOL_INPUT)
        Json.parseToJsonElement(t2) // never half a document
        Json.parseToJsonElement(TranscriptReplay.capToolInput(kotlinx.serialization.json.JsonPrimitive(big))!!)
    }
}
