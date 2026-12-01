package dev.ccpocket.daemon.agy

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgyModelServiceTest {
    private val sample = "Fetching available models...\n" +
        "gemini-4-neon-high\tGemini 4 Neon (High)\n" +
        "gemini-4-neon-low\tGemini 4 Neon (Low)\n" +
        "gemini-pro-orchestrator\tOrchestrator (Carbon)\n\n" +
        "claude-sonnet-5-5-low\tClaude Sonnet 5.5 (Low)\n"

    @Test
    fun parses_tsv_skipping_the_fetching_line() {
        val list = AgyModelService.parse(sample)
        assertEquals(listOf("gemini-4-neon-high", "gemini-4-neon-low", "gemini-pro-orchestrator", "claude-sonnet-5-5-low"), list.models)
        assertEquals("Gemini 4 Neon (High)", list.modelCapabilities.first().displayName)
        assertEquals(dev.ccpocket.protocol.AgentKind.AGY, list.agent)
    }

    private fun fakeBin(): String = Files.createTempFile("fake-agy", "").apply { toFile().setExecutable(true) }.toString()

    @Test
    fun caches_and_falls_back_to_last_good_list_when_a_refresh_fails() = runBlocking {
        var calls = 0
        var ok = true
        var now = 0L
        val svc = AgyModelService(
            agyBin = fakeBin(),
            runner = { _: Path, _: Long ->
                calls++
                if (ok) AgyModelService.CommandResult(0, sample, "", false) else AgyModelService.CommandResult(1, "", "boom", false)
            },
            clock = { now },
            ttlMs = 1000,
        )
        assertEquals(4, svc.fetch().models.size)
        assertEquals(4, svc.fetch().models.size)
        assertEquals(1, calls, "second call inside the ttl is cached")
        ok = false; now = 5_000
        val stale = svc.fetch()
        assertEquals(2, calls)
        assertEquals(4, stale.models.size, "a failed refresh keeps the last good list")
        assertNull(stale.error)
    }

    @Test
    fun not_logged_in_gets_a_clear_message() = runBlocking {
        val svc = AgyModelService(
            agyBin = fakeBin(),
            runner = { _: Path, _: Long -> AgyModelService.CommandResult(1, "", "error: not authenticated, please login", false) },
        )
        val r = svc.fetch()
        assertTrue(r.models.isEmpty())
        assertNotNull(r.error)
        assertTrue(r.error!!.contains("not logged in"), r.error)
    }

    @Test
    fun missing_binary_says_install_it() = runBlocking {
        val r = AgyModelService(agyBin = "/nonexistent/agy").fetch()
        assertNotNull(r.error)
    }
}
