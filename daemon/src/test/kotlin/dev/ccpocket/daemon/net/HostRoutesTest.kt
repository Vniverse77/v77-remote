package dev.ccpocket.daemon.net

import dev.ccpocket.protocol.ROUTE_LAN
import dev.ccpocket.protocol.ROUTE_TAILSCALE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HostRoutesTest {
    @Test fun advertisesLanAndTailscaleAndDropsEverythingElse() {
        val routes = HostRoutes.advertise("192.168.1.8", "100.64.1.2", 8765)
        assertEquals(listOf(ROUTE_LAN, ROUTE_TAILSCALE), routes.map { it.kind })
        assertEquals("ws://192.168.1.8:8765/v1/ws", routes[0].url)
        assertEquals("ws://100.64.1.2:8765/v1/ws", routes[1].url)
        assertEquals(emptyList(), HostRoutes.advertise("0.0.0.0", "8.8.8.8", 8765))
        assertEquals(emptyList(), HostRoutes.advertise("127.0.0.1", "100.100.100.100", 8765))
    }

    @Test fun siteLocalIsThePrivateRangesOnly() {
        assertTrue(HostRoutes.isSiteLocal("10.1.2.3"))
        assertTrue(HostRoutes.isSiteLocal("172.16.0.1"))
        assertTrue(HostRoutes.isSiteLocal("172.31.255.1"))
        assertTrue(HostRoutes.isSiteLocal("192.168.0.20"))
        assertFalse(HostRoutes.isSiteLocal("172.32.0.1"))
        assertFalse(HostRoutes.isSiteLocal("100.64.0.1"))
        assertFalse(HostRoutes.isSiteLocal("0.0.0.0"))
        assertFalse(HostRoutes.isSiteLocal("not-an-ip"))
    }
}
