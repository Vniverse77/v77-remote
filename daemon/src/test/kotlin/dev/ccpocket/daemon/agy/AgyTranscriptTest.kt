package dev.ccpocket.daemon.agy

import dev.ccpocket.protocol.ChatRole
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Synthetic protobuf fixtures in the shape of real agy step payloads (no real conversation content). */
class AgyTranscriptTest {
    private fun varint(v: Long): ByteArray {
        val o = ByteArrayOutputStream(); var x = v
        while (x >= 0x80) { o.write(((x and 0x7f) or 0x80).toInt()); x = x ushr 7 }
        o.write(x.toInt()); return o.toByteArray()
    }
    private fun key(n: Int, t: Int) = varint(((n shl 3) or t).toLong())
    private fun v(n: Int, x: Long) = key(n, 0) + varint(x)
    private fun b(n: Int, d: ByteArray) = key(n, 2) + varint(d.size.toLong()) + d
    private fun s(n: Int, t: String) = b(n, t.toByteArray())
    private fun m(n: Int, vararg parts: ByteArray) = b(n, parts.fold(ByteArray(0)) { a, p -> a + p })

    private fun user(text: String) = v(1, 14) + v(4, 3) + m(19, s(2, text), m(3, s(1, text)))
    private fun model(text: String) = v(1, 15) + v(4, 3) + m(20, s(1, text), s(8, text))
    private fun tool(name: String, args: String, result: String?, err: String? = null) =
        v(1, 132) + m(5, m(4, s(1, "call_1"), s(2, name), s(3, args))) +
            (if (result != null) m(140, m(2, s(1, result))) else ByteArray(0)) +
            (if (err != null) m(31, s(2, err)) else ByteArray(0))

    @Test fun userAndModelRows() {
        val u = AgyTranscript.rowsOf(0, 14, 3, user("hello there"))
        assertEquals(ChatRole.USER, u.single().role); assertEquals("hello there", u.single().text); assertEquals(0L, u.single().seq)
        val a = AgyTranscript.rowsOf(1, 15, 3, model("hi, ready"))
        assertEquals(ChatRole.ASSISTANT, a.single().role); assertEquals("hi, ready", a.single().text)
    }

    @Test fun modelTurnWithOnlyToolCallsAddsNoBubble() {
        val calls = v(1, 15) + m(20, m(7, s(1, "c"), s(2, "read_file"), s(3, "{}")))
        assertTrue(AgyTranscript.rowsOf(2, 15, 3, calls).isEmpty())
    }

    @Test fun toolRowIsClaudeShapedWithResult() {
        val r = AgyTranscript.rowsOf(3, 132, 3, tool("run_command", """{"CommandLine":"ls -la","WaitMsBeforeAsync":10}""", "file-a\nfile-b")).single()
        assertEquals(ChatRole.TOOL, r.role); assertEquals("Bash", r.tool); assertEquals(true, r.ok)
        assertEquals("""{"command":"ls -la"}""", r.text); assertEquals("file-a\nfile-b", r.output)
    }

    @Test fun failedToolShowsErrorText() {
        val r = AgyTranscript.rowsOf(4, 132, 7, tool("read_file", """{"Path":"/tmp/x"}""", null, "file does not exist")).single()
        assertEquals("Read", r.tool); assertEquals(false, r.ok); assertTrue(r.error); assertEquals("file does not exist", r.output)
    }

    @Test fun runningToolHasNoVerdict() {
        val r = AgyTranscript.rowsOf(5, 132, 4, tool("search_web", """{"query":"q"}""", null)).single()
        assertNull(r.ok); assertNull(r.output); assertEquals("WebSearch", r.tool)
    }

    @Test fun unknownStepsAndGarbageAreSkipped() {
        assertTrue(AgyTranscript.rowsOf(6, 101, 3, v(1, 101) + m(114, s(1, "reminder"))).isEmpty())
        assertTrue(AgyTranscript.rowsOf(7, 14, 3, byteArrayOf(0x0f, 0x7f, 0x01)).isEmpty())
        assertNull(PbMsg.parse(byteArrayOf(0x12, 0x7f)))
    }

