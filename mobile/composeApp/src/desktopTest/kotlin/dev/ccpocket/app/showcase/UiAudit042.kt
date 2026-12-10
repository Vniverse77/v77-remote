package dev.ccpocket.app.showcase

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.data.DemoData
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.ChatScreen
import dev.ccpocket.app.ui.DirectoryPickerSheet
import dev.ccpocket.app.ui.LayoutDeviceClass
import dev.ccpocket.app.ui.PairingScreen
import dev.ccpocket.app.ui.SessionsScreen
import dev.ccpocket.app.ui.SettingsPage
import dev.ccpocket.app.ui.SettingsShell
import dev.ccpocket.app.ui.WideLayoutPolicy
import dev.ccpocket.app.ui.WideLayoutScope
import dev.ccpocket.app.ui.entry.ConfigureSessionSheet
import dev.ccpocket.app.ui.tmux.SessionsHomeScreen
import dev.ccpocket.protocol.AgentKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * NOT a test: the 0.4.2 consistency audit. Renders the main screens offscreen at phone and desktop sizes into
 * V77_042_AUDIT=/abs/dir (opt-in; a bare desktopTest renders nothing). Demo data only.
 */
@OptIn(ExperimentalComposeUiApi::class)
class UiAudit042 {
    private class Frame(val id: String, val seed: PocketRepository.() -> Unit = {}, val content: @Composable (PocketRepository) -> Unit)

    private fun frames(): List<Frame> {
        val dir = DemoData.LIVE_DIR
        val sessions = ShowcaseSeeds.sessions()
        val blocked = ShowcaseSeeds.blockedApprovals()
        val transcript = ShowcaseSeeds.transcript()
        val list = mutableListOf(
            Frame("sessions-list", { receiveForTest(sessions); receiveForTest(blocked) }) { SessionsScreen(it) },
            Frame("projects-home", { enterDemo() }) { SessionsHomeScreen(it) },
            Frame("chat", { receiveForTest(ShowcaseSeeds.live(true)); receiveForTest(transcript) }) { ChatScreen(it) },
            Frame("pairing") { PairingScreen(it) },
            Frame("picker", { enterDemo() }) { DirectoryPickerSheet(it, onDismiss = {}, onTypePath = {}, onOptions = {}, onStart = {}) },
            Frame("new-session-claude") {
                ConfigureSessionSheet(workdir = dir, agent = AgentKind.CLAUDE, computer = "demo-pc", onPick = { _, _, _, _, _ -> }, onDismiss = {})
            },
            Frame("new-session-agy") {
                ConfigureSessionSheet(workdir = dir, agent = AgentKind.AGY, computer = "demo-pc", onPick = { _, _, _, _, _ -> }, onDismiss = {})
            },
            Frame("settings-index") { SettingsShell(it, {}) },
        )
        for (p in SettingsPage.values()) list += Frame("settings-${p.name.lowercase()}") { SettingsShell(it, {}, p) }
        return list
    }

    @Test
    fun render() {
        val out = System.getenv("V77_042_AUDIT") ?: return
        val only = System.getenv("V77_042_ONLY")?.split(",")
        val sizes = listOf(Triple("p320", 320, 700), Triple("p360", 360, 780), Triple("p390", 390, 844), Triple("p600", 600, 900), Triple("d1280", 1280, 800))
        val dir = File(out).apply { mkdirs() }
        for ((tag, w, h) in sizes) for (f in frames()) {
            if (only != null && only.none { f.id.startsWith(it) }) continue
            val wide = w >= 900
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val repo = PocketRepository(scope, ShowcaseSeeds.ACCOUNT).apply(f.seed)
                val scale = 2f
                val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) {
                    PocketTheme(dark = true) {
                        WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(if (wide) LayoutDeviceClass.LARGE_SCREEN else LayoutDeviceClass.PHONE)) {
                            Box(Modifier.fillMaxSize().background(Tok.base)) { f.content(repo) }
                        }
                    }
                }
                try {
                    Snapshot.sendApplyNotifications()
                    scene.render(0L)
                    Snapshot.sendApplyNotifications()
                    val png = scene.render(400L * 1_000_000L).encodeToData(EncodedImageFormat.PNG)!!
                    File(dir, "${f.id}-$tag.png").writeBytes(png.bytes)
                } finally { scene.close() }
            } catch (t: Throwable) {
                File(dir, "${f.id}-$tag.FAILED.txt").writeText(t.toString())
            } finally { scope.cancel() }
        }
    }
}
