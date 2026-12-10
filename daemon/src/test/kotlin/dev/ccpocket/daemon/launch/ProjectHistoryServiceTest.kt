package dev.ccpocket.daemon.launch

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectHistoryServiceTest {
    private val tmp = Files.createTempDirectory("history-test").toFile()
    private val claude = File(tmp, "claude/projects").apply { mkdirs() }
    private val codex = File(tmp, "codex/sessions").apply { mkdirs() }

    private fun proj(name: String) = File(tmp, "work/$name").apply { mkdirs() }.canonicalPath

    private fun claudeSession(dir: String, mtime: Long, id: String = "s1") {
        val d = File(claude, dir.replace(Regex("[^A-Za-z0-9-]"), "-")).apply { mkdirs() }
        File(d, "$id.jsonl").apply { writeText("{\"type\":\"user\",\"cwd\":\"$dir\"}\n"); setLastModified(mtime) }
    }

    private fun codexSession(dir: String, mtime: Long, id: String) {
        val d = File(codex, "2026/12/01").apply { mkdirs() }
        File(d, "rollout-2026-12-01T00-00-00-$id.jsonl").apply {
            writeText("{\"type\":\"session_meta\",\"payload\":{\"id\":\"$id\",\"cwd\":\"$dir\",\"instructions\":\"x\"}}\n"); setLastModified(mtime)
        }
    }

    private fun svc(clock: () -> Long = System::currentTimeMillis, ttl: Long = 0, maxDirs: Int = 400, maxBytes: Long = 256 * 1024) =
        ProjectHistoryService({ claude.toPath() }, { codex.toPath() }, clock, maxClaudeDirs = maxDirs, home = { tmp.path }, ttlMs = ttl, maxTranscriptBytes = maxBytes)

    @Test
    fun merges_agents_per_path_newest_first_and_drops_missing_dirs() {
        val a = proj("alpha"); val b = proj("beta"); val gone = File(tmp, "work/gone").path
        claudeSession(a, 3_000_000); claudeSession(gone, 9_000_000)
        codexSession(a, 5_000_000, "11111111-1111-1111-1111-111111111111")
        codexSession(b, 4_000_000, "22222222-2222-2222-2222-222222222222")
        val r = svc().get(50)
        assertEquals(listOf(a, b), r.map { it.path })
        assertEquals(listOf("claude", "codex"), r[0].agents)
        assertEquals("alpha", r[0].name); assertEquals(5_000_000L, r[0].lastUsedEpochMs)
        assertEquals(listOf("codex"), r[1].agents)
        assertEquals(2, r[0].threadCount)
    }

    @Test
    fun path_comes_from_the_recorded_cwd_not_the_lossy_folder_name() {
        val odd = proj("my_proj.v2")
        claudeSession(odd, 1_000_000)
        assertEquals(odd, svc().get(10).single().path)
    }

    @Test
    fun limit_is_clamped_and_applied() {
        (1..5).forEach { claudeSession(proj("p$it"), it * 1_000_000L) }
        assertEquals(2, svc().get(2).size)
        assertEquals(1, svc().get(0).size)
        assertEquals(5, svc().get(10_000).size)
        assertTrue(svc().get(2).first().path.endsWith("p5"))
    }

    @Test
    fun empty_or_missing_roots_give_an_empty_list() {
        assertEquals(emptyList(), ProjectHistoryService({ File(tmp, "nope").toPath() }, { File(tmp, "nope2").toPath() }).get(5))
    }

    @Test
    fun ttl_cache_serves_repeat_calls_without_rescanning() {
        var now = 1_000_000L
        val s = svc({ now }, ttl = 30_000)
        claudeSession(proj("a"), 1_000L)
        assertEquals(1, s.get(10).size)
        claudeSession(proj("b"), 2_000L)
        assertEquals(1, s.get(10).size) // cached
        now += 31_000
        assertEquals(2, s.get(10).size)
    }

    @Test
    fun paths_outside_home_symlinked_transcripts_and_oversized_files_are_skipped() {
        val outside = Files.createTempDirectory("outside").toFile().canonicalPath
        claudeSession(outside, 5_000L)
        val ok = proj("ok"); claudeSession(ok, 4_000L)
        // a symlinked transcript must not be followed
        val real = File(tmp, "real.jsonl").apply { writeText("{\"cwd\":\"${proj("linked")}\"}\n") }
        val d = File(claude, "linkdir").apply { mkdirs() }
        Files.createSymbolicLink(File(d, "x.jsonl").toPath(), real.toPath())
        // cwd line only after the byte cap
        val big = File(claude, "big").apply { mkdirs() }
        File(big, "b.jsonl").writeText("{\"type\":\"x\",\"pad\":\"" + "a".repeat(600) + "\"}\n{\"cwd\":\"${proj("late")}\"}\n")
        val paths = svc(maxBytes = 300).get(50).map { it.path }
        assertEquals(listOf(ok), paths)
        File(outside).deleteRecursively()
    }

    @Test
    fun cache_hit_rechecks_existence_and_home_prefix() {
        var now = 1_000_000L
        val s = svc({ now }, ttl = 30_000)
        val keep = proj("keep")
        val gone = proj("gone")
        val linked = proj("linked")
        claudeSession(keep, 3_000)
        claudeSession(gone, 2_000)
        claudeSession(linked, 1_000)
        assertEquals(listOf(keep, gone, linked), s.get(10).map { it.path })
        assertTrue(File(gone).delete())
        val outside = Files.createTempDirectory("v77-hist-out").toFile()
        try {
            assertTrue(File(linked).delete())
            Files.createSymbolicLink(File(linked).toPath(), outside.toPath())
            now += 1_000
            assertEquals(listOf(keep), s.get(10).map { it.path })
        } finally {
            File(linked).delete()
            outside.deleteRecursively()
        }
    }

    @Test
    fun cache_is_stamped_after_the_scan() {
        // One tick per clock() call. A stamp taken before the scan is already outside the ttl by the next get;
        // a stamp taken when the scan returns is still inside it, so the project added in between stays hidden.
        var ticks = 0L
        val s = svc({ ticks += 1; ticks }, ttl = 3)
        claudeSession(proj("a"), 1_000)
        assertEquals(1, s.get(10).size)
        claudeSession(proj("b"), 2_000)
        assertEquals(1, s.get(10).size)
    }

    @Test
    fun dir_cap_applies_before_stat() {
        repeat(5) { claudeSession(proj("p$it"), 1_000L + it) }
        assertTrue(svc(maxDirs = 2).get(50).size <= 2)
    }
}
