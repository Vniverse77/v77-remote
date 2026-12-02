package dev.ccpocket.daemon.schedule

import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ScheduleCreate
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Google policy: no scheduled / repeated / auto-continued prompt for Antigravity, ever. */
class AgySchedulerRefusalTest {
    @Test
    fun schedules_for_agy_are_refused_and_nothing_is_stored() {
        val store = ScheduleStore.load(Files.createTempDirectory("ccp-agy-sched").resolve("s.json").toFile())
        val svc = SchedulerService(store, executor = { null }, clock = { 1_000L })
        val state = svc.create(
            ScheduleCreate(workdir = "/w", prompt = "go", runAtMs = 5_000L, agent = AgentKind.AGY),
            canonicalWorkdir = "/w",
        )
        assertNotNull(state.error)
        assertTrue(state.error!!.contains("Antigravity"))
        assertEquals(0, store.all().size)
    }
}
