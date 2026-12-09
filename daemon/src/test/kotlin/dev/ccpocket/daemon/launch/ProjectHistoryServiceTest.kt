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

    private fun svc() = ProjectHistoryService({ claude.toPath() }, { codex.toPath() })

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
}
