package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import dev.ccpocket.app.resources.empty_recent_projects
import dev.ccpocket.app.resources.empty_start_hint
import dev.ccpocket.app.resources.new_session_title
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.focusable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.launch
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.ui.fleet.fleetMachines
import dev.ccpocket.app.resources.wide_pick_session
import dev.ccpocket.app.theme.LocalFontScale
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import org.jetbrains.compose.resources.stringResource

/**
 * Wide layout (issue #334) — the minimum viable answer to "an iPad runs the phone column stretched".
 *
 * There is no navigation model to rewrite here: the phone's routing is DERIVED state (convoId →
 * chat, sessionsDir → sessions, else directories), not a stack. So "two panes" is exactly that
 * derivation split across two columns — the list branch on the left, the chat branch on the right —
 * and every repository call the phone already makes keeps its meaning:
 *
 *  - opening a session sets convoId → the RIGHT pane fills; the left pane never moves;
 *  - the chat's own Back ([PocketRepository.backToBrowse]) nulls convoId but keeps sessionsDir →
 *    the right pane falls back to the placeholder, the left pane is untouched;
 *  - the sessions list's Back ([PocketRepository.backToDirectories]) nulls both — by design, since
 *    the #226 navigation fence requires an open chat to be torn down when its list is left — so the
 *    left pane returns to Projects and the right pane returns to the placeholder.
 *
 * The decision is made once at the root ([WideLayoutScope]) and read as [LocalWideLayout] everywhere
 * else, so a narrow window is byte-for-byte the app that shipped: every wide-only modifier below
 * short-circuits to the identity when the local is false. It is a device question before it is a
 * width question (#378): a phone turned sideways is as wide as a small tablet, and splitting it
 * squeezed the very chat the user had rotated for beside a list nobody asked to keep open. So a phone
 * never splits, and only a large screen measures its width against [WIDE_LAYOUT_MIN_WIDTH].
 */
val WIDE_LAYOUT_MIN_WIDTH = 700.dp

/** Left pane (the list column). Fixed like the desktop sidebar's default rather than proportional. */
// 380dp: the sessions dock ("+ New session" + the mode chip) and the quota strip both clipped at 340dp
// in English on the iPad store frames; 380 fits them and still leaves ≥ 640dp of chat at 1024pt.
private val LEFT_PANE_WIDTH = 380.dp

/** …clamped so the chat column never drops below a usable measure on a 700–740dp window. */
private val RIGHT_PANE_MIN_WIDTH = 360.dp

/** Readable measure for the transcript/composer column — prose past this reads as a banner, not a turn. */
val READABLE_MEASURE_MAX = 720.dp

/** Modals stay a modal's width instead of stretching a 6-button row across a 1366pt iPad. */
val SHEET_MEASURE_MAX = 560.dp

/** Outer shell width cap on wide desktop/browser viewports so the two-pane app stays centered and balanced. */
val SHELL_MEASURE_MAX = 1360.dp

/** Entry flows (pairing, computers picker, onboarding) stay focused instead of stretching full-width. */
val ENTRY_MEASURE_MAX = 540.dp

/**
 * What the app is running on — the half of the two-pane decision a width cannot answer (#378). It comes
 * from the platform ([platformLayoutDeviceClass]), never from the window's height, which a keyboard shrinks.
 */
internal enum class LayoutDeviceClass {
    /**
     * A handset, a foldable on either of its screens included: one column in every orientation — rotating only
     * widens it. An unfolded inner screen measures like a small tablet, and it is the fold that keeps it here
     * ([layoutDeviceClassFor]).
     */
    PHONE,

    /** A tablet or a resizable window: two panes wherever the width holds them. */
    LARGE_SCREEN,
}

/**
 * The two-pane rule as a value, so a test can hand the root a phone or a tablet — and a threshold — without
 * the device. [LayoutDeviceClass.LARGE_SCREEN] at [WIDE_LAYOUT_MIN_WIDTH] is exactly the pre-#378 rule, and
 * it is what a desktop window keeps.
 */
