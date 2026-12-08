package dev.ccpocket.daemon.grok

import dev.ccpocket.daemon.agent.AgentPromptDelivery
import dev.ccpocket.daemon.conversation.Conversation
import dev.ccpocket.daemon.schedule.ScheduleStore
import dev.ccpocket.daemon.schedule.SchedulerService
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.ScheduleCreate
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** V77 runs grok human-only, like agy: one typed prompt at a time, no schedule, no redelivery. */
class GrokHumanOnlyTest {
    @Test fun backendIsHumanOnly() {
        assertEquals(AgentPromptDelivery.HUMAN_ONLY, GrokBackend(grokBin = null).promptDelivery)
    }

    @Test fun schedulesForGrokAreRefusedAndNothingIsStored() {
        val store = ScheduleStore.load(Files.createTempDirectory("ccp-grok-sched").resolve("s.json").toFile())
        val svc = SchedulerService(store, executor = { null }, clock = { 1_000L })
        val state = svc.create(
            ScheduleCreate(workdir = "/w", prompt = "go", runAtMs = 5_000L, agent = AgentKind.GROK),
            canonicalWorkdir = "/w",
        )
        assertNotNull(state.error)
        assertTrue(state.error!!.contains("Grok"))
        assertEquals(0, store.all().size)
    }

    @Test fun refusalsNameTheRightProduct() {
        assertTrue("Grok" in Conversation.humanOnlyBusyMessage(AgentKind.GROK))
        assertFalse("Antigravity" in Conversation.humanOnlyLostNotice(AgentKind.GROK))
        assertEquals(Conversation.HUMAN_ONLY_BUSY_MESSAGE, Conversation.humanOnlyBusyMessage(AgentKind.AGY))
    }
}
