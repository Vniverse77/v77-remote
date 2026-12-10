package dev.ccpocket.daemon.disk

import dev.ccpocket.protocol.PATH_FILTER_SMART
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The file browser's smart filter ([PATH_FILTER_SMART]) on [DirectoryService.listPathEntries]: dot entries are hidden. */
class DirectoryServiceSmartFilterTest {

    @TempDir
    lateinit var tmp: Path

    private suspend fun names(dir: Path, limit: Int = 500, filter: String? = PATH_FILTER_SMART) =
        DirectoryService().listPathEntries(dir.toString(), "", limit, filter)!!.first.map { it.name }

    @Test
    fun smart_drops_dot_entries_but_the_unfiltered_listing_keeps_them() = runBlocking {
        val dir = tmp.resolve("proj").also { it.createDirectories() }
        dir.resolve("notes.md").writeText("n")
        dir.resolve("src").createDirectories()
        dir.resolve(".hidden").createDirectories()
        dir.resolve(".env").writeText("secret")

        assertEquals(listOf("src", "notes.md"), names(dir))
        // the view is a filter, not a deletion
        assertTrue(names(dir, filter = null).containsAll(listOf(".hidden", ".env")))
    }

    @Test
    fun smart_filters_before_the_limit_truncates() = runBlocking {
        // dot entries sort ahead of the real files here, so a filter applied AFTER the cap would hand the
        // browser a page of pure noise and a "there is more" flag
        val dir = tmp.resolve("noisy").also { it.createDirectories() }
        repeat(40) { i -> dir.resolve(".state-$i").createDirectories() }
        dir.resolve("app.kt").writeText("a")
        dir.resolve("build.gradle.kts").writeText("b")

        val (entries, truncated) = DirectoryService().listPathEntries(dir.toString(), "", 5, PATH_FILTER_SMART)!!
        assertEquals(listOf("app.kt", "build.gradle.kts"), entries.map { it.name })
        assertFalse(truncated, "a page that fits after filtering must not claim there is more")
    }
}
