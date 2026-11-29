package dev.ccpocket.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TailnetHostValidatorTest {
    private fun ok(h: String) = assertTrue(TailnetHostValidator.isTailnetHost(h), "expected accepted: '$h'")
    private fun no(h: String) = assertFalse(TailnetHostValidator.isTailnetHost(h), "expected refused: '$h'")

    @Test fun acceptsTailnetIpv4Range() {
        for (h in listOf("100.64.0.0", "100.64.0.1", "100.100.100.101", "100.99.84.76", "100.127.255.255")) ok(h)
    }

    @Test fun refusesIpv4OutsideRangeAndTailscaleDns() {
        for (h in listOf("100.63.255.255", "100.128.0.1", "100.100.100.100", "192.168.1.10", "10.0.0.5", "172.16.0.1",
            "172.31.255.255", "127.0.0.1", "0.0.0.0", "8.8.8.8", "101.64.0.1", "99.64.0.1", "255.255.255.255")) no(h)
        assertEquals(TailnetHostReason.TAILSCALE_DNS_ADDRESS, TailnetHostValidator.check("100.100.100.100").reason)
        assertEquals(TailnetHostReason.NOT_TAILNET_ADDRESS, TailnetHostValidator.check("100.128.0.1").reason)
    }

    @Test fun refusesNonCanonicalIpv4Forms() {
        for (h in listOf("0144.0100.0.1", "100.064.0.1", "100.64.00.1", "0x64.0x40.0.1", "0x64400001", "100.64.1", "100.64",
            "100", "1681915905", "100.64.0.1.", ".100.64.0.1", "100..0.1", "100.64.0.256", "100.64.0.1.5", "+100.64.0.1", "100.64.0.-1")) no(h)
        assertEquals(TailnetHostReason.NON_CANONICAL_IPV4, TailnetHostValidator.check("100.64.1").reason)
    }

    @Test fun acceptsTailnetIpv6() {
        for (h in listOf("fd7a:115c:a1e0::1", "fd7a:115c:a1e0:ab12:4843:cd96:625d:1234", "FD7A:115C:A1E0::1", "[fd7a:115c:a1e0::1]",
            "[fd7a:115c:a1e0::1]:8765", "[fd7a:115c:a1e0::1%tailscale0]", "[fd7a:115c:a1e0::1%25eth0]", "[fd7a:115c:a1e0::1%en0.1_x-y]:8765", "fd7a:115c:a1e0:0:0:0:0:1")) ok(h)
    }

    @Test fun refusesOtherIpv6() {
        for (h in listOf("::1", "[::1]", "::", "fe80::1", "fd7a:115c:a1e1::1", "fd7a:115d:a1e0::1", "fd7b:115c:a1e0::1", "2001:db8::1",
            "fd7a:115c:a1e0", "fd7a:115c:a1e0:::1", "fd7a::115c::1", "fd7a:115c:a1e0:1:2:3:4:5:6", "fd7a:115c:a1e0::g", "[fd7a:115c:a1e0::1",
            "fd7a:115c:a1e0::1]", "[fd7a:115c:a1e0::1]x")) no(h)
    }

    @Test fun bracketedIpv4IsRefused() {
        no("[100.64.0.1]")
    }

    @Test fun ipv4MappedIpv6IsJudgedByEmbeddedIpv4() {
        for (h in listOf("::ffff:100.64.0.1", "[::ffff:100.127.255.255]", "::FFFF:100.64.0.1", "::ffff:6440:1", "0:0:0:0:0:ffff:100.64.0.1")) ok(h)
        for (h in listOf("::ffff:192.168.1.1", "::ffff:127.0.0.1", "::ffff:10.0.0.1", "::ffff:100.63.255.255", "::ffff:100.128.0.1",
            "::ffff:100.100.100.100", "::ffff:6464:6464", "::ffff:0100.64.0.1", "::ffff:100.64.1", "::100.64.0.1", "::ffff:0:100.64.0.1")) no(h)
    }

    @Test fun acceptsMagicDnsNames() {
        for (h in listOf("box.tailnet.ts.net", "BOX.Tailnet.TS.NET", "ultron.tail1a2b3c.ts.net", "a.b.c.ts.net", "box.tailnet.ts.net:8765",
            "my-box.tail-net.ts.net", "a.b.c.d.ts.net")) ok(h)
        assertEquals("box.tailnet.ts.net", TailnetHostValidator.check("BOX.tailnet.TS.net:8765").host)
        assertEquals(TailnetHostReason.MAGIC_DNS, TailnetHostValidator.check("box.tailnet.ts.net").reason)
    }

    @Test fun refusesLookalikeAndMalformedHostnames() {
        for (h in listOf("evil.ts.net.attacker.com", "box.tailnet.ts.net.evil.com", "ts.net", ".ts.net", "box.ts.net.", "box.tailnet.ts.net.",
            "evilts.net", "box.tailnet.ts.net.example", "box.tailscale.com", "login.tailscale.com", "tailnet.ts.net.com", "box..tailnet.ts.net",
            "-box.tailnet.ts.net", "box-.tailnet.ts.net", "bo_x.tailnet.ts.net", "bo x.tailnet.ts.net", "box@tailnet.ts.net", "box.tailnet.ts.net/",
            "box.tailnet.ts.net\n", "bóx.tailnet.ts.net", "${"a".repeat(64)}.tailnet.ts.net", "box.tailnet.ts.net@evil.com", "evil.com#.ts.net")) no(h)
    }

    @Test fun refusesEverythingElse() {
        for (h in listOf("", " ", "localhost", "relay.pairlet.cn", "pocket.ark-nexus.cc", "example.com", "192.168.0.1:8765", "user@100.64.0.1",
            "100.64.0.1 ", " 100.64.0.1", "http://100.64.0.1", "100.64.0.1/", "100.64.0.1:", "100.64.0.1:99999", "100.64.0.1:abc", "100.64.0.1:-1")) no(h)
        assertEquals(TailnetHostReason.EMPTY, TailnetHostValidator.check("").reason)
    }

    @Test fun portsAreStrippedAndValidated() {
        ok("100.64.0.1:8765")
        no("100.64.0.1:0")
        no("100.64.0.1:00080")
        ok("100.64.0.1:80")
        ok("100.64.0.1:65535")
        no("100.64.0.1:65536")
        no("192.168.1.1:8765")
    }

    @Test fun parseHostPortSplitsAllForms() {
        assertEquals(HostPort("100.64.0.1", 8765, false), TailnetHostValidator.parseHostPort("100.64.0.1:8765"))
        assertEquals(HostPort("box.x.ts.net", null, false), TailnetHostValidator.parseHostPort("box.x.ts.net"))
        assertEquals(HostPort("fd7a:115c:a1e0::1", 8765, true), TailnetHostValidator.parseHostPort("[fd7a:115c:a1e0::1]:8765"))
        assertEquals(HostPort("fd7a:115c:a1e0::1", null, true), TailnetHostValidator.parseHostPort("[fd7a:115c:a1e0::1%tailscale0]"))
                for (h in listOf("", ":8765", "[]", "[]:8765", "[%eth0]", "[::1%]", "[::1%25]", "[::1%@x]", "100.64.0.1:0", "100.64.0.1:080")) {
            assertNull(TailnetHostValidator.parseHostPort(h), "expected null: '$h'")
        }
        assertNull(TailnetHostValidator.parseHostPort("host:"))
        assertNull(TailnetHostValidator.parseHostPort("host:12x"))
        assertNull(TailnetHostValidator.parseHostPort("[::1"))
        assertNull(TailnetHostValidator.parseHostPort("[::1]8080"))
        assertNull(TailnetHostValidator.parseHostPort("a b"))
        assertNotNull(TailnetHostValidator.parseHostPort("[::1]:1"))
    }

    @Test fun zoneSmugglingIsRefused() {
        for (h in listOf("fd7a:115c:a1e0::1%25@evil.com:8080", "fd7a:115c:a1e0::1%@evil.com", "fd7a:115c:a1e0::1%/../../x", "fd7a:115c:a1e0::1%",
            "fd7a:115c:a1e0::1%eth0", "[fd7a:115c:a1e0::1%]", "[fd7a:115c:a1e0::1%25]", "[fd7a:115c:a1e0::1%@evil.com]", "[fd7a:115c:a1e0::1%a:b]",
            "[fd7a:115c:a1e0::1%a/b]", "[fd7a:115c:a1e0::1%a?b]", "[fd7a:115c:a1e0::1%a#b]", "[fd7a:115c:a1e0::1%a%b]", "[fd7a:115c:a1e0::1%25%25]",
            "[fd7a:115c:a1e0::1%a\u200bb]")) no(h)
    }

    @Test fun nonAsciiAndInvisibleCharsAreRefused() {
        for (h in listOf("bo\u212ax.tailnet.ts.net", "bo\u0130x.tailnet.ts.net", "100.64.0.1\u200b", "\ufeff100.64.0.1", "box.tailnet.ts.net\u200b",
            "box\u3002tailnet.ts.net", "100.64.0.1\u0000", "box.tailnet.ts.net\u007f")) no(h)
    }

    @Test fun magicDnsNeedsNodeAndTailnetLabels() {
        no("tailnet.ts.net")
        no("foo.ts.net")
        ok("node.tailnet.ts.net")
    }

    @Test fun emptyHostFormsAreMalformed() {
        for (h in listOf(":8765", "[]", "[]:8765", "[%eth0]")) {
            val r = TailnetHostValidator.check(h)
            assertFalse(r.allowed, h)
            assertEquals(TailnetHostReason.MALFORMED, r.reason, h)
        }
    }

    @Test fun percentEncodedHostsAreRefused() {
        for (h in listOf("100%2e64%2e0%2e1", "box%2etailnet.ts.net", "box.tailnet%2ets.net", "%31%30%30.64.0.1", "100.64.0.1%00")) no(h)
    }

    @Test fun ipv6EdgeShapes() {
        for (h in listOf("fd7a:115c:a1e0::", ":fd7a:115c:a1e0:0:0:0:0:1", "fd7a:115c:a1e0:0:0:0:0:1:", "fd7a:115c:a1e0:1:2:3:4::5:6")) {
            if (h == "fd7a:115c:a1e0::") ok(h) else no(h)
        }
        no("fd7a:115c:a1e0:1:2:3:4::5")
        ok("[::ffff:100.64.0.0]:8765")
        no("[::ffff:100.63.255.255]:8765")
    }

    @Test fun hexIpv4HasNonCanonicalReason() {
        assertEquals(TailnetHostReason.NON_CANONICAL_IPV4, TailnetHostValidator.check("0x64.0x40.0.1").reason)
        assertEquals(TailnetHostReason.NON_CANONICAL_IPV4, TailnetHostValidator.check("0x64400001").reason)
    }

    @Test fun lengthBoundaries() {
        val l63 = "a".repeat(63)
        ok("$l63.tailnet.ts.net".let { "x.$it" })
        no("${"a".repeat(64)}.tailnet.ts.net")
        val h253 = "$l63.${"b".repeat(63)}.${"c".repeat(63)}.${"d".repeat(54)}.ts.net"
        assertEquals(253, h253.length)
        ok(h253)
        val h254 = "$l63.${"b".repeat(63)}.${"c".repeat(63)}.${"d".repeat(55)}.ts.net"
        assertEquals(254, h254.length)
        no(h254)
        ok("$l63.$l63.ts.net".let { "n.$it" })
    }

    @Test fun checkReturnsNormalizedHostOnlyWhenParsed() {
        assertEquals("fd7a:115c:a1e0::1", TailnetHostValidator.check("[FD7A:115C:A1E0::1]:1").host)
        assertNull(TailnetHostValidator.check("192.168.1.1").host)
    }
}
