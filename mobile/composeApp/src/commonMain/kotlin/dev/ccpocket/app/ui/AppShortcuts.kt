package dev.ccpocket.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.flow.MutableSharedFlow

/** Keyboard shortcuts of the two-pane desktop/web app (never active on the phone layout). */
internal enum class AppShortcut { SEARCH, NEW_SESSION, SETTINGS }

/** Maps a key event to a shortcut: Ctrl/Cmd+K search, Ctrl/Cmd+N new session, Ctrl/Cmd+, settings. */
internal fun appShortcutFor(e: KeyEvent): AppShortcut? {
    if (e.type != KeyEventType.KeyDown || !(e.isCtrlPressed || e.isMetaPressed)) return null
    return when (e.key) {
        Key.K -> AppShortcut.SEARCH
        Key.N -> AppShortcut.NEW_SESSION
        Key.Comma -> AppShortcut.SETTINGS
        else -> null
    }
}

/** Router -> sidebar channel for the shortcuts whose state lives inside the sidebar. */
internal object AppShortcutBus {
    val events = MutableSharedFlow<AppShortcut>(extraBufferCapacity = 8)
}
