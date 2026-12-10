package dev.ccpocket.app.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KnownEpochTest {
    @Test fun unknownTimestampsRenderNothing() {
        assertFalse(isKnownEpoch(0L))
        assertFalse(isKnownEpoch(1L))
        assertFalse(isKnownEpoch(-5L))
        assertFalse(isKnownEpoch(86_400_000L)) // 1970
    }

    @Test fun realTimestampsAreKnownInSecondsOrMillis() {
        assertTrue(isKnownEpoch(1_765_000_000L))
        assertTrue(isKnownEpoch(1_765_000_000_000L))
    }
}
