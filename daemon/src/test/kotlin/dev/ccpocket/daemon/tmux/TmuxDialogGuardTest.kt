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

/**
 * TmuxService.send must never type text into an open dialog. The panes are fake programs that print real captured
 * screens (src/test/resources/tmux) inside a real tmux server on a private socket named like the real one.
 */
class TmuxDialogGuardTest {
    private val dir: Path = Files.createTempDirectory("tmuxguard")
    private val hasTmux = runCatching { ProcessBuilder("tmux", "-V").start().waitFor() == 0 }.getOrDefault(false)
    private val svc = TmuxService(socketDir = { dir }, claudeProjects = { dir.resolve("projects") })
    private fun res(name: String) = Path.of(checkNotNull(javaClass.getResource("/tmux/$name.txt")).toURI()).toString()

    private fun tmux(socket: String, vararg a: String) = ProcessBuilder(listOf("tmux", "-S", dir.resolve(socket).toString()) + a)
        .redirectErrorStream(true).start().also { it.waitFor() }

    @AfterTest fun cleanup() {
        if (hasTmux) listOf("agy", "claude").forEach { runCatching { tmux(it, "kill-server") } }
        dir.toFile().deleteRecursively()
    }

    private fun screen(socket: String, id: String) = runBlocking { svc.read(ReadTmux(id)).text }

    @Test fun textIsRefusedWhileAgyShowsItsModelPicker() = runBlocking {
        if (!hasTmux) return@runBlocking
        tmux("agy", "new-session", "-d", "-s", "agy", "-x", "200", "-y", "50", "sh", "-c", "cat ${res("agy_model_picker")}; sleep 60")
        Thread.sleep(400)
        val list = svc.list().single()
        assertEquals("model_picker", list.state?.dialog?.kind)
        assertEquals(TmuxService.DIALOG_OPEN, svc.send(SendTmux("agy:agy", text = "hello", enter = true)))
        assertTrue("hello" !in screen("agy", "agy:agy"), "nothing may be typed into the picker")
        // keys (navigation) stay allowed so the phone can answer the dialog
        assertNull(svc.send(SendTmux("agy:agy", key = "Down")))
    }

    @Test fun aForcedSendGoesThroughEvenWhenADialogIsBelieved() = runBlocking {
        if (!hasTmux) return@runBlocking
        tmux("agy", "new-session", "-d", "-s", "agy", "-x", "200", "-y", "50", "sh", "-c", "cat ${res("agy_model_picker")}; sleep 60")
        Thread.sleep(400)
        assertEquals(TmuxService.DIALOG_OPEN, svc.send(SendTmux("agy:agy", text = "hello")))
        assertNull(svc.send(SendTmux("agy:agy", text = "hello", force = true)))
    }

    @Test fun anAgyPickerWeOpenedIsEscapedAutomaticallyBeforeText() = runBlocking {
        if (!hasTmux) return@runBlocking
        val script = dir.resolve("fake-agy.sh")
        Files.writeString(script, """
            cat ${res("agy_model_picker")}
            IFS= read -rsn1 k
            clear
            cat ${res("agy_after_escape")}
            cat > ${dir.resolve("typed.txt")}
        """.trimIndent())
        tmux("agy", "new-session", "-d", "-s", "agy", "-x", "200", "-y", "50", "bash", script.toString())
        Thread.sleep(500)
        // not ours: refused
        assertEquals(TmuxService.DIALOG_OPEN, svc.send(SendTmux("agy:agy", text = "x")))
        // ours (left over from a switch): Escape is sent and the text goes through
        svc.ownPickers.add("agy:agy")
        assertNull(svc.send(SendTmux("agy:agy", text = "hello world", enter = true)))
        Thread.sleep(400)
        assertTrue("hello world" in screen("agy", "agy:agy") || Files.exists(dir.resolve("typed.txt")))
        assertTrue("agy:agy" !in svc.ownPickers)
    }

    @Test fun claudeSelectionDialogIsRefusedAndReportedInTheScreenState() = runBlocking {
        if (!hasTmux) return@runBlocking
        tmux("claude", "new-session", "-d", "-s", "claude", "-x", "200", "-y", "50", "sh", "-c", "cat ${res("claude_model_picker")}; sleep 60")
        Thread.sleep(400)
        assertEquals(TmuxService.DIALOG_OPEN, svc.send(SendTmux("claude:claude", text = "hi")))
        val state = assertNotNull(svc.read(ReadTmux("claude:claude")).state)
        assertEquals("model_picker", state.dialog?.kind)
    }

    @Test fun plainIdlePaneStillTakesText() = runBlocking {
        if (!hasTmux) return@runBlocking
        tmux("agy", "new-session", "-d", "-s", "agy", "-x", "200", "-y", "50", "sh", "-c", "cat ${res("agy_idle")}; cat")
        Thread.sleep(400)
        assertNull(svc.send(SendTmux("agy:agy", text = "hello", enter = true)))
    }
}
