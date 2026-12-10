package dev.ccpocket.app.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.ChatRow
import dev.ccpocket.app.data.ImportedThreadState
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.LoadEarlierRow
import dev.ccpocket.app.ui.MessageItem
import dev.ccpocket.app.ui.chat.ChatHeader
import dev.ccpocket.app.ui.chat.ProcessBlockHeader
import dev.ccpocket.app.ui.chat.ProcessMemberSegment
import dev.ccpocket.app.ui.chat.joinPreviousSegment
import dev.ccpocket.app.ui.chat.rememberChatPresentationState
import dev.ccpocket.app.ui.folderName
import dev.ccpocket.app.ui.readableMeasure
import dev.ccpocket.app.ui.rhythmExtraAbove
import dev.ccpocket.app.ui.wideColumnAlignment
import dev.ccpocket.protocol.AgentKind
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

const val IMPORTED_THREAD_TAG = "imported-thread"
const val IMPORTED_THREAD_LIST_TAG = "imported-thread-list"
const val IMPORTED_CONTINUE_TAG = "imported-continue"
const val IMPORTED_HELD_TAG = "imported-held"

/**
 * An imported conversation as a read-only chat (phase 3B, reference 05-imported-history): the finished turns fold into
 * "Worked for 3m 16s ›" (the Phase 2B fold) and the clean answer stays visible. The bar at the bottom replaces the
 * composer: free thread = "Continue here" (starts an agent that resumes it), held thread = read-only with who holds it.
 */
@Composable
internal fun ImportedThreadScreen(repo: PocketRepository) {
    val state = repo.importedThread.value ?: return
    val scope = rememberCoroutineScope()
    ImportedThreadContent(
        state = state,
        onBack = { repo.closeImportedThread() },
        onLoadOlder = { repo.loadOlderThread() },
        onRetry = { repo.retryThread() },
        onContinue = { scope.launch { repo.continueImportedHere() } },
    )
}

@Composable
internal fun ImportedThreadContent(
    state: ImportedThreadState,
    onBack: () -> Unit,
    onLoadOlder: () -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    val presentation = rememberChatPresentationState(state, source = { state.items }, collapse = { true }, live = { false })
    val shown = presentation.presentation
    val agent = remember(state.entry.agent) { AgentKind.entries.firstOrNull { it.name.equals(state.entry.agent, true) } ?: AgentKind.CLAUDE }
    // land on the newest turn once the first page is in
    LaunchedEffect(state, state.loading.value) {
        if (!state.loading.value && state.items.isNotEmpty()) listState.scrollToItem(shown.rows.lastIndex.coerceAtLeast(0), Int.MAX_VALUE)
    }
    // reader reached the top: ask for the page before it (a landed page keeps the reader's place)
    LaunchedEffect(state) {
        snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 && listState.canScrollForward }
            .collect { atTop -> if (atTop && state.hasMore.value) onLoadOlder() }
    }
    LaunchedEffect(state.prependGen.value) {
        val n = state.lastPrependCount
        if (state.prependGen.value > 0 && n > 0) {
            val row = shown.rowOfSource(n).takeIf { it >= 0 } ?: n
            listState.scrollToItem(row + (if (state.hasMore.value) 1 else 0))
        }
    }
    Column(Modifier.fillMaxSize().background(Tok.base).testTag(IMPORTED_THREAD_TAG)) {
        ChatHeader(
            title = state.title.value,
            subtitle = null,
            projectName = folderName(state.entry.path).takeIf { it.isNotBlank() },
            agentId = state.entry.agent,
            onBack = onBack,
        ) {
            ImportedBadge()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading.value && state.items.isEmpty() -> CenterNote(stringResource(Res.string.thread_loading))
                state.error.value != null && state.items.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(threadErrorText(state.error.value!!), color = Tok.tx2, fontSize = 14.sp)
                    Spacer(Modifier.heightIn(min = 12.dp))
                    BarButton(stringResource(Res.string.thread_retry), onRetry, Modifier.testTag("imported-retry"))
                }
                state.items.isEmpty() -> CenterNote(stringResource(Res.string.thread_empty))
                else -> LazyColumn(
                    Modifier.fillMaxSize().padding(horizontal = Space.gutter).testTag(IMPORTED_THREAD_LIST_TAG),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = wideColumnAlignment,
                    contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
                ) {
                    if (state.hasMore.value) item(key = "thread-loader") { LoadEarlierRow(fading = false) }
                    itemsIndexed(shown.rows, key = { _, row -> row.key }) { ri, row ->
                        if (row is ChatRow.ProcessGroup) {
                            Column(Modifier.readableMeasure().padding(top = shown.rhythmExtraAbove(ri)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ProcessBlockHeader(row, shown.items, liveLine = null, cwd = state.entry.path, onToggle = { presentation.toggle(row.groupKey) })
                            }
                            return@itemsIndexed
                        }
                        val orig = row as ChatRow.Original
                        val m = shown.items[orig.sourceIndex]
                        if (orig.groupKey != null) {
                            ProcessMemberSegment(last = orig.last, liveLine = null, modifier = Modifier.joinPreviousSegment(12.dp).readableMeasure()) {
                                MessageItem(m, agent = agent, inProcessBlock = true, processStep = shown.stepState(orig.sourceIndex))
                            }
                            return@itemsIndexed
                        }
                        Column(Modifier.readableMeasure().padding(top = shown.rhythmExtraAbove(ri)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            MessageItem(m, agent = agent)
                        }
                    }
                }
            }
        }
        ImportedThreadBar(state, onContinue)
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(text, color = Tok.muted, fontSize = 13.sp) }
}

