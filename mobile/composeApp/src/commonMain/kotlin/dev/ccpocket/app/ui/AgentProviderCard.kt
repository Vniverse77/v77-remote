package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.agent_card_binary_auto
import dev.ccpocket.app.resources.agent_card_binary_custom
import dev.ccpocket.app.resources.agent_card_binary_edit
import dev.ccpocket.app.resources.agent_card_binary_hint
import dev.ccpocket.app.resources.agent_card_binary_invalid
import dev.ccpocket.app.resources.agent_card_binary_missing
import dev.ccpocket.app.resources.agent_card_binary_reset
import dev.ccpocket.app.resources.agent_card_binary_save
import dev.ccpocket.app.resources.agent_card_binary_title
import dev.ccpocket.app.resources.agent_card_install_title
import dev.ccpocket.app.resources.agent_card_run_there
import dev.ccpocket.app.resources.agent_card_open_page
import dev.ccpocket.app.resources.agent_card_open_page_caption
import dev.ccpocket.app.resources.agent_install_arch
import dev.ccpocket.app.resources.agent_install_npm
import dev.ccpocket.app.resources.agent_install_official_page
import dev.ccpocket.app.resources.agent_install_official_script
import dev.ccpocket.app.resources.agent_card_signin_title
import dev.ccpocket.app.resources.agent_ob_copied
import dev.ccpocket.app.resources.agent_ob_copy_cmd
import dev.ccpocket.app.resources.agent_ob_status_not_installed
import dev.ccpocket.app.resources.agent_ob_status_ready
import dev.ccpocket.app.resources.agent_ob_status_signin
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.AgentInstallOption
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** The three states a provider can be in. */
internal enum class ProviderState { READY, NEEDS_SIGN_IN, NOT_INSTALLED }

internal val AgentInfo.providerState: ProviderState
    get() = when {
        !installed -> ProviderState.NOT_INSTALLED
        loggedIn == false -> ProviderState.NEEDS_SIGN_IN
        else -> ProviderState.READY
    }

/** Install options to show: the daemon's list, or its single legacy hint as one unlabeled option. */
internal fun AgentInfo.installOptions(): List<AgentInstallOption> =
    installCommands.ifEmpty { installHint?.takeIf { it.isNotBlank() }?.let { listOf(AgentInstallOption("", it)) }.orEmpty() }

/**
 * One provider as a V77 card: logo, name, version, a state chip, and exactly the help that state needs
 * (install commands / sign-in command) plus the optional executable-path override. Stateless apart from
 * the copy flash and the path editor; used by the first-run screen and Settings > Providers.
 */
@Composable
internal fun AgentProviderCard(
    agent: AgentInfo,
    modifier: Modifier = Modifier,
    binaryError: String? = null,
    onSetBinary: ((String?) -> Unit)? = null,
) {
    val state = agent.providerState
    val shape = RoundedCornerShape(Metric.radius)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .padding(14.dp)
            .testTag("provider-card-${agent.id}"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AgentIconBadge(agent.id, agent.displayName, active = state != ProviderState.NOT_INSTALLED)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    agent.displayName, color = if (agent.installed) Tok.tx else Tok.tx2, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, style = tightCenter(15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val sub = agent.version?.takeIf { it.isNotBlank() }
                val acct = agent.account?.takeIf { it.isNotBlank() && state == ProviderState.READY }
                if (sub != null || acct != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        sub?.let { Text(it, color = Tok.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1) }
                        if (sub != null && acct != null) Text("·", color = Tok.muted, fontSize = 12.sp)
                        acct?.let { Text(it, color = Tok.tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            StateChip(state, Modifier.testTag("provider-state-${agent.id}"))
        }

        when (state) {
            ProviderState.NOT_INSTALLED -> {
                val opts = agent.installOptions()
                if (opts.isNotEmpty()) {
                    CommandBlock(stringResource(Res.string.agent_card_install_title), opts)
                }
            }
            ProviderState.NEEDS_SIGN_IN -> CommandBlock(
                stringResource(Res.string.agent_card_signin_title),
                listOf(AgentInstallOption("", agent.signInCommand?.takeIf { it.isNotBlank() } ?: agent.id)),
            )
            ProviderState.READY -> Unit
        }

        if (onSetBinary != null && agent.binaryOverridable) {
            BinaryPathEditor(agent, binaryError, onSetBinary)
        }
    }
}

@Composable
private fun StateChip(state: ProviderState, modifier: Modifier = Modifier) {
    val (label, color) = when (state) {
        ProviderState.READY -> stringResource(Res.string.agent_ob_status_ready) to Tok.ok
        ProviderState.NEEDS_SIGN_IN -> stringResource(Res.string.agent_ob_status_signin) to Tok.warn
        ProviderState.NOT_INSTALLED -> stringResource(Res.string.agent_ob_status_not_installed) to Tok.muted
    }
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier.clip(shape).background(color.copy(alpha = 0.12f)).border(1.dp, color.copy(alpha = 0.35f), shape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium, style = tightCenter(12.sp), maxLines = 1)
    }
}

@Composable
private fun CommandBlock(title: String, options: List<AgentInstallOption>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Tok.tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        val linkOnly = options.isNotEmpty() && options.all { isUrlOption(it) }
        Text(
            stringResource(if (linkOnly) Res.string.agent_card_open_page_caption else Res.string.agent_card_run_there),
            color = Tok.muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
        options.forEach { o ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isUrlOption(o)) {
                    LinkCopyRow(o.command)
                } else {
                    if (o.label.isNotBlank()) Text(installLabel(o.label).uppercase(), color = Tok.tx2, style = TypeRole.label)
                    CommandCopyRow(o.command)
                }
            }
        }
    }
}

