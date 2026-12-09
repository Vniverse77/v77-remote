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
        val srv = RelayServer("127.0.0.1", 0, InMemoryRelayStore(), corsHosts = setOf("100.70.70.70", "box.tail1234.ts.net")).server()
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

    private fun preflightAllowOrigin(origin: String): String? {
        val srv = RelayServer("127.0.0.1", 0, InMemoryRelayStore(), corsHosts = setOf("100.70.70.70", "box.tail1234.ts.net")).server()
        srv.start(wait = false)
        try {
            val port = runBlocking { srv.engine.resolvedConnectors().single().port }
            val r = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port/v1/pair/redeem"))
                    .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).header("Origin", origin).build(),
                HttpResponse.BodyHandlers.ofString(),
            )
            return r.headers().firstValue("access-control-allow-origin").orElse(null)
        } finally {
            srv.stop(100, 500)
        }
    }

    @Test
    fun cors_is_pinned_to_the_daemons_own_hosts_not_any_tailnet_host() {
        // another device on the same tailnet (IP or *.ts.net name) is NOT the daemon's own origin
        assertEquals(null, preflightAllowOrigin("http://100.99.99.99:18767"))
        assertEquals(null, preflightAllowOrigin("https://other.tail1234.ts.net"))
        // the daemon's advertised addresses are
        assertEquals("http://100.70.70.70:18767", preflightAllowOrigin("http://100.70.70.70:18767"))
        assertEquals("https://box.tail1234.ts.net", preflightAllowOrigin("https://box.tail1234.ts.net"))
        // loopback is allowed only because this test server is bound to loopback
        assertEquals("http://localhost:18767", preflightAllowOrigin("http://localhost:18767"))
        // junk origins
        assertEquals(null, preflightAllowOrigin("null"))
        assertEquals(null, preflightAllowOrigin("http://100.70.70.70.evil.example"))
        assertEquals(null, preflightAllowOrigin("ftp://100.70.70.70"))
        assertEquals(null, preflightAllowOrigin("http://100.70.70.70/path"))
    }

    @Test
    fun no_origin_header_means_no_cors_headers() {
        val srv = RelayServer("127.0.0.1", 0, InMemoryRelayStore()).server()
        srv.start(wait = false)
        try {
            val port = runBlocking { srv.engine.resolvedConnectors().single().port }
            val r = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port/healthz")).GET().build(), HttpResponse.BodyHandlers.ofString())
            assertTrue(r.headers().firstValue("access-control-allow-origin").isEmpty)
        } finally {
            srv.stop(100, 500)
        }
    }
}
