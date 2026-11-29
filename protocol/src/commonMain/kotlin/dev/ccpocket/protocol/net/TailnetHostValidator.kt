package dev.ccpocket.protocol.net

/** Why a host was accepted or refused by [TailnetHostValidator]. */
enum class TailnetHostReason {
    TAILNET_IPV4,
    TAILNET_IPV6,
    MAGIC_DNS,
    EMPTY,
    MALFORMED,
    NON_CANONICAL_IPV4,
    TAILSCALE_DNS_ADDRESS,
    NOT_TAILNET_ADDRESS,
    NOT_TAILNET_HOSTNAME,
}

/** Result of [TailnetHostValidator.check]. [host] is the normalized host (lowercase, no brackets/zone/port) only when [allowed] is true; it is null for every refusal. */
data class TailnetHostCheck(
    val allowed: Boolean,
    val reason: TailnetHostReason,
    val host: String? = null,
)

/** A host with its optional port, as produced by [TailnetHostValidator.parseHostPort]. */
data class HostPort(val host: String, val port: Int?, val bracketed: Boolean)

/**
 * Pure common-code check that a host is reachable only through Tailscale:
 * IPv4 in 100.64.0.0/10 (not 100.100.100.100), IPv6 in fd7a:115c:a1e0::/48, or a `*.ts.net` MagicDNS name.
 * Everything else is refused. IPv4-mapped IPv6 is judged by the embedded IPv4. Non-canonical IPv4 forms
 * (octal, hex, shortened, leading zeros, single integer) are refused. A trailing dot on a hostname is refused.
 */
object TailnetHostValidator {
    private const val SUFFIX = ".ts.net"

    fun isTailnetHost(host: String): Boolean = check(host).allowed

    fun check(raw: String): TailnetHostCheck {
        if (raw.isEmpty()) return refuse(TailnetHostReason.EMPTY)
        val hp = parseHostPort(raw) ?: return refuse(TailnetHostReason.MALFORMED)
        val host = hp.host
        if (host.isEmpty()) return refuse(TailnetHostReason.EMPTY)
        if (host.any { it.code !in 0x21..0x7e }) return refuse(TailnetHostReason.MALFORMED)

        if (hp.bracketed || host.indexOf(':') >= 0) {
            val g = parseIpv6(host) ?: return refuse(TailnetHostReason.MALFORMED)
            val normalized = host.lowercase()
            if (g[0] == 0 && g[1] == 0 && g[2] == 0 && g[3] == 0 && g[4] == 0 && g[5] == 0xffff) {
                return judgeV4(g[6] shr 8, g[6] and 0xff, g[7] shr 8, g[7] and 0xff, normalized, TailnetHostReason.TAILNET_IPV6)
            }
            return if (g[0] == 0xfd7a && g[1] == 0x115c && g[2] == 0xa1e0) {
                TailnetHostCheck(true, TailnetHostReason.TAILNET_IPV6, normalized)
            } else {
                refuse(TailnetHostReason.NOT_TAILNET_ADDRESS)
            }
        }

        if (host.all { it in '0'..'9' || it == '.' }) {
            val o = parseIpv4Strict(host) ?: return refuse(TailnetHostReason.NON_CANONICAL_IPV4)
            return judgeV4(o[0], o[1], o[2], o[3], host, TailnetHostReason.TAILNET_IPV4)
        }

        if (looksLikeHexIpv4(host)) return refuse(TailnetHostReason.NON_CANONICAL_IPV4)
        return checkMagicDns(host)
    }

