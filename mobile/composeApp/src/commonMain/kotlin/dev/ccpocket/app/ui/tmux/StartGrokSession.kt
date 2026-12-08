package dev.ccpocket.app.ui.tmux

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.cancel
import dev.ccpocket.app.resources.tmux_new_grok
import dev.ccpocket.app.resources.tmux_new_grok_folder
import dev.ccpocket.app.resources.tmux_new_grok_hint
import dev.ccpocket.app.resources.tmux_new_grok_start
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.AgentGlyph
import dev.ccpocket.app.ui.agentColor
import dev.ccpocket.protocol.AgentKind
import org.jetbrains.compose.resources.stringResource

/**
 * "New Grok session" on the home screen's own-computer section: asks for a folder and sends
 * [dev.ccpocket.protocol.StartTmuxSession]. The daemon starts `grok --permission-mode default` in its own tmux
 * socket; the new session then appears in the list like the always-on ones. Nothing is auto-approved.
 */
@Composable
internal fun StartGrokSessionButton(repo: PocketRepository, modifier: Modifier = Modifier) {
    var asking by remember { mutableStateOf(false) }
    val starting = repo.tmuxStarting.value
    val shape = RoundedCornerShape(12.dp)
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape)
                .border(1.dp, agentColor(AgentKind.GROK).copy(alpha = 0.42f), shape)
                .clickable(role = Role.Button, enabled = !starting) { asking = true }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AgentGlyph(AgentKind.GROK, size = 18)
            Text(stringResource(Res.string.tmux_new_grok), color = Tok.tx, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (starting) CircularProgressIndicator(Modifier.size(16.dp), color = Tok.tx2, strokeWidth = 2.dp)
        }
        repo.tmuxStartError.value?.let { err ->
            Text(err, color = Tok.warn, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        }
    }
    if (asking) {
        var folder by remember { mutableStateOf("~") }
        AlertDialog(
            onDismissRequest = { asking = false },
            containerColor = Tok.raised,
            titleContentColor = Tok.tx,
            textContentColor = Tok.tx2,
            title = { Text(stringResource(Res.string.tmux_new_grok)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.tmux_new_grok_folder)) },
                    )
                    Text(stringResource(Res.string.tmux_new_grok_hint), fontSize = 13.sp)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { asking = false; repo.startTmuxSession("grok", folder.trim().ifEmpty { "~" }) },
                ) { Text(stringResource(Res.string.tmux_new_grok_start), color = Tok.accent) }
            },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(Res.string.cancel), color = Tok.muted) } },
        )
    }
}
