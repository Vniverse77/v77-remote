package dev.ccpocket.daemon.net

import dev.ccpocket.protocol.HostRoute
import dev.ccpocket.protocol.ROUTE_LAN
import dev.ccpocket.protocol.ROUTE_TAILSCALE
import dev.ccpocket.protocol.net.TailnetHostValidator

/**
 * The direct addresses this process will admit a paired device on. LAN is a specific site-local IPv4
 * the daemon bound, never 0.0.0.0. Tailscale is a 100.64.0.0/10 address. Anything else is dropped.
 */
object HostRoutes {
    /** Set once by `run` after the listeners are up; read at every handshake. Empty until then (and for a relay-only daemon). */
    @Volatile var provider: () -> List<HostRoute> = { emptyList() }

    fun current(): List<HostRoute> = runCatching { provider() }.getOrDefault(emptyList())

    fun advertise(lanIp: String?, tailscaleIp: String?, port: Int): List<HostRoute> = buildList {
        lanIp?.takeIf { isSiteLocal(it) }?.let { add(HostRoute(ROUTE_LAN, ws(it, port))) }
        tailscaleIp?.takeIf { TailnetHostValidator.isTailnetHost(it) }?.let { add(HostRoute(ROUTE_TAILSCALE, ws(it, port))) }
    }

    /** True for 10/8, 172.16/12 and 192.168/16. Loopback, Tailscale and 0.0.0.0 are not LAN routes. */
    internal fun isSiteLocal(ip: String): Boolean {
        val p = ip.split('.')
        if (p.size != 4 || p.any { it.toIntOrNull()?.let { n -> n in 0..255 } != true }) return false
        val a = p[0].toInt()
        val b = p[1].toInt()
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    private fun ws(ip: String, port: Int) = "ws://$ip:$port/v1/ws"
}
