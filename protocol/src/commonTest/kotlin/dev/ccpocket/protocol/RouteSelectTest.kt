package dev.ccpocket.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteSelectTest {
    private val lan = HostRoute(ROUTE_LAN, "ws://192.168.1.8:8765/v1/ws")
    private val ts = HostRoute(ROUTE_TAILSCALE, "ws://100.64.1.2:8765/v1/ws")
    private val both = listOf(lan, ts)

    @Test fun autoTriesLanThenTailscale() {
        assertEquals(listOf(lan.url, ts.url), routeDialPlan(ROUTE_PREF_AUTO, both, "ws://127.0.0.1:8765/v1/ws"))
    }

    @Test fun lanOverrideDoesNotDialTailscaleWhenLanIsAdvertised() {
        assertEquals(listOf(lan.url), routeDialPlan(ROUTE_PREF_LAN, both, null))
    }

    @Test fun tailscaleOverrideDoesNotDialLan() {
        assertEquals(listOf(ts.url), routeDialPlan("Tailscale", both, null))
    }

    @Test fun missingPreferredRouteFallsBackToTheOtherDirectAddress() {
        assertEquals(listOf(ts.url), routeDialPlan(ROUTE_PREF_LAN, listOf(ts), null))
        assertEquals(listOf(lan.url), routeDialPlan(ROUTE_PREF_TAILSCALE, listOf(lan), null))
    }

    @Test fun oldDaemonKeepsTheSingleStoredAddress() {
        assertEquals(listOf("ws://100.1.1.1:8765/v1/ws"), routeDialPlan(ROUTE_PREF_AUTO, emptyList(), "ws://100.1.1.1:8765/v1/ws"))
        assertEquals(emptyList(), routeDialPlan(ROUTE_PREF_LAN, emptyList(), "  "))
    }

    @Test fun unknownPreferenceIsAuto() {
        assertEquals(ROUTE_PREF_AUTO, parseRoutePreference(null))
        assertEquals(ROUTE_PREF_AUTO, parseRoutePreference("cloud"))
        assertEquals(ROUTE_PREF_LAN, parseRoutePreference(" LAN "))
    }

    @Test fun kindMatchesOnlyAnAdvertisedUrl() {
        assertEquals(ROUTE_LAN, routeKindOf(lan.url, both))
        assertEquals(ROUTE_TAILSCALE, routeKindOf(ts.url, both))
        assertNull(routeKindOf("ws://10.0.0.4:8765/v1/ws", both))
    }

    @Test fun daemonInfoRoundTripKeepsRoutesAndHidesThemWhenAbsent() {
        val info = DaemonInfo(
            supportsRouteSelect = true,
            routes = both,
        )
        val json = PocketJson.encodeToString(info)
        assertTrue("\"supportsRouteSelect\":true" in json, json)
        assertTrue("\"kind\":\"lan\"" in json, json)
        val back = PocketJson.decodeFromString<DaemonInfo>(json)
        assertEquals(both, back.routes)
        assertTrue(back.supportsRouteSelect)
        val old = PocketJson.decodeFromString<DaemonInfo>("""{"t":"pocket/daemon.info"}""")
        assertFalse(old.supportsRouteSelect)
        assertTrue(old.routes.isEmpty())
    }
}