internal data class WideLayoutPolicy(
    val deviceClass: LayoutDeviceClass,
    val minWidth: Dp = WIDE_LAYOUT_MIN_WIDTH,
) {
    fun isWide(availableWidth: Dp): Boolean =
        deviceClass == LayoutDeviceClass.LARGE_SCREEN && availableWidth >= minWidth
}

/**
 * True when the app gets two panes: a large screen whose window is wide enough ([WideLayoutPolicy]).
 * Default false: a screen mounted on its own (UI tests, [dev.ccpocket.app.showcase] marketing frames)
 * is the phone screen it has always been.
 */
val LocalWideLayout = staticCompositionLocalOf { false }

/**
 * The ONE place the device and the window width are turned into a layout decision. Wraps the whole app
 * content so the sheets that render outside the content stack (PocketSheet, SecureApprovalSheet) see the
 * same answer the panes do.
 *
 * [policy] defaults to this platform's device; tests hand it a phone or a tablet. On a phone the answer is
 * false at every width, so a rotation only re-measures the one column. A large screen's window can cross the
 * line under an open chat, and [ContentRouter] then only adds or removes the list beside it: the chat stays
 * where it is, with its scroll position, unsent draft and focus.
 */
@Composable
internal fun WideLayoutScope(
    modifier: Modifier = Modifier,
    policy: WideLayoutPolicy = WideLayoutPolicy(platformLayoutDeviceClass()),
    content: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        CompositionLocalProvider(LocalWideLayout provides policy.isWide(maxWidth)) { content() }
    }
}

/**
 * The app's content routing. Narrow = the exact single-branch derivation the phone has always rendered;
 * wide = the same three screens, two at a time. [chatListStateForTest] reaches [ChatScreen] in either
 * shape, so a routing test can see where the transcript is parked across a resize.
 *
 * Both shapes are ONE row, and crossing between them changes only what stands beside the chat (#334, second
 * stage). A large screen's window can be resized across [WIDE_LAYOUT_MIN_WIDTH] under an open chat (iPad
 * multitasking, Android split screen). While each shape called [ChatScreen] from a parent of its own, every
 * crossing rebuilt it: the unsent draft, the reading position, a half-answered question and any open sheet were
 * gone. Moving it between those parents as movable content kept that state, but took its nodes out of the tree
 * and back, and a focused field that leaves the tree loses focus, so the keyboard still dropped. So the chat has
 * one call site in one parent at every width; the list column and its hairline come and go before it, and the
 * chat only re-measures. Closing the chat still removes it, and reopening composes a fresh one.
 */
