package dev.ccpocket.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteSelectTest {
    private val ts = HostRoute(ROUTE_TAILSCALE, "ws://100.64.1.2:8765/v1/ws")
    private val legacyLan = HostRoute("lan", "ws://192.168.1.8:8765/v1/ws")

    @Test fun autoDialsTheTailscaleAddress() {
        assertEquals(listOf(ts.url), routeDialPlan(ROUTE_PREF_AUTO, listOf(ts), "ws://127.0.0.1:8765/v1/ws"))
        assertEquals(listOf(ts.url), routeDialPlan("Tailscale", listOf(ts), null))
    }

    @Test fun aLegacyLanRouteIsNeverDialed() {
        assertEquals(listOf(ts.url), routeDialPlan(ROUTE_PREF_AUTO, listOf(legacyLan, ts), null))
        assertEquals(emptyList(), routeDialPlan(ROUTE_PREF_AUTO, listOf(legacyLan), null))
    }

    @Test fun oldDaemonKeepsTheSingleStoredAddress() {
        assertEquals(listOf("ws://100.1.1.1:8765/v1/ws"), routeDialPlan(ROUTE_PREF_AUTO, emptyList(), "ws://100.1.1.1:8765/v1/ws"))
        assertEquals(emptyList(), routeDialPlan(ROUTE_PREF_TAILSCALE, emptyList(), "  "))
    }

    @Test fun unknownOrLegacyLanPreferenceIsAuto() {
        assertEquals(ROUTE_PREF_AUTO, parseRoutePreference(null))
        assertEquals(ROUTE_PREF_AUTO, parseRoutePreference("cloud"))
        assertEquals(ROUTE_PREF_AUTO, parseRoutePreference(" LAN "))
        assertEquals(ROUTE_PREF_TAILSCALE, parseRoutePreference(" Tailscale "))
    }

    @Test fun kindMatchesOnlyAnAdvertisedTailscaleUrl() {
        assertEquals(ROUTE_TAILSCALE, routeKindOf(ts.url, listOf(legacyLan, ts)))
        assertNull(routeKindOf(legacyLan.url, listOf(legacyLan, ts)))
        assertNull(routeKindOf("ws://10.0.0.4:8765/v1/ws", listOf(ts)))
    }

    @Test fun daemonInfoRoundTripKeepsRoutesAndHidesThemWhenAbsent() {
        val info = DaemonInfo(
            supportsRouteSelect = true,
            routes = listOf(ts),
        )
        val json = PocketJson.encodeToString(info)
        assertTrue("\"supportsRouteSelect\":true" in json, json)
        assertTrue("\"kind\":\"tailscale\"" in json, json)
        val back = PocketJson.decodeFromString<DaemonInfo>(json)
        assertEquals(listOf(ts), back.routes)
        assertTrue(back.supportsRouteSelect)
        val old = PocketJson.decodeFromString<DaemonInfo>("""{"t":"pocket/daemon.info"}""")
        assertFalse(old.supportsRouteSelect)
        assertTrue(old.routes.isEmpty())
    }
}
