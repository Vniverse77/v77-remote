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

    @Test fun bridge_bind_dials_loopback_and_advertises_the_tailnet_host() {
        val urls = ContainerNet.embeddedRelayUrls(ContainerNet.resolve("0.0.0.0", "100.70.70.70"), tailIp = null, port = 8766)
        assertEquals("ws://127.0.0.1:8766", urls.dial)
        assertEquals("ws://100.70.70.70:8766", urls.advertise)
    }

    @Test fun bridge_magicdns_dials_loopback_and_advertises_the_name() {
        val urls = ContainerNet.embeddedRelayUrls(ContainerNet.resolve("0.0.0.0", "box.tail1234.ts.net"), tailIp = null, port = 8766)
        assertEquals("ws://127.0.0.1:8766", urls.dial)
        assertEquals("ws://box.tail1234.ts.net:8766", urls.advertise)
    }

    @Test fun tailnet_ip_bind_dials_that_address() {
        val urls = ContainerNet.embeddedRelayUrls(ContainerNet.resolve(null, "100.64.0.9"), tailIp = null, port = 8766)
        assertEquals("ws://100.64.0.9:8766", urls.dial)
        assertEquals(urls.dial, urls.advertise)
    }

    @Test fun concrete_bind_is_dialed_while_clients_get_the_advertised_host() {
        val urls = ContainerNet.embeddedRelayUrls(ContainerNet.resolve("10.1.2.3", "100.64.0.9"), tailIp = null, port = 9000)
        assertEquals("ws://10.1.2.3:9000", urls.dial)
        assertEquals("ws://100.64.0.9:9000", urls.advertise)
    }

    @Test fun no_container_flags_dial_and_advertise_the_tailnet_ip() {
        val urls = ContainerNet.embeddedRelayUrls(null, tailIp = "100.64.1.2", port = 8766)
        assertEquals("ws://100.64.1.2:8766", urls.dial)
        assertEquals(urls.dial, urls.advertise)
    }

    @Test fun embedded_relay_without_a_host_is_refused() {
        assertFailsWith<IllegalArgumentException> { ContainerNet.embeddedRelayUrls(null, null, 8766) }
        assertFailsWith<IllegalArgumentException> { ContainerNet.embeddedRelayUrls(null, "  ", 8766) }
    }
}