@Composable
private fun ImportedBadge() {
    val shape = RoundedCornerShape(999.dp)
    Text(
        stringResource(Res.string.thread_badge_imported),
        color = Tok.tx2, fontSize = 11.sp, fontWeight = FontWeight.Medium, style = tightCenter(11.sp),
        modifier = Modifier.padding(end = 10.dp).clip(shape).border(1.dp, Tok.hair, shape).padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun threadErrorText(code: String): String = stringResource(
    when (code) {
        "not_found" -> Res.string.thread_err_not_found
        "too_large" -> Res.string.thread_err_too_large
        "timeout" -> Res.string.thread_err_timeout
        else -> Res.string.thread_err_unreadable
    },
)

@Composable
private fun BarButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = 40.dp).clip(shape).background(if (enabled) Tok.accent else Tok.raised)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) Tok.base else Tok.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = tightCenter(14.sp))
    }
}

/** Replaces the composer: a held thread says who holds it (read-only); a free thread offers "Continue here". */
@Composable
internal fun ImportedThreadBar(state: ImportedThreadState, onContinue: () -> Unit, modifier: Modifier = Modifier) {
    val holder = state.heldBy.value
    Column(
        modifier.fillMaxWidth().background(Tok.surface).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (holder != null) {
                    Text(stringResource(Res.string.thread_held_title), color = Tok.tx, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag(IMPORTED_HELD_TAG))
                    Text(stringResource(Res.string.thread_held_by, holder), color = Tok.tx2, fontSize = 12.5.sp)
                } else {
                    Text(stringResource(Res.string.thread_free_title), color = Tok.tx, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(Res.string.thread_free_hint), color = Tok.tx2, fontSize = 12.5.sp)
                }
            }
            if (holder == null) {
                BarButton(
                    stringResource(if (state.continuing.value) Res.string.thread_continuing else Res.string.continue_here),
                    onContinue, Modifier.testTag(IMPORTED_CONTINUE_TAG), enabled = !state.continuing.value,
                )
            }
        }
        state.continueError.value?.let { Text(stringResource(Res.string.thread_continue_failed), color = Tok.warn, fontSize = 12.sp) }
    }
}
