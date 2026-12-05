package dev.ccpocket.daemon

import com.github.ajalt.clikt.core.CliktError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ContainerNetTest {
    @Test fun unset_keeps_default_behaviour() = assertNull(ContainerNet.resolve(null, null))
    @Test fun blank_is_unset() = assertNull(ContainerNet.resolve(" ", ""))
    @Test fun bind_all_with_tailnet_ip() =
        assertEquals(ContainerNet.Resolved("0.0.0.0", "100.101.102.103"), ContainerNet.resolve("0.0.0.0", "100.101.102.103"))
    @Test fun ip_alone_binds_that_ip() =
        assertEquals(ContainerNet.Resolved("100.64.0.9", "100.64.0.9"), ContainerNet.resolve(null, "100.64.0.9"))
    @Test fun bind_without_advertise_fails() { assertFailsWith<CliktError> { ContainerNet.resolve("0.0.0.0", null) } }
    @Test fun non_tailnet_advertise_refused() { assertFailsWith<CliktError> { ContainerNet.resolve("0.0.0.0", "192.168.1.5") } }
    @Test fun magicdns_name_needs_bind() {
        assertFailsWith<CliktError> { ContainerNet.resolve(null, "box.tail1234.ts.net") }
        assertEquals("0.0.0.0", ContainerNet.resolve("0.0.0.0", "box.tail1234.ts.net")?.bind)
    }
}
