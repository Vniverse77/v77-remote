package dev.ccpocket.daemon.tmux

import java.nio.file.Files
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConversationInferenceTest {
    private val dir = Files.createTempDirectory("infer")
    private val start = 1_000_000_000_000L

    private fun touch(p: java.nio.file.Path, at: Long) {
        Files.createDirectories(p.parent); Files.writeString(p, "x"); Files.setLastModifiedTime(p, FileTime.fromMillis(at))
    }

    @Test fun agyPicksNewestSinceStart() {
        touch(dir.resolve("aaaaaaaa-old.db"), start - 60_000)
        touch(dir.resolve("bbbbbbbb-new1.db"), start + 5_000)
        touch(dir.resolve("cccccccc-new2.db"), start + 9_000)
        assertEquals("cccccccc-new2", TmuxService.inferAgyConversation(dir, 999_999_999L, start))
    }

    @Test fun agyIgnoresOlderThanStart() {
        touch(dir.resolve("aaaaaaaa-old.db"), start - 60_000)
        assertNull(TmuxService.inferAgyConversation(dir, 999_999_999L, start))
    }

    @Test fun claudePicksNewestInCwdProject() {
        val cwd = "/tmp/some_proj"
        val pd = dir.resolve(dev.ccpocket.daemon.disk.ProjectPaths.dirKey(cwd))
        touch(pd.resolve("11111111-aaaa.jsonl"), start - 5_000_00)
        touch(pd.resolve("22222222-bbbb.jsonl"), start + 3_000)
        assertEquals("22222222-bbbb", TmuxService.inferClaudeSession(dir, cwd, 999_999_999L, start))
        assertNull(TmuxService.inferClaudeSession(dir, null, 1, start))
    }
}
