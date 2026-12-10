package dev.ccpocket.app.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.chat.ChatHeader
import dev.ccpocket.protocol.TmuxSession
import org.jetbrains.compose.resources.stringResource

const val WAITING_TMUX_TAG = "waiting-tmux-chat"

/** A session that was just created and has no transcript yet: an empty chat that is replaced by the real one. */
@Composable
internal fun WaitingTmuxChat(repo: PocketRepository) {
    val s = repo.waitingTmux.value ?: return
    WaitingTmuxContent(s, onBack = { repo.closeWaitingTmux() })
}

@Composable
internal fun WaitingTmuxContent(session: TmuxSession, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Tok.base).testTag(WAITING_TMUX_TAG)) {
        ChatHeader(
            title = session.label.ifBlank { stringResource(Res.string.new_session_title) },
            subtitle = null,
            projectName = (session.workdir ?: session.cwd)?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() },
            agentId = session.agent ?: "claude",
            onBack = onBack,
        ) {}
        Box(Modifier.weight(1f).fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(Res.string.tmux_waiting_transcript),
                color = Tok.tx2, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
        }
    }
}