    private fun looksLikeHexIpv4(host: String): Boolean {
        val labels = host.split('.')
        if (labels.any { l -> l.isEmpty() || l.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' && it != 'x' && it != 'X' } }) return false
        return labels.any { it.length > 1 && it[0] == '0' && (it[1] == 'x' || it[1] == 'X') }
    }

    /**
     * Splits `host`, `host:port`, `[v6]`, `[v6]:port` and bare `v6`; strips a zone only inside brackets (`[v6%eth0]`).
     * Returns null for malformed input (non printable-ASCII, empty host, bad/zero/leading-zero port, bad brackets or zone).
     */
    fun parseHostPort(input: String): HostPort? {
        if (input.isEmpty() || input.any { it.code !in 0x21..0x7e }) return null
        if (input.startsWith("[")) {
            val end = input.indexOf(']')
            if (end < 0) return null
            val inner = input.substring(1, end)
            val pct = inner.indexOf('%')
            val addr = if (pct < 0) inner else inner.substring(0, pct)
            if (addr.isEmpty()) return null
            if (pct >= 0 && !validZone(inner.substring(pct + 1))) return null
            val rest = input.substring(end + 1)
            val port = when {
                rest.isEmpty() -> null
                rest.startsWith(":") -> parsePort(rest.substring(1)) ?: return null
                else -> return null
            }
            return HostPort(addr, port, true)
        }
        val colons = input.count { it == ':' }
        return when (colons) {
            0 -> HostPort(input, null, false)
            1 -> {
                val host = input.substringBefore(':')
                if (host.isEmpty()) return null
                val port = parsePort(input.substringAfter(':')) ?: return null
                HostPort(host, port, false)
            }
            else -> HostPort(input, null, false)
        }
    }

    /** Zone ids are only allowed inside brackets: 1+ of [A-Za-z0-9._-], optionally after the RFC 6874 "%25" escape. */
    private fun validZone(zone: String): Boolean {
        val z = if (zone.startsWith("25")) zone.substring(2).ifEmpty { return false } else zone
        // a bare "25..." zone name such as "25g" stays valid because only the charset is checked
        return z.isNotEmpty() && z.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' }
    }

    private fun refuse(reason: TailnetHostReason) = TailnetHostCheck(false, reason, null)

    private fun parsePort(s: String): Int? {
        if (s.isEmpty() || s.length > 5 || s.any { it !in '0'..'9' }) return null
        if (s.length > 1 && s[0] == '0') return null
        val p = s.toInt()
        return if (p in 1..65535) p else null
    }

    private fun judgeV4(a: Int, b: Int, c: Int, d: Int, host: String, okReason: TailnetHostReason): TailnetHostCheck {
        if (a == 100 && b == 100 && c == 100 && d == 100) return refuse(TailnetHostReason.TAILSCALE_DNS_ADDRESS)
        return if (a == 100 && b in 64..127) TailnetHostCheck(true, okReason, host) else refuse(TailnetHostReason.NOT_TAILNET_ADDRESS)
    }

    /** Exactly four decimal parts, 0..255, no leading zeros, no signs. */
    private fun parseIpv4Strict(s: String): IntArray? {
        val parts = s.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || p.any { it !in '0'..'9' }) return null
            if (p.length > 1 && p[0] == '0') return null
            val v = p.toInt()
            if (v > 255) return null
            out[i] = v
        }
        return out
    }

    private fun hexValue(s: String): Int? {
        if (s.isEmpty() || s.length > 4) return null
        var v = 0
        for (ch in s) {
            val d = when (ch) {
                in '0'..'9' -> ch - '0'
                in 'a'..'f' -> ch - 'a' + 10
                in 'A'..'F' -> ch - 'A' + 10
                else -> return null
            }
            v = v * 16 + d
        }
        return v
    }

    private fun groups(part: String): List<Int>? {
        if (part.isEmpty()) return emptyList()
        val out = ArrayList<Int>()
        for (g in part.split(':')) out.add(hexValue(g) ?: return null)
        return out
    }

    /** Eight 16-bit groups, or null. Supports `::` and a trailing dotted IPv4. */
    private fun parseIpv6(s: String): IntArray? {
        if (s.isEmpty() || s.indexOf(':') < 0) return null
        var head = s
        var tail: List<Int> = emptyList()
        if (s.indexOf('.') >= 0) {
            val v4 = parseIpv4Strict(s.substring(s.lastIndexOf(':') + 1)) ?: return null
            tail = listOf((v4[0] shl 8) or v4[1], (v4[2] shl 8) or v4[3])
            head = s.substring(0, s.lastIndexOf(':') + 1)
            if (!head.endsWith("::")) head = head.dropLast(1)
        }
        val dbl = head.indexOf("::")
        val all: List<Int>
        if (dbl < 0) {
            val g = groups(head) ?: return null
            if (g.size + tail.size != 8) return null
            all = g + tail
        } else {
            if (dbl != head.lastIndexOf("::")) return null
            val left = groups(head.substring(0, dbl)) ?: return null
            val right = groups(head.substring(dbl + 2)) ?: return null
            val missing = 8 - left.size - right.size - tail.size
            if (missing < 1) return null
            all = left + List(missing) { 0 } + right + tail
        }
        return all.toIntArray()
    }

    private fun checkMagicDns(raw: String): TailnetHostCheck {
        val host = raw.lowercase()
        if (host.length > 253 || !host.endsWith(SUFFIX)) return refuse(TailnetHostReason.NOT_TAILNET_HOSTNAME)
        val labels = host.split('.')
        if (labels.size < 4) return refuse(TailnetHostReason.NOT_TAILNET_HOSTNAME)
        for (l in labels) {
            if (l.isEmpty() || l.length > 63 || l.startsWith("-") || l.endsWith("-")) return refuse(TailnetHostReason.MALFORMED)
            if (l.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }) return refuse(TailnetHostReason.MALFORMED)
        }
        return TailnetHostCheck(true, TailnetHostReason.MAGIC_DNS, host)
    }
}
