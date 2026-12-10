package dev.ccpocket.daemon.launch

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgentCatalogServiceTest {
    private val tmp = Files.createTempDirectory("catalog-test").toFile()
    private val bin = File(tmp, "bin").apply { mkdirs() }
    private val home = File(tmp, "home").apply { mkdirs() }

    private fun fake(name: String, body: String) = File(bin, name).apply { writeText("#!/usr/bin/env bash\n$body\n"); setExecutable(true) }
    private fun svc(ttl: Long = 30_000, clock: () -> Long = System::currentTimeMillis) =
        AgentCatalogService(
            path = { "${bin.path}:/usr/bin:/bin" }, home = home.path, ttlMs = ttl, clock = clock,
            overridesFile = File(tmp, "cfg/agent-paths.json"), envHas = { false },
        )

    @Test
    fun lists_all_known_agents_with_install_hints_for_the_missing() {
        val agents = svc().get().agents
        assertEquals(listOf("claude", "codex", "agy", "grok"), agents.map { it.id })
        assertTrue(agents.none { it.installed })
        assertTrue(agents.all { it.installHint != null && it.version == null })
    }

    @Test
    fun claude_version_and_auth_status_json_give_login_and_account_without_secrets() {
        fake("claude", """case "${'$'}1" in --version) echo "2.1.7 (Claude Code)";; auth) echo '{"loggedIn":true,"subscriptionType":"pro","email":"x@y.z"}';; esac""")
        val c = svc().get().agents.first { it.id == "claude" }
        assertTrue(c.installed); assertEquals("2.1.7", c.version)
        assertEquals(true, c.loggedIn); assertEquals("Claude Pro subscription", c.account)
        assertNull(c.installHint)
        assertTrue("opus" in c.models)
        assertFalse(c.toString().contains("x@y.z"))
    }

    @Test
    fun claude_without_auth_status_falls_back_to_the_credentials_file() {
        fake("claude", """case "${'$'}1" in --version) echo "2.0.0";; *) exit 2;; esac""")
        assertNull(svc().get().agents.first { it.id == "claude" }.loggedIn)
        File(home, ".claude").mkdirs(); File(home, ".claude/.credentials.json").writeText("{}")
        val c = svc().get(force = true).agents.first { it.id == "claude" }
        assertEquals(true, c.loggedIn); assertEquals("signed in", c.account)
    }

    @Test
    fun codex_login_status_and_models() {
        fake("codex", """case "${'$'}1" in --version) echo "codex-cli 0.9.1";; login) echo "Logged in using ChatGPT";; esac""")
        val c = svc().get().agents.first { it.id == "codex" }
        assertEquals("0.9.1", c.version); assertEquals(true, c.loggedIn); assertEquals("ChatGPT account", c.account)
        assertTrue(c.models.isNotEmpty()); assertNotNull(c.defaultModel)
    }

    @Test
    fun agy_login_is_best_effort_from_the_token_file_and_grok_is_unknown() {
        fake("agy", """echo 1.5.27"""); fake("grok", """echo "grok 2.0.13 (abc)" """)
        var a = svc().get(true).agents
        assertNull(a.first { it.id == "agy" }.loggedIn)
        assertEquals("2.0.13", a.first { it.id == "grok" }.version); assertEquals(false, a.first { it.id == "grok" }.loggedIn)
        File(home, ".grok").mkdirs(); File(home, ".grok/auth.json").writeText("never read")
        assertEquals(true, svc().get(true).agents.first { it.id == "grok" }.loggedIn)
        File(home, ".gemini/antigravity-cli").mkdirs(); File(home, ".gemini/antigravity-cli/antigravity-oauth-token").writeText("x")
        a = svc().get(true).agents
        assertEquals(true, a.first { it.id == "agy" }.loggedIn)
    }

    @Test
    fun a_hanging_version_probe_is_cut_off_inside_the_budget() {
        fake("grok", "sleep 30")
        val t0 = System.currentTimeMillis()
        val g = svc().get().agents.first { it.id == "grok" }
        assertTrue(System.currentTimeMillis() - t0 < 3_500)
        assertTrue(g.installed); assertNull(g.version)
    }

    @Test
    fun result_is_cached_for_the_ttl() {
        var now = 1_000L
        val s = svc(ttl = 30_000) { now }
        val first = s.get()
        fake("agy", "echo 1.0.0")
        now += 10_000
        assertTrue(s.get() === first)
        now += 25_000
        assertTrue(s.get().agents.first { it.id == "agy" }.installed)
    }

    @Test
    fun plan_label_only_echoes_known_plans() {
        assertEquals("Pro", AgentCatalogService.planLabel("PRO"))
        assertEquals("Enterprise", AgentCatalogService.planLabel("enterprise"))
        assertEquals(null, AgentCatalogService.planLabel("<script>x</script>"))
        assertEquals(null, AgentCatalogService.planLabel(null))
    }

    @Test
    fun missing_agent_row_carries_install_commands_and_sign_in_command() {
        val a = svc().get().agents
        val claude = a.first { it.id == "claude" }
        assertTrue(claude.installCommands.any { it.command.startsWith("curl ") })
        assertTrue(claude.installCommands.any { it.label.contains("AUR") })
        assertTrue(a.first { it.id == "codex" }.installCommands.any { it.command == "npm install -g @openai/codex" })
        assertEquals("codex login", a.first { it.id == "codex" }.signInCommand)
        assertEquals("claude auth login", claude.signInCommand)
        assertEquals("agy login", a.first { it.id == "agy" }.signInCommand)
        assertTrue(a.all { it.binaryOverridable && it.binaryPath == null })
    }

    @Test
    fun signed_out_codex_is_needs_sign_in_with_a_command() {
        fake("codex", """case "${'$'}1" in --version) echo "0.9.1";; login) echo "Not logged in"; exit 1;; esac""")
        val c = svc().get().agents.first { it.id == "codex" }
        assertTrue(c.installed); assertEquals(false, c.loggedIn); assertEquals("codex login", c.signInCommand)
        assertEquals(File(bin, "codex").path, c.binaryPath)
    }

    @Test
    fun binary_override_is_validated_saved_and_used() {
        val other = File(tmp, "opt").apply { mkdirs() }
        val real = File(other, "codex").apply { writeText("#!/usr/bin/env bash\necho \"codex-cli 7.7.7\"\n"); setExecutable(true) }
        val s = svc()
        assertNull(s.binaryOf("codex"))
        assertNotNull(s.setOverride("codex", "relative/codex"))
        assertNotNull(s.setOverride("codex", File(other, "missing").path))
        assertNotNull(s.setOverride("codex", other.path)) // a directory
        val plain = File(other, "notexec").apply { writeText("x") }
        assertNotNull(s.setOverride("codex", plain.path))
        assertNotNull(s.setOverride("nope", real.path))
        assertNotNull(s.setOverride("codex", "${other.path}/versions/codex"))
        assertNull(s.setOverride("codex", real.path))
        assertEquals(real.path, s.binaryOf("codex"))
        val c = s.get().agents.first { it.id == "codex" }
        assertTrue(c.installed); assertEquals("7.7.7", c.version)
        assertEquals(real.path, c.binaryPath); assertEquals(real.path, c.binaryOverride)
        // survives a restart (a new service reads the same file)
        assertEquals(real.path, svc().binaryOf("codex"))
        // clearing falls back to the PATH lookup
        assertNull(s.setOverride("codex", null))
        assertNull(s.binaryOf("codex"))
        assertNull(s.get().agents.first { it.id == "codex" }.binaryOverride)
    }

    @Test
    fun override_that_stopped_being_executable_is_ignored() {
        val other = File(tmp, "opt2").apply { mkdirs() }
        val real = File(other, "agy").apply { writeText("#!/bin/sh\necho 1.0.0\n"); setExecutable(true) }
        val s = svc()
        assertNull(s.setOverride("agy", real.path))
        real.delete()
        assertNull(s.binaryOf("agy")); assertNull(s.overrideOf("agy"))
    }
}
