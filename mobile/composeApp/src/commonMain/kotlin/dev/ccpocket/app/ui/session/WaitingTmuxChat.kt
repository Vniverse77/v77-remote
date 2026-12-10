package dev.ccpocket.app.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import dev.ccpocket.app.theme.Space
import dev.ccpocket.app.ui.chat.RoundSendButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.chat.ChatHeader
import dev.ccpocket.app.ui.enterSendsKey
import dev.ccpocket.protocol.TmuxSession
import org.jetbrains.compose.resources.stringResource

const val WAITING_TMUX_TAG = "waiting-tmux-chat"
const val WAITING_TMUX_FIELD_TAG = "waiting-tmux-field"
const val WAITING_TMUX_PENDING_TAG = "waiting-tmux-pending"
const val WAITING_TMUX_TIMEOUT_TAG = "waiting-tmux-timeout"
const val WAITING_TMUX_RETRY_TAG = "waiting-tmux-retry"

/** A session that was just created and has no transcript yet: an empty chat that is replaced by the real one. */
@Composable
internal fun WaitingTmuxChat(repo: PocketRepository) {
    val s = repo.waitingTmux.value ?: return
    WaitingTmuxContent(
        s, onBack = { repo.closeWaitingTmux() },
        pending = repo.waitingTmuxPending.value,
        onSend = { repo.sendWaitingTmuxMessage(it) },
        timedOut = repo.waitingTmuxTimedOut.value,
        onRetry = { repo.retryWaitingTmux() },
    )
}

@Composable
internal fun WaitingTmuxContent(
    session: TmuxSession,
    onBack: () -> Unit,
    pending: String? = null,
    onSend: (String) -> Unit = {},
    timedOut: Boolean = false,
    onRetry: () -> Unit = {},
) {
    val field = rememberTextFieldState()
    val sendTyped = { val t = field.text.toString().trim(); if (t.isNotEmpty()) { onSend(t); field.clearText() } }
    Column(Modifier.fillMaxSize().background(Tok.base).testTag(WAITING_TMUX_TAG)) {
        ChatHeader(
            title = session.label.takeIf { it.isNotBlank() && !it.startsWith("tmux · v77-") } ?: stringResource(Res.string.new_session_title),
            subtitle = null,
            projectName = (session.workdir ?: session.cwd)?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() },
            agentId = session.agent ?: "claude",
            onBack = onBack,
        ) {}
        Box(Modifier.weight(1f).fillMaxSize().padding(24.dp)) {
            if (timedOut) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(Res.string.tmux_waiting_timeout),
                        color = Tok.tx2, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.testTag(WAITING_TMUX_TIMEOUT_TAG),
                    )
                    Text(
                        stringResource(Res.string.action_retry),
                        color = Tok.tx, fontSize = 14.sp,
                        modifier = Modifier.testTag(WAITING_TMUX_RETRY_TAG).padding(top = 12.dp)
                            .clip(RoundedCornerShape(12.dp)).background(Tok.raised).clickable(onClick = onRetry)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            } else if (pending == null) {
                Text(
                    stringResource(Res.string.tmux_waiting_transcript),
                    color = Tok.tx2, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                Row(Modifier.fillMaxWidth().align(Alignment.TopEnd), horizontalArrangement = Arrangement.End) {
                    Text(
                        pending,
                        color = Tok.tx, fontSize = 15.sp, lineHeight = 21.sp,
                        modifier = Modifier.testTag(WAITING_TMUX_PENDING_TAG).widthIn(max = 300.dp)
                            .clip(RoundedCornerShape(16.dp)).background(Tok.raised)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
        val pill = RoundedCornerShape(16.dp)
        Row(
            // the app root pads only top/sides/IME, so this bottom-docked composer owns the nav-bar inset
            // (like the chat composer); with the keyboard up the root's imePadding has consumed it -> zero
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = Space.gutter, vertical = 8.dp)
                .clip(pill).background(Tok.surface).border(1.dp, Tok.hair, pill)
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).heightIn(min = 38.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    state = field,
                    textStyle = TextStyle(color = Tok.tx, fontSize = 15.sp, lineHeight = 21.sp),
                    cursorBrush = SolidColor(Tok.accent),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                    modifier = Modifier.fillMaxWidth().testTag(WAITING_TMUX_FIELD_TAG)
                        // same Enter rule as the chat composer: web and desktop Enter sends, Shift+Enter is a newline
                        .enterSendsKey(
                            enterSends = !dev.ccpocket.app.platformCapabilities().touchFirst,
                            composing = { field.composition != null },
                            onNewline = { field.edit { replace(selection.min, selection.max, "\n") } },
                            onSend = { sendTyped() },
                        ),
                )
                if (field.text.isEmpty()) {
                    Text(stringResource(Res.string.chat_composer_placeholder), color = Tok.muted, fontSize = 15.sp, maxLines = 1)
                }
            }
            RoundSendButton(
                enabled = field.text.isNotBlank(),
                onClick = { sendTyped() },
            )
        }
    }
}
