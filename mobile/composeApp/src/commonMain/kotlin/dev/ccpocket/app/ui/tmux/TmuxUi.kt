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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import dev.ccpocket.app.theme.Metric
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
        items.forEach { s ->
            TmuxRow(s) { repo.openTmux(s) }
            if (repo.tmuxUnresolved.value == s.id) {
                Text(stringResource(Res.string.tmux_unresolved), color = Tok.tx2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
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

/** The pane's state, re-read about every 1.5 s while the chat is open. Only [TmuxPaneState] leaves this: no terminal text is shown. */
@Composable
fun rememberTmuxPane(repo: PocketRepository, id: String): TmuxPaneState {
    LaunchedEffect(id) { while (true) { repo.readTmux(id, 40); delay(1_500) } }
    val text = repo.tmuxScreens[id]?.text
    return remember(text) { TmuxPaneState.parse(text) }
}

/** Chat header trailing controls of an agent terminal: a spinner while the agent works and a ⋮ menu. */
@Composable
fun TmuxHeaderActions(repo: PocketRepository, id: String, busy: Boolean, onDetails: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Tok.accent)
    Box {
        Box(Modifier.size(Metric.touch).clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreVert, stringResource(Res.string.tmux_more), tint = Tok.tx2, modifier = Modifier.size(22.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(Res.string.tmux_refresh)) }, onClick = { open = false; repo.refreshTmux(); repo.readTmux(id, 40) })
            DropdownMenuItem(text = { Text(stringResource(Res.string.tmux_details)) }, onClick = { open = false; onDetails() })
        }
    }
}

/** The "+" of the composer: opens [TmuxActionsPanel]. */
@Composable
fun TmuxPlusButton(open: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(Metric.touch).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Add, stringResource(Res.string.tmux_actions), tint = if (open) Tok.accent else Tok.tx2, modifier = Modifier.size(24.dp))
    }
}

/** Current mode as a small chip (tap = Shift+Tab, the agent's own mode cycle). */
@Composable
fun TmuxModeChip(repo: PocketRepository, id: String, mode: String?) {
    if (mode == null) return
    Box(
        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, Tok.hair, RoundedCornerShape(16.dp))
            .clickable { repo.sendTmux(id, key = "BTab") }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(mode, color = Tok.tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/**
 * GUI actions of an agent chat, each one a tmux key or command in the background: change mode, slash commands,
 * interrupt, and the dialog keys. One tap = one send; nothing is queued or retried.
 */
@Composable
fun TmuxActionsPanel(repo: PocketRepository, id: String, mode: String?, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(Tok.surface).border(1.dp, Tok.hair, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ActionRow(stringResource(Res.string.tmux_change_mode), mode) { repo.sendTmux(id, key = "BTab"); onDone() }
        Text(stringResource(Res.string.tmux_commands), color = Tok.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            COMMANDS.forEach { c -> KeyChip(c) { repo.sendTmux(id, text = c, enter = true); onDone() } }
        }
        ActionRow(stringResource(Res.string.tmux_interrupt), "Ctrl+C") { repo.sendTmux(id, key = "C-c"); onDone() }
        Text(stringResource(Res.string.tmux_dialog_keys), color = Tok.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        NavKeys(repo, id)
    }
}

@Composable
private fun ActionRow(title: String, value: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Tok.tx, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (value != null) Text(value, color = Tok.tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
    }
}

@Composable
private fun NavKeys(repo: PocketRepository, id: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("↑" to "Up", "↓" to "Down", "Enter" to "Enter", "Esc" to "Escape").forEach { (l, k) -> KeyChip(l) { repo.sendTmux(id, key = k) } }
    }
}

/** "The agent is asking something": the dialog's question with its options as buttons, else the text plus the dialog keys. */
@Composable
fun TmuxDialogCard(repo: PocketRepository, id: String, dialog: TmuxDialog) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(Tok.surface).border(1.dp, Tok.accent, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.tmux_asking), color = Tok.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (dialog.text.isNotBlank()) Text(dialog.text, color = Tok.tx2, fontSize = 13.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
        dialog.options.forEach { o ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(Tok.raised)
                    .clickable { repo.sendTmux(id, text = o.key) }.padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(o.label, color = Tok.tx, fontSize = 14.sp) }
        }
        NavKeys(repo, id)
    }
}

private val COMMANDS = listOf("/compact", "/clear", "/model", "/help", "/resume", "/status")

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(Tok.raised)
            .border(1.dp, Tok.hair, RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Tok.tx, fontSize = 13.sp) }
}
