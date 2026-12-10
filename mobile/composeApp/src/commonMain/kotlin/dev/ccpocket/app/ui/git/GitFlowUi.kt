package dev.ccpocket.app.ui.git

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.openWebUrl
import dev.ccpocket.app.ui.LocalWideLayout
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.AgentLogo
import dev.ccpocket.protocol.GIT_FLOW_COMMIT
import dev.ccpocket.protocol.GIT_FLOW_PR
import dev.ccpocket.protocol.GIT_FLOW_PUSH
import dev.ccpocket.protocol.GIT_FLOW_REMOVE_WORKTREE
import dev.ccpocket.protocol.GIT_FLOW_SUMMARY
import dev.ccpocket.protocol.GitFlowFile
import dev.ccpocket.protocol.GitFlowResult
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

// Phase 3A: the git flow of one session directory (status, commit, push, pull request, remove worktree).
// One pure content composable ([GitFlowContent]) used by the desktop Changes panel (wide strip) and the phone
// bottom sheet (touch-first, 48 dp targets), so the two never drift. State + daemon calls live in
// [GitFlowSection]; tests and screenshots drive [GitFlowContent] directly with a [GitFlowUi].

/** Everything [GitFlowContent] draws. [result] is the latest daemon state; [busyOp] the step in flight. */
data class GitFlowUi(
    val result: GitFlowResult? = null,
    val busyOp: String? = null,
    val message: String = "",
    /** Paths ticked for the commit; empty = commit every change. */
    val selected: Set<String> = emptySet(),
    val notice: String? = null,
    val error: String? = null,
    val prUrl: String? = null,
    val agentId: String? = null,
)

/** Wire error -> localized text; unknown wire errors are shown as the daemon wrote them. */
@Composable
fun gitFlowErrorText(wire: String): String = when {
    wire == "a commit needs a message" -> stringResource(Res.string.gitflow_err_message)
    wire == "nothing to commit" -> stringResource(Res.string.gitflow_err_nothing)
    wire == "no remote configured" -> stringResource(Res.string.gitflow_err_no_remote)
    wire.startsWith("gh is not installed") -> stringResource(Res.string.gitflow_err_gh_missing)
    wire.startsWith("gh is not signed in") -> stringResource(Res.string.gitflow_err_gh_auth)
    wire == "push the branch first" -> stringResource(Res.string.gitflow_err_push_first)
    wire.startsWith("uncommitted changes") -> stringResource(Res.string.gitflow_err_dirty)
    wire.startsWith("this is the main checkout") -> stringResource(Res.string.gitflow_err_main)
    wire.startsWith("resolve the conflicts") -> stringResource(Res.string.gitflow_err_conflict)
    wire == "timeout" || wire.endsWith("timed out") -> stringResource(Res.string.gitflow_err_timeout)
    wire == "unsupported" -> stringResource(Res.string.gitflow_unsupported)
    wire == "not a git repository" -> stringResource(Res.string.gitflow_not_repo)
    else -> wire
}

/**
 * Stateful wrapper: loads the summary for [dir] once (and after each action the daemon's reply carries the fresh
 * state), runs the actions through [PocketRepository.gitFlow]. [onWorktreeRemoved] fires after a successful removal.
 */
