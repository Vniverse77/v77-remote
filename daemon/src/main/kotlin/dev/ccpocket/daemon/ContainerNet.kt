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
}
