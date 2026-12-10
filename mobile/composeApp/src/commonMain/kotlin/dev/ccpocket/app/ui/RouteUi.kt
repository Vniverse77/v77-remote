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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.theme.tightCenter
import dev.ccpocket.app.ui.session.Hairline
import dev.ccpocket.protocol.ROUTE_LAN
import dev.ccpocket.protocol.ROUTE_PREF_AUTO
import dev.ccpocket.protocol.ROUTE_PREF_LAN
import dev.ccpocket.protocol.ROUTE_PREF_TAILSCALE
import dev.ccpocket.protocol.ROUTE_TAILSCALE
import org.jetbrains.compose.resources.stringResource

/** The settings override values, in display order. */
internal val ROUTE_PREF_CHOICES = listOf(ROUTE_PREF_AUTO, ROUTE_PREF_LAN, ROUTE_PREF_TAILSCALE)

/** Which route label to show for [PocketRepository.activeRoute]; null = nothing to show. */
@Composable
internal fun routeLabel(active: String?): String? = when (active) {
    ROUTE_LAN -> stringResource(Res.string.route_lan)
    ROUTE_TAILSCALE -> stringResource(Res.string.route_tailscale)
    PocketRepository.ROUTE_VIA_RELAY -> stringResource(Res.string.route_relay)
    PocketRepository.ROUTE_DIRECT_LEGACY -> stringResource(Res.string.route_direct)
    else -> null
}

/** A small dot + label chip naming the path the live link uses. Shows nothing while no link is up. */
@Composable
internal fun ActiveRouteChip(active: String?, modifier: Modifier = Modifier) {
    val label = routeLabel(active) ?: return
    val dot = if (active == PocketRepository.ROUTE_VIA_RELAY) Tok.tx2 else Tok.ok
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Tok.surface).border(1.dp, Tok.hair, RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
        Text(label, color = Tok.tx2, fontSize = 11.5.sp, style = tightCenter(11.5.sp))
    }
}

/**
 * Route auto-select settings: the active route and the manual override (Auto = LAN first, else Tailscale).
 * The override rows appear only when the connected daemon advertised route support; an older daemon keeps
 * its single direct address and shows just the active route.
 */
@Composable
internal fun RouteSection(repo: PocketRepository) {
    val paired = repo.paired.value ?: return
    SectionLabel(stringResource(Res.string.route_section))
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.route_active), color = Tok.tx2, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        ActiveRouteChip(repo.activeRoute.value)
    }
    if (!repo.routeSelectSupported.value) {
        Text(stringResource(Res.string.route_old_daemon), color = Tok.muted, fontSize = 11.5.sp, lineHeight = 16.sp)
        return
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Tok.surface)
            .border(1.dp, Tok.hair, RoundedCornerShape(10.dp)),
    ) {
        ROUTE_PREF_CHOICES.forEachIndexed { i, pref ->
            if (i > 0) Hairline(Modifier.padding(horizontal = 12.dp))
            val sel = paired.routePref == pref
            val label = when (pref) {
                ROUTE_PREF_LAN -> stringResource(Res.string.route_pref_lan)
                ROUTE_PREF_TAILSCALE -> stringResource(Res.string.route_pref_tailscale)
                else -> stringResource(Res.string.route_pref_auto)
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) { selected = sel }
                    .clickable(role = Role.RadioButton) { repo.setRoutePreference(pref) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label, color = if (sel) Tok.accent else Tok.tx, fontSize = 13.sp, lineHeight = 18.sp,
                    fontWeight = if (sel) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                if (sel) Text("✓", color = Tok.accent, fontSize = 13.5.sp, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
    Text(stringResource(Res.string.route_hint), color = Tok.muted, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp))
}