@Composable
fun GitFlowSection(
    repo: PocketRepository,
    dir: String,
    wide: Boolean,
    agentId: String? = null,
    onWorktreeRemoved: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var ui by remember(dir) { mutableStateOf(GitFlowUi(agentId = agentId)) }
    val doneCommit = stringResource(Res.string.gitflow_done_commit)
    val donePush = stringResource(Res.string.gitflow_done_push)
    val donePr = stringResource(Res.string.gitflow_done_pr)
    val doneRemove = stringResource(Res.string.gitflow_done_remove)

    suspend fun call(op: String, force: Boolean = false) {
        val before = ui
        ui = before.copy(busyOp = op, error = null, notice = null)
        val r = repo.gitFlow(
            dir, op,
            message = if (op == GIT_FLOW_COMMIT) before.message else null,
            paths = if (op == GIT_FLOW_COMMIT) before.selected.toList() else emptyList(),
            force = force,
        )
        // A non-repo summary (or a successful removal) must replace the spinner. A later action that
        // comes back without repo state keeps the last good picture so one failed call cannot blank the panel.
        val next = when {
            r.error == "unsupported" -> null
            r.isRepo -> r
            before.result == null || op == GIT_FLOW_SUMMARY || op == GIT_FLOW_REMOVE_WORKTREE -> r
            else -> before.result
        }
        val shownFiles = next?.files.orEmpty()
        ui = ui.copy(
            busyOp = null,
            result = next,
            error = r.error,
            prUrl = r.prUrl ?: ui.prUrl,
            notice = if (!r.ok) null else when (op) {
                GIT_FLOW_COMMIT -> doneCommit; GIT_FLOW_PUSH -> donePush; GIT_FLOW_PR -> donePr
                GIT_FLOW_REMOVE_WORKTREE -> doneRemove; else -> null
            },
            message = if (op == GIT_FLOW_COMMIT && r.ok) "" else ui.message,
            selected = if (op == GIT_FLOW_COMMIT && r.ok) emptySet() else ui.selected.filter { p -> shownFiles.any { it.path == p } }.toSet(),
        )
        if (op == GIT_FLOW_REMOVE_WORKTREE && r.ok) onWorktreeRemoved()
    }

    LaunchedEffect(dir) { call(GIT_FLOW_SUMMARY) }
    GitFlowContent(
        ui = ui, wide = wide,
        onMessage = { ui = ui.copy(message = it, error = null) },
        onToggle = { p -> ui = ui.copy(selected = if (p in ui.selected) ui.selected - p else ui.selected + p) },
        onSelectAll = { ui = ui.copy(selected = emptySet()) },
        onCommit = { scope.launch { call(GIT_FLOW_COMMIT) } },
        onPush = { scope.launch { call(GIT_FLOW_PUSH) } },
        onPr = { scope.launch { call(GIT_FLOW_PR) } },
        onRemove = { force -> scope.launch { call(GIT_FLOW_REMOVE_WORKTREE, force) } },
    )
}

@Composable
fun GitFlowContent(
    ui: GitFlowUi,
    wide: Boolean,
    onMessage: (String) -> Unit = {},
    onToggle: (String) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onCommit: () -> Unit = {},
    onPush: () -> Unit = {},
    onPr: () -> Unit = {},
    onRemove: (force: Boolean) -> Unit = {},
) {
    val r = ui.result
    val busy = ui.busyOp != null
    val touch = if (wide) 34.dp else Metric.touch
    Column(
        Modifier.fillMaxWidth().testTag("gitflow-content").padding(horizontal = if (wide) 14.dp else 20.dp, vertical = if (wide) 10.dp else 6.dp),
        verticalArrangement = Arrangement.spacedBy(if (wide) 8.dp else 12.dp),
    ) {
        when {
            r == null && ui.error != null -> Text(gitFlowErrorText(ui.error), color = Tok.tx2, fontSize = 13.sp)
            r == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Tok.accent)
                Text(stringResource(Res.string.gitflow_working), color = Tok.muted, fontSize = 12.5.sp)
            }
            !r.isRepo -> Text(stringResource(Res.string.gitflow_not_repo), color = Tok.tx2, fontSize = 13.sp, modifier = Modifier.testTag("gitflow-not-repo"))
            else -> RepoBody(ui, r, wide, touch, busy, onMessage, onToggle, onSelectAll, onCommit, onPush, onPr, onRemove)
        }
    }
}

