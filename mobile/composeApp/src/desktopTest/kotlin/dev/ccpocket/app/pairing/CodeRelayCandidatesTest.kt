package dev.ccpocket.app.pairing

import kotlin.test.Test
import kotlin.test.assertEquals

class CodeRelayCandidatesTest {
    @Test fun hostWithoutPortTriesDaemonPortThenDefault() {
        assertEquals(listOf("ws://100.64.1.2:18766", "ws://100.64.1.2:8766"), Pairing.codeRelayCandidates("100.64.1.2"))
        assertEquals(listOf("ws://box.tail1.ts.net:18766", "ws://box.tail1.ts.net:8766"), Pairing.codeRelayCandidates("box.tail1.ts.net"))
    }

    @Test fun explicitPortIsUsedAsGiven() {
        assertEquals(listOf("ws://100.64.1.2:28766"), Pairing.codeRelayCandidates("100.64.1.2:28766"))
    }
}
