package dev.ccpocket.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.ContentRouter
import dev.ccpocket.app.ui.DocumentOpener
import dev.ccpocket.app.ui.QuotaSheet
import dev.ccpocket.app.ui.RepoSecureApprovalSheet
import dev.ccpocket.app.ui.SettingsScreen
import dev.ccpocket.app.ui.WideLayoutScope
import dev.ccpocket.app.ui.fleet.AttentionInboxScreen
import dev.ccpocket.app.ui.fleet.FleetHomeScreen
import dev.ccpocket.protocol.isQuestion

/**
 * The native desktop window content: the SAME shell the web build runs (new sidebar with Working/Settled,
 * project picker and bottom bar; new chat; SettingsShell) instead of the retired desktop-only Sidebar.
 * The window chrome (integrated title bar) stays in Main; this is everything below it.
 */
@Composable
internal fun DesktopShell(
    repo: PocketRepository,
    settingsRequested: Boolean,
    onSettingsClosed: () -> Unit,
    sidebarCollapsed: Boolean,
    newSessionOpen: Boolean,
    onNewSession: (accountId: String, initialDir: String?) -> Unit,
) {
    var fleetOpen by remember { mutableStateOf(false) }
    var inboxOpen by remember { mutableStateOf(false) }
    WideLayoutScope(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Tok.base)) {
            if (settingsRequested) {
                SettingsScreen(repo, onBack = onSettingsClosed)
            } else {
                ContentRouter(
                    repo,
                    onOpenFleet = { fleetOpen = true },
                    onOpenInbox = { inboxOpen = true },
                    onNewSession = { accountId -> onNewSession(accountId, null) },
                    onNewSessionWithDir = onNewSession,
                    sidebarCollapsed = sidebarCollapsed,
                    modalOpen = newSessionOpen,
                )
            }
            if (fleetOpen) FleetHomeScreen(repo, onBack = { fleetOpen = false }, onOpenInbox = { inboxOpen = true })
            if (inboxOpen) AttentionInboxScreen(repo) { inboxOpen = false }
            DocumentOpener(repo)
            if (repo.usageSheetRequested.value) QuotaSheet(repo) { repo.usageSheetRequested.value = false }
            repo.pendingAsk.value?.takeIf { !it.isQuestion }?.let { RepoSecureApprovalSheet(repo, it) }
        }
    }
}
