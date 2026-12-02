package dev.ccpocket.app.net

import dev.ccpocket.protocol.RelayEndpoint

/** Test-only escape hatch (desktop JVM system property `v77.allowLoopbackRelay`); always false on phones. */
internal expect fun loopbackRelaysAllowed(): Boolean

/** Throws with the "Tailscale required" message unless [url] is a tailnet host (loopback only under the test property). */
internal fun requireTailnetUrl(url: String, allowLoopback: Boolean = false) =
    RelayEndpoint.requireTailnet(url, allowLoopback || loopbackRelaysAllowed())
