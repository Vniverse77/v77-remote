package dev.ccpocket.daemon.net

import dev.ccpocket.protocol.HostRoute
import dev.ccpocket.protocol.ROUTE_TAILSCALE
import dev.ccpocket.protocol.net.TailnetHostValidator

/**
 * The direct addresses this process will admit a paired device on: the Tailscale address (100.64.0.0/10).
 * Anything else is dropped. Network policy: Tailscale only, never LAN.
 */
object HostRoutes {
    /** Set once by `run` after the listeners are up; read at every handshake. Empty until then (and for a relay-only daemon). */
    @Volatile var provider: () -> List<HostRoute> = { emptyList() }

    fun current(): List<HostRoute> = runCatching { provider() }.getOrDefault(emptyList())

    fun advertise(tailscaleIp: String?, port: Int): List<HostRoute> = buildList {
        tailscaleIp?.takeIf { TailnetHostValidator.isTailnetHost(it) }?.let { add(HostRoute(ROUTE_TAILSCALE, ws(it, port))) }
    }

    private fun ws(ip: String, port: Int) = "ws://$ip:$port/v1/ws"
}
