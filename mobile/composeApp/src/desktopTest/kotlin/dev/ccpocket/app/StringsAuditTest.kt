package dev.ccpocket.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Guards string resources against non-EN/TR/TK leftovers (e.g. CJK characters) and missing locale parity. */
class StringsAuditTest {
    private val resRoot: File = run {
        val candidates = listOf(
            File("src/commonMain/composeResources"),
            File("mobile/composeApp/src/commonMain/composeResources"),
        )
        candidates.first { it.isDirectory }
    }

    private val locales = listOf("values", "values-tr", "values-tk")
    private val hanRegex = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF]")
    private val keyRegex = Regex("""<string\s+name="([^"]+)"""")

    @Test
    fun noCjkCharactersInLocalizedStrings() {
        for (dir in locales) {
            val file = File(resRoot, "$dir/strings.xml")
            assertTrue(file.isFile, "Missing ${file.path}")
            val hits = file.readLines().mapIndexedNotNull { idx, line ->
                if (hanRegex.containsMatchIn(line)) "${dir}/strings.xml:${idx + 1}: $line" else null
            }
            assertTrue(hits.isEmpty(), "Unexpected CJK characters found:\n${hits.joinToString("\n")}")
        }
    }

    @Test
    fun noDuplicateKeysAndFullLocaleParity() {
        val keySets = linkedMapOf<String, Set<String>>()
        for (dir in locales) {
            val file = File(resRoot, "$dir/strings.xml")
            val keys = keyRegex.findAll(file.readText()).map { it.groupValues[1] }.toList()
            val dups = keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            assertTrue(dups.isEmpty(), "Duplicate keys in $dir/strings.xml: $dups")
            keySets[dir] = keys.toSet()
        }
        val base = keySets.getValue("values")
        for (dir in listOf("values-tr", "values-tk")) {
            val target = keySets.getValue(dir)
            assertEquals(emptySet(), base - target, "Keys missing in $dir/strings.xml")
            assertEquals(emptySet(), target - base, "Extra keys in $dir/strings.xml")
        }
    }
}
