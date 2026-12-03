package dev.ccpocket.daemon.disk

import dev.ccpocket.protocol.ChatRole
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaudeTranscriptTailTest {

    private fun userLine(text: String) =
        """{"type":"user","message":{"role":"user","content":"$text"}}"""

    private fun assistantLine(text: String, model: String = "claude-sonnet-5-5", input: Long = 1200, output: Long = 300) =
        """{"type":"assistant","message":{"role":"assistant","model":"$model","content":[{"type":"text","text":"$text"}],"usage":{"input_tokens":$input,"output_tokens":$output}}}"""

    @Test
    fun incrementalTailReadsOnlyAppendedBytesAndTracksModelAndTitle() {
        val file = Files.createTempFile("claude-tail-", ".jsonl")
        try {
            Files.writeString(file, userLine("first question") + "\n" + assistantLine("first answer", model = "claude-opus-5-5") + "\n")
            val tail = TranscriptReplay.Tail(initialMaxMessages = 80)

            val first = tail.slice(file, sinceSeq = null)
            assertFalse(first.delta)
            assertEquals(2, first.messages.size)
            assertEquals("claude-opus-5-5", tail.model)
            assertEquals(1500L, tail.contextUsed)
            assertEquals("first question", tail.title)
            val bytesAfterFirst = tail.bytesRead

            // Re-reading without changes reads 0 additional bytes
            val idle = tail.slice(file, sinceSeq = first.lastSeq)
            assertTrue(idle.delta)
            assertTrue(idle.messages.isEmpty())
            assertEquals(bytesAfterFirst, tail.bytesRead)

            // Appending a new turn reads only the newly appended bytes and emits a delta
            val appended = userLine("second question") + "\n" + assistantLine("second answer", model = "claude-haiku-5-5", input = 2000, output = 400) + "\n"
            Files.writeString(file, appended, StandardOpenOption.APPEND)
            val delta = tail.slice(file, sinceSeq = first.lastSeq)
            assertTrue(delta.delta)
            assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT), delta.messages.map { it.role })
            assertEquals("second answer", delta.messages.last().text)
            assertEquals("claude-haiku-5-5", tail.model)
            assertEquals(2400L, tail.contextUsed)
            assertEquals(bytesAfterFirst + appended.toByteArray().size, tail.bytesRead)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun initialWindowCapsAtConfiguredMaxWithHasMore() {
        val file = Files.createTempFile("claude-cap-", ".jsonl")
        try {
            val sb = StringBuilder()
            for (i in 1..120) {
                sb.append(userLine("msg-$i")).append('\n')
            }
            Files.writeString(file, sb.toString())
            val tail = TranscriptReplay.Tail(initialMaxMessages = 80)
            val initial = tail.slice(file, sinceSeq = null)
            assertFalse(initial.delta)
            assertEquals(80, initial.messages.size)
            assertTrue(initial.hasMore)
            assertEquals("msg-41", initial.messages.first().text)
            assertEquals("msg-120", initial.messages.last().text)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun toolCallThatSettlesAcrossPollsNeverDropsTheToolRow() {
        val file = Files.createTempFile("claude-tool-", ".jsonl")
        try {
            val toolUse = """{"type":"assistant","message":{"role":"assistant","model":"claude-sonnet-5-5","content":[{"type":"tool_use","id":"tu1","name":"Read","input":{"file_path":"/x/README.md"}}]}}"""
            val toolResult = """{"type":"user","message":{"role":"user","content":[{"type":"tool_result","tool_use_id":"tu1","content":"# t"}]}}"""
            Files.writeString(file, userLine("hi") + "\n" + assistantLine("hello") + "\n")
            val tail = TranscriptReplay.Tail(initialMaxMessages = 80)
            val first = tail.slice(file, null)
            Files.writeString(file, userLine("read it") + "\n" + toolUse + "\n", StandardOpenOption.APPEND)
            val d1 = tail.slice(file, first.lastSeq)
            assertTrue(d1.delta)
            assertEquals(listOf(ChatRole.USER, ChatRole.TOOL), d1.messages.map { it.role })
            Files.writeString(file, toolResult + "\n" + assistantLine("done") + "\n", StandardOpenOption.APPEND)
            val d2 = tail.slice(file, d1.lastSeq)
            // either a delta holding the fresh text row, or a full window that still contains the settled tool row
            val all = if (d2.delta) d1.messages + d2.messages else d2.messages
            assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.USER, ChatRole.TOOL, ChatRole.ASSISTANT), all.map { it.role })
            assertFalse(d2.messages.map { it.seq }.let { s -> s.size != s.toSet().size })
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
