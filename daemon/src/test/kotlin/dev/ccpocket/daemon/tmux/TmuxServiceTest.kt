package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.ReadTmux
import dev.ccpocket.protocol.SendTmux
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs against a real tmux server on a private socket dir; skipped where tmux is not installed. */
class TmuxServiceTest {
    private val dir: Path = Files.createTempDirectory("tmuxsvc")
    private val hasTmux = runCatching { ProcessBuilder("tmux", "-V").start().waitFor() == 0 }.getOrDefault(false)
    private val svc = TmuxService(socketDir = { dir })

    private fun tmux(vararg a: String) = ProcessBuilder(listOf("tmux", "-S", dir.resolve("claude").toString()) + a)
        .redirectErrorStream(true).start().also { it.waitFor() }

    @AfterTest fun cleanup() {
        if (hasTmux) runCatching { tmux("kill-server") }
        dir.toFile().deleteRecursively()
    }

    @Test fun labelsAndAgents() {
        assertEquals("Claude RC", TmuxService.labelOf("claude", "claude"))
        assertEquals("Antigravity RC", TmuxService.labelOf("agy", "agy"))
        assertEquals("tmux · work", TmuxService.labelOf("default", "work"))
        assertEquals("agy", TmuxService.agentOf("agy"))
        assertNull(TmuxService.agentOf("default"))
    }

    @Test fun listReadAndTypeIntoALiveSession() = runBlocking {
        if (!hasTmux) return@runBlocking
        tmux("new-session", "-d", "-s", "claude", "-x", "80", "-y", "20", "cat")
        val items = svc.list()
        assertEquals(listOf("claude:claude"), items.map { it.id })
        assertEquals("claude", items.single().agent)

        assertNull(svc.send(SendTmux("claude:claude", text = "hello from phone", enter = true)))
        Thread.sleep(300)
        val screen = svc.read(ReadTmux("claude:claude"))
        assertNull(screen.error)
        assertTrue("hello from phone" in screen.text, screen.text)
        assertEquals(80, screen.cols)
    }

    @Test fun refusesUnknownSessionsAndKeys() = runBlocking {
        if (!hasTmux) return@runBlocking
        tmux("new-session", "-d", "-s", "claude", "cat")
        assertNotNull(svc.send(SendTmux("claude:other", text = "x")))
        assertNotNull(svc.send(SendTmux("../../etc:claude", text = "x")))
        assertNotNull(svc.send(SendTmux("claude:claude", key = "C-x C-c")))
        assertNotNull(svc.read(ReadTmux("nope:nope")).error)
    }

    /** The effort badge leaves the claude pane after the first reply: it must still come from the transcript / settings. */
    @Test fun claudeEffortSurvivesWithoutTheBadge() {
        val root = Files.createTempDirectory("projects")
        val workdir = "/work/effortproj"
        val tdir = dev.ccpocket.daemon.disk.ProjectPaths.dirForUnder(root, workdir)
        Files.createDirectories(tdir)
        val settings = Files.createTempFile("settings", ".json").also { Files.writeString(it, """{"effortLevel":"low","other":"x"}""") }
        val plain = "\u276f hi\n\u25cf ok\n" + "\u2500".repeat(60) + "\n\u276f \n" + "\u2500".repeat(60) + "\n  \u23f5\u23f5 bypass permissions on (shift+tab to cycle)"
        val sid = "11111111-2222-3333-4444-555555555555"
        val file = tdir.resolve("$sid.jsonl")
        Files.writeString(file, """{"type":"assistant","message":{"model":"claude-sonnet-5-5","usage":{"input_tokens":5}}}""" + "\n")

        val fresh = TmuxService(socketDir = { dir }, claudeProjects = { root }, claudeSettings = { settings })
        // no badge, no transcript effort: the CLI's own settings answer
        assertEquals("low", fresh.stateOf("claude", plain, workdir, sid)?.effort)
        // the newest API request carries output_config.effort
        Files.writeString(file, """{"type":"api-request-blob","message":{"role":"user"},"output_config":{"effort":"high"}}""" + "\n", java.nio.file.StandardOpenOption.APPEND)
        val svc2 = TmuxService(socketDir = { dir }, claudeProjects = { root }, claudeSettings = { settings })
        assertEquals("high", svc2.stateOf("claude", plain, workdir, sid)?.effort)
        // a `/effort` change after it wins, and the badge (when visible) wins over both
        Files.writeString(file, """{"type":"user","message":{"content":"<local-command-stdout>Set effort level to max (this session only)</local-command-stdout>"}}""" + "\n", java.nio.file.StandardOpenOption.APPEND)
        assertEquals("max", svc2.stateOf("claude", plain, workdir, sid)?.effort)
        assertEquals("medium", svc2.stateOf("claude", "\u25d0 medium \u00b7 /effort\n" + plain, workdir, sid)?.effort)
        // the model sheet gets versioned names
        assertTrue(svc2.stateOf("claude", plain, workdir, sid)!!.models.contains("Sonnet 5.5"))
        // a dialog hides the footer: the last mode stays
        val dlg = plain.substringBefore("\u276f \n") + "\u2500".repeat(60) + "\n Do you want to proceed?\n \u276f 1. Yes\n   2. No"
        assertEquals("bypass", svc2.stateOf("claude", dlg, workdir, sid)?.mode)
        root.toFile().deleteRecursively(); Files.deleteIfExists(settings)
    }
}
