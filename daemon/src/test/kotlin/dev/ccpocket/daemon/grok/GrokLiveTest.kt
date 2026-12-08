package dev.ccpocket.daemon.grok

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GrokLiveTest {
    private val sid = "11111111-2222-3333-4444-555555555555"

    /** A fake /proc: `<pid>/fd/<n>` symlinks to the given targets (targets need not exist). */
    private fun proc(vararg fds: Pair<Long, String>): Path {
        val root = Files.createTempDirectory("fake-proc")
        fds.forEachIndexed { i, (pid, target) ->
            val dir = Files.createDirectories(root.resolve("$pid/fd"))
            Files.createSymbolicLink(dir.resolve("$i"), Path.of(target))
        }
        Files.createDirectories(root.resolve("self")) // non-numeric entries are skipped
        return root
    }

    @Test fun findsTheProcessesHoldingASessionDb() {
        val root = proc(
            101L to "/home/user/.grok/agent-host/sessions/$sid/session.sqlite",
            102L to "/home/user/.grok/agent-host/sessions/$sid/session.sqlite-wal",
            103L to "/home/user/.grok/agent-host/sessions/66666666-2222-3333-4444-555555555555/session.sqlite",
            104L to "/home/user/notes.txt",
        )
        assertEquals(setOf(101L), GrokLive.holders(sid, procRoot = root))
        assertTrue(GrokLive.holders(sid, exclude = setOf(101L), procRoot = root).isEmpty())
        assertEquals(setOf(sid), GrokLive.sessionsHeldBy(sequenceOf(101L, 104L), root))
        assertTrue(GrokLive.holders("not-a-session", procRoot = root).isEmpty())
        root.toFile().deleteRecursively()
    }

    @Test fun sessionOfAcceptsOnlyTheDbItself() {
        assertEquals(sid, GrokLive.sessionOf("/x/.grok/agent-host/sessions/$sid/session.sqlite"))
        assertNull(GrokLive.sessionOf("/x/.grok/agent-host/sessions/$sid/meta.json"))
    }

    @Test fun aTimedOutModelsRunIsKilledWithItsChildren() {
        val p = ProcessBuilder("sh", "-c", "sleep 60 & sleep 60").start()
        Thread.sleep(300)
        val kids = p.toHandle().descendants().toList()
        assertTrue(kids.isNotEmpty())
        GrokModelService.killTree(p)
        assertFalse(p.isAlive)
        kids.forEach { k -> k.onExit().get(2, TimeUnit.SECONDS); assertFalse(k.isAlive, "child ${k.pid()} survived") }
    }
}
