package dev.ccpocket.relay

import dev.ccpocket.relay.store.InMemoryRelayStore
import kotlinx.coroutines.runBlocking
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelayCorsTest {

    @Test
    fun pairing_endpoints_allow_tailnet_origins_and_refuse_public_origins() {
        val srv = RelayServer("127.0.0.1", 0, InMemoryRelayStore()).server()
        srv.start(wait = false)
        try {
            val port = runBlocking { srv.engine.resolvedConnectors().single().port }
            val client = HttpClient.newHttpClient()

            val tailnetOrigin = "http://100.70.70.70:18767"
            val preflight = client.send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port/v1/pair/code"))
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                    .header("Origin", tailnetOrigin)
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )
            assertEquals(204, preflight.statusCode())
            assertEquals(tailnetOrigin, preflight.headers().firstValue("access-control-allow-origin").orElse(""))

            val evilPreflight = client.send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port/v1/pair/code"))
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                    .header("Origin", "https://evil.example")
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )
            assertEquals(204, evilPreflight.statusCode())
            assertTrue(evilPreflight.headers().firstValue("access-control-allow-origin").isEmpty)
        } finally {
            srv.stop(100, 500)
        }
    }
}
