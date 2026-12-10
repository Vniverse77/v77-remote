package dev.ccpocket.daemon.launch

import dev.ccpocket.protocol.ChatRole
import dev.ccpocket.protocol.ThreadListGet
import dev.ccpocket.protocol.ThreadTranscriptGet
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadHistoryServiceTest {
    private val tmp = Files.createTempDirectory("threads-test").toFile().canonicalFile
    private val home = File(tmp, "home").apply { mkdirs() }
    private val claude = File(tmp, "claude/projects").apply { mkdirs() }
    private val codex = File(tmp, "codex/sessions").apply { mkdirs() }
    private val sid = "6f1c2a9e-0000-4000-8000-000000000001"

    @AfterTest fun cleanup() { tmp.deleteRecursively() }

    private fun proj(name: String) = File(home, "projects/$name").apply { mkdirs() }.canonicalPath

    private fun holders(held: Map<String, String> = emptyMap()) =
        ThreadHolders(agentsDir = { File(tmp, "no-agents") }, processes = { emptyList() }, ownLive = { held.containsKey(it) }).let { base ->
            // pins are simulated through ownLive: heldBy("V77 session") — enough to prove the list carries the holder
            base
        }

    private fun svc(holders: ThreadHolders = holders(), maxClaudeBytes: Long = 512L * 1024 * 1024, maxCodexBytes: Long = 64L * 1024 * 1024, maxDirs: Int = 400) =
        ThreadHistoryService(holders, { claude.toPath() }, { codex.toPath() }, home = { home.path }, maxClaudeDirs = maxDirs,
            maxClaudeBytes = maxClaudeBytes, maxCodexBytes = maxCodexBytes)

    private fun ts(sec: Int) = "2026-12-01T10:%02d:%02dZ".format(sec / 60, sec % 60)

    /** One turn: prompt, one Read tool call that ends [workSec] later with the answer. */
    private fun turn(cwd: String, n: Int, start: Int, workSec: Int): String = buildString {
        appendLine("""{"type":"user","uuid":"u$n","cwd":"$cwd","timestamp":"${ts(start)}","message":{"role":"user","content":"Question $n"}}""")
        appendLine("""{"type":"assistant","timestamp":"${ts(start + 1)}","message":{"role":"assistant","content":[{"type":"tool_use","id":"t$n","name":"Read","input":{"file_path":"a$n.kt"}}]}}""")
        appendLine("""{"type":"user","timestamp":"${ts(start + 2)}","message":{"role":"user","content":[{"type":"tool_result","tool_use_id":"t$n","content":"ok"}]}}""")
        appendLine("""{"type":"assistant","timestamp":"${ts(start + 1 + workSec)}","message":{"role":"assistant","content":[{"type":"text","text":"Answer $n"}]}}""")
    }

    private fun claudeThread(cwd: String, id: String = sid, turns: Int = 1, mtime: Long = 5_000_000): File {
        val d = File(claude, cwd.replace(Regex("[^A-Za-z0-9-]"), "-")).apply { mkdirs() }
        return File(d, "$id.jsonl").apply {
            writeText((1..turns).joinToString("") { turn(cwd, it, it * 100, 195) }); setLastModified(mtime)
        }
    }

    @Test
    fun lists_a_projects_threads_with_title_and_agent_and_filters_by_project() {
        val a = proj("alpha"); val b = proj("beta")
        claudeThread(a); claudeThread(b, "7a1c2a9e-0000-4000-8000-000000000002")
        val r = svc().listBlocking(ThreadListGet("r", a))
        assertEquals(1, r.threads.size)
        assertEquals("claude", r.threads[0].agent); assertEquals(sid, r.threads[0].threadId); assertEquals(a, r.threads[0].path)
        assertTrue("Question 1" in r.threads[0].title, r.threads[0].title)
        assertNull(r.threads[0].heldBy)
        assertEquals(2, svc().listBlocking(ThreadListGet("r", null)).threads.size)
    }

    @Test
    fun a_held_thread_carries_its_holder() {
        val a = proj("alpha"); claudeThread(a)
        val r = svc(holders(mapOf(sid to "x"))).listBlocking(ThreadListGet("r", a))
        assertEquals("V77 session", r.threads.single().heldBy)
    }

    @Test
    fun threads_outside_home_and_symlinked_transcripts_are_never_listed_or_read() {
        val a = proj("alpha")
        val outside = File(tmp, "elsewhere").apply { mkdirs() }.canonicalPath
        claudeThread(outside, "8b1c2a9e-0000-4000-8000-000000000003")
        val real = File(tmp, "secret.jsonl").apply { writeText(turn(a, 1, 100, 10)) }
        val d = File(claude, a.replace(Regex("[^A-Za-z0-9-]"), "-")).apply { mkdirs() }
        Files.createSymbolicLink(File(d, "9c1c2a9e-0000-4000-8000-000000000004.jsonl").toPath(), real.toPath())
        val s = svc()
        assertEquals(emptyList(), s.listBlocking(ThreadListGet("r", null)).threads)
        assertEquals("not_found", s.transcriptBlocking(ThreadTranscriptGet("t", "claude", "8b1c2a9e-0000-4000-8000-000000000003")).error)
        assertEquals("not_found", s.transcriptBlocking(ThreadTranscriptGet("t", "claude", "9c1c2a9e-0000-4000-8000-000000000004")).error)
        assertEquals(emptyList(), s.listBlocking(ThreadListGet("r", outside)).threads, "a project path outside home lists nothing")
    }

    @Test
    fun transcript_pages_newest_first_and_a_turn_folds_to_its_work_time() {
        val a = proj("alpha"); claudeThread(a, turns = 12)
        val s = svc()
        val first = s.transcriptBlocking(ThreadTranscriptGet("t", "claude", sid, limit = 8))
        assertTrue(first.ok, first.error)
        assertEquals(a, first.path); assertTrue(first.hasMore); assertEquals(8, first.messages.size)
        assertEquals("Answer 12", first.messages.last().text)
        val read = first.messages.last { it.role == ChatRole.TOOL }
        assertEquals(195, read.durationSec, "gap from the tool call to the answer = the work time")
        // walk back to the start: every row exactly once, in order
        val all = ArrayList(first.messages)
        var cursor = first.firstSeq; var more = first.hasMore; var guard = 0
        while (more && guard++ < 20) {
            val p = s.transcriptBlocking(ThreadTranscriptGet("t", "claude", sid, beforeSeq = cursor, limit = 8))
            assertTrue(p.ok, p.error); all.addAll(0, p.messages); cursor = p.firstSeq; more = p.hasMore
        }
        assertFalse(more)
        assertEquals((1..12).map { "Question $it" }, all.filter { it.role == ChatRole.USER }.map { it.text })
        assertEquals(12, all.count { it.role == ChatRole.TOOL })
    }

    @Test
    fun transcript_errors_are_short_codes() {
        val a = proj("alpha"); claudeThread(a)
        val s = svc()
        assertEquals("invalid", s.transcriptBlocking(ThreadTranscriptGet("t", "claude", "../../etc/passwd")).error)
        assertEquals("invalid", s.transcriptBlocking(ThreadTranscriptGet("t", "agy", sid)).error)
        assertEquals("invalid", s.transcriptBlocking(ThreadTranscriptGet("t", "claude", sid, beforeSeq = -1)).error)
        assertEquals("not_found", s.transcriptBlocking(ThreadTranscriptGet("t", "claude", "0d1c2a9e-0000-4000-8000-0000000000aa")).error)
        assertEquals("too_large", svc(maxClaudeBytes = 10).transcriptBlocking(ThreadTranscriptGet("t", "claude", sid)).error)
    }

    @Test
    fun transcript_reports_the_holder_fresh_and_a_page_does_not_repeat_the_title() {
        val a = proj("alpha"); claudeThread(a, turns = 6)
        val first = svc(holders(mapOf(sid to "x"))).transcriptBlocking(ThreadTranscriptGet("t", "claude", sid, limit = 4))
        assertEquals("V77 session", first.heldBy); assertNotNull(first.title)
        val older = svc().transcriptBlocking(ThreadTranscriptGet("t", "claude", sid, beforeSeq = first.firstSeq, limit = 4))
        assertNull(older.title); assertNull(older.heldBy)
    }

    private val cid = "019b0000-1111-7222-8333-444455556666"
    private fun codexThread(cwd: String, id: String = cid) {
        val d = File(codex, "2026/12/01").apply { mkdirs() }
        File(d, "rollout-2026-12-01T10-00-00-$id.jsonl").apply {
            writeText(buildString {
                appendLine("""{"timestamp":"${ts(0)}","type":"session_meta","payload":{"id":"$id","cwd":"$cwd"}}""")
                appendLine("""{"timestamp":"${ts(1)}","type":"response_item","payload":{"type":"message","role":"user","content":[{"type":"input_text","text":"List the files"}]}}""")
                appendLine("""{"timestamp":"${ts(5)}","type":"response_item","payload":{"type":"function_call","name":"shell","call_id":"c1","arguments":"{\"cmd\":\"ls\"}"}}""")
                appendLine("""{"timestamp":"${ts(65)}","type":"response_item","payload":{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Here they are"}]}}""")
            }); setLastModified(4_000_000)
        }
    }

    @Test
    fun codex_threads_list_and_read_with_tool_durations() {
        val a = proj("alpha"); codexThread(a)
        val s = svc()
        val l = s.listBlocking(ThreadListGet("r", a)).threads.single()
        assertEquals("codex", l.agent); assertEquals(cid, l.threadId)
        val t = s.transcriptBlocking(ThreadTranscriptGet("t", "codex", cid))
        assertTrue(t.ok, t.error)
        assertEquals(listOf(ChatRole.USER, ChatRole.TOOL, ChatRole.ASSISTANT), t.messages.map { it.role })
        assertEquals(60, t.messages[1].durationSec)
        assertEquals("too_large", svc(maxCodexBytes = 10).transcriptBlocking(ThreadTranscriptGet("t", "codex", cid)).error)
    }

    @Test
    fun scan_caps_bound_the_work_and_report_truncation() {
        (1..6).forEach { claudeThread(proj("p$it"), "a%07d-0000-4000-8000-000000000000".format(it), mtime = it * 1_000_000L) }
        val r = svc(maxDirs = 3).listBlocking(ThreadListGet("r", null))
        assertTrue(r.truncated); assertTrue(r.threads.size <= 3)
    }
}
