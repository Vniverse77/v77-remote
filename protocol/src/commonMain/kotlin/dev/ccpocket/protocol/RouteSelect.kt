package dev.ccpocket.protocol

import kotlinx.serialization.Serializable

// Route auto-select (V77 Remote). The app dials a paired computer directly on its Tailscale address; the
// tailnet broker remains the fallback. Network policy: Tailscale only, never a public relay, never LAN.
// An old daemon omits [DaemonInfo.routes]; the app then keeps the single [DaemonInfo.lanUrl] path and
// hides the override. A `lan` route sent by an older daemon is ignored.

/** [HostRoute.kind]: the computer's Tailscale IPv4 (100.64.0.0/10). */
const val ROUTE_TAILSCALE = "tailscale"

/** [PairedDaemon] preference and the settings row: the automatic choice. */
const val ROUTE_PREF_AUTO = "auto"

/** Settings override: dial the Tailscale address. */
const val ROUTE_PREF_TAILSCALE = "tailscale"

/** One direct websocket the daemon is actually listening on. [kind] is [ROUTE_TAILSCALE]. */
@Serializable
data class HostRoute(
    val kind: String = "",
    val url: String = "",
)

/** Unknown or blank preferences (including a stored legacy "lan") read as Auto. */
fun parseRoutePreference(raw: String?): String = when (raw?.trim()?.lowercase()) {
    ROUTE_PREF_TAILSCALE -> ROUTE_PREF_TAILSCALE
    else -> ROUTE_PREF_AUTO
}

/** The [HostRoute.kind] of [url] when it is one of [routes]; null when it is the legacy single address. */
fun routeKindOf(url: String?, routes: List<HostRoute>): String? =
    url?.takeIf { it.isNotBlank() }?.let { want ->
        routes.firstOrNull { it.url == want }?.kind?.takeIf { it == ROUTE_TAILSCALE }
    }

/**
 * Direct URLs to try, in order, before the tailnet broker: the Tailscale address. An empty [routes] list
 * (or one with no Tailscale entry) is an old daemon: the single [legacyDirectUrl], unchanged.
 */
fun routeDialPlan(preference: String, routes: List<HostRoute>, legacyDirectUrl: String?): List<String> {
    val ts = routes.firstOrNull { it.kind == ROUTE_TAILSCALE && it.url.isNotBlank() }?.url
    if (ts != null) return listOf(ts)
    return listOfNotNull(legacyDirectUrl?.takeIf { it.isNotBlank() })
}
