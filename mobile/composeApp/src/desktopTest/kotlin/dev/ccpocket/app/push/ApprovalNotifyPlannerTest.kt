package dev.ccpocket.app.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApprovalNotifyPlannerTest {
    private fun n(ask: String, tool: String = "Write", preview: String = "{\"file_path\":\"/home/u/proj/test.txt\",\"content\":\"hunter2 secret body\"}", wd: String? = "/home/u/proj") =
        ApprovalNoticeText.notice("acct", "c1", ask, "Claude Code", tool, preview, wd, "Ultron")

    @Test fun write_shows_tool_and_basename_but_never_content() {
        val x = n("a1")
        assertEquals("Claude Code needs approval", x.title)
        assertEquals("Write test.txt", x.text)
        assertEquals("proj", x.project)
        assertFalse("hunter2" in x.text || "secret" in x.text)
    }

    @Test fun bash_is_prefixed_and_truncated() {
        val long = "npm test " + "x".repeat(200)
        val t = ApprovalNoticeText.summary("Bash", "{\"command\":\"$long\"}", null)
        assertTrue(t.startsWith("Bash: npm test"))
        assertTrue(t.length <= ApprovalNoticeText.MAX_TARGET + 8, t)
        assertEquals("Bash: npm test", ApprovalNoticeText.summary("Bash", "{\"command\":\"npm test\"}", null))
    }

    @Test fun secrets_in_commands_are_redacted() {
        val cmds = listOf(
            "curl -H 'Authorization: Bearer abc123def456ghi789jkl012mno345' https://x",
            "export API_TOKEN=sk-abcdefghijklmnopqrstuvwxyz0123 && run",
            "mysql --password hunter2 -e 1",
            "git clone https://user:pa55w0rd@github.com/a/b",
            "echo ghp_AbCdEfGhIjKlMnOpQrStUvWxYz0123456789",
        )
        for (c in cmds) {
            val t = ApprovalNoticeText.summary("Bash", "{\"command\":\"${c.replace("\"", "\\\"")}\"}", null)
            for (leak in listOf("abc123def456", "sk-abcdef", "hunter2", "pa55w0rd", "ghp_AbCd")) assertFalse(leak in t, "$leak leaked in: $t")
        }
    }

    @Test fun newlines_collapse_to_one_line() {
        val t = ApprovalNoticeText.summary("Bash", "{\"command\":\"echo a\\necho b\"}", null)
        assertFalse('\n' in t)
    }

    @Test fun unknown_agent_falls_back() {
        assertEquals("Agent needs approval", ApprovalNoticeText.notice("a", "c", "k", null, "Bash", "ls", null, "M").title)
    }

    @Test fun new_request_posts_once() {
        val t = ApprovalNotifyTracker()
        val a = n("a1")
        assertEquals(listOf(a), t.plan(listOf(a), emptySet()).post)
        assertTrue(t.plan(listOf(a), emptySet()).post.isEmpty()) // repeat refresh: no second alert
    }

    @Test fun answered_or_timed_out_request_is_cancelled() {
        val t = ApprovalNotifyTracker()
        val a = n("a1"); val b = n("a2")
        t.plan(listOf(a, b), emptySet())
        val p = t.plan(listOf(b), emptySet())
        assertEquals(listOf(a.key), p.cancel)
        assertTrue(p.post.isEmpty())
        assertEquals(listOf(b.key), t.plan(emptyList(), emptySet()).cancel)
    }

    @Test fun visible_request_is_not_posted_and_is_withdrawn_when_it_becomes_visible() {
        val t = ApprovalNotifyTracker()
        val a = n("a1")
        assertTrue(t.plan(listOf(a), setOf(a.key)).post.isEmpty())
        assertEquals(listOf(a), t.plan(listOf(a), emptySet()).post) // user left the session: now it matters
        assertEquals(listOf(a.key), t.plan(listOf(a), setOf(a.key)).cancel) // user came back to it
    }

    @Test fun disabled_cancels_everything() {
        val t = ApprovalNotifyTracker()
        val a = n("a1")
        t.plan(listOf(a), emptySet())
        val p = t.plan(listOf(a), emptySet(), enabled = false)
        assertEquals(listOf(a.key), p.cancel); assertTrue(p.post.isEmpty())
    }

    @Test fun finished_text_has_only_names() {
        assertEquals("Claude Code finished" to "in proj", finishedNoticeText("Claude Code", "proj"))
    }
}
