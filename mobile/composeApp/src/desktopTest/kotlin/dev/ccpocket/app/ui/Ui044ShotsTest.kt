package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.ChatRow
import dev.ccpocket.app.data.ProcessSummary
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.ui.chat.ProcessBlockHeader
import dev.ccpocket.app.ui.chat.ProcessMemberSegment
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.AgentInstallOption
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The 0.4.4 UI-gate fixes, rendered in the real dark theme at 390dp and 1280px. Screenshots go to
 * `V77_UI_SHOTS` when set; the assertions run everywhere.
 */
@OptIn(ExperimentalTestApi::class)
class Ui044ShotsTest {
    private val shots: File? = System.getenv("V77_UI_SHOTS")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }

    private fun androidx.compose.ui.test.ComposeUiTest.shot(name: String) {
        val dir = shots ?: return
        waitForIdle()
        ImageIO.write(onNodeWithTag("ui-root").captureToImage().toAwtImage(), "png", File(dir, "$name.png"))
    }

    private val command = "set -e\ncd /tmp/demo\nfor f in a b c; do\n  echo \"step \$f\"\ndone\ngit status --short"
    private val preview = """{"command":${kotlinx.serialization.json.JsonPrimitive(command)},"description":"demo"}"""

    private fun toolFold(widthDp: Int, name: String) = runComposeUiTest {
        val tool = ChatItem.Tool("Bash", preview, ok = true, output = "step a\nstep b\nstep c\n M README.md")
        val items = listOf<ChatItem>(tool)
        val group = ChatRow.ProcessGroup("g1", 0..0, ProcessSummary(tools = 1, thoughts = 0, images = 0, imagesTruncated = false), expanded = true)
        setContent {
            PocketTheme(dark = true) {
                Box(Modifier.testTag("ui-root").width(widthDp.dp).background(Tok.base)) {
                    Column {
                        ProcessBlockHeader(group, items, liveLine = null, onToggle = {})
                        ProcessMemberSegment(last = true, liveLine = null) {
                            MessageItem(tool, inProcessBlock = true, processSingle = true)
                        }
                    }
                }
            }
        }
        advanceFrameAndWait()
        // the full multi-line command is on screen, and the tool token appears once (the fold header), not twice
        onNodeWithTag("ui-root").assertExists()
        val texts = onAllNodesWithText("git status --short", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(texts.isNotEmpty(), "last line of the multi-line command is shown")
        assertTrue(onAllNodesWithText("Bash", useUnmergedTree = true).fetchSemanticsNodes().size == 1, "one Bash header")
        shot(name)
    }

    @Test fun toolBlockPhone() = toolFold(390, "tool-expanded-390")
    @Test fun toolBlockDesktop() = toolFold(1280, "tool-expanded-1280")

    private fun providers(widthDp: Int, name: String) = runComposeUiTest {
        val agy = AgentInfo("agy", "Antigravity", installCommands = listOf(AgentInstallOption("Official page", "https://antigravity.google/docs/getting-started")))
        val claude = AgentInfo("claude", "Claude Code", installCommands = listOf(
            AgentInstallOption("Official script", "curl -fsSL https://claude.ai/install.sh | bash"),
            AgentInstallOption("npm", "npm install -g @anthropic-ai/claude-code"),
            AgentInstallOption("Arch (AUR)", "yay -S claude-code"),
        ))
        setContent {
            PocketTheme(dark = true) {
                Box(Modifier.testTag("ui-root").width(widthDp.dp).background(Tok.base)) {
                    Column { AgentProviderCard(claude); AgentProviderCard(agy) }
                }
            }
        }
        advanceFrameAndWait()
        assertTrue(onAllNodesWithTag("open-install-page").fetchSemanticsNodes().size == 1, "URL option is a link row")
        shot(name)
    }

    @Test fun providersPhone() = providers(390, "providers-390")
    @Test fun providersDesktop() = providers(1280, "providers-1280")

    @Test fun usageOpensOverTheWholeWindowOnWide() = runComposeUiTest {
        setContent {
            PocketTheme(dark = true) {
                CompositionLocalProvider(LocalWideLayout provides true) {
                    Box(Modifier.testTag("ui-root").width(1280.dp).background(Tok.base)) {
                        UsageSheet(usageSheetData(null, 42_000, 200_000, 0L), onRefresh = {}, onDismiss = {})
                    }
                }
            }
        }
        advanceFrameAndWait()
        onNodeWithTag("usage-card").assertExists()
        shots?.let { ImageIO.write(onNodeWithTag("usage-card").captureToImage().toAwtImage(), "png", File(it, "usage-wide-card.png")) }
    }
}
