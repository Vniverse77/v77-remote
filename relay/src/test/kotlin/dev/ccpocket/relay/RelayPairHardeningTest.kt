package dev.ccpocket.relay

import dev.ccpocket.relay.store.InMemoryRelayStore
import kotlinx.coroutines.runBlocking
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals

/** Audit M2 (body cap), M3 (cross-origin simple POST) and H1 (forged X-Forwarded-For) on the pairing POSTs. */
class RelayPairHardeningTest {
    private fun <T> withRelay(block: (port: Int) -> T): T {
        val srv = RelayServer("127.0.0.1", 0, InMemoryRelayStore(), corsHosts = setOf("100.70.70.70")).server()
        srv.start(wait = false)
        try { return block(runBlocking { srv.engine.resolvedConnectors().single().port }) } finally { srv.stop(100, 500) }
    }

    private fun post(port: Int, path: String, body: String, origin: String? = null, xff: String? = null): Int {
        val b = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path"))
            .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString(body))
        origin?.let { b.header("Origin", it) }
        xff?.let { b.header("X-Forwarded-For", it) }
        return HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString()).statusCode()
    }

    @Test fun a_hostile_origin_never_reaches_the_handler() = withRelay { port ->
        for (path in listOf("/v1/pair/code", "/v1/pair/redeem")) {
            assertEquals(403, post(port, path, """{"code":"123456"}""", origin = "https://evil.example"), path)
            assertEquals(403, post(port, path, "{}", origin = "null"), path)
        }
        // an allowed (own) origin and a native client without Origin still reach it (400 = parsed and refused)
        assertEquals(400, post(port, "/v1/pair/code", """{"code":"123456"}""", origin = "http://100.70.70.70:18767"))
        assertEquals(400, post(port, "/v1/pair/code", """{"code":"123456"}"""))
    }

    @Test fun oversized_pairing_bodies_are_refused_with_413() = withRelay { port ->
        val big = """{"code":"${"9".repeat(40_000)}"}"""
        assertEquals(413, post(port, "/v1/pair/code", big))
        assertEquals(413, post(port, "/v1/pair/redeem", big))
    }

    @Test fun a_forged_forwarded_for_does_not_rotate_the_rate_limit_key() = withRelay { port ->
        // 10 lookups per minute per source; rotating X-Forwarded-For must not buy fresh buckets
        val codes = (1..14).map { post(port, "/v1/pair/code", """{"code":"11111$it"}""", xff = "9.9.9.$it") }
        assertEquals(429, codes.last())
    }
}