    @Test fun readsSqliteDbReadOnly() {
        val f = Files.createTempFile("agy", ".db")
        java.sql.DriverManager.getConnection("jdbc:sqlite:$f").use { c ->
            c.createStatement().execute("CREATE TABLE steps (idx integer, step_type integer, status integer, step_payload blob, PRIMARY KEY(idx))")
            fun ins(i: Int, t: Int, st: Int, p: ByteArray) = c.prepareStatement("INSERT INTO steps VALUES (?,?,?,?)").use {
                it.setInt(1, i); it.setInt(2, t); it.setInt(3, st); it.setBytes(4, p); it.executeUpdate()
            }
            ins(0, 14, 3, user("question")); ins(1, 15, 3, model("answer")); ins(2, 132, 3, tool("read_file", """{"Path":"/a"}""", "body"))
            ins(3, 101, 3, v(1, 101))
        }
        val s = AgyTranscript.read(f)
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.TOOL), s.messages.map { it.role })
        assertEquals(3L, s.lastSeq ?: -1); assertEquals(0L, s.firstSeq)
        val fp = assertNotNull(AgyTranscript.fingerprint(f)); assertEquals(4L, fp.count)
        assertEquals("question", AgyTranscript.title(f))
        val older = AgyTranscript.page(f, 2, 10)
        assertEquals(2, older.messages.size)

        // Incremental polling: append a new step and verify readAfter returns only the new row as a delta
        val win = AgyTranscript.readWindowWithUnsettled(f, maxRows = 80)
        assertEquals(3L, win.maxIdx)
        assertTrue(win.unsettledTools.isEmpty())
        java.sql.DriverManager.getConnection("jdbc:sqlite:$f").use { c ->
            c.prepareStatement("INSERT INTO steps VALUES (?,?,?,?)").use {
                it.setInt(1, 4); it.setInt(2, 15); it.setInt(3, 3); it.setBytes(4, model("follow-up")); it.executeUpdate()
            }
        }
        val delta = assertNotNull(AgyTranscript.readAfter(f, win.maxIdx))
        assertTrue(delta.slice.delta)
        assertEquals(listOf("follow-up"), delta.slice.messages.map { it.text })
        assertEquals(4L, delta.maxIdx)
        Files.delete(f)
    }

    @Test fun streamingModelRowIsWatchedUntilSettled() {
        val f = Files.createTempFile("agy", ".db")
        java.sql.DriverManager.getConnection("jdbc:sqlite:$f").use { c ->
            c.createStatement().execute("CREATE TABLE steps (idx integer, step_type integer, status integer, step_payload blob, PRIMARY KEY(idx))")
            c.prepareStatement("INSERT INTO steps VALUES (?,?,?,?)").use {
                it.setInt(1, 0); it.setInt(2, 15); it.setInt(3, 2); it.setBytes(4, model("Wrote [a](file:///tm")); it.executeUpdate()
            }
        }
        val win = AgyTranscript.readWindowWithUnsettled(f, maxRows = 80)
        assertEquals(setOf(0L), win.unsettledTools.keys)
        java.sql.DriverManager.getConnection("jdbc:sqlite:$f").use { c -> c.createStatement().execute("UPDATE steps SET status = 3") }
        assertTrue(AgyTranscript.unsettledChanged(f, win.unsettledTools))
        Files.delete(f)
    }

    @Test fun conversationIdFromCommandLines() {
        val id = "9776a9e2-15a0-46fb-8893-7c0fbd53c028"
        assertEquals(id, dev.ccpocket.daemon.tmux.TmuxService.parseConversationId(listOf("--resume", id, "--model", "sonnet")))
        assertEquals(id, dev.ccpocket.daemon.tmux.TmuxService.parseConversationId(listOf("--conversation", id, "--remote-control")))
        assertEquals(id, dev.ccpocket.daemon.tmux.TmuxService.parseConversationId(listOf("--session-id=$id")))
        assertNull(dev.ccpocket.daemon.tmux.TmuxService.parseConversationId(listOf("--model", "sonnet")))
        assertNull(dev.ccpocket.daemon.tmux.TmuxService.parseConversationId(listOf("--resume", "--model")))
    }
}
