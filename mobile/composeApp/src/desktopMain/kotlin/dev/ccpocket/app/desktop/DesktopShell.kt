package dev.ccpocket.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.ui.LocalSourceControlOpener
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
    model: DesktopModel,
    settingsRequested: Boolean,
    onSettingsClosed: () -> Unit,
    sidebarCollapsed: Boolean,
    newSessionOpen: Boolean,
    onNewSession: (accountId: String, initialDir: String?) -> Unit,
) {
    var fleetOpen by remember { mutableStateOf(false) }
    var inboxOpen by remember { mutableStateOf(false) }
    var termMenuFrom by remember { mutableStateOf<TermMenuAnchor?>(null) }
    WideLayoutScope(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Tok.base)) {
            if (settingsRequested) {
                SettingsScreen(repo, onBack = onSettingsClosed)
            } else {
                // The desktop-only panels live AROUND the shared content (T3 style split panes): the changes/diff
                // panel docks on the right (title bar right toggle), the embedded terminal under everything
                // (title bar bottom toggle / Ctrl+J). The chat never leaves the tree, so drafts and scroll survive.
                CompositionLocalProvider(LocalSourceControlOpener provides { model.openGit() }) {
                    Column(Modifier.fillMaxSize()) {
                        DockedRightPaneLayout(
                            open = model.showChanges,
                            modifier = Modifier.weight(1f),
                            dividerTag = "changes-divider",
                            initialFraction = 0.45f,
                            minFraction = 0.3f,
                            maxFraction = 0.75f,
                            pane = { paneModifier ->
                                key(model.selectedSessionId, model.chatWorkdir) {
                                    ChangesPanel(model, onDismiss = { model.showChanges = false }, modifier = paneModifier)
                                }
                            },
                        ) {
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
                        TerminalDock(
                            model,
                            // the Swing terminal paints above Compose: swap it for a flat stand-in while any layer is over it
                            interopHidden = model.anyOverlayOpen || termMenuFrom != null || fleetOpen || inboxOpen || newSessionOpen,
                            onOpenMenu = { termMenuFrom = it },
                            menuAnchor = termMenuFrom,
                            windowLevel = true,
                        )
                    }
                }
                termMenuFrom?.let { anchor -> TerminalMenuOverlay(model, anchor) { termMenuFrom = null } }
                if (model.showGit) {
                    Overlay(onDismiss = { model.showGit = false }, alignment = Alignment.Center, padding = PaddingValues(0.dp), scrim = true) {
                        GitOverlay(model) { model.showGit = false }
                    }
                }
                if (model.showWorktrees) {
                    Overlay(onDismiss = { model.showWorktrees = false }, alignment = Alignment.Center, padding = PaddingValues(0.dp), scrim = true) {
                        WorktreesOverlay(model) { model.showWorktrees = false }
                    }
                }
            }
            if (fleetOpen) FleetHomeScreen(repo, onBack = { fleetOpen = false }, onOpenInbox = { inboxOpen = true })
            if (inboxOpen) AttentionInboxScreen(repo) { inboxOpen = false }
            DocumentOpener(repo)
            if (repo.usageSheetRequested.value) QuotaSheet(repo) { repo.usageSheetRequested.value = false }
            repo.pendingAsk.value?.takeIf { !it.isQuestion }?.let { RepoSecureApprovalSheet(repo, it) }
        }
    }
}
