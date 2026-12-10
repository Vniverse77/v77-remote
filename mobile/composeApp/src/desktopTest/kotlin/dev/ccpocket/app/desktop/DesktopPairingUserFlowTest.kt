package dev.ccpocket.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.graphics.toAwtImage
import dev.ccpocket.app.data.FleetCoordinator
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.add_device
import dev.ccpocket.app.resources.connect
import dev.ccpocket.app.resources.pair_host_label
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What a real person does on the desktop pairing screens: read "Computer (Tailscale address)", type the
 * address, type the 6 digits, press Connect.
 *
 * The first two tests run in CI. The live test needs a running test daemon and is skipped unless
 * `V77_UT_HOST` (e.g. `100.x.y.z:28766`) and `V77_UT_MINT` (a script that starts `v77-remote pair` for the test
 * daemon) are set; screenshots of every step go to `V77_UT_SHOTS` when set.
 */
@OptIn(ExperimentalTestApi::class)
class DesktopPairingUserFlowTest {

    private val shots: File? = System.getenv("V77_UT_SHOTS")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }

    private fun ComposeUiTest.shot(name: String) {
        val dir = shots ?: return
        waitForIdle()
        ImageIO.write(onNodeWithTag("ut-root").captureToImage().toAwtImage(), "png", File(dir, "$name.png"))
    }

    /** The host field is the first settable text node, the (invisible) code capture field the second. */
    private fun SemanticsNodeInteractionsProvider.hostField() = onAllNodes(hasSetTextAction())[0]
    private fun SemanticsNodeInteractionsProvider.codeField() = onAllNodes(hasSetTextAction())[1]

    private fun SemanticsNodeInteractionsProvider.typeLikeAUser(host: String, code: String) {
        hostField().requestFocus(); hostField().performTextInput(host)
        codeField().requestFocus(); codeField().performTextInput(code)
    }

    /** Runs the mint script (`<script> <outfile>` starts `v77-remote pair` and leaves its output in the file)
     *  and returns the 6 digits it printed: a code is only valid for 120 s, so it is minted at the moment of use. */
    private fun mintCode(script: String): String {
        val out = File.createTempFile("v77-ut-pair", ".txt")
        ProcessBuilder(script, out.absolutePath).redirectErrorStream(true).start()
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            Regex("code:\\s+(\\d{3}) (\\d{3})").find(out.readText())?.let { return it.groupValues[1] + it.groupValues[2] }
            Thread.sleep(300)
        }
        error("no pairing code printed")
    }

    @Test
    fun firstRunPairingScreenAsksForTheAddressAndGatesConnect() = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = PocketRepository(scope)
            if (repo.pairedList.isNotEmpty()) repo.beginAddDevice() // the shared test store may hold a pairing from the live test
            setContent { PocketTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("ut-root")) { ConnectPanel(repo) } } }
            onNodeWithText(str(Res.string.pair_host_label), useUnmergedTree = true).assertExists()
            onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()          // nothing typed
            hostField().requestFocus(); hostField().performTextInput("100.64.1.2:28766")
            onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()          // host only
            codeField().requestFocus(); codeField().performTextInput("12345")
            onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()          // 5 digits
            shot("ci-first-run-5-digits")
        } finally { scope.cancel() }
    }

    @Test
    fun addComputerModalAsksForTheAddressAndGatesConnect() = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = PocketRepository(scope)
            setContent { PocketTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("ut-root")) { AddComputerModal(repo) {} } } }
            onNodeWithText(str(Res.string.pair_host_label), useUnmergedTree = true).assertExists()
            onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()
            codeField().requestFocus(); codeField().performTextInput("12345")
            onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()          // no host
            hostField().requestFocus(); hostField().performTextInput("my-pc.tail1234.ts.net")
            onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()          // host + 5 digits
        } finally { scope.cancel() }
    }

    /** Live end-to-end against a real test daemon. Skipped without V77_UT_HOST / V77_UT_MINT. */
    @Test
    fun liveUserPairsChatsAndAddsASecondComputer() {
        val host = System.getenv("V77_UT_HOST")?.takeIf { it.isNotBlank() } ?: return
        val mint = System.getenv("V77_UT_MINT")?.takeIf { it.isNotBlank() } ?: return
        val host2 = host
        runComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val fleet = FleetCoordinator(scope, PocketRepository(scope)).also {
                it.promoteHotSatellites = true
                dev.ccpocket.app.data.FleetRuntime.coordinator = it
                it.start()
            }
            val model = RepoDesktopModel(fleet.primary, scope, fleet, FakeDesktopStore())
            setContent {
                PocketTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("ut-root")) {
                        val repo = fleet.primary
                        val connected by repo.sessionActive
                        if (connected) {
                            DesktopShell(
                                repo = repo, model = model, settingsRequested = false, onSettingsClosed = {},
                                sidebarCollapsed = false, newSessionOpen = false, onNewSession = { _, _ -> },
                            )
                            if (model.showAddComputer) AddComputerModal(repo) { model.showAddComputer = false }
                        } else ConnectPanel(repo)
                    }
                }
            }
            try {
                val code = mintCode(mint)
                // 1. first-run screen, as a user sees it
                onNodeWithText(str(Res.string.pair_host_label), useUnmergedTree = true).assertExists()
                shot("01-first-run-empty")
                // 2. types address + code, Connect lights up
                hostField().requestFocus(); hostField().performTextInput(host)
                shot("02-host-typed")
                codeField().requestFocus(); codeField().performTextInput(code.dropLast(1))
                onNodeWithText(str(Res.string.connect), useUnmergedTree = true).assertHasNoClickAction()
                shot("03-five-digits-connect-disabled")
                codeField().performTextInput(code.takeLast(1)) // the 6th digit also auto-submits, like the real field
                // 3. pairing succeeds against the live daemon
                waitUntil(timeoutMillis = 60_000) { fleet.primary.sessionActive.value }
                assertTrue(fleet.primary.paired.value != null, "a binding was stored")
                waitForIdle()
                shot("04-connected-shell")
                // 4. chat: the daemon lists the test project's session; open it and send a message from the composer
                waitUntil(timeoutMillis = 30_000) { onAllNodes(hasText("claude-demo", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                onAllNodes(hasText("claude-demo", substring = true))[0].performClick()
                waitUntil(timeoutMillis = 30_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                shot("05-session-opened")
                onAllNodes(hasSetTextAction())[0].requestFocus()
                onAllNodes(hasSetTextAction())[0].performTextInput("hello from the desktop user test")
                shot("06-prompt-typed")
                onNodeWithTag(dev.ccpocket.app.ui.chat.COMPOSER_SEND_BTN_TAG).performClick()
                waitUntil(timeoutMillis = 60_000) { onAllNodes(hasText("Echo: hello from the desktop user test", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                waitForIdle()
                shot("07-fake-agent-replied")
                // 5a. the sidebar's "Add computer" row: the full pairing form again (the session is dropped, Back returns)
                run {
                    val codeB = mintCode(mint)
                    onAllNodes(hasText("Add computer"))[0].performClick()
                    waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText(str(Res.string.pair_host_label)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                    shot("09-sidebar-add-computer-form")
                    hostField().requestFocus(); hostField().performTextInput(host)
                    codeField().requestFocus(); codeField().performTextInput(codeB.dropLast(1))
                    shot("10-sidebar-form-five-digits")
                    codeField().performTextInput(codeB.takeLast(1))
                    waitUntil(timeoutMillis = 60_000) { fleet.primary.sessionActive.value }
                    waitForIdle()
                    shot("11-sidebar-form-reconnected")
                }
                // 5b. the modal (menu / Settings -> Computers): the live session stays connected underneath
                run {
                    val codeC = mintCode(mint)
                    model.addComputer()
                    waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText(str(Res.string.pair_host_label)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                    shot("12-add-computer-modal")
                    hostField().requestFocus(); hostField().performTextInput(host)
                    codeField().requestFocus(); codeField().performTextInput(codeC.dropLast(1))
                    shot("13-modal-five-digits")
                    codeField().performTextInput(codeC.takeLast(1))
                    waitUntil(timeoutMillis = 60_000) { !model.showAddComputer }
                    waitForIdle()
                    shot("14-modal-closed-still-connected")
                    assertTrue(fleet.primary.sessionActive.value, "the modal pairing keeps the live session")
                    println("UT paired computers: " + fleet.primary.pairedList.size)
                }
            } finally {
                shot("99-final")
                scope.cancel()
            }
        }
    }
}
