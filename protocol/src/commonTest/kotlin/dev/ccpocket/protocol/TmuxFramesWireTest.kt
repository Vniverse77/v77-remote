package dev.ccpocket.protocol

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class TmuxFramesWireTest {
    private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }

    @Test fun setModelAndModeRoundTripWithPinnedWireNames() {
        val m: ToDaemon = SetTmuxModel("agy:agy", model = "gemini-4-neon", effort = "high")
        assertEquals(m, json.decodeFromString<ToDaemon>(json.encodeToString(ToDaemon.serializer(), m)))
        assertEquals(true, json.encodeToString(ToDaemon.serializer(), m).contains("pocket/tmux.set_model"))
        val d: ToDaemon = SetTmuxMode("claude:claude", TMUX_MODE_PLAN)
        assertEquals(d, json.decodeFromString<ToDaemon>(json.encodeToString(ToDaemon.serializer(), d)))
        assertEquals(true, json.encodeToString(ToDaemon.serializer(), d).contains("pocket/tmux.set_mode"))
    }

    @Test fun stateReplyCarriesTheParsedState() {
        val r: ToPhone = TmuxStateReply(
            "agy:agy", ok = true,
            state = TmuxAgentState(model = "Claude Sonnet 5.5", effort = "medium", mode = TMUX_MODE_ASK, modes = listOf(TMUX_MODE_AUTO, TMUX_MODE_ASK), contextPercent = 12, busy = false),
        )
        assertEquals(r, json.decodeFromString<ToPhone>(json.encodeToString(ToPhone.serializer(), r)))
    }
}
