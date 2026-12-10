package dev.ccpocket.daemon.codex

import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_SESSION
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_ALL
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CodexSessionRateLimitsTest {
    private val now = 1_000_000_000_000L
    private fun line(primaryReset: Long, secondaryReset: Long) =
        """{"type":"event_msg","payload":{"type":"token_count","rate_limits":{"plan_type":"plus",""" +
            """"primary":{"used_percent":42.4,"window_minutes":300,"resets_at":$primaryReset},""" +
            """"secondary":{"used_percent":7.0,"window_minutes":10080,"resets_at":$secondaryReset}}}}"""

    @Test fun parsesBothWindows() {
        val q = CodexSessionRateLimits.parse(line(now / 1000 + 3600, now / 1000 + 86400), 5L, now)!!
        assertEquals("plus", q.planType)
        assertEquals(42, q.limits.first { it.kind == CLAUDE_QUOTA_KIND_SESSION }.percent)
        assertEquals(7, q.limits.first { it.kind == CLAUDE_QUOTA_KIND_WEEKLY_ALL }.percent)
        assertEquals((now / 1000 + 3600) * 1000, q.limits.first { it.kind == CLAUDE_QUOTA_KIND_SESSION }.resetsAt)
    }

    @Test fun rolledOverWindowIsDroppedNotShownStale() {
        val q = CodexSessionRateLimits.parse(line(now / 1000 - 10, now / 1000 + 86400), 5L, now)!!
        assertEquals(1, q.limits.size)
        assertNull(CodexSessionRateLimits.parse(line(now / 1000 - 10, now / 1000 - 5), 5L, now))
    }

    @Test fun readsLastSnapshotFromNewestFile() {
        val dir = Files.createTempDirectory("codex-sessions").toFile()
        try {
            val f = java.io.File(dir, "2030/01/01/rollout-x.jsonl").apply { parentFile.mkdirs() }
            f.writeText("{\"type\":\"other\"}\n" + line(now / 1000 + 100, now / 1000 + 200) + "\n{\"type\":\"tail\"}\n")
            assertEquals(2, CodexSessionRateLimits.readLatest(dir, now)!!.limits.size)
        } finally { dir.deleteRecursively() }
    }

    @Test fun missingDirIsNull() {
        assertNull(CodexSessionRateLimits.readLatest(java.io.File("/nonexistent-v77-test"), now))
    }
}
