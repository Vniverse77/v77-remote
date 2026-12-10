package dev.ccpocket.protocol

import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AgentLaunchWireCompatTest {
    private fun rt(body: Frame, tag: String) {
        val env = Envelope(id = "x", ts = 0, body = body)
        val json = PocketJson.encodeToString(env)
        assertTrue("\"t\":\"$tag\"" in json, json)
        assertEquals(env, PocketJson.decodeFromString<Envelope>(json))
    }

    @Test
    fun all_messages_roundtrip() {
        rt(AgentCatalogGet, "pocket/agents.catalogGet")
        rt(
            AgentCatalog(listOf(AgentInfo("claude", "Claude Code", true, "2.1", true, "Claude Pro subscription", listOf("a", "b"), "a", null),
                AgentInfo("grok", "Grok", installed = false, installHint = "npm i -g grok"))),
            "pocket/agents.catalog",
        )
        rt(ProjectHistoryGet(20), "pocket/projects.historyGet")
        rt(ProjectHistory(listOf(ProjectEntry("/p/a", "a", 1L, listOf("claude", "codex"), 3), ProjectEntry("/p/b", "b"))), "pocket/projects.history")
        rt(SessionStart("r1", "codex", "/p/a", "n", "m", "conv-1", false), "pocket/session.start")
        rt(SessionStartResult("r1", true, "claude:work"), "pocket/session.startResult")
        rt(SessionStartResult("r1", false, error = "not installed"), "pocket/session.startResult")
        rt(SessionSetModel("claude:work", "opus", "agy"), "pocket/session.setModel")
        rt(SessionSetModelResult(false, "busy"), "pocket/session.setModelResult")
        rt(AgentBinarySet("codex", "/opt/codex/bin/codex"), "pocket/agents.binarySet")
        rt(AgentBinarySet("codex"), "pocket/agents.binarySet")
        rt(AgentBinaryResult("codex", false, "not an executable file"), "pocket/agents.binaryResult")
        rt(
            AgentCatalog(listOf(AgentInfo("codex", "Codex", installed = false,
                installCommands = listOf(AgentInstallOption("npm", "npm install -g @openai/codex")),
                signInCommand = "codex login", binaryPath = "/b/codex", binaryOverride = "/b/codex", binaryOverridable = true))),
            "pocket/agents.catalog",
        )
    }

    @Test
    fun defaults_fill_when_optional_keys_absent() {
        val s = PocketJson.decodeFromString<Envelope>("""{"id":"x","ts":0,"body":{"t":"pocket/session.start","requestId":"r","agent":"claude","dir":"/d"}}""").body as SessionStart
        assertTrue(s.keepAlive); assertEquals(null, s.resume); assertEquals(null, s.model)
        val a = PocketJson.decodeFromString<Envelope>("""{"id":"x","ts":0,"body":{"t":"pocket/agents.catalog","agents":[{"id":"agy","displayName":"Antigravity","futureKey":1}]}}""").body as AgentCatalog
        assertFalse(a.agents[0].installed); assertEquals(null, a.agents[0].loggedIn)
        assertTrue(a.agents[0].installCommands.isEmpty()); assertEquals(null, a.agents[0].signInCommand)
        assertFalse(a.agents[0].binaryOverridable)
    }

    @Test
    fun old_daemon_info_means_no_launch_capability() {
        val info = PocketJson.decodeFromString<DaemonInfo>("{}")
        assertEquals(0, info.agentLaunchVersion)
        assertTrue(AGENT_LAUNCH_VERSION >= 1)
        val withCap = PocketJson.decodeFromString<DaemonInfo>(PocketJson.encodeToString(DaemonInfo(agentLaunchVersion = AGENT_LAUNCH_VERSION)))
        assertEquals(AGENT_LAUNCH_VERSION, withCap.agentLaunchVersion)
    }
}
