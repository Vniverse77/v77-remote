package dev.ccpocket.app.desktop

import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.secure.SecureStore
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.Frame
import dev.ccpocket.protocol.OpenSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RepoDesktopModelDefaultsTest {
    private val keys = listOf(
        PocketRepository.K_DEFAULT_AGENT,
        PocketRepository.K_DEFAULT_EFFORT,
        PocketRepository.K_DEFAULT_CODEX_EFFORT,
    )
    private var saved: Map<String, String?> = emptyMap()

    @BeforeTest
    fun snapshotStore() {
        saved = keys.associateWith(SecureStore::getString)
        keys.forEach(SecureStore::remove)
    }

    @AfterTest
    fun restoreStore() {
        keys.forEach(SecureStore::remove)
        saved.forEach { (key, value) -> value?.let { SecureStore.putString(key, it) } }
    }

    @Test
    fun adapterWritesSelectedAgentAndCodexNewSessionInheritsIt() {
        SecureStore.putString(PocketRepository.K_DEFAULT_AGENT, AgentKind.CLAUDE.name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val sent = mutableListOf<Frame>()
        val repo = PocketRepository(scope).apply { onSendForTest = { sent += it } }
        val model = RepoDesktopModel(repo, scope, store = FakeDesktopStore())
        try {
            repo.setDefaultEffort("high")
            model.defaultAgent = AgentKind.CODEX
            model.defaultEffort = "ultra"

            assertEquals("ultra", model.defaultEffort)
            assertEquals("ultra", repo.defaultEffortFor(AgentKind.CODEX))
            assertEquals("high", repo.defaultEffortFor(AgentKind.CLAUDE))

            repo.openSession("/tmp/desktop-codex-default", agent = AgentKind.CODEX)
            assertEquals("ultra", sent.filterIsInstance<OpenSession>().single().effort)
        } finally {
            scope.cancel()
        }
    }







    @Test
    fun legacySharedValueSeedsEveryBackendRegardlessOfSelectedAgent() {
        SecureStore.putString(PocketRepository.K_DEFAULT_AGENT, AgentKind.CLAUDE.name)
        SecureStore.putString(PocketRepository.K_DEFAULT_EFFORT, "high")

        val repo = PocketRepository(CoroutineScope(Dispatchers.Unconfined))

        // AGY has no separate effort (the level is part of its model id), so the legacy shared value never seeds it
        AgentKind.entries.filter { it != AgentKind.AGY }.forEach { agent -> assertEquals("high", repo.defaultEffortFor(agent), "$agent preserves old behavior") }
        assertNull(repo.defaultEffortFor(AgentKind.AGY))
        listOf(
            PocketRepository.K_DEFAULT_CODEX_EFFORT,
        ).forEach { key -> assertEquals("high", SecureStore.getString(key)) }
        assertEquals("high", repo.defaultEffortFor(AgentKind.CLAUDE))
    }

    @Test
    fun switchingToCodexAfterConstructionCannotMigrateAClaudeValueOnRestart() {
        SecureStore.putString(PocketRepository.K_DEFAULT_AGENT, AgentKind.CLAUDE.name)
        val first = PocketRepository(CoroutineScope(Dispatchers.Unconfined))

        assertEquals("", SecureStore.getString(PocketRepository.K_DEFAULT_CODEX_EFFORT))
        // This value did not exist at migration time; it is unquestionably a post-split Claude choice.
        first.setDefaultEffort("high")
        first.setDefaultAgent(AgentKind.CODEX)
        // Mirrors clicking the already-selected "Default" row: state remains null, but the construction-time
        // marker must already make that choice durable.
        first.setDefaultEffortFor(AgentKind.CODEX, null)

        val reloaded = PocketRepository(CoroutineScope(Dispatchers.Unconfined))
        assertNull(reloaded.defaultEffortFor(AgentKind.CODEX))
        assertEquals("", SecureStore.getString(PocketRepository.K_DEFAULT_CODEX_EFFORT))
        assertEquals("high", reloaded.defaultEffortFor(AgentKind.CLAUDE))
    }






}
