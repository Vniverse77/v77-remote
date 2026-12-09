@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.History
import dev.ccpocket.app.data.managedRowKey
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import dev.ccpocket.app.media.rememberFileAttacher
import dev.ccpocket.app.media.rememberImageAttacher
import dev.ccpocket.app.media.rememberVideoAttacher
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.ccpocket.app.APP_VERSION
import dev.ccpocket.app.SupportContext
import dev.ccpocket.app.supportPlatformLabel
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.ChatRow
import dev.ccpocket.app.ui.chat.HISTORY_PAGE_RETRY_MS
import dev.ccpocket.app.ui.chat.HistoryPageAsk
import dev.ccpocket.app.ui.chat.SHORT_WINDOW_AUTO_PAGES
import dev.ccpocket.app.ui.chat.SHORT_WINDOW_AUTO_PAGES_LEGACY
import dev.ccpocket.app.ui.chat.ShortWindowPaging
import dev.ccpocket.app.ui.chat.KeepChatReadingPosition
import dev.ccpocket.app.ui.chat.wantsOlderHistory
import dev.ccpocket.app.ui.chat.ProcessBlockHeader
import dev.ccpocket.app.ui.chat.ProcessMemberSegment
import dev.ccpocket.app.ui.chat.joinPreviousSegment
import dev.ccpocket.app.ui.chat.liveLineState
import dev.ccpocket.app.ui.chat.rememberChatPresentationState
import dev.ccpocket.app.data.ComposerProbe
import dev.ccpocket.app.data.ConnPhase
import dev.ccpocket.app.data.FileUpState
import dev.ccpocket.app.data.OpenFailure
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.data.StatusMsg
import dev.ccpocket.app.data.VoiceBarMode
import dev.ccpocket.app.data.VoiceState
import dev.ccpocket.app.data.agentFilterIsAll
import dev.ccpocket.app.pairing.displayName
import dev.ccpocket.app.ui.chat.ChatHeader
import dev.ccpocket.app.ui.chat.NewSessionHeaderButton
import dev.ccpocket.app.ui.chat.ChatStateBlock
import dev.ccpocket.app.ui.chat.CONTEXT_SEP
import dev.ccpocket.app.ui.chat.LineageBanner
import dev.ccpocket.app.ui.chat.RewindConfirmBody
import dev.ccpocket.app.ui.chat.RewindErrorBar
import dev.ccpocket.app.ui.chat.RewindMenuItems
import dev.ccpocket.app.ui.chat.RewindSheetActionRow
import dev.ccpocket.app.ui.chat.ToolTurnBand
import dev.ccpocket.app.ui.session.forkParentTitle
import dev.ccpocket.app.ui.session.rewoundSuccessorTitle
import dev.ccpocket.app.ui.session.splitRewound
import dev.ccpocket.app.ui.chat.TurnSourceLabel
import dev.ccpocket.app.ui.chat.UserTurnContainer
import dev.ccpocket.app.ui.chat.TURN_SOURCE_BODY_GAP
import dev.ccpocket.app.ui.chat.TurnSourceRow
import dev.ccpocket.app.ui.chat.chatStateUi
import dev.ccpocket.app.ui.fleet.attentionAsk
import dev.ccpocket.app.ui.fleet.crossMachineAttention
import dev.ccpocket.app.ui.fleet.ApprovalQueueFab
import dev.ccpocket.app.ui.fleet.fleetAttention
import dev.ccpocket.app.ui.fleet.fleetMachines
import dev.ccpocket.app.ui.fleet.MachineStatus
import dev.ccpocket.app.ui.entry.ComputersSurface
import dev.ccpocket.app.ui.entry.EntrySecondaryButton
import dev.ccpocket.app.ui.entry.connRecovery
import dev.ccpocket.app.ui.session.ConnBadge
import dev.ccpocket.app.ui.session.ForkLineageCaption
import dev.ccpocket.app.ui.session.Hairline
import dev.ccpocket.app.ui.session.NewSessionDock
import dev.ccpocket.app.ui.session.RewoundSessionRow
import dev.ccpocket.app.ui.session.SessionAttention
import dev.ccpocket.app.ui.session.SessionListRow
import dev.ccpocket.app.ui.session.SessionRowUi
import dev.ccpocket.app.ui.session.SessionSectionLabel
import dev.ccpocket.app.ui.session.SessionsContextHeader
import dev.ccpocket.app.ui.session.SessionsEmptyState
import dev.ccpocket.app.ui.session.StateMark
import dev.ccpocket.app.ui.session.StateMarkGlyph
import dev.ccpocket.app.ui.session.SurfaceState
import dev.ccpocket.app.ui.session.stateColor
import dev.ccpocket.app.ui.session.sessionRows
import dev.ccpocket.app.ui.session.splitSessions
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.LocalFontScale
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.tightCenter
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import dev.ccpocket.app.voice.openAppSettings
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.SessionGroup
import dev.ccpocket.protocol.SessionSummary
import dev.ccpocket.protocol.CommandSource
import dev.ccpocket.protocol.DEFAULT_CONTEXT_WINDOW
import dev.ccpocket.protocol.Decision
import dev.ccpocket.protocol.PermissionAsk
import dev.ccpocket.protocol.DirectoryEntry
import dev.ccpocket.protocol.isQuestion
import dev.ccpocket.protocol.isSubagentTool
import dev.ccpocket.protocol.isWorkflowTool
import dev.ccpocket.protocol.PermissionMode
import dev.ccpocket.protocol.SlashCommand
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource

@Composable
fun App(scope: CoroutineScope) {
    val brandTransition = remember {
        dev.ccpocket.app.brand.BrandTransition(
            dev.ccpocket.app.secure.SecureStore::getString, dev.ccpocket.app.secure.SecureStore::putString,
        )
    }
    val repo = remember { dev.ccpocket.app.data.SharedRuntime.repo ?: PocketRepository(scope) }
    // one live link per paired computer: the primary repo keeps its exact semantics; the coordinator
    // maintains pinned satellites for the other bindings so the whole fleet is live at once
    val fleet = remember { dev.ccpocket.app.data.SharedRuntime.fleet?.takeIf { it.primary === repo } ?: dev.ccpocket.app.data.FleetCoordinator(scope, repo).also { dev.ccpocket.app.data.FleetRuntime.coordinator = it; it.start() } }
    // fleet surfaces (machine-first triage) overlay the content stack from anywhere: header machine
    // name → Fleet home; attention banner / cross-machine banner → inbox. UI-local like the sheets.
    var fleetOpen by remember { mutableStateOf(false) }
    var inboxOpen by remember { mutableStateOf(false) }
    // V77 Remote 0.4: "+ New session" modal target (accountId to optional initialDir)
    var newSessionTarget by remember { mutableStateOf<Pair<String, String?>?>(null) }
    // a tapped approval notification (local, Android): show the approval inbox
    val inboxRequested by dev.ccpocket.app.push.BackgroundNotify.openInbox.collectAsState()
    LaunchedEffect(inboxRequested) {
        if (inboxRequested) { inboxOpen = true; fleetOpen = false; dev.ccpocket.app.push.BackgroundNotify.openInbox.value = false }
    }
    // first time an agent terminal (Claude RC / Antigravity RC) shows up: explain, then ask for notifications once
    run {
        val bgPlatform = dev.ccpocket.app.push.BackgroundNotify.platform
        val prefs = dev.ccpocket.app.push.BackgroundNotifyPrefs
        if (bgPlatform != null && !prefs.permissionAsked.value && !prefs.enabled.value &&
            repo.connected.value && repo.tmuxSessions.any { it.agent != null }
        ) {
            AlertDialog(
                onDismissRequest = { prefs.markPermissionAsked() },
                title = { Text(stringResource(Res.string.agent_notify_ask_title)) },
                text = { Text(stringResource(Res.string.agent_notify_ask_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        prefs.markPermissionAsked()
                        bgPlatform.requestEnable { granted -> if (granted) prefs.setEnabled(true) }
                    }) { Text(stringResource(Res.string.agent_notify_ask_yes)) }
                },
                dismissButton = { TextButton(onClick = { prefs.markPermissionAsked() }) { Text(stringResource(Res.string.agent_notify_ask_later)) } },
            )
        }
    }
    var appForeground by remember { mutableStateOf(true) }
    // app_launch, the paired computer's reconnect, an OS-delivered link and a tapped push — all held until the
    // 5.1.2(i) data disclosure below is accepted (a route arriving earlier waits, it is not dropped)
    ConsentGatedLaunchEffects(repo)
    // issue #382: publish the open chat's session so a foreground turn push about it can skip the banner
    LaunchedEffect(repo) { androidx.compose.runtime.snapshotFlow { dev.ccpocket.app.push.foregroundSessionOf(repo.sessionKey.value, repo.convoId.value, repo.connected.value) }.collect { dev.ccpocket.app.push.ForegroundSession.update(it) } }
    val appLock = repo.appLock
    dev.ccpocket.app.OnAppForeground { // iOS kills sockets in background — reconnect the whole fleet on return
        appForeground = true
        fleet.onAppForeground()
        fleet.repos().forEach { it.refreshPendingApprovals() }
        appLock.onForeground() // App Lock (issue #109): re-lock per policy / drop the cover on return
    }
    // App Lock: arm auto-lock when fully backgrounded; draw the opaque privacy cover the instant the app is
    // obscured (before the OS app-switcher snapshot) so a session is never visible in the task switcher.
    dev.ccpocket.app.OnAppBackground {
        appForeground = false; appLock.onBackground()
        // A retiring Activity can stop after its replacement has installed a new global fleet.
        // Its lifecycle belongs to this root; it must never background the replacement's links.
        fleet.onAppBackground()
    }
    dev.ccpocket.app.OnAppObscured { appLock.onWillObscure() }
    // The Claude allowance refresh rules, mounted ONCE here rather than inside the pill: two instances
    // would mean two policies and two in-flight latches, i.e. double the traffic the de-duplication
    // exists to prevent — and the pill must keep refreshing on screens that are not currently showing it.
    ClaudeQuotaRefreshEffect(repo, appForeground)
    // Push is alert-only: while the app is visible, pull each live daemon's authoritative queue. The first
    // pull is immediate; a missed APNs notification therefore becomes visible within one foreground sync.
    LaunchedEffect(appForeground, repo.sessionActive.value) {
        if (!appForeground || !repo.sessionActive.value) return@LaunchedEffect
        while (true) {
            fleet.repos().forEach { it.refreshPendingApprovals() }
            delay(3_000)
        }
    }
    // Refresh fleet tmux sessions and directory state quietly while foregrounded.
    LaunchedEffect(appForeground, repo.sessionActive.value, repo.phase.value) {
        if (!appForeground || !repo.sessionActive.value) return@LaunchedEffect
        while (true) {
            if (!repo.streaming.value) {
                fleet.refreshAllTmux()
                if (repo.phase.value == ConnPhase.Ready) repo.refreshDirectoriesSilently()
            }
            delay(12_000)
        }
    }
    // Android system back walks the in-app stack (chat → sessions → directories) instead of leaving
    // the app; at the root it stays disabled so the system default (exit) applies. An open sheet
    // registers its own handler later in composition, which wins while it is showing (LIFO).
    //
    // #334: this ladder is width-independent ON PURPOSE — the routing it drives is derived state, and
    // the two-pane layout renders the SAME state in two columns. On a tablet the first back nulls
    // convoId, which empties the right pane back to the placeholder and leaves the left pane exactly
    // where it was; the second back nulls sessionsDir, which returns the left pane to Projects. So
    // "back closes the pane you are in" falls out of the existing calls rather than needing a wide
    // branch that could drift from the on-screen Back buttons.
    dev.ccpocket.app.SystemBackHandler(
        enabled = repo.sessionActive.value && (repo.convoId.value != null || repo.sessionsDir.value != null),
    ) {
        if (repo.convoId.value != null) repo.backToBrowse() else repo.backToDirectories()
    }
    // registered after the content handler so it wins (LIFO) while a fleet overlay is up
    dev.ccpocket.app.SystemBackHandler(enabled = fleetOpen || inboxOpen) {
        if (inboxOpen) inboxOpen = false else fleetOpen = false
    }
    // appearance (issue #63): PocketTheme resolves the persisted mode against the OS, so a SYSTEM pick tracks a
    // live system flip while the app is foregrounded and LIGHT/DARK force it.
    PocketTheme(mode = repo.themeMode.value, accent = repo.accentTheme.value, fontScale = repo.fontScale.value) {
      // #334: the window width is measured ONCE, here, and published as LocalWideLayout. Everything
      // downstream — the two-pane router, the transcript's readable measure, the sheet caps — reads
      // that one answer, so an iPad and a phone can never disagree about which layout they are in.
      WideLayoutScope(Modifier.fillMaxSize()) {
        // App Review 5.1.2(i): nothing renders — pairing, Demo mode, chat — until the one-time data
        // disclosure is accepted, so no personal data can leave the device before consent. Demo sits
        // behind the same gate deliberately: it is the path App Review actually walks.
        if (!repo.privacyConsented.value) {
            PrivacyConsentScreen(onAgree = repo::acceptPrivacyConsent)
            return@WideLayoutScope
        }
        val approvalAsk = repo.pendingAsk.value?.takeIf { !it.isQuestion }
        // the double-tap guard (arrival times + card windows); the sheet and the question card share it
        dev.ccpocket.app.ui.approval.ProvideApprovalArrivalGuard(repo) {
        Surface(Modifier.fillMaxSize(), color = Tok.base) {
            // Secure Approval is pointer-modal by itself. Clearing the covered tree here also makes it
            // modal to TalkBack/VoiceOver: focus cannot traverse into chat/navigation under the scrim.
            val coveredContent = if (approvalAsk != null) Modifier.clearAndSetSemantics { } else Modifier
            // Full-bleed bottom edge: the root reserves only the TOP + HORIZONTAL system bars. The
            // nav-bar / home-indicator band belongs to whichever surface is bottom-most — docked chrome
            // (QuotaStrip, the new-session dock, the composer bars) extends into it and keeps its content
            // above it; plain full-screen routes reserve it via [NavBarPadded]. Padding the whole tree
            // with systemBars here is what used to stack a dead 34dp band UNDER every screen's own
            // bottom padding on iPhone/gesture-nav phones.
            val shellModifier = if (LocalWideLayout.current) {
                Modifier.widthIn(max = SHELL_MEASURE_MAX).fillMaxSize()
            } else {
                Modifier.fillMaxSize()
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                shellModifier
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .imePadding()
                    .then(coveredContent),
            ) {
                if (!appLock.locked.value) BrandNotice(brandTransition)
                // #362: the one pin-sync notice, in flow — never under App Lock, its privacy cover, or an approval
                ProjectPinIssueNotice(
                    repo,
                    allowed = pinNoticeAllowedOnMobile(appForeground, appLock.locked.value, appLock.covered.value, approvalAsk != null),
                )
                // pushes content down instead of overlaying the header; steady while retrying (no flicker)
                // preview/recording mode hides the demo banner for a clean marketing capture
                if (repo.daemonControlsBlocked) StatusBanner(Tok.warn, stringResource(Res.string.updates_daemon_controls_paused))
                if (repo.demoMode.value && !dev.ccpocket.app.isPreviewMode()) StatusBanner(Tok.accent, stringResource(Res.string.demo_banner))
                if (repo.sessionActive.value && repo.phase.value == ConnPhase.Reconnecting) StatusBanner(Tok.danger, stringResource(Res.string.reconnect_banner))
                // entering a chat before the first link-up used to look identical to "connected" — say so (issue #41)
                if (repo.sessionActive.value && repo.phase.value == ConnPhase.Connecting && repo.convoId.value != null) StatusBanner(Tok.warn, stringResource(Res.string.conn_connecting_banner))
                if (repo.openTimedOut.value) {
                    // #340: the same deadline used to blame the computer even when the link was never up.
                    // Name the world the open actually died in — a down link needs the user to look at the
                    // connection, not to sit retrying against a computer that is very probably fine.
                    StatusBanner(
                        Tok.warn,
                        stringResource(
                            if (repo.openTimedOutReason.value == OpenFailure.LINK) {
                                Res.string.open_session_timeout_link
                            } else {
                                Res.string.open_session_timeout
                            },
                        ),
                    )
                    LaunchedEffect(Unit) { delay(6000); repo.openTimedOut.value = false } // transient; leaves composition → effect cancels
                }
                Box(Modifier.weight(1f)) {
                    when {
                        // a dead transport does NOT leave the content screens — ConnectionGate + auto-retry handle it
                        // issue #278 batch 2: a first run lands on the install guide, not on a code field for
                        // a code nothing is printing yet. entryLanding() holds that decision as a pure rule.
                        !repo.sessionActive.value -> NavBarPadded {
                            when (
                                dev.ccpocket.app.ui.entry.entryLanding(
                                    hasBindings = repo.pairedList.isNotEmpty(),
                                    addingDevice = repo.addingDevice.value,
                                )
                            ) {
                                dev.ccpocket.app.ui.entry.EntryLanding.FIRST_RUN_CONNECT -> PairingScreen(
                                    repo,
                                    firstRun = !dev.ccpocket.app.platformCapabilities().skipInstallOnboarding,
                                )
                                dev.ccpocket.app.ui.entry.EntryLanding.PAIR -> PairingScreen(repo)
                                dev.ccpocket.app.ui.entry.EntryLanding.COMPUTERS -> ConnectScreen(repo)
                            }
                        }
                        repo.demoConnecting.value -> NavBarPadded { DemoConnectScreen { repo.finishDemoConnect() } } // PREVIEW opener
                        else -> Box(Modifier.fillMaxSize()) {
                            ConnectionGate(
                                repo,
                                onOpenComputers = { fleetOpen = true },
                            ) {
                                // one router, two shapes (#334): narrow keeps the single derived branch,
                                // wide runs the list branch and the chat branch side by side
                                ContentRouter(
                                    repo,
                                    onOpenFleet = { fleetOpen = true },
                                    onOpenInbox = { inboxOpen = true },
                                    onNewSession = { accountId -> newSessionTarget = accountId to null },
                                    onNewSessionWithDir = { accountId, initialDir -> newSessionTarget = accountId to initialDir },
                                )
                            }
                            // V77 Remote 0.4: post-pairing onboarding (shown once per paired computer, and
                            // reachable from Settings or the computer's menu)
                            repo.showAgentOnboardingFor.value?.let { onboardingAccId ->
                                AgentOnboardingScreen(
                                    repo = repo,
                                    accountId = onboardingAccId,
                                    canNavigateBack = repo.hasSeenAgentOnboarding(onboardingAccId),
                                    onStartSession = { initialDir ->
                                        newSessionTarget = onboardingAccId to initialDir
                                    },
                                    onDismiss = {
                                        repo.markAgentOnboardingSeen(onboardingAccId)
                                    },
                                )
                            }
                            // fleet overlays ride ABOVE the gate: the fleet view is exactly where you
                            // want to be while this machine is reconnecting or another one has news
                            // voice memo → tasks: shown whenever it is open and no chat is. Entering the target
                            // chat to dispatch and coming back from it therefore need no route of their own, and
                            // stored memos stay readable while the computer is away (it rides above the gate).
                            if (repo.memoOpen.value && repo.memoFeatureOn.value && repo.convoId.value == null) {
                                val memoState by repo.memo.state.collectAsState()
                                val memoLevel by repo.memo.levels.collectAsState()
                                Surface(Modifier.fillMaxSize(), color = Tok.base) {
                                    dev.ccpocket.app.ui.memo.VoiceMemoScreen(
                                        state = memoState,
                                        level = memoLevel,
                                        onAction = repo.memo::accept,
                                        onExit = { repo.closeMemos() },
                                    )
                                }
                            }
                            if (fleetOpen) NavBarPadded { dev.ccpocket.app.ui.fleet.FleetHomeScreen(repo, onBack = { fleetOpen = false }, onOpenInbox = { inboxOpen = true }) }
                            if (inboxOpen) NavBarPadded { dev.ccpocket.app.ui.fleet.AttentionInboxScreen(repo) { inboxOpen = false } }
                        }
                    }
                }
            }
            }
            // a permission decision never needs typing — drop the keyboard so the sheet isn't cramped
            val rootFocus = LocalFocusManager.current
            LaunchedEffect(repo.pendingAsk.value?.convoId, repo.pendingAsk.value?.askId) {
                if (repo.pendingAsk.value != null) rootFocus.clearFocus()
            }
            // tap a document → native preview, over whatever screen it was tapped on; below the approval sheet
            DocumentOpener(repo)
            if (repo.usageSheetRequested.value) QuotaSheet(repo) { repo.usageSheetRequested.value = false }
            newSessionTarget?.let { (accId, initialDir) ->
                NewAgentSessionSheet(
                    repo = repo,
                    accountId = accId,
                    initialDir = initialDir,
                    onDismiss = { newSessionTarget = null },
                )
            }
            // AskUserQuestion (ask.questions != null) renders as the docked QuestionCard inside
            // ChatScreen instead — questions are conversation, not a safety gate, and the user
            // should be able to scroll the chat for context while answering.
            approvalAsk?.let { ask ->
                // M2 AttentionLease: while THIS card is on screen AND the app is foregrounded, a 30s
                // heartbeat pauses the daemon's no-response budget (grant-aware asks only). Backgrounding
                // releases the lease explicitly, so an Android process idling behind the launcher can't
                // pause the budget forever (design §10.4). The grantOptions gate sits OUTSIDE the effect:
                // under the Compose test clock an unconditional infinite delay-loop would keep the virtual
                // frame clock busy forever (desktopTest hang, 08-02).
                if (ask.grantOptions != null) {
                    LaunchedEffect(ask.convoId, ask.askId, appForeground) {
                        if (!appForeground) {
                            repo.sendAskHeartbeat(visible = false)
                            return@LaunchedEffect
                        }
                        while (true) {
                            repo.sendAskHeartbeat(visible = true)
                            kotlinx.coroutines.delay(30_000)
                        }
                    }
                }
                RepoSecureApprovalSheet(repo, ask)
            }
        }
        } // ProvideApprovalArrivalGuard
        // App Lock (issue #109): the gate blocks ALL content (incl. the permission sheet) until biometrics
        // pass; the cover masks the app-switcher snapshot while briefly backgrounded. Both reuse the same
        // branded lockup. Desktop never reaches App(), so this overlay is Android/iOS-only by construction.
        if (appLock.locked.value) AppLockGate(appLock)
        else if (appLock.covered.value) AppLockCover()
      }
    }
}