@Composable
internal fun ContentRouter(
    repo: PocketRepository,
    onOpenFleet: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    onNewSession: (accountId: String) -> Unit = {},
    onNewSessionWithDir: ((accountId: String, initialDir: String?) -> Unit)? = null,
    sidebarCollapsed: Boolean = false,
    /** True while a modal (new-session dialog…) is over the shell; when it goes false the window-level
     *  shortcut focus target takes focus back, so Ctrl+K / Ctrl+N work again without a click. */
    modalOpen: Boolean = false,
    chatListStateForTest: LazyListState? = null,
) {
    val wide = LocalWideLayout.current
    // switchingSession keeps the chat mounted across a chat→chat switch:
    // openSession nulls convoId while it waits for the daemon, and without
    // this the switcher bounced you out to a session list for a beat (#165)
    val importedOpen = repo.importedThread.value != null
    val chatOpen = repo.convoId.value != null || repo.switchingSession.value || importedOpen
    val showListPane = if (wide) !sidebarCollapsed else !chatOpen
    // desktop/web: settings opens over the WHOLE window (left nav + page), not inside the 380dp list column
    var settingsOpen by remember { mutableStateOf(false) }
    val shortcutFocus = remember { FocusRequester() }
    val shortcutScope = rememberCoroutineScope()
    if (wide && !chatOpen) LaunchedEffect(Unit) { runCatching { shortcutFocus.requestFocus() } }
    var wasModalOpen by remember { mutableStateOf(false) }
    LaunchedEffect(modalOpen) {
        if (wasModalOpen && !modalOpen && wide) runCatching { shortcutFocus.requestFocus() }
        wasModalOpen = modalOpen
    }
    if (wide && settingsOpen) {
        Box(Modifier.fillMaxSize().background(Tok.base)) { SettingsScreen(repo, onBack = { settingsOpen = false }) }
        return
    }
    Row(
        Modifier.fillMaxSize().then(
            if (!wide) Modifier else Modifier.focusRequester(shortcutFocus).focusTarget().onPreviewKeyEvent { e ->
                when (val sc = appShortcutFor(e)) {
                    null -> false
                    AppShortcut.SETTINGS -> { settingsOpen = true; true }
                    else -> { shortcutScope.launch { AppShortcutBus.events.emit(sc) }; true }
                }
            },
        ),
    ) {
        // the list column: beside the chat when wide (unless collapsed), the whole width with nothing open, and gone under a narrow chat
        if (showListPane) {
            Box((if (wide) Modifier.listPaneWidth() else Modifier.weight(1f)).fillMaxHeight()) {
                // the phone's list derivation in both shapes, so a sessions list opened in the wide left pane is the
                // sessions list, with its own Back to Projects
                if (repo.sessionsDir.value != null) SessionsScreen(repo, onOpenInbox = onOpenInbox)
                else dev.ccpocket.app.ui.tmux.SessionsHomeScreen(
                    repo,
                    onOpenFleet = onOpenFleet,
                    onOpenInbox = onOpenInbox,
                    onNewSession = onNewSession,
                    onNewSessionWithDir = onNewSessionWithDir,
                    onOpenSettings = if (wide) ({ settingsOpen = true }) else null,
                )
            }
        }
        if (wide && showListPane) Box(Modifier.width(Metric.hairline).fillMaxHeight().background(Tok.hair))
        // the chat's one call site: nothing here may wrap, key or branch it on the width, or a crossing takes it out
        // of the tree again
        if (chatOpen) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // phase 3B: an imported (old) conversation reads in place of the chat; a live session replaces it
                if (importedOpen) dev.ccpocket.app.ui.session.ImportedThreadScreen(repo)
                else ChatScreen(repo, onOpenFleet = onOpenFleet, onOpenInbox = onOpenInbox, listStateForTest = chatListStateForTest)
            }
        } else if (wide) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                EmptyChatPane(
                    repo,
                    onNewSession = { shortcutScope.launch { AppShortcutBus.events.emit(AppShortcut.NEW_SESSION) } },
                    onOpenProject = { accountId, path ->
                        if (onNewSessionWithDir != null) onNewSessionWithDir(accountId, path) else onNewSession(accountId)
                    },
                )
            }
        }
    }
}

/**
 * The list column: [LEFT_PANE_WIDTH], given back down to [RIGHT_PANE_MIN_WIDTH] of chat on a 700–740dp window.
 * Measured here in layout rather than read from a BoxWithConstraints, which would subcompose what it wraps:
 * [ContentRouter] stays one plain row in both shapes, so the chat's parent never changes.
 */
