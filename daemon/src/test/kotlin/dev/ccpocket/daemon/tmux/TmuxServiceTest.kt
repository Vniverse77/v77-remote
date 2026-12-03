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
}
