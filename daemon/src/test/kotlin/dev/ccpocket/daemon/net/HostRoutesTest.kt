package dev.ccpocket.daemon.net

import dev.ccpocket.protocol.ROUTE_TAILSCALE
import kotlin.test.Test
import kotlin.test.assertEquals

class HostRoutesTest {
    @Test fun advertisesTailscaleOnlyAndDropsEverythingElse() {
        val routes = HostRoutes.advertise("100.64.1.2", 8765)
        assertEquals(listOf(ROUTE_TAILSCALE), routes.map { it.kind })
        assertEquals("ws://100.64.1.2:8765/v1/ws", routes[0].url)
        assertEquals(emptyList(), HostRoutes.advertise("192.168.1.8", 8765))
        assertEquals(emptyList(), HostRoutes.advertise("8.8.8.8", 8765))
        assertEquals(emptyList(), HostRoutes.advertise(null, 8765))
    }
}