private fun isUrlOption(o: AgentInstallOption): Boolean =
    (o.command.startsWith("https://") || o.command.startsWith("http://")) && o.command.none { it.isWhitespace() }

/** The daemon sends English install-option labels; show them in the app's language (unknown ones stay as sent). */
@Composable
private fun installLabel(label: String): String = when (label) {
    "Official script" -> stringResource(Res.string.agent_install_official_script)
    "npm" -> stringResource(Res.string.agent_install_npm)
    "Arch (AUR)" -> stringResource(Res.string.agent_install_arch)
    "Official page" -> stringResource(Res.string.agent_install_official_page)
    else -> label
}

/** A URL option: a tappable "Open the official page" row that shows the address, with the same copy button. */
@Composable
private fun LinkCopyRow(url: String) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    Text(stringResource(Res.string.agent_install_official_page).uppercase(), color = Tok.tx2, style = TypeRole.label)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.agent_card_open_page), color = Tok.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.heightIn(min = 36.dp).clickable(role = Role.Button) { runCatching { uriHandler.openUri(url) } }
                .wrapContentHeight(Alignment.CenterVertically).testTag("open-install-page"),
        )
        CommandCopyRow(url)
    }
}

@Composable
internal fun CommandCopyRow(command: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val shape = RoundedCornerShape(Metric.radiusS)
    Row(
        modifier.fillMaxWidth().clip(shape).background(Tok.base).border(1.dp, Tok.hair, shape)
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(command, color = Tok.tx, fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 16.sp, modifier = Modifier.weight(1f))
        val btn = RoundedCornerShape(7.dp)
        Row(
            Modifier.heightIn(min = 32.dp).clip(btn).background(Tok.raised)
                .border(1.dp, if (copied) Tok.ok.copy(alpha = 0.45f) else Tok.hair, btn)
                .clickable(role = Role.Button) { clipboard.setText(AnnotatedString(command)); copied = true }
                .padding(horizontal = 9.dp).testTag("copy-cmd"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null, tint = if (copied) Tok.ok else Tok.tx2, modifier = Modifier.size(13.dp))
            Text(
                stringResource(if (copied) Res.string.agent_ob_copied else Res.string.agent_ob_copy_cmd),
                color = if (copied) Tok.ok else Tok.tx2, fontSize = 12.sp, fontWeight = FontWeight.Medium, style = tightCenter(12.sp), maxLines = 1,
            )
        }
    }
}

@Composable
private fun BinaryPathEditor(agent: AgentInfo, error: String?, onSet: (String?) -> Unit) {
    var editing by remember(agent.id) { mutableStateOf(false) }
    var text by remember(agent.id, agent.binaryOverride) { mutableStateOf(agent.binaryOverride.orEmpty()) }
    val shape = RoundedCornerShape(Metric.radiusS)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { editing = !editing }.heightIn(min = 36.dp).testTag("binary-toggle-${agent.id}"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(stringResource(Res.string.agent_card_binary_title), color = Tok.tx2, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Text(
                    agent.binaryPath?.let { it } ?: stringResource(Res.string.agent_card_binary_missing),
                    color = Tok.muted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                if (agent.binaryOverride != null) stringResource(Res.string.agent_card_binary_custom) else stringResource(Res.string.agent_card_binary_auto),
                color = Tok.muted, fontSize = 11.5.sp,
            )
            Text(stringResource(Res.string.agent_card_binary_edit), color = Tok.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        }
        if (editing) {
            Text(stringResource(Res.string.agent_card_binary_hint), color = Tok.muted, fontSize = 12.sp, lineHeight = 17.sp)
            Box(
                Modifier.fillMaxWidth().clip(shape).background(Tok.base).border(1.dp, if (error != null) Tok.danger else Tok.hair, shape)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    textStyle = TextStyle(color = Tok.tx, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(Tok.accent),
                    modifier = Modifier.fillMaxWidth().testTag("binary-field-${agent.id}"),
                )
            }
            if (error != null) Text(stringResource(Res.string.agent_card_binary_invalid), color = Tok.danger, fontSize = 12.sp, modifier = Modifier.testTag("binary-error-${agent.id}"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(stringResource(Res.string.agent_card_binary_save), primary = true, enabled = text.isNotBlank(), tag = "binary-save-${agent.id}") { onSet(text.trim()) }
                if (agent.binaryOverride != null) {
                    PillButton(stringResource(Res.string.agent_card_binary_reset), primary = false, enabled = true, tag = "binary-reset-${agent.id}") { text = ""; onSet(null) }
                }
            }
        }
    }
}

@Composable
private fun PillButton(label: String, primary: Boolean, enabled: Boolean, tag: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Metric.radiusS)
    Box(
        Modifier.heightIn(min = 38.dp).alpha(if (enabled) 1f else 0.45f).clip(shape)
            .background(if (primary) Tok.accent else Tok.raised)
            .then(if (primary) Modifier else Modifier.border(1.dp, Tok.hair, shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (primary) Tok.base else Tok.tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, style = tightCenter(13.sp), maxLines = 1)
    }
}
