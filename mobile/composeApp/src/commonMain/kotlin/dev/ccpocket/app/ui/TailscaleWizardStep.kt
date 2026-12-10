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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.ts_checking
import dev.ccpocket.app.resources.ts_ip_label
import dev.ccpocket.app.resources.ts_login_body
import dev.ccpocket.app.resources.ts_login_hint
import dev.ccpocket.app.resources.ts_missing_body
import dev.ccpocket.app.resources.ts_qr_caption
import dev.ccpocket.app.resources.ts_ready_body
import dev.ccpocket.app.resources.ts_recheck
import dev.ccpocket.app.resources.ts_tailnet_label
import dev.ccpocket.app.theme.Metric
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.TypeRole
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.entry.CopyableCommand
import dev.ccpocket.protocol.TAILSCALE_OS_LINUX
import dev.ccpocket.protocol.tailscaleLoginCommand
import dev.ccpocket.protocol.TAILSCALE_LOGGED_OUT
import dev.ccpocket.protocol.TAILSCALE_MISSING
import dev.ccpocket.protocol.TAILSCALE_READY
import dev.ccpocket.protocol.TailscaleStatus
import dev.ccpocket.protocol.tailscaleInstallCommand
import org.jetbrains.compose.resources.stringResource

/**
 * QR of the Tailscale install page. Desktop only: other targets draw nothing, and the command stays.
 * The payload is a public URL. Nothing here starts an install.
 */
@Composable
internal expect fun TailscaleInstallQr(description: String, modifier: Modifier = Modifier)

/** True only where [TailscaleInstallQr] actually paints a matrix (the desktop app). */
internal expect fun tailscaleInstallQrAvailable(): Boolean

/**
 * Unknown future states read as "not signed in": telling the operator to reinstall would be the wrong hint.
 */
internal fun tailscaleWizardKind(state: String): String = when (state) {
    TAILSCALE_READY -> TAILSCALE_READY
    TAILSCALE_MISSING -> TAILSCALE_MISSING
    else -> TAILSCALE_LOGGED_OUT
}

/**
 * The Tailscale step of the first-run wizard. Copy and "check again" only — install and `tailscale up`
 * are instructions for the computer, never actions this screen runs.
 */
@Composable
fun TailscaleWizardBody(
    status: TailscaleStatus?,
    loading: Boolean,
    wide: Boolean,
    onRecheck: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().testTag("tailscale-step"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (loading && status == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Tok.accent)
                Text(
                    stringResource(Res.string.ts_checking),
                    color = Tok.tx2,
                    fontSize = 14.sp,
                    style = tightCenter(14.sp),
                )
            }
            return@Column
        }
        val current = status ?: return@Column
        when (tailscaleWizardKind(current.state)) {
            TAILSCALE_READY -> ReadyBlock(current)
            TAILSCALE_MISSING -> InstructionBlock(
                body = stringResource(Res.string.ts_missing_body),
                command = tailscaleInstallCommand(current.os),
                commandTag = "tailscale-install-cmd",
                showQr = wide && tailscaleInstallQrAvailable(),
                loading = loading,
                wide = wide,
                onRecheck = onRecheck,
            )
            else -> InstructionBlock(
                body = stringResource(Res.string.ts_login_body),
                command = tailscaleLoginCommand(current.os),
                hint = if (current.os == TAILSCALE_OS_LINUX) stringResource(Res.string.ts_login_hint) else null,
                commandTag = "tailscale-login-cmd",
                showQr = false,
                loading = loading,
                wide = wide,
                onRecheck = onRecheck,
            )
        }
    }
}

@Composable
private fun ReadyBlock(status: TailscaleStatus) {
    Text(
        stringResource(Res.string.ts_ready_body),
        color = Tok.tx2,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    status.tailnet?.let { FactRow(stringResource(Res.string.ts_tailnet_label), it, "tailscale-name") }
    status.ip?.let { FactRow(stringResource(Res.string.ts_ip_label), it, "tailscale-ip") }
}

@Composable
private fun FactRow(label: String, value: String, tag: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, color = Tok.muted, fontSize = 13.sp, modifier = Modifier.weight(0.34f))
        Text(
            value,
            color = Tok.tx,
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.66f),
        )
    }
}

@Composable
private fun InstructionBlock(
    body: String,
    command: String,
    commandTag: String,
    hint: String? = null,
    showQr: Boolean,
    loading: Boolean,
    wide: Boolean,
    onRecheck: () -> Unit,
) {
    Text(body, color = Tok.tx2, fontSize = 14.sp, lineHeight = 20.sp)
    CopyableCommand(command, Modifier.testTag(commandTag))
    hint?.let { Text(it, color = Tok.muted, style = TypeRole.caption, modifier = Modifier.testTag("tailscale-login-hint")) }
    if (showQr) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TailscaleInstallQr(
                stringResource(Res.string.ts_qr_caption),
                Modifier.size(112.dp).clip(RoundedCornerShape(8.dp)).testTag("tailscale-qr"),
            )
            Text(
                stringResource(Res.string.ts_qr_caption),
                color = Tok.muted,
                style = TypeRole.caption,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    val shape = RoundedCornerShape(Metric.radiusS)
    Box(
        Modifier
            .then(if (wide) Modifier else Modifier.fillMaxWidth())
            .heightIn(min = Metric.touch)
            .clip(shape)
            .background(Tok.surface)
            .border(1.dp, Tok.hair, shape)
            .clickable(enabled = !loading, role = Role.Button, onClick = onRecheck)
            .padding(horizontal = 16.dp)
            .testTag("tailscale-recheck"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(Res.string.ts_recheck),
            color = if (loading) Tok.muted else Tok.tx,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            style = tightCenter(14.sp),
        )
    }
}
