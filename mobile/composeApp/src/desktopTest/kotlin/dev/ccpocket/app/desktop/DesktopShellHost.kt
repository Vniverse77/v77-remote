package dev.ccpocket.app.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.ccpocket.app.data.PocketRepository

/**
 * Test host for the production desktop window content: the shared new shell ([DesktopShell]) over a demo
 * repository, with the desktop-only panels (changes/diff, embedded terminal, git overlay) driven by [model].
 * Replaces the retired legacy `DesktopApp` as the way UI tests mount the desktop window.
 */
@Composable
internal fun DesktopShellHost(model: DesktopModel, sidebarCollapsed: Boolean = false, repo: PocketRepository? = null) {
    val scope = rememberCoroutineScope()
    val repo = repo ?: remember { PocketRepository(scope).apply { enterDemo() } }
    DesktopShell(
        repo = repo,
        model = model,
        settingsRequested = false,
        onSettingsClosed = {},
        sidebarCollapsed = sidebarCollapsed,
        newSessionOpen = false,
        onNewSession = { _, _ -> },
    )
}
