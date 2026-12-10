package dev.ccpocket.daemon.agy

import dev.ccpocket.protocol.CLAUDE_QUOTA_HTTP
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_SESSION
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_ALL
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_SCOPED
import dev.ccpocket.protocol.CLAUDE_QUOTA_OK
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgyQuotaServiceTest {
    private val fixture = """{"status":"SUCCESS","command":{"name":"usage","data":{"groups":[
      {"name":"Group A","buckets":[
        {"window":"weekly","remaining_fraction":0.25,"reset_time":"2030-01-02T03:04:05Z"},
        {"window":"5h","remaining_fraction":1,"reset_time":"2030-01-01T00:00:00Z"}]},
      {"name":"Group B","buckets":[
        {"window":"weekly","remaining_fraction":0.9,"reset_time":""},
        {"window":"monthly","remaining_fraction":0.5}]}]}}}"""

    @Test fun mapsRemainingToUsedAndScopesLaterGroups() {
        val q = AgyQuotaService.parse(fixture, 1L)
        assertEquals(CLAUDE_QUOTA_OK, q.status)
        assertEquals(3, q.limits.size)
        val weekly = q.limits.first { it.kind == CLAUDE_QUOTA_KIND_WEEKLY_ALL }
        assertEquals(75, weekly.percent)
        assertEquals(1893553445000L, weekly.resetsAt)
        assertEquals(0, q.limits.first { it.kind == CLAUDE_QUOTA_KIND_SESSION }.percent)
        val scoped = q.limits.first { it.kind == CLAUDE_QUOTA_KIND_WEEKLY_SCOPED }
        assertEquals("Group B", scoped.modelDisplayName)
        assertEquals(10, scoped.percent)
        assertNull(scoped.resetsAt)
    }

    @Test fun garbageYieldsNoRows() {
        assertEquals(CLAUDE_QUOTA_HTTP, AgyQuotaService.parse("not json", 1L).status)
        assertEquals(CLAUDE_QUOTA_HTTP, AgyQuotaService.parse("""{"command":{"data":{"groups":[]}}}""", 1L).status)
    }

    @Test fun nonFiniteNumbersNeverCrashTheParser() {
        val body = """{"command":{"data":{"groups":[{"name":"A","buckets":[{"window":"weekly","remaining_fraction":"NaN"},{"window":"5h","remaining_fraction":"Infinity"},{"window":"weekly","remaining_fraction":7}]}]}}}"""
        val q = AgyQuotaService.parse(body, 1L)
        assertEquals(CLAUDE_QUOTA_OK, q.status)
        assertEquals(1, q.limits.size)
        assertEquals(0, q.limits.single().percent)
    }

    @Test fun anEndlessSilentOrNoisyProcessTimesOutInsteadOfBlocking() {
        val dir = java.nio.file.Files.createTempDirectory("agyq")
        val noisy = dir.resolve("agy-noisy").also { java.nio.file.Files.writeString(it, "#!/bin/sh\nexec yes xxxxxxxx\n"); it.toFile().setExecutable(true) }
        val silent = dir.resolve("agy-silent").also { java.nio.file.Files.writeString(it, "#!/bin/sh\nexec sleep 30\n"); it.toFile().setExecutable(true) }
        val t0 = System.currentTimeMillis()
        assertNull(AgyQuotaService.runUsage(noisy, 1))
        assertNull(AgyQuotaService.runUsage(silent, 1))
        assertEquals(true, System.currentTimeMillis() - t0 < 10_000)
    }
}