/**
 * The Secure Approval sheet for the focused [ask], wired to the repository's verdict funnel. Kept apart from
 * [App] only so a test can drive the real wiring (verdict frames, standing rules) without the whole shell.
 */
@Composable
internal fun RepoSecureApprovalSheet(repo: PocketRepository, ask: PermissionAsk) {
    // route adapter: the repository is read HERE and collapsed into one immutable value, so the
    // Secure Approval renderer stays a pure function of what the daemon actually said
    val approvalUi = dev.ccpocket.app.ui.approval.approvalUi(
        ask = ask,
        workdir = repo.workdir.value,
        risk = repo.riskDetailFor(ask), // M3: the FULL event (level + reason + codes + assessed)
        queueProgress = repo.askQueueProgress.value, // "n of m" while a burst is queued (design M1)
        timedOutSignal = repo.askTimedOut(ask), // issue #100 (composite-matched, P1-3)
    )
    // every verdict names the ask THIS sheet was composed with: in a burst the next card appears
    // in the same place, and a second tap must not approve a command nobody read (audit H1)
    dev.ccpocket.app.ui.approval.SecureApprovalSheet(
        approvalUi,
        onDeny = { repo.resolve(Decision.DENY, ask = ask) },
        onAllowOnce = { repo.resolve(Decision.ALLOW, ask = ask) },
        onAllowTask = { repo.resolve(Decision.ALLOW, grantScope = "task", ask = ask) },
        // legacy "Always allow" and the V2 session scope are the same effect: remember for old
        // daemons, the M2 session grant for new ones
        onAllowSession = { repo.resolve(Decision.ALLOW, remember = true, grantScope = "session", ask = ask) },
        onAlwaysAllow = { repo.resolve(Decision.ALLOW, remember = true, grantScope = "session", ask = ask) },
        onRetrySafer = { constraints -> repo.resolve(Decision.DENY, retrySafer = true, constraints = constraints, ask = ask) },
        onDismiss = { repo.dismissAsk(ask) },
    )
}

/**
 * The pre-edge-to-edge bottom for full-screen routes that own no docked chrome.
 *
 * The app root reserves only the TOP + HORIZONTAL system bars (see the root Column), so the
 * nav-bar/home-indicator band is handed to whichever surface is bottom-most:
 *  - screens with docked chrome (Projects/Sessions' [QuotaStrip] + new-session dock, Chat's composer
 *    bars) extend that chrome's background and tap area into the band and keep content above it;
 *  - every other full-screen route mounts inside THIS wrapper, which simply reserves the band on base —
 *    exactly what the old whole-tree systemBars padding gave it.
 * Wrapping a MOUNT covers the route's entire subtree: early-return sub-screens compose in the same
 * parent context. Nesting is safe — inset padding is consumption-aware, so a wrapped screen that later
 * grows its own inset handling will not double-pad. [PocketSheet] carries its own navigationBars
 * padding and needs neither.
 */
@Composable
private fun NavBarPadded(content: @Composable BoxScope.() -> Unit) {
    // base under the reserved band: overlay routes (fleet/inbox/review) sit ABOVE screens whose docked
    // chrome now reaches the physical edge — without the fill, that chrome would peek through the band
    Box(
        Modifier.fillMaxSize().background(Tok.base).windowInsetsPadding(WindowInsets.navigationBars),
        content = content,
    )
}

/** Slim status strip above the content — reconnecting (danger-red) or computer-offline (amber). */
@Composable
private fun StatusBanner(color: Color, text: String) {
    Row(
        Modifier.fillMaxWidth().background(color.copy(alpha = 0.14f)).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** PREVIEW: a brief "connecting → end-to-end encrypted" opener shown when entering the demo (scene 1). */
@Composable
private fun DemoConnectScreen(onDone: () -> Unit) {
    var secured by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1500); secured = true
        delay(2200); onDone()
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("V77 Remote", color = Tok.tx, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(44.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Icon(Icons.Rounded.Smartphone, null, tint = Tok.tx2, modifier = Modifier.size(40.dp))
            Icon(
                if (secured) Icons.Rounded.Lock else Icons.Rounded.MoreHoriz, null,
                tint = if (secured) Tok.ok else Tok.muted, modifier = Modifier.size(if (secured) 24.dp else 28.dp),
            )
            Icon(Icons.Rounded.Computer, null, tint = Tok.tx2, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(44.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PulseDot(if (secured) Tok.ok else Tok.warn, size = 8.dp)
            Text(
                stringResource(if (secured) Res.string.preview_encrypted else Res.string.preview_connecting),
                color = if (secured) Tok.ok else Tok.tx2,
                fontSize = 15.sp, fontWeight = if (secured) FontWeight.SemiBold else FontWeight.Normal,
                style = tightCenter(15.sp),
            )
        }
    }
}

/**
 * Gates the content screens on the honest connection [ConnPhase]. Replaces "blank screen on any failure"
 * with explicit, actionable states; self-heals (auto-retry) and only escalates to a full screen once a
 * failure persists. Reconnecting/Ready just show the content (the slim banner rides above it).
 */
@Composable
private fun ConnectionGate(
    repo: PocketRepository,
    onOpenComputers: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val recovery = connRecovery(repo.phase.value)
    when (repo.phase.value) {
        ConnPhase.PairingInvalid -> RecoverySurface(repo, recovery)
        ConnPhase.ComputerOffline -> {
            if (repo.convoId.value != null) {
                StatusBanner(Tok.warn, stringResource(Res.string.conn_computer_offline_banner))
            }
            content()
        }
        ConnPhase.RelayUnreachable,
        ConnPhase.Connecting,
        ConnPhase.Reconnecting,
        ConnPhase.Ready -> content()
    }
}

/** A failing phase lands on Computers: its own recovery region, with the paired list flat underneath —
 *  so switching machines reads as an ordinary choice rather than a second alarm (Entry Flow frames 09-11). */
@Composable
private fun RecoverySurface(repo: PocketRepository, recovery: dev.ccpocket.app.ui.entry.ConnRecoveryUi) {
    NavBarPadded {
        ComputersSurface(
            repo, recovery = recovery,
            onSwitch = { repo.switchDaemon(it) },
            onAdd = { repo.beginAddDevice() },
        )
    }
}

/** Disconnected, with at least one bound computer: the device picker. Tap one to connect, or add another. */
@Composable
private fun ConnectScreen(repo: PocketRepository) = ComputersSurface(
    repo,
    onSwitch = { repo.switchDaemon(it) },
    onAdd = { repo.beginAddDevice() },
)

/** The two bottom clearances [DirectoryScreen]'s overlays sit on — see [bottomLifts]. */
internal data class BottomLifts(val scrim: Dp, val controls: Dp)

/**
 * Where the project list's two bottom overlays stop, given the docked [QuotaStrip]'s measured height and
 * the nav-bar/home-indicator inset. They are NOT the same number, and issue #339 is what happens when
 * they are.
 *
 * The FAB stack is a CONTROL: it may never sit under the home indicator, so it clears whichever band is
 * taller — the strip's when there is a snapshot, the bare inset when there is not (that clearance was the
 * root's whole-tree systemBars padding before the bottom went edge-to-edge).
 *
 * The scrim is a FADE INTO whatever owns the bottom edge, so it must REACH that owner: the strip's top
 * when one is docked, the physical edge when the strip is absent. Lifting it by the bare inset in the
 * strip-less state left its opaque end hanging a home-indicator's height above the edge — a hard-edged
 * empty black band with list rows still scrolling visibly underneath it, which is exactly the "empty
 * black bar where the allowance strip should be" of #339. A strip that IS docked always measures at
 * least its own inset (the inset lives inside its 48dp minimum), so with a snapshot in hand both lifts
 * are the strip's height and nothing about the docked form moves.
 */
internal fun bottomLifts(stripHeight: Dp, navInset: Dp) =
    BottomLifts(scrim = stripHeight, controls = maxOf(stripHeight, navInset))

/** "/" autocomplete: the query while the user is still typing the command word (no space yet), else null. */
internal fun slashQueryOf(input: String): String? =
    input.takeIf { it.startsWith("/") && ' ' !in it && '\n' !in it }?.drop(1)

/** What picking a command puts in the composer. Trailing space always: it closes the menu
 *  ([slashQueryOf] bails on a space) and leaves the cursor ready for arguments; send trims it off
 *  a bare command. Shared by the mobile composer and desktop ChatPane. */
internal fun SlashCommand.completion(): String = "/$name "

/** Matching commands for [query], prefix matches first — shared by the mobile composer and desktop ChatPane. */
internal fun slashSuggestions(query: String?, commands: List<SlashCommand>): List<SlashCommand> =
    if (query == null) emptyList()
    else commands.filter { it.name.contains(query, ignoreCase = true) }
        .sortedBy { !it.name.startsWith(query, ignoreCase = true) }

/** Glued-to-newest tracker for a transcript list: a user scroll away unpins, scrolling back to the very
 *  bottom re-pins. Shared by the mobile ChatScreen and desktop ChatPane — the unpin heuristic is subtle
 *  and has been tuned before; keep it in one place.
 *
 *  [userGesturesOnly] (touch platforms): only a real drag (and its fling tail) may change the pin.
 *  Programmatic follows — the ime-follow and stream-follow snaps — briefly sample as "scrolling & not
 *  at bottom" while the keyboard resizes the viewport, which used to permanently unpin after the first
 *  keyboard open. Desktop passes false: mouse-wheel scrolls emit no DragInteraction, and with no ime
 *  there is no corrupting resize in the first place. */
@Composable
internal fun rememberBottomPinned(
    listState: LazyListState,
    vararg resetKeys: Any?,
    userGesturesOnly: Boolean = true,
): MutableState<Boolean> {
    // ONE instance for the life of the screen, RESET BY VALUE per key — never re-minted. Keying the
    // remember itself handed every effect that had already captured the old instance a dead object: it
    // kept reading (and writing) a state nothing rendered from. That is what broke switching between
    // sessions (issue #165) — the transcript arrives via clear()+addAll(), which clamps the list back to
    // index 0, and the follow-the-stream effect that should have re-landed it was consulting the previous
    // conversation's pin. Entering a chat from the session list never hit it: that path remounts, so
    // there was only ever one instance.
    val pinned = remember { mutableStateOf(true) }
    LaunchedEffect(*resetKeys) { pinned.value = true }
    LaunchedEffect(listState, userGesturesOnly) {
        var userDriven = !userGesturesOnly
        if (userGesturesOnly) launch {
            listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) userDriven = true }
        }
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canFwd) ->
                if (scrolling && userDriven) pinned.value = !canFwd
                if (!scrolling && userGesturesOnly) userDriven = false // gesture + fling fully settled
            }
    }
    return pinned
}

/**
 * Scroll the transcript to its true end.
 *
 * Deliberately targets the last LIST item rather than `messages.lastIndex`: the chat list is not just the
 * messages. A paginated session puts an "earlier messages" loader at index 0, and a live turn appends
 * status rows (working / queued / no-response) after the last message — so the message index is short by
 * however many of those exist right now, and aiming at it parks the view a whole message above the end.
 * With a tall final message (a Bash block, a long reply) that reads as "it didn't scroll down" — which is
 * exactly how switching into a session with history looked (issue #165).
 *
 * The huge scrollOffset then lands at the bottom even when that last item is taller than the viewport.
 */
private suspend fun LazyListState.scrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last >= 0) scrollToItem(last, Int.MAX_VALUE)
}

/** Leaf recomposition scope for the keyboard-follow: reads the ime inset in composition (required on
 *  iOS) so the per-frame invalidation during the keyboard animation stays inside this empty leaf
 *  instead of re-executing the whole ChatScreen. ONE collector scrolls (no restart per frame). */
@Composable
private fun ImeFollower(listState: LazyListState, repo: PocketRepository, pinned: () -> Boolean) {
    val imeBottom = rememberUpdatedState(WindowInsets.ime.getBottom(LocalDensity.current))
    LaunchedEffect(listState) {
        snapshotFlow { imeBottom.value }.collect { bottom ->
            if (pinned() && bottom > 0 && repo.messages.isNotEmpty()) listState.scrollToEnd()
        }
    }
}

/** Long-press a project → pin it to the top, or unpin it. Small sheet, mirrors the app's other actions. */
internal fun projectActionAgents(e: DirectoryEntry): List<AgentKind> {
    val active = e.activeSessions.map { it.agent }.distinct()
    return (if (active.isNotEmpty()) active else e.sessionAgents)
        .distinct()
        .sortedBy { it.ordinal }
}

/** The terracotta "history" pill shown on a dir/folder/leaf that has Claude history. (internal: the
 *  #152 DirectoryPicker stamps the same pill on browsed folders that are already projects.) */
@Composable
internal fun HistoryBadge(onClick: (() -> Unit)? = null) {
    val base = Modifier.clip(RoundedCornerShape(999.dp)).background(Tok.accent.copy(alpha = 0.14f))
    Text(
        stringResource(Res.string.history_badge), color = Tok.accent, fontSize = 10.5.sp, style = tightCenter(10.5.sp),
        modifier = (if (onClick != null) base.clickable(onClick = onClick) else base).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Path breadcrumb shown when drilled into a subfolder: back ‹ + tappable mono segments (current bolded).
 *  (internal: the #152 DirectoryPicker renders the same crumb over its home-anchored browse.) */
@Composable
internal fun Breadcrumb(segs: List<String>, onUp: () -> Unit, onSegment: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("‹", color = Tok.tx2, fontSize = 18.sp, style = tightCenter(18.sp), modifier = Modifier.clickable(onClick = onUp).padding(end = 2.dp))
        segs.forEachIndexed { i, s ->
            val last = i == segs.lastIndex
            Text(
                s, color = if (last) Tok.tx else Tok.tx2, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                style = tightCenter(12.sp),
                modifier = Modifier.clickable(enabled = !last) { onSegment(i) },
            )
            if (!last) Text("›", color = Tok.muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, style = tightCenter(12.sp))
        }
    }
}

/** Removable filter chip pinned atop the Sessions list whenever the agent filter hides something (#31/#248). */
@Composable
private fun AgentFilterChip(filter: Set<AgentKind>, onClear: () -> Unit) {
    val shown = remember(filter) { AgentKind.entries.filter { it in filter } }
    // one agent keeps its own identity color; a multi-agent selection has no single owner, so it reads in
    // the neutral secondary ink rather than borrowing (and mislabeling) one member's color
    val color = shown.singleOrNull()?.let(::agentColor) ?: Tok.tx2
    val label = remember(shown) { shown.joinToString(" · ") { agentName(it) } }
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClear).padding(start = 11.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color))
        Spacer(Modifier.width(7.dp))
        Text(label, color = color, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tightCenter(12.5.sp), modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(6.dp))
        Text("✕", color = color, fontSize = 12.sp, style = tightCenter(12.sp))
    }
}

/** A session with no stamped backend is a Claude one (the field postdates Claude-only builds), so the
 *  Claude arm of the filter must own the nulls — same rule as before, now expressed against a set. */
internal fun filterSessionsByAgent(sessions: List<SessionSummary>, filter: Set<AgentKind>): List<SessionSummary> =
    if (agentFilterIsAll(filter)) sessions
    else sessions.filter { (it.agent ?: AgentKind.CLAUDE) in filter }

