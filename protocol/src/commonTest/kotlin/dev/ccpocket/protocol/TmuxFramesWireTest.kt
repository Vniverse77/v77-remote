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

    @Test fun dialogEventAndWatchRoundTrip() {
        val e: ToPhone = TmuxDialogEvent(
            "claude:claude", "Claude RC", agent = "claude", title = "Proceed?",
            options = listOf(TmuxDialogOption(0, "Yes"), TmuxDialogOption(1, "No")), sessionId = "s1", workdir = "/w",
        )
        val wire = json.encodeToString(ToPhone.serializer(), e)
        assertEquals(e, json.decodeFromString<ToPhone>(wire))
        assertEquals(true, wire.contains("pocket/tmux.dialog"))
        val w: ToDaemon = WatchTmuxDialogs
        assertEquals(w, json.decodeFromString<ToDaemon>(json.encodeToString(ToDaemon.serializer(), w)))
    }

    @Test fun grokStartFrameAndAgentKindHavePinnedWireNames() {
        val start: ToDaemon = StartTmuxSession(agent = "grok", workdir = "~/project")
        val wire = json.encodeToString(ToDaemon.serializer(), start)
        assertEquals(start, json.decodeFromString<ToDaemon>(wire))
        assertEquals(true, wire.contains("pocket/tmux.start"))
        assertEquals("\"grok\"", json.encodeToString(AgentKind.serializer(), AgentKind.GROK))
        assertEquals(true, AGENT_WIRE_GROK in DAEMON_SUPPORTED_AGENT_WIRES)
        assertEquals("read_only", TMUX_MODE_READ_ONLY)
    }
}
