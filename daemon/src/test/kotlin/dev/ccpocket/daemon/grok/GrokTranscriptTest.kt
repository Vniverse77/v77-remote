package dev.ccpocket.daemon.grok

import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ChatRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Synthetic sessions in the shape grok 2.0.15 really writes (`~/.grok/agent-host/sessions/<id>/session.sqlite`):
 * a manifest naming a root blob whose repeated field 1 lists the message blobs, each an AI-SDK JSON message.
 * The message texts are invented; only the structure is copied from real sessions.
 */
class GrokTranscriptTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val system = """{"role":"system","content":"You are an AI coding assistant."}"""
    private val context = """{"role":"user","content":"<user_info>\nOS Version: linux\n</user_info>"}"""
    private val ask = """{"role":"user","content":[{"type":"text","text":"<timestamp>Monday, Dec 7, 2026, 4:38 AM (UTC+3)</timestamp>\n<user_query>\nList the files here.\n</user_query>"}]}"""
    private val reminderOnly = """{"role":"user","content":[{"type":"text","text":"<system_reminder>\nYou are now in Ask mode.\n</system_reminder>"}]}"""
    private val answer = """{"role":"assistant","content":[{"type":"reasoning","text":"","signature":"x"},
        {"type":"text","text":"I'll list them."},
        {"type":"tool-call","toolCallId":"call-1\nfc_1","toolName":"Shell","args":{"command":"ls","description":"List files"}},
        {"type":"tool-call","toolCallId":"call-2\nfc_2","toolName":"Read","args":{"path":"/home/user/project/a.txt","limit":20}}],"id":"msg_1"}"""
    private val results = """{"role":"tool","content":[
        {"type":"tool-result","toolCallId":"call-1\nfc_1","toolName":"Shell","result":"exit: 0\na.txt\n"},
        {"type":"tool-result","toolCallId":"call-2\nfc_2","toolName":"Read","result":"hello"}]}"""
    private val failed = """{"role":"tool","content":[{"type":"tool-result","toolCallId":"call-3","toolName":"Shell","result":"exit: 2\nno such file"}]}"""
    private val failedCall = """{"role":"assistant","content":[{"type":"tool-call","toolCallId":"call-3","toolName":"Shell","args":{"command":"cat missing"}}]}"""
    private val done = """{"role":"assistant","content":[{"type":"text","text":"There is one file: a.txt."}]}"""

    private fun obj(s: String): JsonObject = json.parseToJsonElement(s).jsonObject

    @Test fun mapsUserTextToolsAndAnswers() {
        val rows = GrokTranscript.rowsOf(listOf(system, context, ask, answer, results, done).map(::obj))
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.TOOL, ChatRole.TOOL, ChatRole.ASSISTANT), rows.map { it.role })
        assertEquals("List the files here.", rows[0].text)
        assertEquals("I'll list them.", rows[1].text)
        val shell = rows[2]
        assertEquals("Bash", shell.tool)
        assertEquals("ls", json.parseToJsonElement(shell.text).jsonObject["command"]?.jsonPrimitive?.content)
        assertEquals(true, shell.ok)
        assertEquals("exit: 0\na.txt", shell.output)
        val read = rows[3]
        assertEquals("Read", read.tool)
        assertEquals("/home/user/project/a.txt", json.parseToJsonElement(read.text).jsonObject["file_path"]?.jsonPrimitive?.content)
        assertEquals("hello", read.output)
        assertEquals("There is one file: a.txt.", rows[4].text)
        // seqs grow with the conversation and are unique
        val seqs = rows.map { it.seq!! }
        assertEquals(seqs.sorted(), seqs)
        assertEquals(seqs.size, seqs.toSet().size)
    }

    @Test fun injectedContextAndRemindersAreNotShownAsUserMessages() {
        assertNull(GrokTranscript.userText(obj(context)))
        assertNull(GrokTranscript.userText(obj(reminderOnly)))
        assertEquals("plain text", GrokTranscript.userText(obj("""{"role":"user","content":"plain text"}""")))
    }

    @Test fun nonZeroShellExitIsAFailedTool() {
        val rows = GrokTranscript.rowsOf(listOf(failedCall, failed).map(::obj))
        val t = rows.single()
        assertEquals(false, t.ok)
        assertTrue(t.error)
    }

    @Test fun toolWithoutResultIsStillRunning() {
        val rows = GrokTranscript.rowsOf(listOf(obj(failedCall)))
        assertNull(rows.single().ok)
    }

    @Test fun dbPathAcceptsOnlySessionUuids() {
        val home = Path.of("/tmp/grok-home")
        assertNotNull(GrokTranscript.dbPath("cad5b3b1-ff4a-40b6-a3e9-0f9a65eedfb3", home))
        assertNull(GrokTranscript.dbPath("../etc/passwd", home))
        assertNull(GrokTranscript.dbPath("my session title", home))
    }

    // ── sqlite store ──────────────────────────────────────────────────────────────────────────────────────

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** A session dir under [home] with [messages] stored the way grok stores them. */
    private fun writeSession(home: Path, id: String, cwd: String, messages: List<String>, title: String? = "Listing files") {
        val dir = home.resolve("agent-host/sessions/$id").also { Files.createDirectories(it) }
        val blobs = messages.map { it.toByteArray() }
        // root: field 1 (wire type 2) per message id, then an unrelated varint field like grok's
        val root = java.io.ByteArrayOutputStream().apply {
            blobs.forEach { b -> write(0x0A); write(32); write(sha(b)) }
            write(0x50); write(2) // field 10 = 2
        }.toByteArray()
        val rootHex = hex(sha(root))
        Class.forName("org.sqlite.JDBC")
        java.sql.DriverManager.getConnection("jdbc:sqlite:${dir.resolve("session.sqlite")}").use { c ->
            c.createStatement().use {
                it.execute("CREATE TABLE ItemTable (key TEXT UNIQUE ON CONFLICT REPLACE, value BLOB)")
                it.execute("CREATE TABLE cursorDiskKV (key TEXT UNIQUE ON CONFLICT REPLACE, value BLOB)")
            }
            c.prepareStatement("INSERT INTO ItemTable VALUES (?, ?)").use { st ->
                st.setString(1, "agentHost:sessionManifest")
                st.setBytes(2, """{"manifestVersion":1,"sessionId":"$id","latestRootBlobIdHex":"$rootHex"}""".toByteArray())
                st.execute()
            }
            c.prepareStatement("INSERT INTO cursorDiskKV VALUES (?, ?)").use { st ->
                (blobs + listOf(root)).forEach { b -> st.setString(1, "agentKv:blob:${hex(sha(b))}"); st.setBytes(2, b); st.execute() }
            }
        }
        Files.writeString(
            dir.resolve("meta.json"),
            """{"schemaVersion":1,"sessionId":"$id","origin":"host-native","createdAtMs":1000,"updatedAtMs":2000,""" +
                (title?.let { "\"title\":\"$it\"," } ?: "") + """"workspacePaths":["$cwd"],"latestRootBlobIdHex":"$rootHex"}""",
        )
    }

    @Test fun readsASessionStore() {
        val home = Files.createTempDirectory("grok-home")
        val id = "11111111-2222-3333-4444-555555555555"
        writeSession(home, id, "/home/user/project", listOf(system, context, ask, answer, results, done))
        val db = GrokTranscript.dbPath(id, home)!!
        val slice = GrokTranscript.read(db)
        assertEquals("complete", slice.quality)
        assertEquals(5, slice.messages.size)
        assertEquals("List the files here.", slice.messages.first().text)
        assertNotNull(GrokTranscript.fingerprint(db))
        assertEquals("Listing files", GrokTranscript.title(db))
        // paging: everything before the last row
        val older = GrokTranscript.page(db, slice.messages.last().seq!!, 10)
        assertEquals(4, older.messages.size)
    }

    @Test fun listsSessionsOfOneFolderAndFindsTheNewest() {
        val home = Files.createTempDirectory("grok-home")
        writeSession(home, "11111111-2222-3333-4444-555555555555", "/home/user/project", listOf(ask))
        writeSession(home, "66666666-2222-3333-4444-555555555555", "/home/user/other", listOf(ask))
        val list = GrokTranscript.listSessions("/home/user/project", home, now = 2_500)
        assertEquals(listOf("11111111-2222-3333-4444-555555555555"), list.map { it.sessionId })
        assertEquals(AgentKind.GROK, list.single().agent)
        assertTrue(list.single().live)
        assertEquals("11111111-2222-3333-4444-555555555555", GrokTranscript.newestFor("/home/user/project", 1_500, home))
        assertNull(GrokTranscript.newestFor("/home/user/project", 3_000, home))
    }

    @Test fun missingOrBrokenStoreIsUnavailable() {
        val home = Files.createTempDirectory("grok-home")
        val db = GrokTranscript.dbPath("11111111-2222-3333-4444-555555555555", home)!!
        assertEquals("unavailable", GrokTranscript.read(db).quality)
        assertNull(GrokTranscript.fingerprint(db))
    }
}