@Composable
private fun RepoBody(
    ui: GitFlowUi, r: GitFlowResult, wide: Boolean, touch: androidx.compose.ui.unit.Dp, busy: Boolean,
    onMessage: (String) -> Unit, onToggle: (String) -> Unit, onSelectAll: () -> Unit,
    onCommit: () -> Unit, onPush: () -> Unit, onPr: () -> Unit, onRemove: (Boolean) -> Unit,
) {
    val countText = if (r.files.isEmpty()) stringResource(Res.string.gitflow_clean) else stringResource(Res.string.gitflow_files_count, r.files.size)
    val aheadText = if (r.ahead > 0) stringResource(Res.string.gitflow_ahead, r.ahead) else null
    val behindText = if (r.behind > 0) stringResource(Res.string.gitflow_behind, r.behind) else null
    val dirty = ui.error?.startsWith("uncommitted changes") == true
    val canCommit = !busy && ui.message.isNotBlank() && r.files.isNotEmpty()
    val canPush = !busy && r.branch != null && (r.upstream == null || r.ahead > 0)
    val canPr = !busy && r.upstream != null && r.ahead == 0 && r.branch != null
    val commitLabel = if (ui.selected.isEmpty()) stringResource(Res.string.gitflow_commit_all) else stringResource(Res.string.gitflow_commit_n, ui.selected.size)
    val pushLabel = stringResource(if (r.upstream == null) Res.string.gitflow_push_upstream else Res.string.gitflow_push)
    val removeLabel = stringResource(if (dirty) Res.string.gitflow_remove_force else Res.string.gitflow_remove_worktree)

    // header: agent logo + branch chip + counters (one row on desktop; the chip gets its own row on a phone).
    // The chip must NOT use weight(fill = false): inside a vertically scrolling sheet the cross axis is
    // infinite, that intrinsic measure collapses the width, and the branch name wraps into a tall oval.
    @Composable
    fun counters() {
        aheadText?.let { Text(it, color = Tok.ok, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false) }
        behindText?.let { Text(it, color = Tok.warn, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false) }
        Text(countText, color = Tok.muted, fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 8.dp)) {
        ui.agentId?.let { AgentLogo(it, if (wide) 18.dp else 20.dp) }
        BranchChip(r.branch.orEmpty(), worktree = r.worktree, modifier = Modifier.widthIn(max = if (wide) 420.dp else 250.dp))
        if (wide) {
            counters()
            Box(Modifier.weight(1f))
            if (r.worktree) Text(
                removeLabel, color = if (dirty) Tok.danger else Tok.tx2, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = !busy, role = Role.Button) { onRemove(dirty) }
                    .padding(horizontal = 8.dp, vertical = 4.dp).testTag("gitflow-remove"),
            )
        }
    }
    if (!wide) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { counters() }
    }

    if (r.files.isNotEmpty()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = if (wide) 112.dp else 220.dp).clip(RoundedCornerShape(10.dp))
                .background(Tok.surface).border(1.dp, Tok.hair, RoundedCornerShape(10.dp)).verticalScroll(rememberScrollState())
                .testTag("gitflow-files"),
        ) {
            r.files.forEach { f -> FileRow(f, f.path in ui.selected, touch) { onToggle(f.path) } }
        }
        if (ui.selected.isNotEmpty()) {
            Text(
                stringResource(Res.string.gitflow_select_all), color = Tok.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.heightIn(min = if (wide) 24.dp else Metric.touch).clickable(role = Role.Button, onClick = onSelectAll)
                    .padding(vertical = 4.dp).testTag("gitflow-select-all"),
            )
        }
    }

    val shape = RoundedCornerShape(10.dp)
    val messageBox: @Composable (Modifier) -> Unit = { mod ->
        Box(
            mod.heightIn(min = if (wide) 38.dp else 76.dp).clip(shape).background(Tok.surface)
                .border(1.dp, Tok.hair, shape).padding(horizontal = 12.dp, vertical = if (wide) 9.dp else 9.dp),
            contentAlignment = if (wide) Alignment.CenterStart else Alignment.TopStart,
        ) {
            if (ui.message.isEmpty()) Text(stringResource(Res.string.gitflow_message_hint), color = Tok.muted, fontSize = 13.5.sp, maxLines = 1)
            BasicTextField(
                value = ui.message, onValueChange = onMessage, enabled = !busy,
                textStyle = TextStyle(color = Tok.tx, fontSize = 13.5.sp), cursorBrush = SolidColor(Tok.accent),
                modifier = Modifier.fillMaxWidth().testTag("gitflow-message"),
            )
        }
    }
    val commitBtn: @Composable (Modifier) -> Unit = { mod ->
        FlowButton(commitLabel, primary = true, enabled = canCommit, busy = ui.busyOp == GIT_FLOW_COMMIT, height = touch, tag = "gitflow-commit", onClick = onCommit, modifier = mod)
    }
    val pushBtn: @Composable (Modifier) -> Unit = { mod ->
        FlowButton(pushLabel, enabled = canPush, busy = ui.busyOp == GIT_FLOW_PUSH, height = touch, tag = "gitflow-push", onClick = onPush, modifier = mod)
    }
    val prBtn: @Composable (Modifier) -> Unit = { mod ->
        FlowButton(stringResource(Res.string.gitflow_pr), enabled = canPr, busy = ui.busyOp == GIT_FLOW_PR, height = touch, tag = "gitflow-pr", onClick = onPr, modifier = mod)
    }
    if (wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            messageBox(Modifier.weight(1f))
            commitBtn(Modifier)
            pushBtn(Modifier)
            prBtn(Modifier)
        }
    } else {
        messageBox(Modifier.fillMaxWidth())
        commitBtn(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            pushBtn(Modifier.weight(1f))
            prBtn(Modifier.weight(1f))
        }
    }

    ui.prUrl?.let { url ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (wide) 28.dp else Metric.touch),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(url, color = Tok.accent, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("gitflow-pr-url"))
            val openLabel = stringResource(Res.string.gitflow_pr_open)
            Box(
                Modifier.heightIn(min = if (wide) 28.dp else Metric.touch).clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { if (url.startsWith("https://") || url.startsWith("http://")) openWebUrl(url) }
                    .padding(horizontal = 8.dp).testTag("gitflow-pr-open"),
                contentAlignment = Alignment.Center,
            ) { Text(openLabel, color = Tok.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
        }
    }
    ui.notice?.let { Text(it, color = Tok.ok, fontSize = 12.5.sp, modifier = Modifier.testTag("gitflow-notice")) }
    ui.error?.let { Text(gitFlowErrorText(it), color = Tok.danger, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.testTag("gitflow-error")) }

    if (r.worktree && !wide) {
        FlowButton(
            removeLabel, danger = dirty, enabled = !busy, busy = ui.busyOp == GIT_FLOW_REMOVE_WORKTREE, height = touch,
            tag = "gitflow-remove", onClick = { onRemove(dirty) }, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** `⎇ branch` chip (also the chat header's entry point). [worktree] adds the small tag. */
@Composable
fun BranchChip(branch: String, worktree: Boolean = false, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(999.dp)
    val cd = stringResource(Res.string.gitflow_branch_cd, branch)
    Row(
        modifier.clip(shape).background(Tok.accent.copy(alpha = 0.10f)).border(1.dp, Tok.accent.copy(alpha = 0.35f), shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = cd } else Modifier)
            .padding(horizontal = 9.dp, vertical = 3.dp).testTag("branch-chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("⎇", color = Tok.accent, fontSize = 11.sp, style = tightCenter(11.sp))
        Text(branch, color = Tok.accent, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = tightCenter(11.5.sp))
        if (worktree) Text(stringResource(Res.string.gitflow_worktree_tag), color = Tok.muted, fontSize = 10.sp, maxLines = 1, softWrap = false, style = tightCenter(10.sp))
    }
}

@Composable
private fun FileRow(f: GitFlowFile, picked: Boolean, touch: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = touch).clickable(role = Role.Checkbox, onClick = onClick).padding(horizontal = 10.dp).testTag("gitflow-file-${f.path}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(if (picked) Tok.accent else Tok.base).border(1.dp, if (picked) Tok.accent else Tok.hair, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) { if (picked) Icon(Icons.Rounded.Check, null, tint = Tok.base, modifier = Modifier.size(13.dp)) }
        Text(
            f.code, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = when (f.code) { "?" -> Tok.muted; "D", "U" -> Tok.danger; "A" -> Tok.ok; else -> Tok.warn },
            modifier = Modifier.size(width = 14.dp, height = 16.dp),
        )
        Text(f.path, color = Tok.tx, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun FlowButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, danger: Boolean = false,
    enabled: Boolean = true, busy: Boolean = false, height: androidx.compose.ui.unit.Dp = Metric.touch, tag: String = "",
) {
    val shape = RoundedCornerShape(Metric.radiusS)
    val fill = when { !enabled -> Tok.surface; primary -> Tok.accent; danger -> Tok.danger.copy(alpha = 0.16f); else -> Tok.surface }
    val fg = when { !enabled -> Tok.muted; primary -> Tok.base; danger -> Tok.danger; else -> Tok.tx }
    Row(
        modifier.heightIn(min = height).clip(shape).background(fill)
            .then(if (primary && enabled) Modifier else Modifier.border(1.dp, if (danger && enabled) Tok.danger.copy(alpha = 0.5f) else Tok.hair, shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) { CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = fg); Box(Modifier.size(8.dp)) }
        Text(label, color = fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = tightCenter(13.5.sp))
    }
}

/** Phone bottom sheet with the same actions as the desktop strip (touch-first: 48 dp targets). */
@Composable
fun GitFlowSheet(repo: PocketRepository, dir: String, agentId: String?, onDismiss: () -> Unit) {
    dev.ccpocket.app.ui.PocketSheet(onDismiss = onDismiss, dropKeyboard = false) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).testTag("gitflow-sheet")) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.gitflow_title), color = Tok.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                val closeCd = stringResource(Res.string.close)
                Box(
                    Modifier.size(Metric.touch).clip(androidx.compose.foundation.shape.CircleShape).clickable(role = Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = closeCd },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Close, null, tint = Tok.tx2, modifier = Modifier.size(19.dp)) }
            }
            GitFlowSection(repo, dir, wide = false, agentId = agentId, onWorktreeRemoved = onDismiss)
            Box(Modifier.size(12.dp))
        }
    }
}

