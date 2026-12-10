package dev.ccpocket.protocol

import kotlinx.serialization.Serializable

// Route auto-select (V77 Remote 0.4). The app dials a paired computer directly: LAN when that address
// is reachable, otherwise the computer's Tailscale address. The tailnet broker remains the last resort.
// No cloud account and no public relay. An old daemon omits [DaemonInfo.routes]; the app then keeps the
// single [DaemonInfo.lanUrl] path and hides the override.

/** [HostRoute.kind]: a private RFC1918 address on the computer's own network. */
const val ROUTE_LAN = "lan"

/** [HostRoute.kind]: the computer's Tailscale IPv4 (100.64.0.0/10). */
const val ROUTE_TAILSCALE = "tailscale"

/** [PairedDaemon] preference and the settings row: try LAN, then Tailscale. */
const val ROUTE_PREF_AUTO = "auto"

/** Settings override: dial the LAN address and do not try the Tailscale direct address first. */
const val ROUTE_PREF_LAN = "lan"

/** Settings override: dial Tailscale and do not try the LAN address. */
const val ROUTE_PREF_TAILSCALE = "tailscale"

/** One direct websocket the daemon is actually listening on. [kind] is [ROUTE_LAN] or [ROUTE_TAILSCALE]. */
@Serializable
data class HostRoute(
    val kind: String = "",
    val url: String = "",
)

/** Unknown or blank preferences read as Auto. */
fun parseRoutePreference(raw: String?): String = when (raw?.trim()?.lowercase()) {
    ROUTE_PREF_LAN -> ROUTE_PREF_LAN
    ROUTE_PREF_TAILSCALE -> ROUTE_PREF_TAILSCALE
    else -> ROUTE_PREF_AUTO
}

/** The [HostRoute.kind] of [url] when it is one of [routes]; null when it is the legacy single address. */
fun routeKindOf(url: String?, routes: List<HostRoute>): String? =
    url?.takeIf { it.isNotBlank() }?.let { want ->
        routes.firstOrNull { it.url == want }?.kind?.takeIf { it == ROUTE_LAN || it == ROUTE_TAILSCALE }
    }

/**
 * Direct URLs to try, in order, before the tailnet broker.
 *
 * Auto tries LAN then Tailscale. LAN tries only the LAN address (Tailscale only when no LAN address was
 * advertised). Tailscale tries only the Tailscale address. An empty [routes] list is an old daemon: the
 * single [legacyDirectUrl], unchanged.
 */
fun routeDialPlan(preference: String, routes: List<HostRoute>, legacyDirectUrl: String?): List<String> {
    fun url(kind: String) = routes.firstOrNull { it.kind == kind && it.url.isNotBlank() }?.url
    val lan = url(ROUTE_LAN)
    val ts = url(ROUTE_TAILSCALE)
    val ordered = when (parseRoutePreference(preference)) {
        ROUTE_PREF_LAN -> listOfNotNull(lan).ifEmpty { listOfNotNull(ts) }
        ROUTE_PREF_TAILSCALE -> listOfNotNull(ts).ifEmpty { listOfNotNull(lan) }
        else -> listOfNotNull(lan, ts)
    }
    if (ordered.isNotEmpty()) return ordered
    return listOfNotNull(legacyDirectUrl?.takeIf { it.isNotBlank() })
}
