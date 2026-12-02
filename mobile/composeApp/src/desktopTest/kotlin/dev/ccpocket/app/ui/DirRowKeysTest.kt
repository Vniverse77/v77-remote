package dev.ccpocket.app.ui

import dev.ccpocket.protocol.DirectoryEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class DirRowKeysTest {
    private fun dir(path: String, session: String? = null) =
        DirectoryEntry(path = path, name = path.substringAfterLast('/'), isDir = true, hasSessions = true, activeSessionId = session)

    @Test fun keysAreUniqueAndFollowTheRowNotTheIndex() {
        val a = dir("/p/a"); val b = dir("/p/b"); val live = dir("/p/a", "s1")
        val before = listOf(DirRow.Header("Projects"), DirRow.Dir(a, true), DirRow.Dir(b, true))
        val after = listOf(
            DirRow.Header("Open"), DirRow.Dir(live, true, direct = true),
            DirRow.Header("Projects"), DirRow.Dir(a, true), DirRow.Dir(b, true),
        )
        val kb = dirRowKeys(before); val ka = dirRowKeys(after)
        assertEquals(kb.size, kb.toSet().size)
        assertEquals(ka.size, ka.toSet().size)
        // the project rows keep their identity when a section appears above them
        assertEquals(kb.drop(1), ka.drop(3))
    }

    @Test fun duplicateRowsStillGetDistinctKeys() {
        val a = dir("/p/a", "s1")
        val rows = listOf(DirRow.Dir(a, true, direct = true), DirRow.Dir(a, true, direct = true))
        assertEquals(2, dirRowKeys(rows).toSet().size)
    }
}
