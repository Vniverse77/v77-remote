package dev.ccpocket.daemon.net

import dev.ccpocket.protocol.net.TailnetHostValidator
import java.net.Inet4Address
import java.net.NetworkInterface

/** Finds this computer's own Tailscale address. Nothing here ever returns a non-tailnet address. */
object TailscaleNet {
    /** Every up interface address that [TailnetHostValidator] accepts (100.64.0.0/10 minus 100.100.100.100). */
    fun tailnetIpv4s(
        interfaces: () -> List<NetworkInterface> = { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() },
    ): List<String> = interfaces()
        .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        .sortedBy { if (it.name.lowercase().startsWith("tailscale")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .map { it.hostAddress }
        .filter { TailnetHostValidator.isTailnetHost(it) }
        .distinct()

    fun findIpv4(): String? = tailnetIpv4s().firstOrNull()

    /** Waits up to [timeoutMs] for Tailscale to come up (boot race with tailscaled). */
    fun awaitIpv4(timeoutMs: Long = 60_000, stepMs: Long = 2_000, find: () -> String? = ::findIpv4): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            find()?.let { return it }
            if (System.currentTimeMillis() >= deadline) return null
            Thread.sleep(stepMs)
        }
    }

    const val NOT_RUNNING =
        "Tailscale is not running on this computer (no 100.x.y.z address found). V77 Remote only works over Tailscale: " +
            "install it, run `tailscale up`, then start the daemon again."
}
