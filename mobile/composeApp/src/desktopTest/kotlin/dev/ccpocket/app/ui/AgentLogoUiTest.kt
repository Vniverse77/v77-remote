package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.AgentInfo
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test

class AgentLogoUiTest {
    private val ids = listOf("claude", "codex", "agy", "grok", "github", "my-custom-agent")

    private fun agents() = listOf(
        AgentInfo(id = "claude", displayName = "Claude", installed = true, version = "2.1.4", loggedIn = true,
            models = listOf("claude-sonnet-4-6"), defaultModel = "claude-sonnet-4-6"),
        AgentInfo(id = "codex", displayName = "Codex", installed = true, version = "0.42.0", loggedIn = true,
            models = listOf("gpt-5.4"), defaultModel = "gpt-5.4"),
        AgentInfo(id = "agy", displayName = "Antigravity", installed = true, version = "1.8.0", loggedIn = true,
            models = listOf("gemini-3.5-pro"), defaultModel = "gemini-3.5-pro"),
        AgentInfo(id = "grok", displayName = "Grok", installed = false, installHint = "npm install -g @xai/grok-cli"),
        AgentInfo(id = "my-custom-agent", displayName = "Custom Agent", installed = true, loggedIn = true,
            models = listOf("m1"), defaultModel = "m1"),
    )

    @Test
    fun render2lScreenshots() {
        val outPath = System.getenv("V77_2L_SCREENSHOT_OUT") ?: return
        val outDir = File(outPath).apply { mkdirs() }
        val prev = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        fun capture(name: String, w: Int, h: Int, scale: Float, cls: LayoutDeviceClass, content: @androidx.compose.runtime.Composable () -> Unit) {
            val scene = ImageComposeScene(width = (w * scale).toInt(), height = (h * scale).toInt(), density = Density(scale)) {
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize().background(Tok.base), policy = WideLayoutPolicy(cls)) { content() }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                scene.render(0L)
                Snapshot.sendApplyNotifications()
                scene.render(16_000_000L)
                Thread.sleep(300)
                val png = scene.render(32_000_000L).encodeToData(EncodedImageFormat.PNG)!!
                File(outDir, name).writeBytes(png.bytes)
            } finally { scene.close() }
        }
        try {
            val grid: @androidx.compose.runtime.Composable (Int) -> Unit = { s ->
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    listOf(64, 36, 22).forEach { px ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ids.forEach { AgentLogo(it, px.dp) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ids.forEach { AgentLogo(it, 36.dp, active = false) }
                    }
                    Text("inactive row above", color = Tok.muted, fontSize = 12.sp)
                }
            }
            capture("2l-logo-grid-1440.png", 1440, 360, 1f, LayoutDeviceClass.LARGE_SCREEN) { grid(0) }
            capture("2l-logo-grid-390.png", 390, 360, 2f, LayoutDeviceClass.PHONE) { grid(0) }
            capture("2l-onboarding-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN) {
                AgentOnboardingContent(computerName = "Studio-Desktop", agents = agents(), projects = emptyList())
            }
            capture("2l-onboarding-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                AgentOnboardingContent(computerName = "Studio-Desktop", agents = agents(), projects = emptyList())
            }
            capture("2l-new-session-1440.png", 1440, 900, 1f, LayoutDeviceClass.LARGE_SCREEN) {
                NewAgentSessionContent(computerName = "Studio-Desktop", agents = agents(), projects = emptyList())
            }
            capture("2l-new-session-390.png", 390, 844, 2f, LayoutDeviceClass.PHONE) {
                NewAgentSessionContent(computerName = "Studio-Desktop", agents = agents(), projects = emptyList())
            }
        } finally { Locale.setDefault(prev) }
    }
}
