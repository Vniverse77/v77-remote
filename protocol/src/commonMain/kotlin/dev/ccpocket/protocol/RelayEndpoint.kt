package dev.ccpocket.protocol

import dev.ccpocket.protocol.net.TailnetHostValidator

/**
 * Transport endpoint helpers for V77 Remote. There is NO hosted default: every endpoint is a Tailscale host
 * that the daemon itself serves (see docs/v77/tailnet-direct.md). Nothing is ever rewritten to another host.
 */
object RelayEndpoint {
    /** The one message shown whenever an address is not on the tailnet. */
    const val TAILNET_REQUIRED =
        "V77 Remote only connects over Tailscale. Install Tailscale on this device, sign in to the same tailnet " +
            "as your computer, turn it on, and use the computer's 100.x.y.z or *.ts.net address."

    /** Kept empty on purpose: no upstream hosts are trusted by name any more. */
    val officialAuthorities: Set<String> = emptySet()

    fun webSocketBase(stored: String): String = transport(stored)

    fun httpBase(stored: String): String {
        val ws = if (stored.startsWith("https://")) "wss://" + stored.removePrefix("https://") else stored
        val base = transport(ws)
        return when {
            base.startsWith("wss://") -> "https://" + base.removePrefix("wss://")
            base.startsWith("ws://") -> "http://" + base.removePrefix("ws://")
            else -> base
        }
    }

    fun transport(stored: String): String = stored.trim().removeSuffix("/")

    /** The host of a ws/wss/http/https URL (or a bare host[:port]), no port, brackets kept for IPv6 parse. */
    fun authorityOf(url: String): String =
        url.trim().substringAfter("://", url.trim()).substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@')

    /** Null when [url] points at a tailnet host; otherwise the user-facing refusal. [allowLoopback] only for tests / same-machine tools. */
    fun tailnetRefusal(url: String, allowLoopback: Boolean = false): String? {
        val auth = authorityOf(url)
        if (auth.isEmpty()) return "Address is empty. $TAILNET_REQUIRED"
        val hp = TailnetHostValidator.parseHostPort(auth)
        if (allowLoopback && hp != null && (hp.host == "127.0.0.1" || hp.host == "localhost" || hp.host == "::1")) return null
        if (TailnetHostValidator.check(auth).allowed) return null
        return "\"${auth.take(80)}\" is not a Tailscale address. $TAILNET_REQUIRED"
    }

    /** Throws [IllegalArgumentException] with the Tailscale message when [url] is not a tailnet host. */
    fun requireTailnet(url: String, allowLoopback: Boolean = false) {
        tailnetRefusal(url, allowLoopback)?.let { throw IllegalArgumentException(it) }
    }
}