@OptIn(ExperimentalMaterial3Api::class) // PullToRefreshBox
@Composable
internal fun SessionsScreen(repo: PocketRepository, onOpenInbox: () -> Unit = {}) { // internal: driven end-to-end by MobileNewSessionUiTest (demo mode)
    val dir = repo.sessionsDir.value ?: return
    var pickMode by remember { mutableStateOf(false) }
    // an open is in flight (the screen only switches once the daemon answers with the live convo).
    // Repo-owned so every entry point is guarded: entries disable — a double-tap can't open two fresh
    // sessions — and the repo clears it on SessionLive/PocketError (8s safety net).
    val starting = repo.opening.value
    var showHelp by remember { mutableStateOf(false) }
    if (showHelp) {
        NavBarPadded { HelpCenterScreen(HelpEntryPoint.SESSIONS, onBack = { showHelp = false }) }
        return
    }
    var showSettings by remember { mutableStateOf(false) }
    if (showSettings) { NavBarPadded { SettingsScreen(repo, onBack = { showSettings = false }) }; return } // full-screen, replaces this screen
    // the cross-project archive (issue #202) — a full-screen route like Help/Settings. It hangs off THIS
    // screen because archiveSupported arrives on the Sessions frame, so the capability is already known
    // here; there is no gating-order problem to solve.
    var showArchived by remember { mutableStateOf(false) }
    if (showArchived) { NavBarPadded { ArchivedSessionsScreen(repo, onBack = { showArchived = false }) }; return }
    // #360 stage 2: "Import from local history…" for THIS project (explicit [dir]). Offered only on a computer that
    // advertised the managed list; a successful import comes back here and scrolls to the session — nothing is sent.
    var showImport by remember { mutableStateOf(false) }
    var locateId by remember(dir) { mutableStateOf<String?>(null) }
    // #360: a tapped managed row whose original record is gone — explained (and removable), never opened
    // keyed by computer too: a notice raised on one computer must not survive a switch to another's list of the same path
    var unavailableTarget by remember(dir, repo.paired.value?.accountId) { mutableStateOf<SessionSummary?>(null) }
    if (showImport) {
        dev.ccpocket.app.SystemBackHandler(enabled = true) { showImport = false }
        NavBarPadded {
            dev.ccpocket.app.ui.session.ManagedImportRoute(
                repo, dir,
                onLocate = { locateId = it.key.nativeId; showImport = false },
                onClose = { showImport = false },
            )
        }
        return
    }
    var showQuota by remember { mutableStateOf(false) } // the allowance pill's detail sheet
    // Session groups (issue #119). Membership + the group list are daemon-owned; these hold only the
    // transient UI: which manage-sheet/dialog is open, and (client-only) which sections are collapsed —
    // kept per group id and reset per project (keyed on [dir]), so folding a group doesn't leak across projects.
    var showNewGroup by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SessionGroup?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionGroup?>(null) }
    var manageTarget by remember { mutableStateOf<SessionGroup?>(null) }
    var moveTarget by remember { mutableStateOf<SessionSummary?>(null) }
    val collapsed = remember(dir) { mutableStateMapOf<String, Boolean>() }
    // #282: the "rewound sessions" bucket, collapsed by default and per project like every other fold.
    // Its default is the whole point of the group — a rewind must leave the visible list the size it was.
    var rewoundOpen by remember(dir) { mutableStateOf(false) }
    val approvalCount = repo.fleetAttention().size
    val approvalsRefreshing = repo.fleetMachines().any { it.pending > 0 && it.status != MachineStatus.ONLINE }
    // Mobile UI 2.0: the state a row may claim is decided once, by the pure mapper, from real facts only —
    // a fleet attention row's own sessionId/workdir plus its real ask's isQuestion. Sessions and Chat read
    // the same ladder, which is what keeps them from naming one session two different things in one frame.
    val attention = repo.fleetAttention().map { e ->
        SessionAttention(e.sessionId, e.workdir, isQuestion = repo.attentionAsk(e)?.isQuestion == true)
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // quiet utility row: everything stays reachable at 48dp, nothing competes with the title below
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackTarget({ repo.backToDirectories() })
                Spacer(Modifier.weight(1f))
                if (repo.archiveSupported.value) {
                    IconButton({ showArchived = true }, modifier = Modifier.size(Metric.touch)) {
                        Icon(Icons.Outlined.Inventory2, stringResource(Res.string.archive_title), tint = Tok.tx2, modifier = Modifier.size(20.dp))
                    }
                }
                if (repo.managedImportAvailable()) { // #360: only on a computer that advertised the managed list
                    IconButton({ showImport = true }, modifier = Modifier.size(Metric.touch)) {
                        Icon(Icons.Outlined.History, stringResource(Res.string.managed_sessions_import_entry), tint = Tok.tx2, modifier = Modifier.size(20.dp))
                    }
                }
                IconButton({ showHelp = true }, modifier = Modifier.size(Metric.touch)) {
                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, stringResource(Res.string.support_title), tint = Tok.tx2, modifier = Modifier.size(20.dp))
                }
                SettingsIconButton(repo, size = Metric.touch) { showSettings = true }
            }
            SessionsContextHeader(
                machine = repo.paired.value?.displayName(),
                conn = when (repo.phase.value) {
                    ConnPhase.Ready -> ConnBadge.ONLINE
                    ConnPhase.Connecting, ConnPhase.Reconnecting -> ConnBadge.CONNECTING
                    else -> ConnBadge.OFFLINE
                },
                workdir = dir,
                modifier = Modifier.padding(top = 4.dp),
            )
            val af = repo.agentFilter.value
            val allForDir = filterSessionsByAgent(repo.sessions, af)
            // #282: a rewound original is folded out of the default list BEFORE the Active/Recent split,
            // not inside one of them — the session it was replaced by can land in either half, and the
            // "a rewind never grows the list" rule has to hold across both.
            val lineage = splitRewound(allForDir)
            val filtered = lineage.visible
            val split = splitSessions(
                sessionRows(
                    filtered,
                    attention,
                    repo.unseenSessions.value,
                    repo.currentlyWorkingSessionIds().takeIf { repo.directoriesLoaded.value },
                ),
            )
            // #202: the row menu is no longer gated on the project having groups — archive is available
            // regardless, so a project with no groups still long-presses.
            val grouped = repo.sessionGroups.isNotEmpty()
            val hasRowMenu = grouped || repo.archiveSupported.value
            // #360: after an import, bring its row on screen — unfold its group, lift an agent filter hiding it, then
            // page down until the list has laid it out. Waits (bounded) for the managed re-read to list it.
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(locateId) {
                val id = locateId ?: return@LaunchedEffect
                val row = kotlinx.coroutines.withTimeoutOrNull(5_000) {
                    snapshotFlow { repo.sessions.firstOrNull { it.sessionId == id } }.filterNotNull().first()
                }
                if (row != null) {
                    if (filterSessionsByAgent(listOf(row), repo.agentFilter.value).isEmpty()) repo.clearAgentFilter()
                    val key = row.managedRowKey()
                    // a rewound original lives in its own collapsed bucket, not a group: unfold that bucket instead
                    val rewound = splitRewound(filterSessionsByAgent(repo.sessions, repo.agentFilter.value)).rewound
                    if (rewound.any { it.managedRowKey() == key }) rewoundOpen = true
                    else collapsed.remove(row.group ?: UNGROUPED_KEY)
                    val targets = setOf(key, "act:$key", "rw:$key")
                    listState.scrollToItem(0)
                    for (step in 0 until 80) {
                        if (listState.layoutInfo.visibleItemsInfo.any { (it.key as? String) in targets }) break
                        if (!listState.canScrollForward) break
                        listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.8f)
                    }
                }
                locateId = null
            }
            Box(Modifier.weight(1f)) {
            PullToRefreshBox(isRefreshing = repo.sessionsRefreshing.value, onRefresh = { repo.refreshSessions() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = Metric.gutter),
                state = listState,
                contentPadding = PaddingValues(top = Metric.gapL, bottom = if (approvalCount > 0) 88.dp else Metric.gapL),
            ) {
                if (!agentFilterIsAll(af)) item { Box(Modifier.padding(bottom = Metric.gap)) { AgentFilterChip(af) { repo.clearAgentFilter() } } }
                // #360: while the managed list's first read is on its way, say so — never "no sessions" in the meantime
                // #360: the latest managed read failed — the list is the last accepted one (plus this app's own and running sessions)
                if (repo.managedListStale.value) item(key = "managed-stale") {
                    Text(
                        stringResource(Res.string.managed_sessions_list_stale), color = Tok.warn, fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = Metric.gap),
                    )
                }
                if (repo.managedListLoading.value) item(key = "managed-loading") {
                    Text(
                        stringResource(Res.string.managed_sessions_list_loading), color = Tok.muted, fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = Metric.gap),
                    )
                }
                if (filtered.isEmpty() && !repo.managedListLoading.value) item { SessionsEmptyState() }
                // ── Active: everything that is not finished, flat. Group HEADERS are deliberately absent
                // here (a session that needs a decision is not filed away first), but each row keeps its
                // group membership — the long-press move/archive sheet is unchanged.
                if (split.active.isNotEmpty()) {
                    item(key = "hdr:active") { SessionSectionLabel(stringResource(Res.string.ses_active), Modifier.padding(bottom = 10.dp)) }
                    items(split.active, key = { "act:" + it.session.managedRowKey() }) { row ->
                        Column {
                            Hairline()
                            SessionListRow(
                                row,
                                onOpen = {
                                    // #360: a member whose original record is gone has nothing to resume — explain, don't open
                                    if (repo.isManagedMissing(row.session)) unavailableTarget = row.session
                                    else repo.openSession(dir, row.session.sessionId, title = row.session.title, agent = row.session.agent ?: AgentKind.CLAUDE)
                                },
                                onLongPress = if (hasRowMenu) ({ moveTarget = row.session }) else null,
                                caption = managedCaptionOf(row.session, allForDir, repo.managedMissing.value, repo.managedAmbiguous.value),
                            )
                        }
                    }
                }
                // ── Recent: the organisation half. Groups keep their headers here, including empty ones,
                // so a freshly created group stays visible and manageable (issue #119).
                // The "+ New group" affordance rides the section header's trailing edge — shown whenever the
                // daemon is group-aware (groupsSupported), including zero groups yet so the FIRST group stays
                // creatable, but hidden on an older daemon that omits groups entirely
                // (sessionSections then returns one flat section). Inline rather than a full-width row of its
                // own: a bootstrap affordance must stay discoverable without owning a whole list line.
                if (split.recent.isNotEmpty() || repo.groupsSupported.value) {
                    item(key = "hdr:recent") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = if (split.active.isEmpty()) 0.dp else 14.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SessionSectionLabel(stringResource(Res.string.ses_recent))
                            Spacer(Modifier.weight(1f))
                            if (repo.groupsSupported.value) NewGroupRow { showNewGroup = true }
                        }
                    }
                }
                for (section in sessionSections(split.recent.map { it.session }, repo.sessionGroups)) {
                    val g = section.group
                    val key = g?.id ?: UNGROUPED_KEY
                    val isCollapsed = collapsed[key] == true
                    if (grouped) {
                        item(key = "grp:$key") {
                            GroupHeader(
                                name = g?.name ?: stringResource(Res.string.group_ungrouped),
                                // rows filed HERE, not the group's whole membership: this header is a
                                // collapse control, so its number has to match what folding it hides —
                                // a member currently in Active is listed above, under its own state
                                count = section.sessions.size,
                                collapsed = isCollapsed,
                                onToggle = { collapsed[key] = !isCollapsed },
                                onManage = g?.let { { manageTarget = it } }, // ungrouped bucket: nothing to manage
                            )
                        }
                    }
                    if (!isCollapsed) {
                        items(section.sessions, key = { it.managedRowKey() }) { s ->
                            Column {
                                Hairline()
                                SessionListRow(
                                    SessionRowUi(s, SurfaceState.COMPLETE), // by construction: this half IS the settled one
                                    onOpen = { if (repo.isManagedMissing(s)) unavailableTarget = s else repo.openSession(dir, s.sessionId, title = s.title, agent = s.agent ?: AgentKind.CLAUDE) },
                                    onLongPress = if (hasRowMenu) ({ moveTarget = s }) else null,
                                    caption = managedCaptionOf(s, allForDir, repo.managedMissing.value, repo.managedAmbiguous.value),
                                )
                            }
                        }
                    }
                }
                // ── Rewound sessions (issue #282, design frame D): the originals a rewind replaced.
                // Last, collapsed by default, and counted in the header — the list did not get longer,
                // the superseded rows just moved somewhere they can still be found.
                if (lineage.rewound.isNotEmpty()) {
                    item(key = "grp:rewound") {
                        val open = rewoundOpen
                        Row(
                            Modifier.fillMaxWidth().padding(top = Metric.gapS).clip(RoundedCornerShape(8.dp))
                                .clickable { rewoundOpen = !open }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (open) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight,
                                null, tint = Tok.muted, modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(Res.string.rewind_group_rewound, lineage.rewound.size),
                                color = Tok.tx2, fontSize = 13.sp, style = tightCenter(13.sp),
                            )
                        }
                    }
                    if (rewoundOpen) {
                        items(lineage.rewound, key = { "rw:" + it.managedRowKey() }) { s ->
                            Column {
                                Hairline()
                                // the quiet D2 row, not a full SessionListRow: no state mark colour, no
                                // preview, no meta line — just the title and where it went. A folded row
                                // with no forward pointer is just a session that vanished.
                                RewoundSessionRow(
                                    s,
                                    successorTitle = rewoundSuccessorTitle(s, allForDir),
                                    onOpen = { if (repo.isManagedMissing(s)) unavailableTarget = s else repo.openSession(dir, s.sessionId, title = s.title, agent = s.agent ?: AgentKind.CLAUDE) },
                                    onLongPress = if (hasRowMenu) ({ moveTarget = s }) else null,
                                )
                            }
                        }
                    }
                }
            }
            }
            ApprovalQueueFab(
                count = approvalCount,
                refreshing = approvalsRefreshing,
                onClick = onOpenInbox,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp),
            )
            // #202: the archive receipt. The row it refers to has already vanished from this list, so the
            // toast is the only thing that says where it went — and its action is the reverse verb, not Undo.
            ArchiveToastBar(repo, Modifier.align(Alignment.BottomCenter).padding(bottom = if (approvalCount > 0) 88.dp else 12.dp))
            // #360: a tapped managed row whose original record is gone — why it didn't open, and the one verb that helps
            unavailableTarget?.let { gone ->
                // removal is two steps (what it does / doesn't do, then confirm) and reports a refusal instead of vanishing
                var noticeUi by remember(gone.managedRowKey()) { mutableStateOf(dev.ccpocket.app.ui.session.UnavailableNoticeUi(gone.title)) }
                dev.ccpocket.app.ui.session.UnavailableNoticeCard(
                    noticeUi,
                    onAskRemove = { noticeUi = noticeUi.copy(confirming = true, error = null) },
                    onConfirmRemove = {
                        noticeUi = noticeUi.copy(busy = true, confirming = false, error = null)
                        repo.removeManagedMember(dir, gone.agent ?: AgentKind.CLAUDE, gone.sessionId) { result ->
                            when (result) {
                                dev.ccpocket.app.ui.session.RemoveResult.Removed -> unavailableTarget = null
                                is dev.ccpocket.app.ui.session.RemoveResult.Failure -> noticeUi = noticeUi.copy(busy = false, error = result.error)
                            }
                        }
                    },
                    onCancel = { unavailableTarget = null },
                    onDismiss = { unavailableTarget = null },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(start = 14.dp, end = 14.dp, bottom = if (approvalCount > 0) 88.dp else 12.dp),
                )
            }
            }
            // Direction B's docked strip, ABOVE the new-session dock rather than under it. The handoff's
            // Sessions frame has no dock and puts the strip on the bare bottom edge; this screen does have
            // one, and the board's own rule for that case is that the strip merges with the bottom bar
            // instead of stacking below it — two docked bands fighting for the same edge is exactly what
            // that note forbids. Zero height when there is no snapshot.
            // The dock below is the true bottom band and takes the nav-bar/home-indicator inset itself;
            // this consume-only mark (no padding of its own) is what stops the strip from ALSO padding a
            // full inset — siblings don't see each other's inset handling, consumption for descendants
            // is the only way to say "someone below you owns the edge".
            Box(Modifier.fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) {
                QuotaStrip(repo) { showQuota = true }
            }
            // one tap starts right away with the persisted defaults (openSession's own fallbacks); the
            // trailing chip shows those defaults and opens the full agent+mode picker instead
            NewSessionDock(starting = starting, onStart = { repo.openSession(dir) }) {
                SessionDefaultsChip(repo.sessionDefaultAgent, repo.defaultMode.value, enabled = !starting) { pickMode = true }
            }
        }
        if (showQuota) QuotaSheet(repo) { showQuota = false }
        if (pickMode) {
            // the sheet's catalog is for the project being created in — never the still-open session's directory
            LaunchedEffect(dir) { repo.fetchModels(AgentKind.CLAUDE, targetWorkdir = dir) }
            StartSessionModeSheet(
                workdir = dir,
                selected = repo.defaultMode.value,
                selectedNativeMode = repo.defaultPermissionMode.value,
                agent = repo.sessionDefaultAgent,
                computer = repo.paired.value?.displayName(),
                autoAvailable = repo.supportsPermissionMode(dev.ccpocket.protocol.CLAUDE_PERMISSION_MODE_AUTO),
                availableAgents = repo.availableAgents,
                modelsFor = { a -> repo.newSessionModelChoices(a) },
                defaultModelFor = { a -> repo.defaultModelFor(a) },
                modelsNoteFor = { a -> codexCatalogNote(a, repo.modelListFor(a)) },
                modelsStatusFor = { a -> codexCatalogStatus(a, repo.modelListFor(a), repo.agentModelsRefreshing[a] == true, repo.isModelListPreview(a)) },
                onRefreshModels = { a -> repo.refreshModels(a, targetWorkdir = dir) },
                modePresetsFor = { a -> repo.modePresetsFor(a) },
                fullAccessConfirmed = repo.fullAccessConfirmed.value,
                onFullAccessConfirmed = repo::acknowledgeFullAccess,
                onAgentPicked = { a -> repo.fetchModels(a, targetWorkdir = dir) },
                onPick = { m, a, native, model, preset ->
                    pickMode = false
                    repo.setDefaultAgent(a)
                    repo.openSession(
                        dir, startMode = m, agent = a, startPermissionMode = native,
                        startModel = model, startAgentPreset = preset,
                    )
                },
                onDismiss = { pickMode = false },
            )
        }
        // issue #119 group management — the daemon re-pushes the Sessions frame after every mutation, so the
        // list/headers refresh themselves (no optimistic edit here).
        if (showNewGroup) NewGroupDialog(onConfirm = { repo.createGroup(it) }, onDismiss = { showNewGroup = false })
        manageTarget?.let { g ->
            GroupActionsSheet(
                group = g,
                onRename = { renameTarget = g },
                onDelete = { deleteTarget = g },
                onDismiss = { manageTarget = null },
            )
        }
        renameTarget?.let { g ->
            RenameGroupDialog(group = g, onConfirm = { repo.renameGroup(g.id, it) }, onDismiss = { renameTarget = null })
        }
        deleteTarget?.let { g ->
            DeleteGroupConfirm(group = g, onConfirm = { repo.deleteGroup(g.id) }, onDismiss = { deleteTarget = null })
        }
        moveTarget?.let { s ->
            MoveSessionSheet(
                session = s,
                groups = repo.sessionGroups,
                onAssign = { repo.assignGroup(s.sessionId, it) },
                onArchive = if (repo.archiveSupported.value) ({
                    repo.setSessionArchived(
                        dir, s.sessionId, archived = true,
                        title = s.title, running = s.live || s.busy,
                    )
                }) else null,
                onDismiss = { moveTarget = null },
            )
        }
    }
}

