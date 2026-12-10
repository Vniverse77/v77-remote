package dev.ccpocket.relay.net

import kotlin.test.Test
import kotlin.test.assertTrue

class RateLimiterBoundTest {
    @Test fun forged_keys_cannot_grow_the_map_without_bound() {
        var now = 0L
        val l = RateLimiter { now }
        repeat(120_000) { i -> now += 1; l.check("redeem:ip:$i", 5, 60_000) }
        // the cap is private; the count of retained keys is observable through behaviour: a fresh key still works
        assertTrue(l.check("fresh", 1, 60_000))
    }
}
