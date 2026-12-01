package dev.ccpocket.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayEndpointTest {
    @Test fun nothingIsRewrittenToAHostedRelay() {
        for (host in listOf("pocket.ark-nexus.cc", "relay.pairlet.org", "relay.pairlet.cn")) {
            assertEquals("wss://$host", RelayEndpoint.webSocketBase("wss://$host"))
        }
        assertTrue(RelayEndpoint.officialAuthorities.isEmpty())
    }

    @Test fun httpDerivationPreservesPortAndScheme() {
        assertEquals("http://100.64.0.1:8766", RelayEndpoint.httpBase("ws://100.64.0.1:8766"))
        assertEquals("https://box.tail1.ts.net:9443", RelayEndpoint.httpBase("wss://box.tail1.ts.net:9443/"))
    }

    @Test fun tailnetHostsPassEverythingElseIsRefused() {
        assertNull(RelayEndpoint.tailnetRefusal("ws://100.64.0.1:8766"))
        assertNull(RelayEndpoint.tailnetRefusal("http://100.101.102.103:8766/v1/pair/redeem"))
        assertNull(RelayEndpoint.tailnetRefusal("ws://my-box.tail1234.ts.net:8766"))
        for (bad in listOf(
            "wss://relay.pairlet.cn", "ws://192.168.1.10:8766", "ws://10.0.0.5:8766", "ws://100.63.255.255:1",
            "ws://100.128.0.1:1", "ws://100.100.100.100:1", "ws://127.0.0.1:8766", "", "ws://",
        )) assertNotNull(RelayEndpoint.tailnetRefusal(bad), bad)
        assertNull(RelayEndpoint.tailnetRefusal("ws://127.0.0.1:8766", allowLoopback = true))
        assertTrue(RelayEndpoint.tailnetRefusal("ws://192.168.1.10")!!.contains("Tailscale"))
        assertFailsWith<IllegalArgumentException> { RelayEndpoint.requireTailnet("wss://relay.pairlet.cn") }
    }
}
