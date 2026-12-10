package dev.ccpocket.daemon.server

import dev.ccpocket.daemon.identity.Identity
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Audit M1: Origin check and per-peer cap on pre-auth `/v1/ws` handshakes. */
class DirectWsHardeningTest {
    @Test fun native_clients_without_origin_pass() = assertTrue(wsOriginAllowed(null, "100.70.70.70:18765"))

    @Test fun the_daemons_own_web_ui_origin_passes() {
        assertTrue(wsOriginAllowed("http://100.70.70.70:18767", "100.70.70.70:18765"))
        assertTrue(wsOriginAllowed("http://localhost:18767", "localhost:18765"))
        assertTrue(wsOriginAllowed("https://box.tail1234.ts.net", "box.tail1234.ts.net"))
    }

    @Test fun foreign_and_rebound_origins_are_refused() {
        assertFalse(wsOriginAllowed("https://evil.example", "100.70.70.70:18765"))
        assertFalse(wsOriginAllowed("null", "100.70.70.70:18765"))
        // DNS rebinding: Host and Origin agree, but it is a public name
        assertFalse(wsOriginAllowed("http://evil.example:18767", "evil.example:18765"))
        assertFalse(wsOriginAllowed("http://100.70.70.70", null))
    }

    @Test fun one_peer_cannot_take_more_than_its_share_of_handshake_slots() {
        val tmp = Files.createTempDirectory("ccp-ws-slots").toFile()
        val gate = LanE2E(Identity.loadOrCreate(tmp.resolve("identity.json")), lanUrl = { null })
        val a = (1..3).map { gate.tryAcquireSlot("10.0.0.1") }
        assertTrue(a.all { it })
        assertFalse(gate.tryAcquireSlot("10.0.0.1"), "4th pending from one peer")
        assertTrue(gate.tryAcquireSlot("10.0.0.2"), "another peer is unaffected")
        gate.releaseSlot("10.0.0.1")
        assertTrue(gate.tryAcquireSlot("10.0.0.1"), "a released slot is reusable")
    }
}
