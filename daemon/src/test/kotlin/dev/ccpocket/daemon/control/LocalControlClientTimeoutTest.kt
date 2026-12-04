package dev.ccpocket.daemon.control

import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import io.ktor.server.cio.CIO as ServerCIO

/** Regression: `v77-remote pair` long-polls /pairing/{id} for up to 25 s; the CLI's default 15 s CIO request
 *  timeout turned every poll into a bogus "daemon_unreachable" even though the daemon was up. */
class LocalControlClientTimeoutTest {
    @Test
    fun `a reply slower than 15 seconds is not reported as daemon_unreachable`() = runBlocking {
        val server = embeddedServer(ServerCIO, port = 0, host = "127.0.0.1") {
            routing { get("/v1/local/slow") { delay(17_000); call.respondText("\"ok\"") } }
        }.start(wait = false)
        val tokenFile = File.createTempFile("v77-token", ".txt").apply { writeText("t\n"); deleteOnExit() }
        try {
            val port = server.engine.resolvedConnectors().first().port
            val client = LocalControlClient(port, "start it", tokenPath = tokenFile)
            assertEquals("ok", client.get("/slow", String.serializer()))
        } finally {
            server.stop(0, 0)
        }
    }
}
