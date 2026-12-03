package dev.ccpocket.app.ui.tmux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.TmuxSession
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** The agent terminals (claude-rc, agy-rc) at the top of the project list. Nothing when the daemon has none. */
@Composable
fun TmuxSection(repo: PocketRepository) {
    val items = repo.tmuxSessions.toList()
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.tmux_section), color = Tok.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
        )
        items.forEach { TmuxRow(it) { repo.openTmux(it.id) } }
    }
}

@Composable
private fun TmuxRow(s: TmuxSession, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tok.surface)
            .clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.Terminal, null, tint = Tok.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(s.label, color = Tok.tx, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(
                "tmux -L ${s.socket}" + (s.cwd?.let { " · " + it.substringAfterLast('/') } ?: ""),
                color = Tok.tx2, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
            )
        }
        Box(Modifier.size(8.dp).clip(CircleShape).background(Tok.ok))
    }
}

/**
 * Full-screen mirror of one tmux session: the pane as text (polled while open) and an input bar that types
 * into it. Every key sent here is one the user tapped; nothing is resent or queued.
 */
@Composable
fun TmuxScreen(repo: PocketRepository, id: String) {
    val session = repo.tmuxSessions.firstOrNull { it.id == id }
    val screen = repo.tmuxScreens[id]
    var input by remember { mutableStateOf("") }
    LaunchedEffect(id) {
        while (true) { repo.readTmux(id); delay(1_200) }
    }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    // follow the bottom like a terminal does, unless the user scrolled up to read
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(screen?.text) { if (follow) vScroll.scrollTo(vScroll.maxValue) }
    LaunchedEffect(vScroll.value, vScroll.maxValue) { follow = vScroll.maxValue - vScroll.value < 80 }

    Surface(Modifier.fillMaxSize(), color = Tok.base) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.action_back), tint = Tok.accent,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable { repo.closeTmux() }.padding(10.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(session?.label ?: id, color = Tok.tx, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("tmux -L ${session?.socket ?: id.substringBefore(':')}", color = Tok.tx2, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(10.dp))
                    .background(Tok.surface),
            ) {
                when {
                    screen == null -> Text(stringResource(Res.string.tmux_loading), color = Tok.tx2, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    screen.error != null && screen.text.isEmpty() ->
                        Text(stringResource(Res.string.tmux_unreachable), color = Tok.danger, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    else -> Text(
                        screen.text, color = Tok.tx, fontSize = 10.5.sp, lineHeight = 13.sp, fontFamily = FontFamily.Monospace,
                        softWrap = false,
                        modifier = Modifier.fillMaxSize().verticalScroll(vScroll).horizontalScroll(hScroll).padding(8.dp),
                    )
                }
            }
            // named keys a phone keyboard cannot type
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KEYS.forEach { (label, key) -> KeyChip(label) { repo.sendTmux(id, key = key) } }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val sendNow = {
                    repo.sendTmux(id, text = input, enter = true)
                    input = ""
                    follow = true
                }
                OutlinedTextField(
                    input, { input = it },
                    placeholder = { Text(stringResource(Res.string.tmux_input_hint)) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendNow() }),
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.AutoMirrored.Rounded.Send, stringResource(Res.string.tmux_send), tint = Tok.accent,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).clickable { sendNow() }.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(Tok.surface)
            .border(1.dp, Tok.hair, RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Tok.tx, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

/** Chip label → tmux key name (each is in TMUX_KEYS). */
private val KEYS = listOf(
    "Esc" to "Escape", "Enter" to "Enter", "Tab" to "Tab", "⇧Tab" to "BTab", "↑" to "Up", "↓" to "Down",
    "←" to "Left", "→" to "Right", "⌫" to "BSpace", "^C" to "C-c", "^D" to "C-d", "^R" to "C-r", "^O" to "C-o",
)
