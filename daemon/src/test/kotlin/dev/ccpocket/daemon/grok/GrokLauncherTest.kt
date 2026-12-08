package dev.ccpocket.daemon.grok

import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.PermissionMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrokLauncherTest {
    private val forbidden = listOf("--always-approve", "bypassPermissions", "dontAsk", "--oauth", "--reauth")

    @Test fun acpLaunchIsAPrivateStdioAgent() {
        assertEquals(listOf("agent", "--no-leader", "stdio"), GrokLauncher.buildArgs())
        forbidden.forEach { f -> assertFalse(GrokLauncher.buildArgs().any { f in it }, f) }
    }

    @Test fun tmuxStartUsesItsOwnSocketAndTheDefaultMode() {
        val argv = GrokLauncher.tmuxStartArgs("tmux", Path.of("/usr/bin/grok"), "grok-1", "/home/user/project")
        assertEquals(listOf("tmux", "-L", "v77-grok", "new-session", "-d", "-s", "grok-1"), argv.take(7))
        assertEquals("/home/user/project", argv[argv.indexOf("-c") + 1])
        assertEquals(listOf("/usr/bin/grok", "--permission-mode", "default"), argv.takeLast(3))
        forbidden.forEach { f -> assertFalse(argv.any { f in it }, f) }
        // never the owner's own `grok` socket
        assertFalse("grok" == argv[argv.indexOf("-L") + 1])
    }

    @Test fun modelListParsesGrokModels() {
        val out = """
            You are logged in with example.com.

            Default model: grok-4.7

            Available models:
              - default
              * grok-4.7 (default)
              - grok-4.6
              - claude-opus-5-5
              - gpt-6.2-sol
        """.trimIndent()
        val list = GrokModelService.parse(out)
        assertEquals(AgentKind.GROK, list.agent)
        assertEquals(listOf("grok-4.7", "default", "grok-4.6", "claude-opus-5-5", "gpt-6.2-sol"), list.models)
        assertEquals("Grok 4.7", GrokModelService.displayName("grok-4.7"))
        assertEquals("Claude Opus 5.5", GrokModelService.displayName("claude-opus-5-5"))
        assertEquals("GPT-6.2 Sol", GrokModelService.displayName("gpt-6.2-sol"))
        assertEquals("Auto", GrokModelService.displayName("default"))
    }

    @Test fun modesNeverAutoApprove() {
        assertEquals("default", GrokBackend.grokMode(PermissionMode.DEFAULT))
        assertEquals("plan", GrokBackend.grokMode(PermissionMode.PLAN))
        assertEquals("default", GrokBackend.grokMode(PermissionMode.ACCEPT_EDITS))
        assertEquals("default", GrokBackend.grokMode(PermissionMode.BYPASS_PERMISSIONS))
    }

    @Test fun loginErrorsPointAtTheTerminal() {
        val e = Json.parseToJsonElement("""{"code":-32000,"message":"Unauthenticated: please log in"}""").jsonObject
        assertTrue(GrokLauncher.LOGIN_HINT in GrokBackend.describeError(e))
        val other = Json.parseToJsonElement("""{"code":-32000,"message":"model not found"}""").jsonObject
        assertEquals("model not found", GrokBackend.describeError(other))
    }

    @Test fun effortsAreGrokReasoningLevels() {
        val b = GrokBackend(grokBin = null)
        assertEquals("xhigh", b.normalizeEffort(null, "XHIGH"))
        assertEquals(null, b.normalizeEffort(null, "max"))
        assertEquals(setOf("low", "medium", "high", "xhigh"), b.supportedEfforts(null))
    }
}
