package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.chat.ToolTurnBand
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 0.4.3: an expanded tool block shows the full command / the pretty input, not JSON cut at the first newline. */
class ToolInputDisplayTest {
    private val bash = """{"command":"echo one\necho two\nls -la \"my dir\"","description":"demo"}"""

    @Test
    fun expandedBashShowsTheWholeMultilineCommand() {
        assertEquals("echo one\necho two\nls -la \"my dir\"", toolInputDisplay("Bash", bash, expanded = true))
    }

    @Test
    fun collapsedBashShowsTheFirstLineOnly() {
        assertEquals("echo one", toolInputDisplay("Bash", bash, expanded = false))
    }

    @Test
    fun otherToolsAreShownAsPrettyPrintedJsonWhenExpanded() {
        val out = toolInputDisplay("Grep", """{"pattern":"TODO","path":"src"}""", expanded = true)
        assertEquals("{\n  \"pattern\": \"TODO\",\n  \"path\": \"src\"\n}", out)
    }

    @Test
    fun nonJsonAndCutPreviewsKeepTheOldBehaviour() {
        assertEquals("~/code/app/a.kt", toolInputDisplay("Write", "~/code/app/a.kt", expanded = true))
        val cut = "{\"command\":\"echo one\\ntwo and then it was cut"
        assertEquals(unescapeJsonDisplay(cut), toolInputDisplay("Bash", cut, expanded = true))
    }

    @Test
    fun renderScreenshots() {
        val outDir = File(System.getenv("V77_044_SHOTS") ?: return).apply { mkdirs() }
        val longCmd = "set -e\ncd ~/projects/demo-app\n./gradlew test --tests RetryPolicyTest\necho \"done: \$(date)\"\ngit status --short"
        val json = """{"command":${kotlinx.serialization.json.JsonPrimitive(longCmd)},"description":"Run the tests"}"""
        fun capture(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
            val scene = ImageComposeScene(width = 780, height = 960, density = Density(2f)) {
                PocketTheme(dark = true) { Column(Modifier.fillMaxSize().background(Tok.base).padding(16.dp)) { content() } }
            }
            try {
                repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
                File(outDir, name).writeBytes((scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error(name)).bytes)
            } finally { scene.close() }
        }
        capture("2-tool-bash-expanded.png") {
            ToolTurnBand("Bash", json, status = true, expanded = true, onToggle = {}, output = "ok\n3 tests passed")
        }
        capture("2-tool-grep-expanded.png") {
            ToolTurnBand("Grep", """{"pattern":"TODO","path":"src","glob":"*.kt","-n":true}""", status = true, expanded = true, onToggle = {})
        }
        assertTrue(outDir.list()?.isNotEmpty() == true)
    }
}