@Composable
internal fun ChatScreen( // internal: rendered offscreen by ShowcaseRender (marketing frames), same precedent as SessionsScreen
    repo: PocketRepository,
    onOpenFleet: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    // injectable so a test can assert where the transcript actually PARKED — "is the last line on screen"
    // is not a usable proxy (a roomy test scene shows the whole transcript either way), and that blind
    // spot is how the switcher shipped opening mid-transcript twice (issue #165)
    listStateForTest: LazyListState? = null,
) {
    LaunchedEffect(repo) { repo.exposeFeature(dev.ccpocket.app.telemetry.ProductFeature.SESSION_VIEW) }
    LaunchedEffect(repo, repo.observing.value, repo.convoId.value) {
        if (!repo.observing.value && repo.convoId.value != null)
            repo.exposeFeature(dev.ccpocket.app.telemetry.ProductFeature.PROMPT_TASK)
    }

    // Restore the composer draft (keyed per conversation, workdir for a brand-new session). Re-inits on a
    // REAL switch only — keyed off composerEpoch, NOT draftKey (#29 semantics kept): the key chain flips in
    // place mid-typing (brand-new session materializing, forked resume corrected by SessionLive), and
    // re-reading the ≤400ms-stale draft then yanked the live text out from under the IME — on the iOS pinyin
    // keyboard that committed the space-segmented marked text as raw letters, "claude"→"c l a u d e" (#108,
    // #93's wild signature). The debounced saver below re-homes the text under the flipped key.
    // voice memo → tasks: nothing is collected (and the memo repository is never even created) while the
    // experimental switch is off
    val memoDispatch = if (repo.memoFeatureOn.value) {
        val memoState by repo.memo.state.collectAsState()
        memoState.dispatch?.takeIf { it.convoId != null && it.convoId == repo.convoId.value }
    } else null
    val memoSending = memoDispatch?.phase == dev.ccpocket.app.memo.MemoDispatchPhase.SENDING

    val draftKey = repo.composerKey()
    val composer = remember(repo.composerEpoch.value) { ComposerState(repo.draftFor(draftKey)) }
    val input = composer.text // reads track the field; writes go through composer's explicit methods
    // voice input v2: whether a dictation may be sent is asked of THIS composer as it stands — its live text and
    // whether an IME composition is open — never of the 400 ms-debounced draft (review §10 item 7). Registered while
    // the chat is composed (its full-screen children keep the composer, so they keep the probe); without one no
    // capture is ever eligible.
    DisposableEffect(repo, composer) {
        val probe: () -> ComposerProbe = { ComposerProbe(composer.text, composer.composing) }
        repo.composerProbe = probe
        onDispose { if (repo.composerProbe === probe) repo.composerProbe = null }
    }
    var viewer by remember { mutableStateOf<Pair<ChatImages, Int>?>(null) } // tapped images → full-screen
    var videoViewer by remember { mutableStateOf<dev.ccpocket.app.data.SentFile?>(null) } // tapped sent video → player (issue #98)
    var showSwitcher by remember { mutableStateOf(false) } // machine name in the connection bar → switch computer
    var showSessions by remember { mutableStateOf(false) } // stack chip → cross-project session switcher (issue #165)
    var showModeSheet by remember { mutableStateOf(false) }
    var showSessionInfo by remember { mutableStateOf(false) }
    var showQuickActions by remember { mutableStateOf(false) }
    // the long-pressed user turn whose rewind/fork menu is up (issue #282). Reset per conversation:
    // a menu left open across a session switch would act on a message that is no longer on screen.
    var rewindMenuFor by remember(repo.convoId.value) { mutableStateOf<ChatItem.User?>(null) }
    var showModelSheet by remember { mutableStateOf(false) } // composer model chip → the picker, one tap (issue #157)
    var showBgJobs by remember { mutableStateOf(false) }
    var showTerminal by remember { mutableStateOf(false) }
    var showChangedFiles by remember { mutableStateOf(false) }
    // the Git tab and the worktree surface (issues #280/#281) — per conversation, like the panel's own
    // state in the repo: leaving a chat must not reopen on another repository's status
    var showGit by remember(repo.convoId.value) { mutableStateOf(false) }
    var showWorktrees by remember(repo.convoId.value) { mutableStateOf(false) }
    var lastGitDiffPath by remember(repo.convoId.value) { mutableStateOf<String?>(null) }
    var showScheduleSheet by remember { mutableStateOf(false) } // send long-press → schedule send (issue #137)
    // ── new session from this chat: the header "+" (new-session-from-chat-v1) ──
    // The Fast Start sheet's project/agent picks are the Projects FAB's sticky choice (repo.newTaskDir/newTaskAgent).
    // This chat LENDS them its own conversation's project and agent while its sheet is up and keeps what it borrowed,
    // to hand back on a plain dismiss here — or, once a task sent from here is delivered, via followNewTaskFromChat.
    var showNewTask by remember { mutableStateOf(false) }
    var lentPicks by remember { mutableStateOf<NewTaskPicks?>(null) }
    var sentFromHere by remember { mutableStateOf(false) } // a task this "+" sent that hasn't settled yet
    val openNewTask = {
        repo.noteNewSessionEntry()
        if (lentPicks == null) lentPicks = NewTaskPicks(repo.newTaskDir.value, repo.newTaskAgent.value)
        repo.newTaskDir.value = repo.workdir.value
        repo.newTaskAgent.value = repo.sessionAgent.value ?: repo.sessionDefaultAgent
        showNewTask = true
    }
    val closeNewTask = {
        showNewTask = false
        // a send has handed the borrowed picks on: back on delivery, kept beside the held draft on a failure
        if (!sentFromHere) { lentPicks?.restore(repo); lentPicks = null }
    }
    // The task sent from here settled. Failed while this chat is still on screen (the open landed, the send was
    // refused): reopen the sheet with the draft and the picks as sent — the Projects FAB's rule (#260). A failed OPEN
    // takes the chat away with the hold, and the draft and picks wait in the repository for the next sheet instead.
    LaunchedEffect(sentFromHere, repo.newTaskError.value, repo.newTaskStarting.value) {
        if (!sentFromHere || repo.newTaskStarting.value) return@LaunchedEffect
        sentFromHere = false
        if (repo.newTaskError.value != null) showNewTask = true else lentPicks = null
    }
    var showHelp by remember { mutableStateOf(false) }
    if (showHelp) {
        NavBarPadded {
            HelpCenterScreen(
                entryPoint = HelpEntryPoint.CHAT,
                onBack = { showHelp = false },
                onOpenChanges = {
                    showHelp = false
                    repo.fetchChangedFiles()
                    showChangedFiles = true
                },
                supportContext = SupportContext(
                    screen = "chat",
                    platform = supportPlatformLabel(),
                    appVersion = APP_VERSION,
                    agent = (repo.sessionAgent.value ?: AgentKind.CLAUDE).name.lowercase(),
                    model = repo.model.value?.take(96),
                    state = when {
                        !repo.connected.value -> "disconnected"
                        repo.streaming.value -> "generating"
                        repo.observing.value -> "observing"
                        else -> "idle"
                    },
                    controls = listOf("composer", "quick_actions", "changed_files", "terminal", "model_picker"),
                ),
            )
        }
        return
    }
    if (showTerminal) { NavBarPadded { TerminalScreen(repo) { showTerminal = false } }; return } // full-screen, replaces chat (issue #3)
    // ── Git tab (#280) / worktrees (#281): full-screen, same early-return shape as the terminal.
    // Order matters — the worktree surface is raised FROM the panel, and the diff screen from the
    // list, so the innermost destination is tested first and Back unwinds one level at a time.
    if (showWorktrees) {
        NavBarPadded {
            dev.ccpocket.app.ui.git.WorktreesScreen(
                repo,
                // "Open session here" is the ordinary OpenSession at that cwd — leave the git surfaces
                // first so the new session lands in the chat rather than behind two overlays
                onOpenSessionHere = { path -> showWorktrees = false; showGit = false; repo.openSession(path) },
                onBack = { showWorktrees = false },
            )
        }
        return
    }
    if (repo.gitDiffPath.value != null) {
        // the last path opened from the panel, so its Diff tab has somewhere to return to (the diff
        // screen replaces the panel, taking the panel's own remembered state with it)
        lastGitDiffPath = repo.gitDiffPath.value
        NavBarPadded {
            dev.ccpocket.app.ui.git.GitDiffScreen(
                repo,
                onBack = { repo.closeGitDiff() },
                onOpenFiles = { repo.closeGitDiff(); showGit = false; repo.fetchChangedFiles(); showChangedFiles = true },
                onOpenTerminal = { repo.closeGitDiff(); showGit = false; showTerminal = true },
            )
        }
        return
    }
    if (showGit) {
        NavBarPadded {
            dev.ccpocket.app.ui.git.GitPanelScreen(
                repo,
                onBack = { showGit = false },
                onOpenFiles = { showGit = false; repo.fetchChangedFiles(); showChangedFiles = true },
                onOpenWorktrees = { showWorktrees = true },
                lastDiffPath = lastGitDiffPath,
            )
        }
        return
    }
    // a tapped document still on its way to the native preview keeps the current screen (DocumentOpener)
    if (repo.viewedFilePath.value != null && !repo.viewerDeferred.value) { // changed-file viewer (issue #36); back → the still-open files list, ✕ → chat (issue #53)
        NavBarPadded { FileViewerScreen(repo, onExit = if (showChangedFiles) ({ repo.closeFileViewer(); showChangedFiles = false }) else null) { repo.closeFileViewer() } }
        return
    }
    if (repo.viewedWorkflowRunId.value != null) { // workflow run view (issue #106): full-screen tree/journal over the chat
        NavBarPadded { WorkflowRunScreen(repo) { repo.closeWorkflow() } }
        return
    }
    // platform picker resizes/compresses on-device; the repo budgets the picked photos against the 256 KiB frame
    val launchPicker = rememberImageAttacher { added -> repo.attachImages(added) }
    val launchFilePicker = rememberFileAttacher { picked -> repo.attachFiles(picked) } // issue #90
    val launchVideoPicker = rememberVideoAttacher { picked -> repo.attachFiles(picked) } // issue #98 — same upload path, movie-filtered
    var attachSheet by remember { mutableStateOf(false) } // Photo/File/Video chooser anchored above the composer
    val listState = listStateForTest ?: rememberLazyListState()
    // stick to the bottom only while the user is there ("pinned"); scrolling up unpins and shows
    // the Jump-to-latest pill instead of yanking the viewport down on every streamed chunk.
    // Keyed on the conversation (as the desktop pane always was): the switcher (#165) made chat→chat
    // possible without remounting, so an un-keyed pinned carried the PREVIOUS session's "user scrolled
    // up" over to the next one — which then opened parked mid-transcript instead of at the latest.
    var pinned by rememberBottomPinned(listState, repo.convoId.value)
    // #380: the display projection over repo.messages (tool-process folding + source↔row mapping). Keyed on
    // the repository, not the conversation: a reconnect re-opens under a new convoId and must keep the row
    // identities (list keys → reading position) and the folds this screen opened; a replaced history is
    // detected by the projection's own generation instead.
    val toolProcess = rememberChatPresentationState(
        repo,
        source = { repo.messages },
        // finished tool steps always fold (the per-session switch was removed 2026-09-15 by user decision)
        collapse = { true },
        // a running turn's trailing steps are one live fold from the first step (Tool Process Live v1)
        live = { repo.streaming.value },
        liveOutcomes = { repo.toolOutcomesLive.value },
    )
    // the Jump-to-latest scroll must survive the pill leaving composition. The pill's onClick sets
    // pinned=true, and that same recomposition removes the `if (!pinned)` block below — a
    // rememberCoroutineScope declared INSIDE that block is cancelled the instant it's forgotten,
    // killing the launched animateScrollToItem before it can run (tap → pill vanishes, list never
    // reaches the bottom). Hoisting the scope to ChatScreen lets the animation complete.
    val jumpScope = rememberCoroutineScope()
    // keep the message list hidden until it's first parked at the bottom, so opening a session with
    // history doesn't flash the top then visibly scroll down. Resets per session (convoId); a short
    // grace reveals an empty/new session that has no history to position on.
    var landed by remember(repo.convoId.value) { mutableStateOf(false) }
    LaunchedEffect(repo.convoId.value) { delay(180); landed = true }
    // A conversation you switch INTO opens at its latest message (issue #165). Resetting `pinned` per
    // conversation is not enough on its own: the follow-the-stream effect below keys on the MESSAGE list,
    // so whether it re-runs late enough to observe the freshly reset pin is a race — and when it lost,
    // the session opened parked wherever the previous one had been scrolled to. This lands it outright,
    // keyed on the conversation and waiting for its transcript, so it cannot depend on that ordering.
    LaunchedEffect(repo.convoId.value) {
        if (repo.convoId.value == null) return@LaunchedEffect
        // wait for the transcript AND for the list to have measured it — the target below is read from
        // layout, so scrolling before the new content is laid out would aim at the previous session's
        snapshotFlow { repo.messages.size to listState.layoutInfo.totalItemsCount }.first { (m, t) -> m > 0 && t > 0 }
        listState.scrollToEnd()
        pinned = true // …and it follows the stream from here, as a freshly opened session always has
        landed = true
    }
    // a just-created session opens on an empty chat — focus the composer and raise the keyboard
    // right away instead of making the user tap the field first. openSession arms the flag only
    // for resumeId == null (never on resume/reattach/fleet-follow); consumed here exactly once.
    val composerFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(repo.convoId.value) {
        if (repo.convoId.value != null && repo.autoFocusComposer.value && !repo.observing.value) {
            repo.autoFocusComposer.value = false
            delay(250) // let the screen land (180ms grace above) before the IME animates in
            composerFocus.requestFocus()
            keyboard?.show()
        }
    }
    // Voice result review (issue #221): a finished transcript no longer auto-sends — it lands in the
    // composer for the user to confirm/fix first. Append it AFTER any existing draft (one space between
    // when the draft doesn't already end on whitespace), route through ComposerState.setText so the caret
    // lands at the end and a live IME composition is respected (#93/#118), then focus + raise the keyboard
    // for immediate edits. Consume the slot so the same phrase spoken twice still re-fires.
    // The text right after the append is what the reason line's "first edit" is measured against (below).
    var landedVoiceText by remember(composer) { mutableStateOf<String?>(null) }
    val pendingVoice = repo.pendingVoiceText.value
    LaunchedEffect(pendingVoice) {
        if (pendingVoice != null) {
            repo.pendingVoiceText.value = null
            val existing = composer.text
            val landed = appendVoiceTranscript(existing, pendingVoice)
            composer.setText(landed)
            landedVoiceText = landed
            runCatching { composerFocus.requestFocus() }
            keyboard?.show()
        }
    }
    // Voice input v2's reason line (why that dictation was not sent) stays until the user's first EDIT of what landed;
    // a send and leaving the chat clear it in the repository. The landing above is a programmatic append, not an edit:
    // while one is still on its way (or held behind an IME composition) nothing counts, and after it only a text that
    // differs from what it left behind does.
    val voiceReason = repo.voiceComposerReason.value
    LaunchedEffect(composer, voiceReason != null) {
        if (voiceReason == null) return@LaunchedEffect
        snapshotFlow { Triple(composer.text, landedVoiceText, repo.pendingVoiceText.value) }.collect { (text, landed, incoming) ->
            if (incoming == null && landed != null && composer.pending == null && text != landed) repo.clearVoiceComposerReason()
        }
    }
    // Page in older history when the reader is genuinely parked at the top of the loaded window — NOT
    // when the loader row merely composes. Every transcript lands via clear()+addAll(), which clamps the
    // list to index 0, so composition fired on each history frame; each page prepended rows and clamped
    // again, paging the entire session in while the view fought to stay at the bottom (issue #165).
    // "Parked at the top" means: at index 0, and either the reader scrolled away from the bottom to get
    // there, or the window is too short to scroll at all (where there is no other way to ask).
    //
    // Lean history (SLOW-LINK-RESILIENCE §6) made the second case real: the daemon may open a session with
    // only the newest rows that fit a byte budget, which can be less than a screenful. The old collector
    // watched the position alone, and a list that cannot scroll never changes position — it reported "at the
    // top" once, before the transcript had even arrived, and never again. So the decision now also reads what
    // it depends on ([wantsOlderHistory]), and is taken again after every page that lands: a window still too
    // short keeps paging until it fills the screen, runs out of history, or spends its budget ([ShortWindowPaging]).
    // Keyed on the window generation too: a full window that replaces this conversation's history (a reattach
    // after a reconnect, a long-absence delta) is a new window with a new budget.
    LaunchedEffect(repo.convoId.value, repo.historyWindowGen.value) {
        // the budget for pages fetched because the list cannot scroll — per window on screen
        val shortWindow = ShortWindowPaging()
        snapshotFlow {
            val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            if (atTop && !pinned) {
                // The READER scrolled up here. Exactly the old rule, and deliberately nothing more in the value:
                // rows streaming in or a page landing must not look like a new arrival at the top — the reader
                // asks again by scrolling, as before.
                HistoryPageAsk(wanted = landed && repo.historyHasMore.value, byReader = true, rows = 0, pageGen = 0)
            } else {
                val rows = toolProcess.presentation.rows.size
                val more = repo.historyHasMore.value
                HistoryPageAsk(
                    wanted = wantsOlderHistory(
                        parkedAtTop = atTop && pinned && !listState.canScrollForward, landed, more,
                        // the loader row is an item too while there is more above: not counting it would let the
                        // previous layout's item count pass for "the new rows are measured"
                        laidOutItems = listState.layoutInfo.totalItemsCount - (if (more) 1 else 0), rows = rows,
                    ),
                    byReader = false, rows = rows,
                    pageGen = repo.historyPrependGen.value, // a landed page is a new question even when the answer is unchanged
                )
            }
        }.collectLatest { ask ->
            if (!ask.wanted) return@collectLatest
            // a reader at the top gets their page; a list too short to scroll pages within its budget (tool
            // rows fold, so "until the screen is full" alone could walk the whole session in)
            val autoPages = if (repo.daemonLeanHistory.value) SHORT_WINDOW_AUTO_PAGES else SHORT_WINDOW_AUTO_PAGES_LEGACY
            if (!ask.byReader && !shortWindow.mayAsk(ask.pageGen, ask.rows, autoPages)) return@collectLatest
            // Asked again only for THIS page, while it has not landed and the list is still parked here:
            // collectLatest cancels the wait when anything above changes, and once a page lands the next one is
            // a new decision (a new value for a short window; a new scroll for a reader), never this loop's.
            val landedPages = repo.historyPrependGen.value
            while (repo.historyPrependGen.value == landedPages) {
                repo.loadOlderHistory()
                delay(HISTORY_PAGE_RETRY_MS)
            }
        }
    }
    // persist the composer draft per project (debounced) so leaving mid-message doesn't lose it. A write to this key's
    // draft made while the debounce waits is newer than the text it holds and wins — voice input v2 appends a
    // dictation to the draft of the conversation being left (the leave paths save this composer first, then the
    // repository appends) — so this stale save is skipped rather than overwriting it.
    LaunchedEffect(input, draftKey) {
        val stored = repo.draftFor(draftKey)
        delay(400)
        if (repo.draftFor(draftKey) == stored) repo.saveDraft(draftKey, input)
    }
    // a huge scrollOffset lands at the bottom even when the last message is taller than the viewport
    LaunchedEffect(repo.messages.size, repo.messages.lastOrNull(), repo.streaming.value) {
        if (pinned && repo.messages.isNotEmpty()) { listState.scrollToEnd(); landed = true }
    }
    // #380: folding changes the row count without touching messages — a reader at the end stays there.
    // Only for THAT case: a message-count change is the effect above's (and a prepended page's landing
    // below), so following it here too would race the page back to the bottom.
    // (the collector lives inside the list's Box below, where the loader row's visibility is known)
    // keyboard-follow lives in its own leaf composable: the ime inset must be a COMPOSITION read
    // (iOS misses the animation otherwise), and reading it here would re-execute all of ChatScreen
    // every animation frame — the leaf confines that per-frame invalidation to itself.
    ImeFollower(listState, repo) { pinned }
    val focus = LocalFocusManager.current
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) focus.clearFocus() } // scrolling dismisses the keyboard
    // agent terminal chat (V77 tmux): the daemon's parsed TmuxAgentState drives header, composer & sheets.
    val tmuxSession = repo.tmuxBoundSession
    val tmuxId = tmuxSession?.id
    val tmuxLiveState = if (tmuxSession != null) dev.ccpocket.app.ui.tmux.rememberTmuxLiveState(repo, tmuxSession) else null
    var tmuxSheet by remember(tmuxId) { mutableStateOf(dev.ccpocket.app.ui.tmux.TmuxSheet.NONE) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val machineName = repo.paired.value?.displayName()
            val tmuxLive = tmuxLiveState?.value
            val modelLabel = modelLabelForAgent(repo.sessionAgent.value, repo.model.value)
            val headerSubtitle = if (tmuxSession != null) {
                // the model lives in the composer chip; the header only names the computer
                machineName?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                listOfNotNull(
                    machineName?.takeIf { it.isNotBlank() },
                    modelLabel.takeIf { it.isNotBlank() },
                    repo.workdir.value?.let(::folderName)?.takeIf { it.isNotBlank() },
                ).joinToString(CONTEXT_SEP).takeIf { it.isNotEmpty() }
            }
            ChatHeader(
                title = tmuxSession?.label ?: repo.chatTitle.value ?: stringResource(Res.string.chat_title),
                subtitle = headerSubtitle,
                onBack = { repo.saveDraft(repo.workdir.value, composer.text); repo.backToBrowse() },
            ) {
                val newSessionAvailable = repo.phase.value == ConnPhase.Ready
                if (tmuxId == null) NewSessionHeaderButton(
                    available = newSessionAvailable,
                    onClick = {
                        when {
                            !newSessionAvailable -> repo.noteNewSessionUnavailable()
                            repo.pendingImages.isNotEmpty() || repo.pendingFiles.isNotEmpty() -> repo.noteNewSessionAttachmentsStaged()
                            else -> openNewTask()
                        }
                    },
                )
                if (tmuxId != null) dev.ccpocket.app.ui.tmux.TmuxHeaderActions(repo, tmuxId, tmuxLive?.busy == true) { showSessionInfo = true }
                if (!repo.observing.value) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(Metric.touch).clip(CircleShape).clickable { showQuickActions = true },
                        contentAlignment = Alignment.Center,
                    ) { Text("⋯", color = Tok.tx2, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                }
            }
            // Branch lineage (issue #282, design frame C): sits where the context line does, because it
            // answers the same question — "which conversation am I in" — and right after a rewind that is
            // the only question. Shown only while THIS app's own branch is on screen; a session opened
            // from the list gets its lineage from the list row's caption instead.
            repo.sessionLineage.value
                ?.takeIf { it.convoId == repo.convoId.value }
                ?.let { LineageBanner(it.mode, it.fromTitle) }
            // voice memo → tasks: the batch dispatched into THIS chat — delivery only, never execution
            memoDispatch?.let { batch ->
                dev.ccpocket.app.ui.memo.MemoDispatchNotice(
                    batch,
                    onReturnToMemo = { repo.memo.accept(dev.ccpocket.app.memo.MemoAction.ReturnToMemo) },
                )
            }
            // ── the one pinned state, chosen by the shared ladder from real facts only ────────────────
            // Approval/Answer lead; a streaming turn under them is demoted to a qualifying line, and
            // streaming ALONE pins nothing — the composer note + Stop write it once, where the user acts.
            // The block is actionless by design — Secure Approval (modal) and QuestionCard own their decisions.
            chatStateUi(repo.pendingAsk.value, repo.sessionDegraded.value, repo.streaming.value)
                ?.let { ChatStateBlock(it) }
            Box(Modifier.weight(1f)) {
                // plain breathing room under the last message. This used to be a MEASURED reserve for the
                // floating context pill, which covered the last line + its copy button (issues #15, #81);
                // the pill now lives inline on the accessory row, so nothing hovers here and the gutter
                // goes back to being a constant.
                val bottomGutter = 24.dp
                // older-history lazy load (issue #147): a prepended page shifts every index — scroll by
                // the prepend count (+ the loader row when it stays) so the viewport keeps the row the
                // user was reading instead of jumping to the newly loaded region. Visuals per the 0714
                // chat-components handoff (B): the loader lingers through its silent-failure fade, and
                // a landed page marks the seam above the re-anchored row for a beat.
                val historyLoaderVisible = rememberEarlierLoaderVisible(repo.historyHasMore.value)
                val historySeamAt = rememberHistorySeam(repo.historyPrependGen.value, repo.lastHistoryPrependCount)
                LaunchedEffect(repo.historyPrependGen.value) {
                    val n = repo.lastHistoryPrependCount
                    if (repo.historyPrependGen.value > 0 && n > 0) {
                        // #380: n is a SOURCE index (the old window's first row); folding can show it on another row
                        val row = toolProcess.presentation.rowOfSource(n).takeIf { it >= 0 } ?: n
                        listState.scrollToItem(row + (if (historyLoaderVisible) 1 else 0))
                    }
                }
                // #380: flipping the switch / opening a fold / a tool merging into a fold keeps the reader's row
                KeepChatReadingPosition(listState, toolProcess, leadingRows = if (historyLoaderVisible) 1 else 0, followingTail = pinned)
                // #380 tail follow for fold-only changes (see the note above). Target: the list's EXACT last item
                // — loader + rows + the one live status row — with an unbounded offset. An index past the end is
                // clamped with its offset reset to 0, which parks the view at the TOP of a last reply taller than
                // the viewport. requestScrollToItem never forces a remeasure; skipped while the reader's own scroll
                // is in progress, so a drag that has just started is not yanked back to the bottom.
                val loaderNow = androidx.compose.runtime.rememberUpdatedState(historyLoaderVisible)
                LaunchedEffect(toolProcess) {
                    var lastSourceSize = -1
                    snapshotFlow { toolProcess.presentation.let { it.rows.size to it.sourceSize } }
                        .collect { (rows, sourceSize) ->
                            if (sourceSize == lastSourceSize && sourceSize > 0 && pinned && !listState.isScrollInProgress) {
                                // the last ROW, not the live status row after it: that row can vanish the very next
                                // frame (streaming ends), and an index one past the end is clamped with offset 0. An
                                // index at or before the end is safe — the unbounded offset scrolls on past any status
                                // row to the real end.
                                listState.requestScrollToItem((if (loaderNow.value) 1 else 0) + rows - 1, Int.MAX_VALUE)
                            }
                            lastSourceSize = sourceSize
                        }
                }
                // read-doc-inline handoff: give the mobile transcript a PathOpener so file paths in
                // assistant markdown / tool cards become tappable — the phone can't stat a local disk, so
                // this opener is optimistic (every regex-matched path lights up) and hands taps to the
                // daemon read, which opens the same full-screen viewer the changed-files list uses.
                val pathOpener = remember(repo) { RemotePathOpener { repo.openTappedFile(it) } }
                CompositionLocalProvider(LocalPathCwd provides repo.workdir.value, LocalPathOpener provides pathOpener) {
                LazyColumn(
                    // Chat Rhythm v1: the top/bottom 16dp gutter is CONTENT padding, not an outer inset — at rest the
                    // rows sit exactly where they did, but a turn's copy square, which rises 12–16dp out of its source
                    // row, stays inside the list's clip and hit area even on the first row; scrolled, rows pass through
                    // the gutter as ordinary content. The square grows up and inward (toward the label) only, never past
                    // the text column, so the 16dp side gutters stay outside the list as before.
                    Modifier.fillMaxSize().padding(horizontal = Space.gutter).testTag(dev.ccpocket.app.ui.chat.CHAT_STREAM_TAG)
                        .observeHistoryLayout({ repo.contentLayoutToken.takeIf { landed } }) { token ->
                            val offset = if (historyLoaderVisible) 1 else 0
                            // #380: display rows → SOURCE indices. A folded group proves content landed, but
                            // the tool output hidden inside it is never reported as output the reader saw.
                            val evidence = toolProcess.presentation
                                .layoutEvidence(listState.layoutInfo.visibleItemsInfo.map { it.index - offset })
                            repo.onHistoryLaidOut(token, evidence.hasVisibleContent, evidence.lastVisibleOutput)
                        }
                        .graphicsLayer { alpha = if (landed) 1f else 0f }
                        .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } },
                    // Chat Rhythm v1: 12dp between rows of one turn; each row adds its own step above it on top
                    // (rhythmExtraAbove: 24dp where the speaker changes, 16dp above a copy-bearing source row)
                    state = listState, verticalArrangement = Arrangement.spacedBy(12.dp),
                    // #334: on a tablet the turns are capped at a readable measure and this centres
                    // them; on a phone the alignment is Start and every row is fillMaxWidth, so the
                    // property is inert there
                    horizontalAlignment = wideColumnAlignment,
                    contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp + bottomGutter),
                ) {
                    // scroll-to-top loader (issue #147). The REQUEST no longer rides this row's composition
                    // (see the effect above ChatScreen's list): a transcript lands through clear()+addAll(),
                    // which clamps the list to index 0 for a beat, so "the row composed" fired on every
                    // history frame and not on reaching the top. Each spurious page prepended more rows,
                    // clamped again, and paged again — a self-driving loop that walked the whole history
                    // while the view fought to stay at the bottom, which is what "switching doesn't land at
                    // the latest message" actually was (issue #165). The row is now purely the indicator:
                    // an ambient status line, never a button (0714 handoff B1); a dead request fades out
                    // silently instead of snapping away (B2).
                    if (historyLoaderVisible) item(key = "history-loader") {
                        LoadEarlierRow(fading = !repo.historyHasMore.value)
                    }
                    // #380: rows of the shared projection, keyed by client row identity. With the switch off
                    // this is exactly one Original row per message, in order.
                    val shown = toolProcess.presentation
                    val seamRow = shown.seamRow(historySeamAt)
                    itemsIndexed(
                        shown.rows,
                        key = { _, row -> row.key },
                        contentType = { _, row ->
                            when {
                                row is ChatRow.ProcessGroup -> "group"
                                else -> when (shown.items[(row as ChatRow.Original).sourceIndex]) {
                                    is ChatItem.User -> "user"
                                    is ChatItem.Assistant -> "assistant"
                                    is ChatItem.Tool -> "tool"
                                    is ChatItem.Thinking -> "thinking"
                                    is ChatItem.Sys -> "sys"
                                    else -> "other"
                                }
                            }
                        },
                    ) { ri, row ->
                        if (row is ChatRow.ProcessGroup) {
                            Column(Modifier.readableMeasure().padding(top = shown.rhythmExtraAbove(ri)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (ri == seamRow) EarlierMessagesSeam(repo.historyPrependGen.value)
                                ProcessBlockHeader(
                                    row, shown.items,
                                    liveLine = if (row.carriesLive) liveLineState(shown, row, repo.pendingAsk.value?.takeUnless(repo::askTimedOut), repo.workdir.value) else null,
                                    cwd = repo.workdir.value,
                                    onToggle = {
                                        // opening/closing a fold ABOVE the end is reading, not following: unpin so
                                        // the reading-position keeper holds the header where it is. The last row
                                        // keeps following the end — and so does a list that cannot scroll at all,
                                        // where nothing moved and no gesture would ever re-pin it.
                                        val scrollable = listState.canScrollForward || listState.canScrollBackward
                                        if (pinned && scrollable && !toolProcess.isLastRow(row.groupKey)) pinned = false
                                        toolProcess.toggle(row.groupKey)
                                    },
                                )
                            }
                            return@itemsIndexed
                        }
                        val orig = row as ChatRow.Original
                        val mi = orig.sourceIndex
                        val m = shown.items[mi]
                        if (orig.groupKey != null) {
                            // a member of an opened fold: inside the fold's card, flush under the segment above
                            val liveGroup = if (orig.liveTail) {
                                shown.rows.firstOrNull { it is ChatRow.ProcessGroup && it.groupKey == orig.groupKey } as? ChatRow.ProcessGroup
                            } else null
                            ProcessMemberSegment(
                                last = orig.last,
                                liveLine = liveGroup?.let { liveLineState(shown, it, repo.pendingAsk.value?.takeUnless(repo::askTimedOut), repo.workdir.value) },
                                modifier = Modifier.joinPreviousSegment(12.dp).readableMeasure(),
                            ) {
                                MessageItem(
                                    m,
                                    agent = repo.sessionAgent.value,
                                    onOpenImages = { imgs, i -> viewer = imgs to i },
                                    onOpenVideo = { videoViewer = it },
                                    onTightenAutoRun = repo::tightenAutoRun,
                                    inProcessBlock = true,
                                    processStep = shown.stepState(mi),
                                )
                            }
                            return@itemsIndexed
                        }
                        // a prompt the daemon hasn't acknowledged while the link is down — or while the link
                        // CLAIMS up but receipts stalled past the deadline (issue #78, multi-computer links):
                        // say so under the bubble instead of letting it look sent (issue #41 — frames queue
                        // silently offline)
                        // (a memo bubble says its own delivery state; it has no resend and is never "queued offline")
                        // a stale "unanswered question" row must not sit above the live dialog card for the same
                        // question (or while the turn is still open): only the latest such row is ever the live one
                        if (m is ChatItem.QuestionsUnanswered &&
                            (repo.pendingAsk.value?.questions != null || repo.streaming.value) &&
                            shown.items.indexOfLast { it is ChatItem.QuestionsUnanswered } == mi
                        ) return@itemsIndexed
                        val undelivered = m is ChatItem.User && m.pending && m.memoTodo == null && (repo.phase.value != ConnPhase.Ready || repo.sendStalled.value)
                        Column(Modifier.readableMeasure().padding(top = shown.rhythmExtraAbove(ri)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            // seam (0714 handoff B3): for a beat after a page of older history lands,
                            // mark where the old window began so the reader keeps their place
                            if (ri == seamRow) EarlierMessagesSeam(repo.historyPrependGen.value)
                            MessageItem(
                                m,
                                workflowRun = (m as? ChatItem.Tool)?.let(repo::workflowFor),
                                agent = repo.sessionAgent.value,
                                // short-circuit keeps non-tool rows from reading the list in their own
                                // recompose scope — a whole-list read here re-runs every visible row on
                                // every streaming delta
                                // (display-row neighbour: a tool right after a fold — its header or an opened
                                // member inside its card — gets its own label)
                                toolSourceLabeled = m !is ChatItem.Tool ||
                                    (shown.rows.getOrNull(ri - 1) as? ChatRow.Original)?.takeIf { it.groupKey == null }
                                        ?.let { shown.items[it.sourceIndex] } !is ChatItem.Tool,
                                onOpenWorkflow = repo::openWorkflow,
                                onOpenImages = { imgs, i -> viewer = imgs to i },
                                onOpenVideo = { videoViewer = it },
                                onTightenAutoRun = repo::tightenAutoRun,
                                // rewind/fork (issue #282): offered only on rows the daemon gave
                                // transcript coordinates to — see PocketRepository.canRewind
                                onLongPressUser = if (m is ChatItem.User && repo.canRewind(m)) {
                                    { u -> rewindMenuFor = u }
                                } else null,
                                memoSending = memoSending,
                            )
                            when {
                                undelivered -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    PulseDot(Tok.warn, size = 5.dp)
                                    Text(stringResource(Res.string.msg_pending_undelivered), color = Tok.warn, fontSize = 11.sp, style = tightCenter(11.sp))
                                }
                                // link is up but the daemon hasn't receipted yet (issue #66): quiet "sending…"
                                // after a short grace so a normal instant ack never flashes it
                                m is ChatItem.User && m.pending -> {
                                    var slow by remember(m) { mutableStateOf(false) }
                                    LaunchedEffect(m) { delay(1200); slow = true }
                                    if (slow) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        PulseDot(Tok.muted, size = 5.dp)
                                        Text(stringResource(Res.string.msg_sending), color = Tok.muted, fontSize = 11.sp, style = tightCenter(11.sp))
                                    }
                                }
                                // receipted (issue #66) — shows until the reply starts streaming (this bubble
                                // stops being the last item), so a slow agent start still reads as "it got there"
                                m is ChatItem.User && m.delivered && mi == shown.items.lastIndex ->
                                    Text("✓ " + stringResource(Res.string.msg_delivered), color = Tok.muted, fontSize = 11.sp)
                            }
                        }
                    }
                    // a running turn ALWAYS ends the stream with something alive (issue #52 — desktop's
                    // blinking tail cursor equivalent): the full "Thinking…" row when nothing live is on
                    // screen yet, else just a pulsing dot — a replayed Assistant tail (re-entered mid-turn
                    // session) doesn't move on its own, so without this the screen looks dead.
                    val last = repo.messages.lastOrNull()
                    val liveContent = (last is ChatItem.Thinking && last.seconds == null) || last is ChatItem.Assistant
                    // a live fold ending the stream carries its own pulse (Tool Process Live v1): a second live
                    // signal under it would only repeat it
                    val liveFoldAtEnd = shown.rows.lastOrNull().let {
                        (it as? ChatRow.ProcessGroup)?.live != null || (it as? ChatRow.Original)?.liveTail == true
                    }
                    when {
                        // delivered, but the agent produced no turn within the deadline (issue #104): the prompt
                        // was swallowed (wedged / mid-relaunch). Offer a resend instead of an endless spinner.
                        repo.turnStalled.value && !repo.focusedHumanOnly -> item { NoResponseRow { repo.resendStalledPrompt() } }
                        // sent mid-turn and the running turn has gone quiet: the prompt is queued, not swallowed
                        repo.turnQueued.value -> item { QueuedRow() }
                        repo.streaming.value && !liveFoldAtEnd -> item { if (liveContent) PulseDot(Tok.accent) else WorkingRow() }
                    }
                }
                }
                if (!pinned) {
                    JumpToLatestPill(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)) {
                        pinned = true
                        jumpScope.launch {
                            if (repo.messages.isNotEmpty()) listState.animateScrollToItem(toolProcess.presentation.rows.lastIndex + (if (historyLoaderVisible) 1 else 0), Int.MAX_VALUE)
                        }
                    }
                }
                // approvals waiting on OTHER machines pull you over without reflowing this stream —
                // floats under the connection bar; this machine's own ask keeps its sheet (Fleet ⑤)
                dev.ccpocket.app.ui.fleet.CrossMachineBanner(
                    repo.crossMachineAttention(),
                    onReview = onOpenInbox,
                    modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp).padding(top = 8.dp),
                )
            }
            // session health (issue #65) no longer gets its own strip here: `sessionDegraded` is the
            // Failure rung of the shared state ladder, so the pinned block above states it once, in the
            // same grammar as every other state, and stays on screen for the whole session — the warning
            // still precedes the next prompt without the same fact being drawn twice.
            // A refused rewind (issue #282, design "State · stale anchor"). Docks above the composer
            // like every other transient chat notice, and self-dismisses: the commonest refusal is a
            // stale anchor, which is information ("reload and point again"), not a decision to make.
            repo.rewindError.value?.let { reason ->
                RewindErrorBar(
                    reason, onDismiss = { repo.dismissRewindError() },
                    modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 10.dp),
                )
            }
            // Claude paused its turn to ask questions — the card docks above the composer; the
            // stream above stays scrollable so the user can re-read context before answering.
            // While one of the card's text fields owns input, the composer hides (design ③).
            var cardOwnsInput by remember(repo.pendingAsk.value?.askId) { mutableStateOf(false) }
            val questionAsk = repo.pendingAsk.value?.takeIf { it.isQuestion }
            questionAsk?.let { ask ->
                val skipMessage = stringResource(Res.string.question_skip_message)
                QuestionCard(
                    ask,
                    onAnswer = { answers, response -> repo.answerQuestions(answers, response, ask = ask) },
                    onSkip = { repo.resolve(Decision.DENY, message = skipMessage, ask = ask) },
                    onOwnsInput = { cardOwnsInput = it },
                )
            }
            if (repo.daemonControlsBlocked) {
                Row(
                    Modifier.fillMaxWidth().background(Tok.surface)
                        .windowInsetsPadding(WindowInsets.navigationBars).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(Res.string.updates_daemon_controls_paused),
                        color = Tok.tx2, style = tightCenter(13.sp), modifier = Modifier.weight(1f),
                    )
                    if (repo.streaming.value || repo.pendingAsk.value != null) StopButton { repo.cancelTurn() }
                }
            } else if (questionAsk != null && cardOwnsInput) {
                // composer yields while the card's field has the keyboard
            } else if (repo.observing.value && repo.tmuxBoundId == null) {
                val observation = repo.sessionObservation.value
                if (observation?.readOnly == true) {
                    // read-only by policy (docs/design/DOTS-SESSION-OBSERVABILITY.md §4.3): no "Continue here", no send —
                    // the daemon refuses a take-over anyway; this bar says who drives it and what the record proves
                    dev.ccpocket.app.ui.session.ObservedReadOnlyBar(
                        observation,
                        Modifier.fillMaxWidth().background(Tok.surface).windowInsetsPadding(WindowInsets.navigationBars).padding(12.dp),
                    )
                } else {
                    Row(Modifier.fillMaxWidth().background(Tok.surface).windowInsetsPadding(WindowInsets.navigationBars).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.observing_notice), color = Tok.tx2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Button({ repo.takeOver() }) { Text(stringResource(Res.string.continue_here)) }
                    }
                }
            } else if (tmuxSession != null && tmuxLive != null) {
                dev.ccpocket.app.ui.tmux.TmuxComposer(
                    repo = repo,
                    session = tmuxSession,
                    state = tmuxLive,
                    composer = composer,
                    focusRequester = composerFocus,
                    draftKey = draftKey ?: "",
                    onFocused = {
                        pinned = true
                        jumpScope.launch {
                            if (repo.messages.isNotEmpty()) listState.scrollToEnd()
                        }
                    },
                    onOpenSheet = { tmuxSheet = it },
                    modifier = Modifier.align(wideColumnAlignment).readableMeasure(),
                )
            } else {
                val hasReady = repo.hasReadyImages()
                val hasLanded = repo.hasLandedFiles()      // files already in the workspace inbox (issue #90)
                val uploadsBusy = repo.uploadsBusy()       // uploads still moving → send waits
                val compressing = repo.imagesCompressing() // a photo still downscaling → send waits too
                val voiceState = repo.voice.value
                // the timer stays visible (frozen) through S3, after Recording stopped carrying it
                var recElapsed by remember { mutableStateOf(0L) }
                if (voiceState is VoiceState.Recording) recElapsed = voiceState.elapsedMs
                val slashQuery = slashQueryOf(input)
                val suggestions = remember(slashQuery, repo.slashCommands.toList(), repo.sessionAgent.value) {
                    val commands = repo.slashCommands.toMutableList()
                    // Local system commands remain available before metadata/CommandList arrives.
                    if (repo.sessionAgent.value in setOf(AgentKind.CLAUDE, AgentKind.CODEX) && commands.none { it.name == "usage" }) {
                        commands.add(0, SlashCommand("usage", "Show account usage and available resets"))
                    }
                    slashSuggestions(slashQuery, commands)
                }
                // "@file" completion (issue #75): tap-only and cursor-at-end (the common mobile case) — the
                // daemon browses the session cwd, a folder tap drills in, a file tap inserts its path. Yields
                // to the slash menu when that's showing. sep is the daemon host's separator (Windows-safe).
                val atSep = repo.workdir.value?.let { if (it.contains('\\')) '\\' else '/' } ?: '/'
                val atToken = if (suggestions.isEmpty()) atTokenAt(input, input.length) else null
                val atDir = atToken?.let { atDirOf(it.query, atSep) } ?: ""
                val atLeaf = atToken?.let { atLeafOf(it.query, atSep) } ?: ""
                LaunchedEffect(atToken != null, atDir) { if (atToken != null) repo.browseFiles(atDir) }
                val atListing = repo.pathListing.value
                val atFileMatches = remember(atListing, atToken, atDir, atLeaf) {
                    if (atToken == null || atListing?.subPath != atDir) emptyList() else atMatches(atListing.entries, atLeaf)
                }
                // the composer surface owns the bottom edge: its fill runs to the physical edge and the
                // inset pads INSIDE it. With the keyboard up the root's imePadding has already consumed
                // the bottom, so this collapses to zero and the field sits flush on the IME as before.
                Column(
                    Modifier.fillMaxWidth().background(Tok.surface).windowInsetsPadding(WindowInsets.navigationBars),
                    // #334: the BAR keeps the full bleed (it owns the bottom edge); only its capped
                    // children — the two-layer composer — are centred inside it on a tablet
                    horizontalAlignment = wideColumnAlignment,
                ) {
                    LimitResetBanner(repo) // usage-limit hit → one-tap "auto-continue after reset" (issue #137)
                    BackgroundJobsStrip(repo.backgroundJobs) { showBgJobs = true } // ≥1 running bg task → tap to expand
                    // voice input v2: the send bar's waiting states (correcting, the corrections on show) keep the bar up
                    val capturing = voiceState is VoiceState.Recording || voiceState is VoiceState.Transcribing ||
                        voiceState is VoiceState.Refining || voiceState is VoiceState.Preview
                    LaunchedEffect(capturing) { if (capturing) attachSheet = false }
                    if (suggestions.isNotEmpty() && !capturing) {
                        SlashCommandMenu(suggestions) { cmd -> composer.setText(cmd.completion()) }
                    } else if (atFileMatches.isNotEmpty() && !capturing) {
                        FileCompletionMenu(
                            atFileMatches, atDir, atSep,
                            // issue #133: the quiet eye on a file row opens it in the viewer (the daemon
                            // now serves any path inside the session's project tree, not just changed ones)
                            onView = { entry -> repo.openTappedFile((if (atDir.isEmpty()) "" else atDir + atSep) + entry.name) },
                        ) { entry ->
                            atToken?.let { composer.setText(input.substring(0, it.at + 1) + atInsertText(atDir, entry, atSep) + input.substring(it.end)) }
                        }
                    }
                    // attach sheet (issue #90/#98): Photo keeps the image flow, File opens the document
                    // picker, Video opens the movie-filtered picker (same chunk-upload into the workspace)
                    if (attachSheet && !capturing) {
                        AttachSheet(
                            onPhoto = { attachSheet = false; launchPicker() },
                            onFile = { attachSheet = false; launchFilePicker() },
                            onVideo = { attachSheet = false; launchVideoPicker() },
                        )
                    }
                    PendingFilesStrip(repo.pendingFiles, onCancel = repo::removePendingFile, onRetry = repo::retryPendingFile)
                    AttachTray(repo.pendingImages, repo::removePendingImage)
                    repo.voiceNotice.value?.let { n ->
                        Text(stringResource(n), color = Tok.tx2, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                    }
                    if (capturing) {
                        val barMode = repo.voiceBarMode.value
                        when {
                            // the send bar after ✓: the original while it is corrected, then the corrections on show
                            voiceState is VoiceState.Refining -> VoiceTextPreview(AnnotatedString(voiceState.original))
                            voiceState is VoiceState.Preview ->
                                VoiceTextPreview(voicePreviewText(voiceState.text, voiceState.ranges, voiceCorrectionMark()))
                            repo.liveDictation.value && voiceState is VoiceState.Recording ->
                                LiveTranscriptField(repo.liveFinal.value, repo.livePartial.value)
                            // a send bar keeps iOS's live words in place through transcription, read-only, so the field
                            // does not flash out between ✓ and "correcting"; today's bar drops it there, as it always did
                            barMode != VoiceBarMode.LEGACY && repo.liveDictation.value && voiceState is VoiceState.Transcribing &&
                                (repo.liveFinal.value + repo.livePartial.value).isNotBlank() ->
                                VoiceTextPreview(liveTranscriptText(repo.liveFinal.value, repo.livePartial.value))
                        }
                        RecordingBar(
                            elapsedMs = recElapsed,
                            transcribing = voiceState is VoiceState.Transcribing,
                            levels = repo.voiceLevels,
                            onCancel = repo::cancelVoice,
                            onDone = repo::stopVoice,
                            uploading = voiceState is VoiceState.Transcribing && repo.voiceUploading.value,
                            mode = barMode,
                            onFinishEdit = repo::finishAndEditVoice,
                            onFinishSend = repo::finishAndSendVoice,
                            wait = when (voiceState) {
                                is VoiceState.Refining -> VoiceBarWait.Correcting(refinerDisplayName(voiceState.agent))
                                is VoiceState.Preview -> VoiceBarWait.Sending
                                else -> null
                            },
                        )
                        // RecordingBar's ✕/✓ own the voice capture. If an agent turn is also running,
                        // keep its separate interrupt reachable instead of hiding it for the entire recording
                        // and transcription window (#238). A dedicated row avoids putting a fourth 48dp
                        // action into the already-tight recording bar on compact phones.
                        if (repo.streaming.value) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                                    .heightIn(min = Metric.touch),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StopButton { repo.cancelTurn() }
                            }
                        }
                    } else {
                        val failed = voiceState as? VoiceState.Failed
                        // the computer is slow to answer: not a failure, but Mic offers the same retry
                        val stillWaiting = voiceState is VoiceState.StillWaiting
                        // Two-layer composer (issue #157 follow-up, design: mobile-composer.jsx): the field
                        // owns the full width on top; attach + model chip + the action slot live on an
                        // accessory row below — the chip no longer squeezes what you type on narrow phones.
                        Column(Modifier.readableMeasure().fillMaxWidth().padding(top = 10.dp, bottom = 8.dp)) {
                            // all that survives of the old full-width amber strip: one slim line, and only
                            // once turns are actually about to drop (design: context-occupancy.jsx)
                            val ctxUsed = repo.contextUsed.value
                            val ctxWindow = repo.contextWindow.value
                            if (ctxUsed != null && ctxWindow != null && ctxWindow > 0L &&
                                ctxUsed.toFloat() / ctxWindow >= CONTEXT_CRITICAL_AT
                            ) {
                                ContextCriticalCaption()
                            }
                            // why the action slot reads the way it does, as a NOTE rather than a placeholder
                            // (Chat Master v2). Mid-turn the field stays enabled because sends queue into the
                            // running turn, and saying so is what keeps an editable composer under a "running"
                            // session from reading as disconnected (issue #52) — but as a placeholder that
                            // sentence vanished on the first character typed, which is exactly when it starts
                            // being true. Uploading leads: send waits on the landing, queueing comes after.
                            // Exactly one state ribbon owns this slot. Voice failure leads because Retry is
                            // actionable now; upload progress remains written in the file strip/action slot,
                            // and a running turn still keeps Stop below. Stacking multiple polite live regions
                            // here made the same composer announce two competing states (#238).
                            when {
                                failed != null -> {
                                    val setup = failed.setupIssue
                                    if (setup == null) {
                                        VoiceErrorChip(failed.detail ?: stringResource(failed.res))
                                    } else {
                                        val prompt = stringResource(Res.string.voice_setup_request, failed.detail.orEmpty())
                                        val conversation = repo.convoId.value
                                        VoiceSetupChip(setup, enabled = repo.connected.value && conversation != null) {
                                            repo.requestVoiceSetup(failed, conversation, prompt)
                                        }
                                    }
                                }
                                // the wait is still on and a late transcript will land: the quiet note, not the danger ribbon
                                stillWaiting -> ComposerNote(stringResource(Res.string.voice_still_waiting))
                                // voice input v2: why the dictation in the field was not sent — until the first edit or
                                // send. It outranks the upload, compression and queue notes: a wait still reads in the
                                // action slot, and the queue note is back after that first edit
                                voiceReason != null -> ComposerNote(stringResource(voiceReasonRes(voiceReason)))
                                uploadsBusy -> ComposerNote(
                                    stringResource(
                                        Res.string.composer_uploading,
                                        repo.pendingFiles.count { it.state == FileUpState.Uploading || it.state == FileUpState.Queued },
                                        repo.pendingFiles.size,
                                    ),
                                )
                                compressing -> ComposerNote(stringResource(Res.string.composer_compressing))
                                repo.streaming.value -> ComposerNote(stringResource(Res.string.message_queued_hint))
                            }
                            val stagedContent = input.isNotBlank() || hasReady || hasLanded
                            // Chat Rhythm v1: field and tool row share ONE surface/hairline container (16dp radius)
                            // instead of a bordered field over a lane of bordered pills — every control stays, the
                            // repeated frames go. Its 16dp inset keeps the field's trailing Mic flush with the edge.
                            val composerShape = RoundedCornerShape(16.dp)
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(composerShape)
                                    .background(Tok.surface).border(1.dp, Tok.hair, composerShape),
                            ) {
                                ComposerField(
                                    composer,
                                    // the placeholder names the REAL backend of this session — a Codex/OpenCode/Kimi
                                    // conversation invited you to "Message Claude…" for as long as it was hardcoded
                                    placeholder = if (repo.pendingImages.isNotEmpty() || repo.pendingFiles.isNotEmpty()) {
                                        stringResource(Res.string.add_message_hint)
                                    } else {
                                        stringResource(Res.string.message_agent_hint, agentName(repo.sessionAgent.value ?: AgentKind.CLAUDE))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    focusRequester = composerFocus,
                                    framed = false,
                                    onPasteImages = repo::attachImages,
                                    // #238: neither Send nor Stop may evict voice. Mic lives inside the
                                    // full-width field rather than competing for the accessory lane's width, so
                                    // the ordinary composer offers it in every state it is shown — idle, staged,
                                    // uploading, and mid-turn with nothing typed, which is precisely when you
                                    // want to dictate the message the ribbon above promises to queue.
                                    trailingAction = if (dev.ccpocket.app.platformCapabilities().voiceInput) {
                                        {
                                            val retry = failed != null || stillWaiting
                                            VoiceActionButton(retry) { if (retry) repo.retryVoice() else repo.startVoice() }
                                        }
                                    } else {
                                        null
                                    },
                                )
                                // one tap to any other session you're juggling, across projects (issue #165).
                                // Came DOWN here from the header, which had no width left to give and made a
                                // bare count square read as a badge — same cure the model chip got, so the two
                                // shallow entrances share the lane.
                                val workingSet = repo.workingSet()
                                // uploads still moving → send WAITS: the landing must finish before the
                                // @-references exist. Staged content earns Send even mid-turn, because Claude's
                                // stream-json input queues a mid-turn user message and weaves it into the
                                // running turn at the next tool boundary (verified on 2.1.201).
                                // a compressing photo holds the send the same way (sendPrompt refuses it): the
                                // status slot stands in Send's place instead of a Send that does nothing
                                val sendWaits = uploadsBusy || (compressing && stagedContent)
                                val showSend = stagedContent && !sendWaits
                                val showStop = repo.streaming.value
                                ComposerAccessoryLane(
                                    actionCount = (if (showStop) 1 else 0) + (if (sendWaits || showSend) 1 else 0),
                                    leading = {
                                        val attachInteraction = remember { MutableInteractionSource() }
                                        val attachPressed by attachInteraction.collectIsPressedAsState()
                                        // "+" now opens the attach sheet (Photo · File) and rotates into "×" while
                                        // it's up (issue #90, design: file-attach.jsx); the image flow is one tap
                                        // deeper but unchanged. The glyph is drawn, so the button has to carry the
                                        // name itself — icon-only actions get an accessible name (Chat Master v2).
                                        val attachLabel = stringResource(Res.string.attach_menu)
                                        IconButton(
                                            onClick = { attachSheet = !attachSheet }, interactionSource = attachInteraction,
                                            modifier = Modifier.size(Metric.touch).semantics { contentDescription = attachLabel },
                                        ) {
                                            AttachPlusGlyph(
                                                open = attachSheet,
                                                tint = if (attachSheet || repo.pendingImages.isNotEmpty() || repo.pendingFiles.isNotEmpty() || attachPressed) Tok.accent else Tok.tx2,
                                            )
                                        }
                                        // model chip (issue #157): the high-frequency switch rides the composer — one tap
                                        // straight to the picker (the ⋯ → Model path stays; this is the shallow entrance).
                                        // Dimmed mid-turn: the running turn keeps its model, so the entrance rests until
                                        // the next turn can take a switch.
                                        ModelChip(
                                            label = modelChipLabel(repo.model.value).ifBlank { stringResource(Res.string.value_model_default) },
                                            open = showModelSheet,
                                            enabled = !repo.streaming.value && repo.tmuxBoundId == null,
                                            contentDescription = stringResource(Res.string.qa_model),
                                            // relaxed on the accessory row (mobile-composer.jsx; desktop keeps 82), and
                                            // lowered by the lane itself when that keeps the tool row on one line
                                            labelMax = LocalComposerModelLabelMax.current,
                                            flat = true, // Chat Rhythm v1: a text control inside the one container
                                        ) { showModelSheet = true }
                                        SessionStackChip(workingSet.otherCount, workingSet.attention, flat = true) { showSessions = true }
                                        // context occupancy came IN here from a pill that floated over the message
                                        // tail — unreadable as a control, and it covered the last line (design:
                                        // context-occupancy.jsx, Option C). Last in the leading group, so it is the
                                        // first thing to WRAP — never the first thing to be dropped.
                                        ContextGauge(
                                            repo.contextUsed.value,
                                            repo.contextWindow.value,
                                            // the actions are a sibling group with their own width now, so nothing
                                            // outside this group is hidden from the gauge's own constraints
                                            reserveEnd = 0.dp,
                                            flat = true,
                                        ) { showSessionInfo = true }
                                    },
                                    actions = { actionModifier ->
                                        // the ■ stays put while a turn runs; typed text adds Send NEXT TO it instead
                                        // of replacing it — mirrors Claude Code, where interrupt (Esc) and
                                        // queue-a-message (Enter) coexist
                                        if (showStop) StopButton(actionModifier) { repo.cancelTurn() }
                                        if (uploadsBusy) {
                                            UploadStatusSlot(
                                                stringResource(
                                                    Res.string.composer_uploading,
                                                    repo.pendingFiles.count { it.state == FileUpState.Uploading || it.state == FileUpState.Queued },
                                                    repo.pendingFiles.size,
                                                ),
                                                modifier = actionModifier,
                                            )
                                        } else if (sendWaits) {
                                            UploadStatusSlot(stringResource(Res.string.composer_compressing), modifier = actionModifier)
                                        } else if (showSend) {
                                            val sendLabel = stringResource(Res.string.send)
                                            ComposerLaneActionButton(
                                                onClick = {
                                                    // read the state at TAP time (composer.text), not the composition-captured
                                                    // `input` — a same-frame IME commit racing the tap must still be sent
                                                    val t = composer.text.trim()
                                                    // a gated send (degraded session, issue #65) returns false — keep the text for the retry
                                                    if ((t.isNotBlank() || hasReady || hasLanded) && repo.sendPrompt(t)) { composer.clear(); repo.clearDraft(draftKey) }
                                                },
                                                filled = true, contentDescription = sendLabel, modifier = actionModifier,
                                                // long-press → schedule this message for later (issue #137). Text-only:
                                                // images/files can't ride a schedule (nothing is uploaded at fire time).
                                                onLongClick = { if (composer.text.isNotBlank()) showScheduleSheet = true },
                                            )
                                        }
                                    },
                                    // inside the container: its border is the edge, so the 48dp slots sit close to it
                                    contentPadding = PaddingValues(start = 2.dp, end = 4.dp, bottom = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        viewer?.let { (set, idx) ->
            // lean history: a row's pictures may be previews. Each page shows the full version once the
            // repository holds it, and the page in view asks for it — reading the two state maps here is what
            // swaps the picture in place when the reply lands.
            ImageViewer(
                images = set.images.mapIndexed { i, preview -> set.refAt(i)?.let { repo.fullImages[it] } ?: preview },
                startIndex = idx,
                pictureAt = { i ->
                    val ref = set.refAt(i)
                    when {
                        ref == null || ref in repo.fullImages -> ViewerPicture.FULL
                        repo.fullImageUnavailable[ref] == true -> ViewerPicture.UNAVAILABLE
                        else -> ViewerPicture.LOADING
                    }
                },
                onPageShown = { i -> set.refAt(i)?.let { repo.requestFullImage(it, set.seq, i) } },
            ) { viewer = null }
        }
        videoViewer?.let { VideoPlayerOverlay(it) { videoViewer = null } } // issue #98
        if (repo.micPermissionSheet.value) {
            MicPermissionSheet(
                onOpenSettings = { openAppSettings(); repo.dismissMicSheet() },
                onDismiss = repo::dismissMicSheet,
            )
        }
        if (tmuxSession != null && tmuxLiveState != null && tmuxSheet != dev.ccpocket.app.ui.tmux.TmuxSheet.NONE) {
            dev.ccpocket.app.ui.tmux.TmuxSheetsHost(
                sheet = tmuxSheet,
                repo = repo,
                session = tmuxSession,
                state = tmuxLiveState.value,
                onSheetChange = { tmuxSheet = it },
                onPickPhoto = { launchPicker() },
                onPickFile = { launchFilePicker() },
            )
        }
        if (showModeSheet) {
            ModeSheet(
                current = repo.mode.value, rules = repo.allowRules, switching = repo.switching.value, workdir = repo.workdir.value,
                agent = repo.sessionAgent.value, // OpenCode renders the immutable full-access notice, not a ladder
                nativeMode = repo.permissionMode.value,
                autoAvailable = repo.supportsPermissionMode(dev.ccpocket.protocol.CLAUDE_PERMISSION_MODE_AUTO),
                // the connected daemon's own permission vocabulary; empty (older daemon) → built-in table
                modePresets = repo.sessionAgent.value?.let { repo.modePresetsFor(it) }.orEmpty(),
                onSelect = { mode, native -> repo.switchMode(mode, native) }, // keep the sheet open so the "switching" state shows
                onClearRule = { repo.clearRule(it) }, onClearAll = { repo.clearAllRules() },
                onDismiss = { showModeSheet = false },
            )
        }
        if (showScheduleSheet) {
            // schedule send (issue #137): fires the composer text into THIS session later
            val scheduledNote = stringResource(Res.string.schedule_created_note)
            ScheduleSendSheet(
                text = composer.text.trim(),
                onSchedule = { runAtMs, repeat ->
                    val t = composer.text.trim()
                    if (t.isNotBlank() && repo.createSchedule(t, runAtMs, repeat = repeat)) {
                        composer.clear(); repo.clearDraft(draftKey)
                        repo.messages.add(dev.ccpocket.app.data.ChatItem.Sys(scheduledNote))
                    }
                },
                onDismiss = { showScheduleSheet = false },
            )
        }
        if (showSessionInfo) SessionInfoSheet(
            repo,
            onDismiss = { showSessionInfo = false },
        )
        if (showQuickActions) {
            QuickActionsSheet(
                repo,
                onTerminal = { showTerminal = true },
                onMode = { showModeSheet = true },
                onFiles = { repo.fetchChangedFiles(); showChangedFiles = true },
                // the Git tab's entrance (issue #280). Owner-only on the wire; here it is simply the
                // peer of Terminal and Changed files it is drawn as.
                onGit = { showGit = true },
                onHelp = { showHelp = true },
            ) { showQuickActions = false }
        }
        // ── rewind / fork (issue #282, design frames A + B) ──
        // Two sheets, never both: the long-press menu hands off to the confirmation, which is the only
        // path to an actual cut. The menu carries Copy as well, so the gesture answers the whole "what
        // can I do with this message" question rather than just the new half of it.
        rewindMenuFor?.let { turn ->
            val clip = LocalClipboardManager.current
            PocketSheet({ rewindMenuFor = null }) {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp, top = 4.dp)) {
                    Text(
                        renderClip(turn.text), color = Tok.tx2, fontSize = 13.sp, lineHeight = 18.sp,
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    RewindSheetActionRow(stringResource(Res.string.code_copy)) {
                        clip.setText(AnnotatedString(turn.text)); rewindMenuFor = null
                    }
                    RewindMenuItems(enabled = !repo.rewindBlockedByTurn()) { mode ->
                        rewindMenuFor = null
                        repo.startRewind(turn, mode)
                    }
                }
            }
        }
        repo.rewindSheet.value?.let { sheet ->
            PocketSheet({ repo.cancelRewind() }) {
                RewindConfirmBody(sheet, onCancel = { repo.cancelRewind() }, onConfirm = { repo.confirmRewind() })
            }
        }
        // the composer chip's direct model sheet (issue #157) — same picker, no quick-actions detour
        if (showModelSheet) ModelSheet(repo) { showModelSheet = false }
        if (showChangedFiles) ChangedFilesSheet(repo, onOpen = { repo.openTappedFile(it) }) { showChangedFiles = false }
        if (showBgJobs) BackgroundJobsSheet(repo.backgroundJobs, onStop = { repo.stopBackgroundJob(it.id) }) { showBgJobs = false }
        if (showSwitcher) dev.ccpocket.app.ui.fleet.MachineSwitcherSheet(repo, onDismiss = { showSwitcher = false }, onManage = onOpenFleet)
        // #165: leaving for another session saves this one's draft first — same contract as the back button,
        // which is the only other way out of a chat
        if (showSessions) SessionSwitcherSheet(
            set = repo.workingSet(),
            onSelect = { repo.saveDraft(draftKey, input); repo.switchToSession(it) },
            onAllProjects = { repo.saveDraft(draftKey, input); repo.backToDirectories() },
            onDismiss = { showSessions = false },
        )
        // the header "+": the Projects FAB's own sheet (#260), its chips prefilled with this conversation's project
        // and agent, and one calm line on what happens to the chat being left (new-session-from-chat-v1)
        if (showNewTask) {
            val dirsSnapshot = repo.directories.toList()
            val agentFilter = repo.agentFilter.value
            val dirs = remember(dirsSnapshot, agentFilter) { filterDirectoriesByAgent(dirsSnapshot, agentFilter) }
            val ask = repo.pendingAsk.value
            // only what is TRUE of the chat being left: a pending question or approval keeps waiting, a running turn
            // keeps running — and an idle chat gets no line at all, since nothing of it would "keep running"
            val leaving = when {
                ask != null && ask.isQuestion -> Res.string.new_task_keeps_running_question
                ask != null -> Res.string.new_task_keeps_running_approval
                repo.streaming.value -> Res.string.new_task_keeps_running
                else -> null
            }
            NewTaskSheet(
                repo = repo,
                dirs = dirs, // the Projects list's own source and filter
                // the folder browser (DirectoryPickerSheet and the two sheets it hands off to) is wired on the
                // Projects screen only; the chat has no route to it, so here the row just closes the sheet
                onBrowseOther = closeNewTask,
                onDismiss = closeNewTask,
                quietStatus = leaving?.let { stringResource(it) },
                onStarted = {
                    // leaving this chat starts here: its draft is saved first — the switcher's contract above
                    repo.saveDraft(draftKey, input)
                    sentFromHere = true
                    val lent = lentPicks
                    repo.followNewTaskFromChat(onDelivered = { lent?.restore(repo) })
                },
            )
        }
    }
}

/** The Projects FAB's Fast Start picks a chat borrowed while its own "+" sheet is up (see [ChatScreen]). */
private data class NewTaskPicks(val dir: String?, val agent: AgentKind?) {
    fun restore(repo: PocketRepository) {
        repo.newTaskDir.value = dir
        repo.newTaskAgent.value = agent
    }
}

/** The "/" autocomplete panel above the composer: tap a row to fill the input with the command. */
@Composable
private fun SlashCommandMenu(commands: List<SlashCommand>, onPick: (SlashCommand) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp).background(Tok.raised).padding(vertical = 4.dp)) {
        items(commands) { cmd ->
            Column(Modifier.fillMaxWidth().clickable { onPick(cmd) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "/${cmd.name}", color = Tok.accent, fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        style = tightCenter(13.sp),
                    )
                    cmd.argumentHint?.let {
                        Text(" $it", color = Tok.muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, style = tightCenter(12.sp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(
                            when (cmd.source) {
                                CommandSource.BUILTIN -> Res.string.cmd_source_builtin
                                CommandSource.USER -> Res.string.cmd_source_user
                                CommandSource.PROJECT -> Res.string.cmd_source_project
                                CommandSource.SKILL -> Res.string.cmd_source_skill
                            },
                        ),
                        color = Tok.muted, fontSize = 10.sp,
                        style = tightCenter(10.sp),
                    )
                }
                if (cmd.description.isNotBlank()) {
                    Text(cmd.description, color = Tok.tx2, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The composer's "@file" completion panel (issue #75): tap a row to insert its relative path — a folder
 *  drills in (trailing separator, the daemon re-lists it), a file completes the reference. [onView]
 *  (issue #133) docks a quiet eye at a file row's end that opens the file in the viewer instead. */
@Composable
private fun FileCompletionMenu(
    entries: List<dev.ccpocket.protocol.PathEntry>,
    dir: String,
    sep: Char,
    onView: ((dev.ccpocket.protocol.PathEntry) -> Unit)? = null,
    onPick: (dev.ccpocket.protocol.PathEntry) -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Tok.raised)) {
        Text(
            "@ " + dir.ifEmpty { "." },
            color = Tok.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(bottom = 4.dp)) {
            items(entries) { entry ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(entry) }.padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (entry.isDir) "▸" else " ", color = Tok.muted,
                        fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.width(16.dp),
                    )
                    Text(
                        entry.name + if (entry.isDir) sep.toString() else "",
                        color = if (entry.isDir) Tok.tx else Tok.tx2,
                        fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                        fontWeight = if (entry.isDir) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(vertical = 9.dp),
                    )
                    if (!entry.isDir && onView != null) {
                        IconButton(onClick = { onView(entry) }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Rounded.Visibility, stringResource(Res.string.file_view),
                                tint = Tok.muted, modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * #360: the lineage caption, plus the managed-list markers keyed by agent + id ([managedRowKey]) — "original record
 * unavailable" for a member whose native record is gone, "group unclear" for one whose group placement cannot be
 * attributed to a single agent.
 */
private fun managedCaptionOf(
    s: SessionSummary,
    all: List<SessionSummary>,
    missing: Set<String>,
    ambiguous: Set<String> = emptySet(),
): (@Composable () -> Unit)? {
    val fork = forkCaptionOf(s, all)
    val key = s.managedRowKey()
    val gone = key in missing
    val unclear = key in ambiguous
    if (!gone && !unclear) return fork
    return {
        fork?.invoke()
        if (gone) dev.ccpocket.app.ui.session.LineageCaption("⊘", stringResource(Res.string.managed_sessions_unavailable))
        if (unclear) dev.ccpocket.app.ui.session.LineageCaption("?", stringResource(Res.string.managed_sessions_group_ambiguous))
    }
}

/**
 * A fork child's list caption (issue #282, design frame D1): "⑂ fork of ‹original›", as a [SessionListRow]
 * caption slot so it sits inside the row's text column — aligned under the title, above the metadata —
 * instead of dangling below the row as an unowned line.
 *
 * Null (no slot at all) when [s] is not a fork, or when its parent is not in this view: a caption naming a
 * session you cannot reach from here is worse than no caption. A rewind child gets none either — its
 * lineage is told from the other end, by the folded original's own "↩ rewound → …".
 */
private fun forkCaptionOf(s: SessionSummary, all: List<SessionSummary>): (@Composable () -> Unit)? =
    forkParentTitle(s, all)?.let { parent -> { ForkLineageCaption(parent) } }

@Composable
private fun MessageItem(
    m: ChatItem,
    // Workflow run bound to a Workflow tool card (issue #106) — null with an old daemon or for other tools
    workflowRun: dev.ccpocket.protocol.WorkflowRun? = null,
    // which backend is speaking — the Agent turn is labeled with its real name, never a generic "Assistant"
    agent: AgentKind? = null,
    // false inside a run of consecutive tool calls: the run shares ONE "Tool" source label, because each
    // band's own tool chip already names its call and repeating the label between bands only cost air
    toolSourceLabeled: Boolean = true,
    onOpenWorkflow: (String) -> Unit = {},
    onOpenImages: (ChatImages, Int) -> Unit = { _, _ -> },
    onOpenVideo: (dev.ccpocket.app.data.SentFile) -> Unit = {},
    onTightenAutoRun: (ChatItem.AutoRun) -> Unit = {},
    // long-press on a USER turn opens the rewind/fork menu (issue #282). Null = no entry at all: the
    // caller passes null when the row has no transcript coordinates (old daemon / non-Claude backend),
    // so the affordance is absent rather than present-and-broken.
    onLongPressUser: ((ChatItem.User) -> Unit)? = null,
    // a member of an opened process fold (Tool Process Live v1): drawn inside the fold's card, whose header is
    // its label and whose hairlines are its rules — so no "Tool" source label and an unframed band
    inProcessBlock: Boolean = false,
    // …and the fold's verdict on a tool member, so the band says "No result" exactly when the header counts it so
    processStep: dev.ccpocket.app.data.StepState? = null,
    // voice memo → tasks: a batch is sending into this chat right now — what a still-pending memo bubble means
    memoSending: Boolean = false,
) {
    when (m) {
        // Mobile UI 2.0: a quiet uppercase source label above each ordinary turn is all the structure the
        // stream needs to tell User / Agent / Tool apart — no permanent timeline rail, no card stack.
        // Chat Master v2: the user turn is a full-width LIST entry, not a bubble. The trailing source
        // label is what says "you"; the container that used to say it cost a 300dp cap, so a pasted log or
        // a long prompt reflowed into a narrow ribbon while the agent's reply beside it read at full
        // measure — two grammars for the same conversation. Everything the turn carries is unchanged.
        // The rewind/fork gesture (issue #282) rides the WHOLE turn — label, images, chips, gutters —
        // but deliberately does NOT replace the inner SelectionContainer: drag-select-to-copy is the
        // iOS text path (issue #5) and the project's selection contract is load-bearing, so a long press
        // landing on the glyphs themselves still starts a selection. Indication is suppressed and the
        // tap arm left empty so the row keeps behaving exactly as before for every non-long gesture.
        is ChatItem.User -> if (m.compactSummary) CompactSummaryCard(m.text) else {
            // Claude style: no "YOU" label and no icon in the bubble. Long-press copies the ORIGINAL text whole
            // (where a rewind/fork menu exists, long-press opens that instead and its sheet carries "Copy").
            val copyBody = (m.memoTodo ?: m.text).takeIf { it.isNotBlank() }
            val (copyOutcome, copyUserText) = rememberCopyOutcome()
            val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
            // pointerInput, not combinedClickable: a long-press detector adds no merged semantics node
            val latestOnLong by rememberUpdatedState(onLongPressUser)
            val turnGesture = Modifier.fillMaxWidth().let { base ->
                if (onLongPressUser == null && copyBody == null) base else base.pointerInput(copyBody) {
                    detectTapGestures(onLongPress = {
                        val rewind = latestOnLong
                        if (rewind != null) rewind(m)
                        else if (copyBody != null) {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            copyUserText(copyBody)
                        }
                    })
                }
            }
            Column {
            UserTurnContainer(turnGesture, radius = Space.card, horizontalPadding = Space.cardPad, verticalPadding = 12.dp) {
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // images ride the turn whether it was composed here or at the computer (issue #254:
                    // the replay carries them now); imagesTruncated still renders with no tiles at all,
                    // because an image-ONLY prompt the budget shed would otherwise read as an empty turn
                    if (m.images.isNotEmpty() || m.imagesTruncated) {
                        SentImages(m.images, m.imagesTruncated) { i -> onOpenImages(ChatImages(m.images, m.imageRefs, m.seq), i) }
                    }
                    // uploaded files (issue #90): chip per file with its @inbox landing path. Videos (issue
                    // #98) render as a 16:9 card that opens the player; both share the "in workspace" grammar.
                    m.files.forEach { f ->
                        if (isVideoAttachment(f.mediaType, f.name)) SentVideoCard(f) { onOpenVideo(f) } else SentFileChip(f)
                    }
                    val body = m.memoTodo ?: m.text
                    if (body.isNotBlank()) {
                        // renderClip: this row is a single Text paragraph — an ~800 KB replayed prompt
                        // (skill injection) OOM'd iOS on open; render a prefix, copy keeps the whole thing
                        val shown = remember(body) { renderClip(body) }
                        // same markdown/link renderer as the assistant text: [label](url) -> clickable label,
                        // file:/// -> path link, bare URLs clickable
                        val userBody: @Composable () -> Unit = {
                            val scale = LocalFontScale.current
                            CompositionLocalProvider(
                                LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = CHAT_BODY_LINE * scale),
                                LocalMdParagraphGap provides 4.dp,
                            ) { MarkdownText(shown, Tok.tx) }
                        }
                        // with the rewind menu present the glyphs keep drag-select; otherwise long-press copies the turn
                        if (onLongPressUser != null) SelectionContainer { userBody() } else userBody()
                        if (shown.length < body.length) TruncatedNote(body.length)
                        if (copyOutcome != CopyOutcome.IDLE) Text(
                            stringResource(if (copyOutcome == CopyOutcome.COPIED) Res.string.code_copied else Res.string.chat_copy_message_failed),
                            color = Tok.tx2, fontSize = 12.sp,
                        )
                    }
                    if (m.memoTodo != null) {
                        // Delivery only. A bubble proven unsent is removed, so one that is still pending after
                        // its batch stopped is exactly "submitted, no receipt" — never offered for resend here.
                        dev.ccpocket.app.ui.memo.MemoDeliveryMark(
                            when {
                                m.delivered || !m.pending -> dev.ccpocket.app.memo.MemoTodoState.DELIVERED
                                memoSending -> dev.ccpocket.app.memo.MemoTodoState.SENDING
                                else -> dev.ccpocket.app.memo.MemoTodoState.UNKNOWN
                            },
                        )
                    }
                }
            }
            }
        }
        // the agent flows in the base surface: no container at all, so long prose reads as prose
        // Chat Rhythm v1: the source row names the agent; the body follows 2dp under it, 14/22 with a 10dp paragraph
        // step. The one-tap copy of the whole reply — the raw text as received so far, Markdown included (a quote's
        // own glyph copies plain text, a code block's its code) — sits at the reply's END, where reading it ends and
        // the next step is decided. Every reply segment has its own, so a step between tool calls copies alone.
        is ChatItem.Assistant -> Column {
            TurnSourceRow(agentName(agent ?: AgentKind.CLAUDE), copyText = null)
            Spacer(Modifier.height(TURN_SOURCE_BODY_GAP))
            val scale = LocalFontScale.current
            CompositionLocalProvider(
                LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = CHAT_BODY_LINE * scale),
                LocalMdParagraphGap provides 4.dp,
            ) {
                SelectionContainer { MarkdownText(m.text, Tok.tx) } // drag-select any span to copy
            }
            if (m.text.isNotBlank()) dev.ccpocket.app.ui.chat.TurnCopyFooter(m.text, alignStart = true)
        }
        is ChatItem.Thinking -> ThinkingRow(m)
        // a Workflow tool call with a bound run renders the orchestration card (issue #106);
        // without one (old daemon / run trimmed) it falls through to the plain tool row
        is ChatItem.Tool -> if (isWorkflowTool(m.tool) && workflowRun != null) {
            WorkflowCard(workflowRun) { onOpenWorkflow(workflowRun.runId) }
        } else if (isSubagentTool(m.tool)) SubagentCard(m) else {
            val isPlan = m.tool == "ExitPlanMode" || m.tool == "exit_plan_mode"
            var expanded by remember(m) { mutableStateOf(isPlan) } // plans read open by default (issue #10)
            // read-doc-inline handoff (Component 2): a Write/Edit tool card carries the written file's path as
            // its preview (ToolMeta tilde-abbreviates it) — render that path as an openable chip so a tap opens
            // the file in the viewer, while the rest of the card keeps its expand/collapse. Only for file-path
            // tools and only when the preview truly reads as a path (Bash/other previews stay plain text).
            val opener = LocalPathOpener.current
            val openablePath = m.tool in TOOL_FILE_PATH_TOOLS && opener != null && looksLikePath(m.preview)
            Column {
                if (toolSourceLabeled && !inProcessBlock && !isPlan) TurnSourceLabel(stringResource(Res.string.chat_src_tool), Modifier.padding(bottom = 7.dp))
                ToolTurnBand(
                    framed = !inProcessBlock,
                    unknownOutcome = processStep == dev.ccpocket.app.data.StepState.UNKNOWN,
                    // the real tool token, verbatim — "Plan" is the one rename, because that is what
                    // ExitPlanMode's payload actually is
                    tool = if (isPlan) "Plan" else m.tool,
                    preview = m.preview,
                    // ONLY a real outcome. `ok == null` means running or unknown, and neither is a result
                    // worth claiming — the row simply carries no status rather than inventing one.
                    status = m.ok,
                    statusSlot = if (isPlan) ({ dev.ccpocket.app.ui.chat.PlanStatus(m.ok) }) else null,
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    previewSlot = when {
                        m.preview.isBlank() -> null
                        openablePath -> ({ OpenablePathChip(m.preview) { opener!!.open(m.preview) } })
                        isPlan && expanded -> ({ MarkdownText(planMarkdownOf(m.preview), Tok.tx2) }) // plan rendered as markdown
                        else -> null
                    },
                    // the pictures the tool's RESULT returned (issue #332) — a browser screenshot, a
                    // `Read` of a PNG. Tapping opens the same full-screen viewer a sent attachment does,
                    // so there is one way to look at an image in this app.
                    footerSlot = if (m.images.isEmpty() && !m.imagesTruncated) {
                        null
                    } else {
                        ({ ToolResultImages(m.images, m.imagesTruncated) { i -> onOpenImages(ChatImages(m.images, m.imageRefs, m.seq), i) } })
                    },
                )
            }
        }
        is ChatItem.Sys -> {
            val sysText = if (m.isError) stringResource(Res.string.error_prefix, m.text) else m.text
            LinkifiedText(
                AnnotatedString(sysText),
                color = if (m.isError) Tok.danger else Tok.tx2,
                fontSize = 12.sp,
            )
        }
        is ChatItem.RuleChip -> AllowChip(m.rule)
        // approval design M2 §9.6: grant-covered auto-run — light audit chip with the 收紧 affordance
        is ChatItem.AutoRun -> AutoRunChip(m) { onTightenAutoRun(m) }
        // the quiet residue of a question exchange: an expandable answered row / a muted withdrawn note
        is ChatItem.QuestionsAnswered -> QuestionsAnsweredRow(m.items)
        is ChatItem.QuestionsWithdrawn -> QuestionsWithdrawnRow()
        // …and asked-but-never-answered (issue #321): read-only and labelled as such, so it can't be
        // mistaken for the live card docked above the composer
        is ChatItem.QuestionsUnanswered -> QuestionsUnansweredRow(m.text)
        // OpenCode asked a question — read-only card (no answer channel yet, issue #210)
        // a live turn's end: quiet ✓ line so "finished" stays visible in the transcript
        is ChatItem.TurnEnded -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text(
                "✓ " + stringResource(Res.string.turn_done_marker) + (m.seconds?.let { " · ${turnDurLabel(it)}" } ?: ""),
                color = Tok.ok, fontSize = 11.sp,
            )
        }
    }
}

/** ExitPlanMode's input arrives as JSON (`{"plan":"# ...","planFilePath":"..."}`): show the plan text, not the envelope. */
internal fun planMarkdownOf(preview: String): String {
    val t = preview.trim()
    if (!t.startsWith("{")) return preview
    return runCatching {
        kotlinx.serialization.json.Json.parseToJsonElement(t).let { el ->
            (el as? kotlinx.serialization.json.JsonObject)?.get("plan")
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        }
    }.getOrNull() ?: preview
}

/**
 * Chat Rhythm v1 list rhythm: the space display row [ri] adds above itself, on top of the list's 12dp in-turn step.
 * Where the speaker changes (user ↔ agent side) it makes 24dp. Above a turn with a source row it makes at least
 * 16dp: a user turn's copy target is a 44dp square rising 16dp out of the 28dp row (TurnCopyButton), and the gap is
 * what keeps it off the row above — the one deliberate step past the 12dp in-turn spec. BELOW an agent reply it makes
 * the same 16dp, for the mirror reason: the reply's copy sits at its end (TurnCopyFooter) and its square reaches 16dp
 * down out of the footer row.
 */
private fun dev.ccpocket.app.data.ChatPresentation.rhythmExtraAbove(ri: Int): Dp {
    if (ri <= 0) return 0.dp
    fun itemOf(r: ChatRow?) = (r as? ChatRow.Original)?.takeIf { it.groupKey == null }?.let { items.getOrNull(it.sourceIndex) }
    val cur = itemOf(rows.getOrNull(ri))
    val prev = itemOf(rows.getOrNull(ri - 1))
    return when {
        (cur is ChatItem.User) != (prev is ChatItem.User) -> 12.dp
        (cur is ChatItem.User && !cur.compactSummary) || cur is ChatItem.Assistant || prev is ChatItem.Assistant -> 4.dp
        else -> 0.dp
    }
}

/** Chat Rhythm v1 body line height (with the 14sp body); multiplied by the chat text scale like the size is. */
private val CHAT_BODY_LINE = 22.sp

/** The built-in tools whose ToolMeta preview is a file path (ToolMeta.kt) — the ones whose transcript
 *  card can turn its path into an openable chip (read-doc-inline handoff, Component 2). */
private val TOOL_FILE_PATH_TOOLS = setOf("Write", "Edit", "MultiEdit", "NotebookEdit")

/** A conservative "does this preview read as a single filesystem path?" guard, so only a real path gets
 *  the openable chip — a multi-line or slash-less preview stays plain text. The `{`/`"` reject is the
 *  mixed-version guard: an OLD daemon still sends a file-write preview as raw input JSON (which contains a
 *  slash), and that must NOT be mistaken for a path — a new daemon sends the clean tilde path instead. */
private fun looksLikePath(s: String): Boolean =
    s.isNotBlank() && '\n' !in s && '{' !in s && '"' !in s &&
        (s.startsWith("~/") || s.startsWith("/") || (s.length >= 2 && s[1] == ':') || '/' in s || '\\' in s)

/** read-doc-inline handoff (Component 2): the openable file-path chip on a Write/Edit tool card — a
 *  terracotta-tinted bordered pill that reads as "tap to open", its own hit target so tapping it opens
 *  the file while the rest of the card still toggles expand. Monospace path + a trailing open glyph. */
@Composable
private fun OpenablePathChip(path: String, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Tok.accent.copy(alpha = 0.10f))
            .border(1.dp, Tok.accent.copy(alpha = 0.30f), RoundedCornerShape(8.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifEmpty { path },
            color = Tok.tx, fontFamily = FontFamily.Monospace, fontSize = 13.sp, letterSpacing = 0.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = tightCenter(13.sp), modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(7.dp))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = Tok.accent, modifier = Modifier.size(13.dp))
    }
}

/** A turn's wall-clock as "42s" / "1m 3s". `internal` so the desktop ChatPane renderer shares it. */
internal fun turnDurLabel(s: Int) = if (s >= 60) "${s / 60}m ${s % 60}s" else "${s}s"

/** The ■ interrupt button in the composer action slot — same glyph whether it rides beside Send or stands alone. */
@Composable
private fun StopButton(modifier: Modifier? = null, onClick: () -> Unit) {
    val stopLabel = stringResource(Res.string.stop)
    if (modifier == null) {
        // Capture mode keeps the existing compact circular interrupt beside the round recording controls.
        RoundActionButton(onClick = onClick, filled = false, contentDescription = stopLabel) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(2.dp)).background(Tok.accent))
        }
    } else {
        ComposerLaneActionButton(
            onClick = onClick,
            filled = false,
            contentDescription = stopLabel,
            modifier = modifier,
        )
    }
}

/**
 * Uploads still moving: the trailing slot holds STATUS, not an action (#238 · V3).
 *
 * The spinner ring around a muted arrow is the design's own upload treatment (file-attach.jsx), and it
 * keeps the same 48 dp slot the live actions use so the lane does not shift when the file lands. What it
 * must never be is a Button: a disabled Send would announce itself as a send you are not allowed to make,
 * when the truth is that there is nothing to send until the workspace path exists. So it carries the
 * upload sentence as its name, offers no click, and claims no role.
 */
@Composable
private fun UploadStatusSlot(label: String, modifier: Modifier = Modifier) {
    val target = if (LocalDensity.current.fontScale >= 1.5f) 58.dp else Metric.touch
    Box(
        modifier.widthIn(min = 84.dp).height(target).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Tok.base).border(1.dp, Tok.hair, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            SpinnerRing(30.dp, 2.dp)
            Icon(SendArrowIcon, null, tint = Tok.muted, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * The one named Mic action, riding the composer field's trailing slot (#238).
 *
 * Deliberately NOT a [RoundActionButton]. That button draws a 44dp hairline circle, which inside the field
 * lands a second outline a couple of points inside the field's own rounded hairline — a frame within a
 * frame, and the heaviest thing in a composer whose whole grammar is quiet. Here the visible mark is an
 * inset 34dp plate with no border of its own; the [Metric.touch] target and the accessible name are
 * unchanged. The bordered circle stays the grammar of the free-standing round actions (recording Done,
 * capture Stop), which have no field around them to collide with.
 */
@Composable
private fun VoiceActionButton(failed: Boolean, onClick: () -> Unit) {
    // Failed always invokes retryVoice(): it re-transcribes a retained capture when available, or falls
    // back to a new recording. Calling that action "Dictate" concealed the retry from screen readers.
    val actionLabel = stringResource(if (failed) Res.string.retry_voice_input else Res.string.dictate)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val plate = RoundedCornerShape(11.dp)
    // The target stays the full 48dp square, but it is transparent — so the default ripple would flood a
    // block half again the size of the mark it belongs to. Press is drawn on the plate instead, the same
    // interaction-source pattern the attach button and the approval FAB already use.
    Box(
        Modifier.size(Metric.touch)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = actionLabel },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(34.dp).clip(plate).background(
                when {
                    pressed -> Tok.accent.copy(alpha = 0.14f)
                    // failure keeps the accent at rest: retrying is the one thing left to do here
                    failed -> Tok.accent.copy(alpha = 0.10f)
                    else -> Tok.raised
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(MicIcon, null, tint = if (failed || pressed) Tok.accent else Tok.tx2, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SettingsIconButton(repo: PocketRepository, size: Dp, onClick: () -> Unit) {
    IconButton(onClick, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Settings, stringResource(Res.string.settings_open), tint = Tok.tx2, modifier = Modifier.size(20.dp))
            if (repo.versionStatus.value.anyBehind) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp)
                        .size(7.dp).clip(CircleShape).background(Tok.accent),
                )
            }
        }
    }
}

internal val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
private fun Label(text: String) =
    Text(text, color = Tok.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))

/**
 * "Thinking…" activity row: a pulsing dot + label shown while a turn is running but nothing live is on
 * screen yet (just-sent, or re-entered mid-turn where the streamed reasoning wasn't in the transcript).
 */
@Composable
private fun WorkingRow() {
    Row(
        Modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PulseDot(Tok.muted)
        Text(stringResource(Res.string.thinking_streaming), color = Tok.muted, fontSize = 12.5.sp, fontStyle = FontStyle.Italic, style = tightCenter(12.5.sp))
    }
}

/** Queued-behind-a-running-turn cue: the ack'd prompt sits in the CLI's queue while the in-flight turn
 *  stays silent past the deadline. Calm status (the queued case is healthy) in [WorkingRow]'s visual family,
 *  and deliberately NOT tappable — the original is still queued, so a resend would run it twice. */
@Composable
private fun QueuedRow() {
    Row(
        Modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PulseDot(Tok.muted, size = 5.dp)
        Text(stringResource(Res.string.msg_queued), color = Tok.muted, fontSize = 12.5.sp, fontStyle = FontStyle.Italic, style = tightCenter(12.5.sp))
    }
}

/** Delivered-but-no-turn cue (issue #104): a restrained, tappable row that replaces the "thinking" tail
 *  when a prompt was acked but produced nothing. Warn-toned (not an alarming error), one tap re-runs it. */
@Composable
private fun NoResponseRow(onResend: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onResend).padding(vertical = 3.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PulseDot(Tok.warn, size = 5.dp)
        Text(stringResource(Res.string.msg_no_response), color = Tok.warn, fontSize = 12.5.sp, style = tightCenter(12.5.sp))
    }
}

/** Extended reasoning, collapsed to one italic line; expands to the full text behind a hairline rule. */
@Composable
private fun ThinkingRow(m: ChatItem.Thinking) {
    var expanded by remember(m.seconds == null) { mutableStateOf(false) }
    Column {
        Row(
            Modifier.clip(RoundedCornerShape(6.dp)).clickable { expanded = !expanded }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (expanded) "▾ " else "▸ ", color = Tok.muted, fontSize = 11.sp, style = tightCenter(11.sp))
            Text(
                m.seconds?.let { stringResource(Res.string.thought_for, it) } ?: stringResource(Res.string.thinking_streaming),
                color = Tok.muted, fontSize = 12.5.sp, fontStyle = FontStyle.Italic,
                style = tightCenter(12.5.sp),
            )
        }
        if (expanded && m.text.isNotBlank()) {
            Row(Modifier.height(IntrinsicSize.Min).padding(start = 5.dp, top = 2.dp)) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(Tok.hair))
                Text(
                    m.text, color = Tok.muted, fontSize = 12.5.sp, fontStyle = FontStyle.Italic, lineHeight = 18.sp,
                    modifier = Modifier.padding(start = 13.dp),
                )
            }
        }
    }
}

