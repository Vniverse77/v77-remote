package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.launch.ThreadHolders.Proc
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadHoldersTest {
    private val id = "6f1c2a9e-0000-4000-8000-000000000001"
    private val tmp = Files.createTempDirectory("holders-test").toFile()

    @Test
    fun claude_flag_forms_match_exact_tokens_only() {
        fun p(vararg a: String) = Proc(10, "/usr/bin/node", listOf("/home/alex/.local/bin/claude") + a)
        assertTrue(ThreadHolders.matches("claude", id, p("--resume", id)))
        assertTrue(ThreadHolders.matches("claude", id, p("--resume=$id")))
        assertTrue(ThreadHolders.matches("claude", id, p("-r", id, "--remote-control", "x")))
        assertTrue(ThreadHolders.matches("claude", id, p("--session-id", id)))
        assertFalse(ThreadHolders.matches("claude", id, p("--resume", id + "0")), "a longer id is another conversation")
        assertFalse(ThreadHolders.matches("claude", id, p("--model", id)), "the id after another flag is not a hold")
        assertFalse(ThreadHolders.matches("claude", id, Proc(10, "/usr/bin/vim", listOf("--resume", id))), "other programs never count")
        // the native binary lives under .../share/claude/versions/<v>
        assertTrue(ThreadHolders.matches("claude", id, Proc(11, "/home/alex/.local/share/claude/versions/2.1.5", listOf("--resume", id))))
    }

    @Test
    fun agy_grok_and_interleaved_codex_flags_are_covered() {
        assertTrue(ThreadHolders.matches("agy", id, Proc(20, "/usr/bin/agy", listOf("--conversation", id))))
        assertTrue(ThreadHolders.matches("agy", id, Proc(20, "/usr/bin/agy", listOf("--conversation=$id"))))
        assertFalse(ThreadHolders.matches("agy", id, Proc(20, "/usr/bin/agy", listOf("--conversation", "other"))))
        assertTrue(ThreadHolders.matches("grok", id, Proc(21, "/usr/bin/grok", listOf("--resume", id))))
        assertTrue(ThreadHolders.matches("grok", id, Proc(21, "/usr/bin/grok", listOf("--session-id", id))))
        assertTrue(ThreadHolders.matches("codex", id, Proc(22, "/usr/bin/codex", listOf("resume", "-m", "gpt", id))))
        assertFalse(ThreadHolders.matches("codex", id, Proc(22, "/usr/bin/codex", listOf("-m", "gpt", id))), "no resume subcommand")
    }

    @Test
    fun codex_resume_subcommand_and_agent_separation() {
        assertTrue(ThreadHolders.matches("codex", id, Proc(12, "/usr/bin/codex", listOf("resume", id))))
        assertTrue(ThreadHolders.matches("codex", id, Proc(12, "/usr/bin/node", listOf("/x/bin/codex", "-m", "gpt", "resume", id))))
        assertFalse(ThreadHolders.matches("codex", id, Proc(13, "/usr/bin/claude", listOf("--resume", id))), "a claude process does not hold a codex thread")
        assertFalse(ThreadHolders.matches("claude", id, Proc(12, "/usr/bin/codex", listOf("resume", id))))
    }

    @Test
    fun pinned_rc_config_holds_even_without_a_process_and_names_the_agent() {
        val dir = File(tmp, "agents").apply { mkdirs() }
        File(dir, "main.json").writeText("""{"name":"main","agent":"claude","dir":"/home/alex/p","socket":"s","session":"s","sessionId":"$id","started":true}""")
        File(dir, "other.json").writeText("""{"name":"other","agent":"codex","dir":"/home/alex/p","socket":"s2","session":"s2","sessionId":"x1234567","started":true}""")
        File(dir, "broken.json").writeText("{not json")
        val h = ThreadHolders(agentsDir = { dir }, processes = { emptyList() })
        assertEquals("main", h.heldBy("claude", id))
        assertNull(h.heldBy("codex", id), "the pin names a claude conversation")
        assertEquals("other", h.heldBy("codex", "x1234567"))
        assertNull(h.heldBy("claude", "00000000-0000-4000-8000-00000000ffff"))
    }

    @Test
    fun own_live_conversation_and_own_pid_are_handled() {
        val h = ThreadHolders(agentsDir = { File(tmp, "none") }, processes = { listOf(Proc(99, "/usr/bin/claude", listOf("--resume", id))) }, ownLive = { it == "live-session-1" }, selfPid = 99)
        assertNull(h.heldBy("claude", id), "this daemon's own pid is never a foreign holder")
        assertEquals("V77 session", h.heldBy("claude", "live-session-1"))
    }

    @Test
    fun a_failing_process_table_means_free_not_a_crash() {
        val h = ThreadHolders(agentsDir = { File(tmp, "none") }, processes = { error("no /proc") })
        assertNull(h.heldBy("claude", id))
    }

    @Test
    fun npm_cli_js_layout_holds_but_a_random_script_named_claude_does_not() {
        assertTrue(ThreadHolders.matches("claude", id, Proc(30, "/usr/bin/node", listOf("/usr/lib/node_modules/@anthropic-ai/claude-code/cli.js", "--resume", id))))
        assertTrue(ThreadHolders.matches("codex", id, Proc(31, "/usr/bin/node", listOf("/usr/lib/node_modules/@openai/codex/bin/codex.js", "resume", id))))
        assertFalse(ThreadHolders.matches("claude", id, Proc(32, "/usr/bin/node", listOf("/tmp/claude.js", "--resume", id))))
        assertFalse(ThreadHolders.matches("claude", id, Proc(33, "/usr/bin/node", listOf("/tmp/x/claude", "--resume", id))))
    }
}