/**
 * The chat header's branch chip for a session directory. Loads the summary once per [dir]; shows nothing
 * when the daemon is too old, the folder is not a repository or it has no branch. Tap opens [GitFlowSheet]
 * on a phone and [GitFlowDialog] on desktop/web.
 */
@Composable
fun GitFlowHeaderChip(repo: PocketRepository, dir: String?, agentId: String?, modifier: Modifier = Modifier) {
    if (dir.isNullOrBlank() || !repo.supportsGitFlow) return
    val wide = LocalWideLayout.current
    var branch by remember(dir) { mutableStateOf<GitFlowResult?>(null) }
    var open by remember(dir) { mutableStateOf(false) }
    LaunchedEffect(dir, open) { branch = repo.gitFlow(dir, GIT_FLOW_SUMMARY).takeIf { it.ok && it.isRepo && it.branch != null } }
    val b = branch ?: return
    // Phone: the chip itself is the 48 dp target and opens the bottom sheet. Desktop/web: a short chip
    // opens a compact dialog (the changes panel is the other desktop surface; web has only this one).
    Row(
        modifier.fillMaxWidth().heightIn(min = if (wide) 28.dp else Metric.touch).padding(horizontal = 12.dp, vertical = if (wide) 2.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BranchChip(
            b.branch.orEmpty(), worktree = b.worktree, onClick = { open = true },
            modifier = Modifier.heightIn(min = if (wide) 26.dp else Metric.touch).widthIn(max = if (wide) 360.dp else 230.dp).testTag("header-branch-chip"),
        )
        if (b.files.isNotEmpty()) Text(stringResource(Res.string.gitflow_files_count, b.files.size), color = Tok.muted, fontSize = 11.5.sp, maxLines = 1, softWrap = false)
        if (b.ahead > 0) Text(stringResource(Res.string.gitflow_ahead, b.ahead), color = Tok.ok, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
    }
    if (open) {
        if (wide) GitFlowDialog(repo, dir, agentId) { open = false }
        else GitFlowSheet(repo, dir, agentId) { open = false }
    }
}

/** Desktop/web: centered card, Esc or the scrim closes it. Not a bottom sheet. */
@Composable
private fun GitFlowDialog(repo: PocketRepository, dir: String, agentId: String?, onDismiss: () -> Unit) {
    val esc = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { esc.requestFocus() } }
    Popup(GitFlowWindowPP, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(
            Modifier.fillMaxSize().focusRequester(esc).focusTarget()
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { onDismiss(); true } else false
                }
                .background(Color(0x94000000))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .testTag("gitflow-dialog"),
            contentAlignment = Alignment.Center,
        ) {
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth(0.92f).clip(shape).background(Tok.raised).border(1.dp, Tok.hair, shape)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(Res.string.gitflow_title), color = Tok.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    val closeCd = stringResource(Res.string.close)
                    Box(
                        Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(role = Role.Button, onClick = onDismiss)
                            .semantics { contentDescription = closeCd },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Close, null, tint = Tok.tx2, modifier = Modifier.size(16.dp)) }
                }
                GitFlowSection(repo, dir, wide = true, agentId = agentId, onWorktreeRemoved = onDismiss)
                Box(Modifier.size(8.dp))
            }
        }
    }
}

private object GitFlowWindowPP : PopupPositionProvider {
    override fun calculatePosition(anchor: IntRect, window: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}