/** The design's connection/live indicator: a softly pulsing dot (scale 1→0.82, alpha 1→0.45, ~1.25s). */
@Composable
internal fun PulseDot(color: Color, size: Dp = 6.dp) {
    val pulse by rememberInfiniteTransition().animateFloat(
        initialValue = 1f, targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(625), RepeatMode.Reverse),
    )
    Box(
        Modifier.size(size)
            .graphicsLayer { alpha = pulse; scaleX = 0.82f + 0.18f * pulse; scaleY = 0.82f + 0.18f * pulse }
            .clip(CircleShape).background(color),
    )
}

/** Floating pill over the message list when the user has scrolled away from the bottom (Claude app style: a solid
 *  surface with a soft shadow, centered just above the composer). */
@Composable
private fun JumpToLatestPill(modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier.height(40.dp).shadow(6.dp, shape, ambientColor = Color.Black, spotColor = Color.Black).clip(shape)
            .background(Tok.raised).border(1.dp, Tok.hair, shape).clickable(onClick = onClick)
            .padding(start = 10.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Tok.tx, modifier = Modifier.size(20.dp))
        Text(stringResource(Res.string.jump_to_latest), color = Tok.tx, fontSize = 14.sp, fontWeight = FontWeight.Medium, style = tightCenter(14.sp))
    }
}

/** "2h ago"-style relative time; tolerates daemon timestamps in seconds or millis. */
@Composable
internal fun relativeTime(epoch: Long): String {
    val ms = if (epoch < 1_000_000_000_000L) epoch * 1000 else epoch
    val min = ((dev.ccpocket.app.epochMillis() - ms).coerceAtLeast(0)) / 60_000
    return when {
        min < 1 -> stringResource(Res.string.time_just_now)
        min < 60 -> stringResource(Res.string.time_minutes_ago, min)
        min < 24 * 60 -> stringResource(Res.string.time_hours_ago, min / 60)
        min < 48 * 60 -> stringResource(Res.string.time_yesterday)
        else -> stringResource(Res.string.time_days_ago, min / (24 * 60))
    }
}

/** Resolve a repo [StatusMsg] into display text — substitutes the optional %1$s detail argument. */
@Composable
internal fun StatusMsg.resolve(): String = arg?.let { stringResource(res, it) } ?: stringResource(res)
