package dev.ccpocket.daemon

import com.github.ajalt.clikt.core.CliktError
import dev.ccpocket.protocol.net.TailnetHostValidator

/**
 * Container / NAT setups (Docker bridge network): the process cannot see a tailscale interface, so the
 * operator gives the Tailscale address the phone must dial (`--advertise-host`) and the interface to bind
 * (`--bind`, e.g. 0.0.0.0). The advertised host must still be a tailnet host; with neither option set the
 * daemon behaves exactly as before.
 */
internal object ContainerNet {
    data class Resolved(val bind: String, val advertise: String)

    /**
     * [dial] is the URL this process uses to reach its own embedded broker.
     * [advertise] is the URL given to clients (pairing QR, bridge credentials, execution invites).
     */
    data class EmbeddedRelayUrls(val dial: String, val advertise: String)

    fun resolve(bind: String?, advertiseHost: String?): Resolved? {
        val b = bind?.trim()?.takeIf { it.isNotEmpty() }
        val a = advertiseHost?.trim()?.takeIf { it.isNotEmpty() }
        if (b == null && a == null) return null
        if (a == null) throw CliktError("--bind / V77_REMOTE_BIND needs --advertise-host / V77_REMOTE_ADVERTISE_HOST (the Tailscale IP or *.ts.net name the phone dials)")
        if (!TailnetHostValidator.isTailnetHost(a)) throw CliktError("--advertise-host \"$a\" is not a Tailscale address (100.64.0.0/10 or *.ts.net)")
        val effective = b ?: a.takeIf { it.firstOrNull()?.isDigit() == true }
            ?: throw CliktError("--advertise-host is a name: also give --bind (e.g. 0.0.0.0)")
        return Resolved(effective, a)
    }

    /**
     * URLs for the daemon's own embedded broker on [port].
     *
     * [resolved] null is host-network and a normal (non-docker) run: the broker is bound to [tailIp]
     * and this process dials that same address. Both URLs stay [tailIp].
     *
     * Bridge networking binds every interface inside the container (`0.0.0.0`) and advertises the
     * host's tailnet address, which is only published on the host. The container cannot hairpin to
     * that address, so this process dials `127.0.0.1` — the broker is listening there — while clients
     * still receive the advertised host. A concrete bind address is dialed as bound; that socket is
     * not on loopback.
     */
    fun embeddedRelayUrls(resolved: Resolved?, tailIp: String?, port: Int): EmbeddedRelayUrls {
        val advertiseHost = resolved?.advertise ?: tailIp?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("embedded relay needs a tailnet address")
        val dialHost = when {
            resolved == null -> advertiseHost
            resolved.bind == "0.0.0.0" -> "127.0.0.1"
            else -> resolved.bind
        }
        return EmbeddedRelayUrls("ws://$dialHost:$port", "ws://$advertiseHost:$port")
    }
}
