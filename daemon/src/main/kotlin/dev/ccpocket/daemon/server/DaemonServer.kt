package dev.ccpocket.daemon.server

import dev.ccpocket.daemon.DaemonCore
import dev.ccpocket.daemon.util.logger
import io.ktor.server.application.install
import io.ktor.server.plugins.origin
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.close

/**
 * The E2E direct listener on `/v1/ws`: runs ALONGSIDE the relay client so paired devices on this
 * machine/LAN skip the relay. [gate] is required and authenticates every socket — there is no way to
 * build an unauthenticated listener. [start] returns immediately; the relay client owns the main thread.
 */
class DaemonServer(
    private val core: DaemonCore,
    private val host: String,
    private val port: Int,
    private val gate: LanE2E,
) {
    private val log = logger("DaemonServer")

    fun start() {
        val server = embeddedServer(CIO, host = host, port = port) {
            install(WebSockets) {
                // detect zombie phone sockets (screen-locked / walked-out-of-range): without a transport
                // ping the dead TCP stays ESTABLISHED for minutes and its WsConnection writer wedges
                pingPeriodMillis = 15_000
                timeoutMillis = 30_000
                maxFrameSize = 4L * 1024 * 1024 // big history replays travel this path too (matches relay cap)
            }
            routing {
                webSocket("/v1/ws") {
                    val peer = runCatching { call.request.origin.remoteHost }.getOrDefault("?")
                    // a browser always sends Origin; native clients never do. Refuse a page that is not the daemon's
                    // own web UI before any work, so a hostile site cannot probe or hold handshake slots (audit M1)
                    if (!wsOriginAllowed(call.request.headers["Origin"], call.request.headers["Host"])) {
                        log.warn("WS from $peer refused (foreign Origin)")
                        this.close(io.ktor.websocket.CloseReason(io.ktor.websocket.CloseReason.Codes.VIOLATED_POLICY, "origin"))
                        return@webSocket
                    }
                    log.info("WS connect from $peer")
                    try {
                        WsConnection(this, core.router, core.registry, gate,
                            ownerControls = { core.bridgeControl }, peerAddress = peer).serve()
                    } finally {
                        log.info("WS disconnect from $peer")
                    }
                }
            }
        }
        log.info("listening on ws://$host:$port/v1/ws (E2E-gated, paired devices only)")
        server.start(wait = false)
    }
}

/**
 * No `Origin` (native app) passes. A browser Origin passes only when its host is the very host the socket was
 * opened against (the daemon's own web UI on another port) and is a literal IP, `localhost` or a `.ts.net`
 * name — never a public site, including one rebinding its DNS to our address.
 */
internal fun wsOriginAllowed(origin: String?, hostHeader: String?): Boolean {
    if (origin == null) return true
    val oh = originHost(origin) ?: return false
    val hh = hostHeader?.let { hostOnly(it) } ?: return false
    if (!oh.equals(hh, ignoreCase = true)) return false
    val literalIp = oh.all { it.isDigit() || it == '.' } || ':' in oh
    return literalIp || oh == "localhost" || oh.endsWith(".ts.net")
}

private fun originHost(origin: String): String? {
    val scheme = origin.substringBefore("://", "")
    if (scheme != "http" && scheme != "https") return null
    val rest = origin.substringAfter("://")
    if (rest.isEmpty() || '/' in rest || '?' in rest || '#' in rest || '@' in rest) return null
    return hostOnly(rest).takeIf { it.isNotEmpty() }
}

private fun hostOnly(authority: String): String =
    if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']')
    else authority.substringBefore(':')
