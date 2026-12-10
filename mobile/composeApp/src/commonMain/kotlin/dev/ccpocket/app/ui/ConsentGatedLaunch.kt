package dev.ccpocket.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.ccpocket.app.pairing.pairingConfirmTarget
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.pair_confirm_accept
import dev.ccpocket.app.resources.pair_confirm_body
import dev.ccpocket.app.resources.pair_confirm_body_code
import dev.ccpocket.app.resources.pair_confirm_cancel
import dev.ccpocket.app.resources.pair_confirm_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.ccpocket.app.DeepLink
import dev.ccpocket.app.PushRoute
import dev.ccpocket.app.SessionRoute
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.telemetry.TelEvent
import dev.ccpocket.app.telemetry.Telemetry
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The app root's launch-time work, held behind the one-time data disclosure (App Review 5.1.2(i) — see
 * docs/APP-STORE-REJECTIONS.md R4: data leaves the device only after the user agreed).
 *
 * The consent screen gates what RENDERS, but these effects sit above it: the app_launch event, the reconnect of
 * an already-paired computer, and the routes the OS hands in — a `ccpocket://` link (pairing redeems over the
 * network on sight) and a tapped push (it connects to open its session). Until consent they do nothing, and a
 * route that arrived meanwhile — the system camera cold-starting the app on a pairing QR — stays parked in its
 * flow and is handled the moment the user agrees, not dropped. Consent never reverts, so for anyone who already
 * accepted every effect runs at first composition exactly as before.
 */
@Composable
internal fun ConsentGatedLaunchEffects(
    repo: PocketRepository,
    links: MutableStateFlow<String?> = DeepLink.pending,
    pushes: MutableStateFlow<SessionRoute?> = PushRoute.pending,
) {
    val consented = repo.privacyConsented.value
    LaunchedEffect(consented) {
        if (!consented) return@LaunchedEffect
        Telemetry.track(TelEvent.AppLaunch)
        if (repo.paired.value != null) repo.startRelay() // already paired -> straight to the list
    }
    // §7: ONE parse for every entry point — a deep link must never redeem on sight.
    // A link that would PAIR this phone never runs on sight: any web page or app can fire a v77remote:// link, so
    // the user first sees where it pairs to and must tap Pair (security review S2 / M7). Other links route as before.
    val link by links.collectAsState()
    var confirming by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(link, consented) {
        if (!consented) return@LaunchedEffect
        val l = link ?: return@LaunchedEffect
        links.value = null
        if (pairingConfirmTarget(l) != null) confirming = l else repo.handleIncomingLink(l)
    }
    confirming?.let { pending ->
        val host = pairingConfirmTarget(pending).orEmpty()
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(stringResource(Res.string.pair_confirm_title)) },
            text = {
                Text(
                    if (host.isEmpty()) stringResource(Res.string.pair_confirm_body_code)
                    else stringResource(Res.string.pair_confirm_body, host),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { confirming = null; repo.handleIncomingLink(pending) },
                    modifier = Modifier.testTag("pair-confirm-accept"),
                ) { Text(stringResource(Res.string.pair_confirm_accept)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirming = null },
                    modifier = Modifier.testTag("pair-confirm-cancel"),
                ) { Text(stringResource(Res.string.pair_confirm_cancel)) }
            },
        )
    }
    // a tapped task-complete push deep-links straight into its session (connecting first if needed)
    val push by pushes.collectAsState()
    LaunchedEffect(push, consented) {
        if (consented) push?.let { repo.requestOpenSession(it.workdir, it.sessionId); pushes.value = null }
    }
}
