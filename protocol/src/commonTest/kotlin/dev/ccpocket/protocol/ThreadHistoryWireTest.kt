package dev.ccpocket.protocol

import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadHistoryWireTest {
    private fun rt(body: Frame, tag: String) {
        val env = Envelope(id = "x", ts = 0, body = body)
        val json = PocketJson.encodeToString(env)
        assertTrue("\"t\":\"$tag\"" in json, json)
        assertEquals(env, PocketJson.decodeFromString<Envelope>(json))
    }

    @Test
    fun thread_frames_roundtrip() {
        rt(ThreadListGet("r1", "/home/alex/projects/api", 20), "pocket/threads.listGet")
        rt(
            ThreadList("r1", "/home/alex/projects/api", listOf(ThreadEntry("claude", "6f1c2a9e-0000-4000-8000-000000000001", "/home/alex/projects/api", "Fix retry", 1L, "rc-main")), true),
            "pocket/threads.list",
        )
        rt(ThreadTranscriptGet("r2", "codex", "abc12345", 40, 50), "pocket/threads.get")
        rt(
            ThreadTranscript("r2", true, agent = "claude", threadId = "t", messages = listOf(
                HistoryMessage(ChatRole.TOOL, "Read a.kt", tool = "Read", durationSec = 12),
            ), firstSeq = 3, hasMore = true, heldBy = "rc-main"),
            "pocket/threads.transcript",
        )
    }

    @Test
    fun defaults_are_backward_compatible() {
        val g = PocketJson.decodeFromString<Envelope>("""{"id":"x","ts":0,"body":{"t":"pocket/threads.get","requestId":"r","agent":"claude","threadId":"t","future":1}}""").body as ThreadTranscriptGet
        assertNull(g.beforeSeq)
        assertEquals(60, g.limit)
        val h = PocketJson.decodeFromString<HistoryMessage>("""{"role":"tool","text":"x"}""")
        assertNull(h.durationSec)
        assertFalse(DaemonInfo().supportsThreadHistory)
    }
}