private fun Modifier.listPaneWidth(): Modifier = layout { measurable, constraints ->
    val width = minOf(LEFT_PANE_WIDTH, constraints.maxWidth.toDp() - RIGHT_PANE_MIN_WIDTH)
        .roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * Desktop/web hook for the sidebar's Source Control button: the desktop shell provides the Git overlay,
 * the web build leaves it null and the button shows a "desktop app only" notice.
 */
val LocalSourceControlOpener = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * The right pane with nothing open: a centered V77 mark, a New session button (with its Ctrl+N hint) and up to three
 * recent projects from the daemon's project history. Quiet on purpose: the sidebar is where the next tap usually is.
 */
@Composable
private fun EmptyChatPane(
    repo: PocketRepository,
    onNewSession: () -> Unit,
    onOpenProject: (accountId: String, path: String) -> Unit,
) {
    val fs = LocalFontScale.current
    val recent = repo.projectHistory.toList().take(3)
    val accountId = repo.fleetMachines().let { m -> (m.firstOrNull { it.current } ?: m.firstOrNull())?.accountId }
    val canLaunch = repo.supportsAgentLaunch
    Box(Modifier.fillMaxSize().background(Tok.base).testTag("empty-chat-pane"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Tok.raised)
                    .border(1.dp, Tok.hair, RoundedCornerShape(18.dp)).testTag("empty-v77-mark"),
                contentAlignment = Alignment.Center,
            ) {
                Text("V77", color = Tok.accent, fontSize = 22.sp * fs, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(Res.string.wide_pick_session), color = Tok.tx, fontSize = 16.sp * fs, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(Res.string.empty_start_hint), color = Tok.muted, fontSize = 13.sp * fs,
                textAlign = TextAlign.Center,
            )
            if (canLaunch) {
                Spacer(Modifier.height(18.dp))
                val shape = RoundedCornerShape(10.dp)
                Row(
                    Modifier.clip(shape).background(Tok.accent).clickable(role = Role.Button, onClick = onNewSession)
                        .testTag("empty-new-session").padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(Res.string.new_session_title), color = Tok.base, fontSize = 14.sp * fs, fontWeight = FontWeight.SemiBold)
                    Text("Ctrl+N", color = Tok.base.copy(alpha = 0.7f), fontSize = 12.sp * fs)
                }
            }
            if (canLaunch && recent.isNotEmpty() && accountId != null) {
                Spacer(Modifier.height(26.dp))
                Text(
                    stringResource(Res.string.empty_recent_projects), color = Tok.muted, fontSize = 11.sp * fs,
                    fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.Start).padding(bottom = 6.dp),
                )
                recent.forEach { p ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { onOpenProject(accountId, p.path) }
                            .testTag("empty-recent-project")
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Text(p.name, color = Tok.tx, fontSize = 13.sp * fs, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.path, color = Tok.muted, fontSize = 11.sp * fs, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/**
 * Width caps. Both are the IDENTITY in narrow mode — not merely a no-op cap but literally the same
 * modifier chain the phone shipped — and both must sit BEFORE `fillMaxWidth()` in the chain so the
 * cap clamps the constraints the fill then fills (the other order makes the fill win).
 *
 * Centring is the PARENT's job ([wideColumnAlignment]): a capped element inside a Column/LazyColumn
 * is centred by that container's horizontalAlignment, and inside a Box by its own `align`.
 */
@Composable
internal fun Modifier.readableMeasure(max: Dp = READABLE_MEASURE_MAX): Modifier =
    if (LocalWideLayout.current) this.widthIn(max = max) else this

/** …the same cap for modal shells: a sheet is a sheet, not a 1366pt-wide button row. */
@Composable
internal fun Modifier.sheetMeasure(max: Dp = SHEET_MEASURE_MAX): Modifier =
    if (LocalWideLayout.current) this.widthIn(max = max) else this

/** Cap for focused entry screens (pair, onboarding, computers) on wide screens. */
@Composable
internal fun Modifier.entryMeasure(max: Dp = ENTRY_MEASURE_MAX): Modifier =
    if (LocalWideLayout.current) this.widthIn(max = max) else this

/** Column/LazyColumn alignment that centres capped children when wide and changes nothing when not. */
internal val wideColumnAlignment: Alignment.Horizontal
    @Composable get() = if (LocalWideLayout.current) Alignment.CenterHorizontally else Alignment.Start
