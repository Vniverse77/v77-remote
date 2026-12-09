package dev.ccpocket.protocol.e2e

/**
 * Pure-Kotlin cryptographic primitives matching the JVM/Android/iOS E2E suite:
 *   - SHA-256 (FIPS 180-4)
 *   - HMAC-SHA256 (RFC 2104)
 *   - AES-256-GCM (FIPS 197 + NIST SP 800-38D, 12-byte nonce, 16-byte tag)
 *   - NIST P-256 / secp256r1 ECDH (32-byte raw private scalar, 65-byte uncompressed public point)
 *
 * Used by the wasmJs browser target so end-to-end encryption works over plain HTTP on a tailnet
 * (where `window.crypto.subtle` is unavailable outside a secure context). Kept in commonMain as
 * internal so JVM tests can verify exact byte-for-byte parity against the JDK provider.
 */
internal object PureKotlinCrypto {

    // ── SHA-256 ──────────────────────────────────────────────────────────────────────────────────────

    private val SHA256_IV = intArrayOf(
        0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(),
        0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19,
    )

    private val SHA256_K = intArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
        0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
        0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
        0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
        0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
        0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
        0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
        0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
    )

    fun sha256(data: ByteArray): ByteArray {
        val bitLen = data.size.toLong() * 8L
        val padLen = ((56 - (data.size + 1) % 64) + 64) % 64
        val total = data.size + 1 + padLen + 8
        val padded = ByteArray(total)
        data.copyInto(padded)
        padded[data.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[total - 8 + i] = (bitLen ushr (56 - i * 8)).toByte()
        }

        val h = SHA256_IV.copyOf()
        val w = IntArray(64)
        var off = 0
        while (off < total) {
            for (i in 0 until 16) {
                val p = off + i * 4
                w[i] = ((padded[p].toInt() and 0xff) shl 24) or
                    ((padded[p + 1].toInt() and 0xff) shl 16) or
                    ((padded[p + 2].toInt() and 0xff) shl 8) or
                    (padded[p + 3].toInt() and 0xff)
            }
            for (i in 16 until 64) {
                val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
                val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }
            var a = h[0]
            var b = h[1]
            var c = h[2]
            var d = h[3]
            var e = h[4]
            var f = h[5]
            var g = h[6]
            var hh = h[7]
            for (i in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = hh + s1 + ch + SHA256_K[i] + w[i]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj
                hh = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d
            h[4] += e; h[5] += f; h[6] += g; h[7] += hh
            off += 64
        }

        val out = ByteArray(32)
        for (i in 0 until 8) {
            val v = h[i]
            out[i * 4] = (v ushr 24).toByte()
            out[i * 4 + 1] = (v ushr 16).toByte()
            out[i * 4 + 2] = (v ushr 8).toByte()
            out[i * 4 + 3] = v.toByte()
        }
        return out
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val k0 = ByteArray(64)
        val normalized = if (key.size > 64) sha256(key) else key
        normalized.copyInto(k0)
        val inner = ByteArray(64 + data.size)
        val outer = ByteArray(64 + 32)
        for (i in 0 until 64) {
            inner[i] = (k0[i].toInt() xor 0x36).toByte()
            outer[i] = (k0[i].toInt() xor 0x5c).toByte()
        }
        data.copyInto(inner, 64)
        sha256(inner).copyInto(outer, 64)
        val mac = sha256(outer)
        // best-effort wipe of key-derived pads (a GC'd heap can still hold copies; this just shortens exposure)
        k0.fill(0); inner.fill(0); outer.fill(0)
        if (normalized !== key) normalized.fill(0)
        return mac
    }

    // ── AES-256-GCM ──────────────────────────────────────────────────────────────────────────────────

    private val AES_SBOX: IntArray = IntArray(256) { x ->
        val inv = gf256Inv(x)
        inv xor rotl8(inv, 1) xor rotl8(inv, 2) xor rotl8(inv, 3) xor rotl8(inv, 4) xor 0x63
    }

    private fun rotl8(v: Int, n: Int): Int = ((v shl n) or (v ushr (8 - n))) and 0xff

    private fun gf256Mul(a: Int, b: Int): Int {
        var aa = a
        var bb = b
        var r = 0
        repeat(8) {
            if ((bb and 1) != 0) r = r xor aa
            val hi = aa and 0x80
            aa = (aa shl 1) and 0xff
            if (hi != 0) aa = aa xor 0x1b
            bb = bb ushr 1
        }
        return r
    }

    private fun gf256Inv(x: Int): Int {
        if (x == 0) return 0
        // x^254 in GF(2^8)
        var base = x
        var res = 1
        var exp = 254
        while (exp > 0) {
            if ((exp and 1) != 0) res = gf256Mul(res, base)
            base = gf256Mul(base, base)
            exp = exp ushr 1
        }
        return res
    }

    private fun aes256KeySchedule(key: ByteArray): IntArray {
        require(key.size == 32) { "AES-256 requires a 32-byte key" }
        val w = IntArray(60)
        for (i in 0 until 8) {
            val p = i * 4
            w[i] = ((key[p].toInt() and 0xff) shl 24) or
                ((key[p + 1].toInt() and 0xff) shl 16) or
                ((key[p + 2].toInt() and 0xff) shl 8) or
                (key[p + 3].toInt() and 0xff)
        }
        var rcon = 1
        for (i in 8 until 60) {
            var temp = w[i - 1]
            if (i % 8 == 0) {
                temp = subWord(temp.rotateLeft(8)) xor (rcon shl 24)
                rcon = xtime(rcon)
            } else if (i % 8 == 4) {
                temp = subWord(temp)
            }
            w[i] = w[i - 8] xor temp
        }
        return w
    }

    private fun subWord(v: Int): Int =
        (AES_SBOX[(v ushr 24) and 0xff] shl 24) or
            (AES_SBOX[(v ushr 16) and 0xff] shl 16) or
            (AES_SBOX[(v ushr 8) and 0xff] shl 8) or
            AES_SBOX[v and 0xff]

    private fun xtime(b: Int): Int {
        val shifted = (b shl 1) and 0xff
        return if ((b and 0x80) != 0) shifted xor 0x1b else shifted
    }

    private fun aes256EncryptBlock(input: ByteArray, rk: IntArray): ByteArray {
        val s = IntArray(16) { input[it].toInt() and 0xff }
        addRoundKey(s, rk, 0)
        val tmp = IntArray(16)
        for (round in 1..14) {
            for (i in 0 until 16) s[i] = AES_SBOX[s[i]]
            // ShiftRows (column-major layout: index = col*4 + row)
            tmp[0] = s[0]; tmp[1] = s[5]; tmp[2] = s[10]; tmp[3] = s[15]
            tmp[4] = s[4]; tmp[5] = s[9]; tmp[6] = s[14]; tmp[7] = s[3]
            tmp[8] = s[8]; tmp[9] = s[13]; tmp[10] = s[2]; tmp[11] = s[7]
            tmp[12] = s[12]; tmp[13] = s[1]; tmp[14] = s[6]; tmp[15] = s[11]
            if (round < 14) {
                for (c in 0 until 4) {
                    val o = c * 4
                    val a0 = tmp[o]; val a1 = tmp[o + 1]; val a2 = tmp[o + 2]; val a3 = tmp[o + 3]
                    val t = a0 xor a1 xor a2 xor a3
                    s[o] = a0 xor t xor xtime(a0 xor a1)
                    s[o + 1] = a1 xor t xor xtime(a1 xor a2)
                    s[o + 2] = a2 xor t xor xtime(a2 xor a3)
                    s[o + 3] = a3 xor t xor xtime(a3 xor a0)
                }
            } else {
                tmp.copyInto(s)
            }
            addRoundKey(s, rk, round * 4)
        }
        return ByteArray(16) { s[it].toByte() }
    }

    private fun addRoundKey(s: IntArray, rk: IntArray, wordOffset: Int) {
        for (c in 0 until 4) {
            val w = rk[wordOffset + c]
            val o = c * 4
            s[o] = s[o] xor ((w ushr 24) and 0xff)
            s[o + 1] = s[o + 1] xor ((w ushr 16) and 0xff)
            s[o + 2] = s[o + 2] xor ((w ushr 8) and 0xff)
            s[o + 3] = s[o + 3] xor (w and 0xff)
        }
    }

    private fun readU64BE(b: ByteArray, off: Int): ULong {
        var v = 0UL
        for (i in 0 until 8) {
            v = (v shl 8) or (b[off + i].toLong() and 0xffL).toULong()
        }
        return v
    }

    private fun writeU64BE(b: ByteArray, off: Int, v: ULong) {
        for (i in 0 until 8) {
            b[off + i] = ((v shr (56 - i * 8)) and 0xffUL).toByte()
        }
    }

    private fun ghashMul(xHi: ULong, xLo: ULong, yHi: ULong, yLo: ULong): Pair<ULong, ULong> {
        var zHi = 0UL
        var zLo = 0UL
        var vHi = yHi
        var vLo = yLo
        for (i in 0 until 128) {
            val bit = if (i < 64) ((xHi shr (63 - i)) and 1UL) else ((xLo shr (127 - i)) and 1UL)
            if (bit != 0UL) {
                zHi = zHi xor vHi
                zLo = zLo xor vLo
            }
            val lsb = (vLo and 1UL) != 0UL
            vLo = (vLo shr 1) or (vHi shl 63)
            vHi = vHi shr 1
            if (lsb) vHi = vHi xor 0xE100000000000000UL
        }
        return zHi to zLo
    }

    private fun ghash(h: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray {
        val hHi = readU64BE(h, 0)
        val hLo = readU64BE(h, 8)
        var yHi = 0UL
        var yLo = 0UL

        fun feed(data: ByteArray) {
            var off = 0
            val block = ByteArray(16)
            while (off < data.size) {
                val n = minOf(16, data.size - off)
                block.fill(0)
                data.copyInto(block, 0, off, off + n)
                val bHi = readU64BE(block, 0)
                val bLo = readU64BE(block, 8)
                val next = ghashMul(yHi xor bHi, yLo xor bLo, hHi, hLo)
                yHi = next.first
                yLo = next.second
                off += 16
            }
        }

        feed(aad)
        feed(ct)
        val lenHi = (aad.size.toLong() * 8L).toULong()
        val lenLo = (ct.size.toLong() * 8L).toULong()
        val fin = ghashMul(yHi xor lenHi, yLo xor lenLo, hHi, hLo)
        return ByteArray(16).also {
            writeU64BE(it, 0, fin.first)
            writeU64BE(it, 8, fin.second)
        }
    }

    private fun gctr(rk: IntArray, icb: ByteArray, input: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        val cb = icb.copyOf()
        var off = 0
        while (off < input.size) {
            val ks = aes256EncryptBlock(cb, rk)
            val n = minOf(16, input.size - off)
            for (i in 0 until n) out[off + i] = (input[off + i].toInt() xor ks[i].toInt()).toByte()
            inc32(cb)
            off += 16
        }
        return out
    }

    private fun inc32(cb: ByteArray) {
        val ctr = (((cb[12].toInt() and 0xff) shl 24) or
            ((cb[13].toInt() and 0xff) shl 16) or
            ((cb[14].toInt() and 0xff) shl 8) or
            (cb[15].toInt() and 0xff)) + 1
        cb[12] = (ctr ushr 24).toByte()
        cb[13] = (ctr ushr 16).toByte()
        cb[14] = (ctr ushr 8).toByte()
        cb[15] = ctr.toByte()
    }

    fun aesGcmSeal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256-GCM requires a 32-byte key" }
        require(nonce.size == 12) { "AES-256-GCM requires a 12-byte nonce" }
        val rk = aes256KeySchedule(key)
        val h = aes256EncryptBlock(ByteArray(16), rk)
        val j0 = ByteArray(16).also { nonce.copyInto(it); it[15] = 1 }
        val icb = j0.copyOf().also(::inc32)
        val ct = gctr(rk, icb, plaintext)
        val s = ghash(h, aad, ct)
        val mask = aes256EncryptBlock(j0, rk)
        val out = ByteArray(ct.size + 16)
        ct.copyInto(out)
        for (i in 0 until 16) out[ct.size + i] = (s[i].toInt() xor mask[i].toInt()).toByte()
        rk.fill(0); h.fill(0); mask.fill(0); s.fill(0); j0.fill(0); icb.fill(0)
        return out
    }

    fun aesGcmOpen(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? {
        if (key.size != 32 || nonce.size != 12 || ciphertext.size < 16) return null
        val rk = aes256KeySchedule(key)
        val h = aes256EncryptBlock(ByteArray(16), rk)
        val j0 = ByteArray(16).also { nonce.copyInto(it); it[15] = 1 }
        val ctLen = ciphertext.size - 16
        val ct = ciphertext.copyOfRange(0, ctLen)
        val s = ghash(h, aad, ct)
        val mask = aes256EncryptBlock(j0, rk)
        var diff = 0
        for (i in 0 until 16) {
            val expected = (s[i].toInt() xor mask[i].toInt()) and 0xff
            val actual = ciphertext[ctLen + i].toInt() and 0xff
            diff = diff or (expected xor actual)
        }
        if (diff != 0) {
            rk.fill(0); h.fill(0); mask.fill(0); s.fill(0); j0.fill(0)
            return null
        }
        val icb = j0.copyOf().also(::inc32)
        val pt = gctr(rk, icb, ct)
        rk.fill(0); h.fill(0); mask.fill(0); s.fill(0); j0.fill(0); icb.fill(0)
        return pt
    }

    // ── NIST P-256 (secp256r1) ECDH ──────────────────────────────────────────────────────────────────
    // 256-bit integers stored as 8 unsigned 32-bit limbs in little-endian order (limb[0] = LSB).

    private const val MASK32 = 0xFFFFFFFFL

    private val P256_P = intArrayOf(
        0xffffffff.toInt(), 0xffffffff.toInt(), 0xffffffff.toInt(), 0x00000000,
        0x00000000, 0x00000000, 0x00000001, 0xffffffff.toInt(),
    )
    private val P256_N = intArrayOf(
        0xfc632551.toInt(), 0xf3b9cac2.toInt(), 0xa7179e84.toInt(), 0xbce6faad.toInt(),
        0xffffffff.toInt(), 0xffffffff.toInt(), 0x00000000, 0xffffffff.toInt(),
    )
    private val P256_B = intArrayOf(
        0x27d2604b, 0x3bce3c3e, 0xcc53b0f6.toInt(), 0x651d06b0,
        0x769886bc, 0xb3ebbd55.toInt(), 0xaa3a93e7.toInt(), 0x5ac635d8,
    )
    private val P256_GX = intArrayOf(
        0xd898c296.toInt(), 0xf4a13945.toInt(), 0x2deb33a0, 0x77037d81,
        0x63a440f2, 0xf8bce6e5.toInt(), 0xe12c4247.toInt(), 0x6b17d1f2,
    )
    private val P256_GY = intArrayOf(
        0x37bf51f5, 0xcbb64068.toInt(), 0x6b315ece, 0x2bce3357,
        0x7c0f9e16, 0x8ee7eb4a.toInt(), 0xfe1a7f9b.toInt(), 0x4fe342e2,
    )
    private val P256_P_MINUS_2 = intArrayOf(
        0xfffffffd.toInt(), 0xffffffff.toInt(), 0xffffffff.toInt(), 0x00000000,
        0x00000000, 0x00000000, 0x00000001, 0xffffffff.toInt(),
    )
    private val ZERO = IntArray(8)
    private val ONE = intArrayOf(1, 0, 0, 0, 0, 0, 0, 0)

    private fun decodeBE256(bytes: ByteArray, off: Int = 0): IntArray {
        val out = IntArray(8)
        for (i in 0 until 8) {
            val p = off + (7 - i) * 4
            out[i] = ((bytes[p].toInt() and 0xff) shl 24) or
                ((bytes[p + 1].toInt() and 0xff) shl 16) or
                ((bytes[p + 2].toInt() and 0xff) shl 8) or
                (bytes[p + 3].toInt() and 0xff)
        }
        return out
    }

    private fun encodeBE256(a: IntArray): ByteArray {
        val out = ByteArray(32)
        for (i in 0 until 8) {
            val v = a[7 - i]
            out[i * 4] = (v ushr 24).toByte()
            out[i * 4 + 1] = (v ushr 16).toByte()
            out[i * 4 + 2] = (v ushr 8).toByte()
            out[i * 4 + 3] = v.toByte()
        }
        return out
    }

    private fun isZero(a: IntArray): Boolean {
        var acc = 0
        for (i in 0 until 8) acc = acc or a[i]
        return acc == 0
    }

    private fun cmp256(a: IntArray, b: IntArray): Int {
        for (i in 7 downTo 0) {
            val ai = a[i].toLong() and MASK32
            val bi = b[i].toLong() and MASK32
            if (ai != bi) return if (ai < bi) -1 else 1
        }
        return 0
    }

    private fun addRaw(a: IntArray, b: IntArray, dst: IntArray): Long {
        var carry = 0L
        for (i in 0 until 8) {
            val sum = (a[i].toLong() and MASK32) + (b[i].toLong() and MASK32) + carry
            dst[i] = sum.toInt()
            carry = sum ushr 32
        }
        return carry
    }

    private fun subRaw(a: IntArray, b: IntArray, dst: IntArray): Long {
        var borrow = 0L
        for (i in 0 until 8) {
            val diff = (a[i].toLong() and MASK32) - (b[i].toLong() and MASK32) - borrow
            dst[i] = diff.toInt()
            borrow = if (diff < 0L) 1L else 0L
        }
        return borrow
    }

    private fun fpAdd(a: IntArray, b: IntArray): IntArray {
        val out = IntArray(8)
        val carry = addRaw(a, b, out)
        if (carry != 0L || cmp256(out, P256_P) >= 0) subRaw(out, P256_P, out)
        return out
    }

    private fun fpSub(a: IntArray, b: IntArray): IntArray {
        val out = IntArray(8)
        val borrow = subRaw(a, b, out)
        if (borrow != 0L) addRaw(out, P256_P, out)
        return out
    }

    private fun fpMul(a: IntArray, b: IntArray): IntArray {
        val prod = LongArray(16)
        for (i in 0 until 8) {
            val ai = a[i].toLong() and MASK32
            var carry = 0L
            for (j in 0 until 8) {
                val bj = b[j].toLong() and MASK32
                val cur = prod[i + j] + ai * bj + carry
                prod[i + j] = cur and MASK32
                carry = cur ushr 32
            }
            prod[i + 8] = carry
        }
        return fpReduceP256(prod)
    }

    private fun fpSqr(a: IntArray): IntArray = fpMul(a, a)

    /** FIPS 186-4 D.2.3 fast reduction modulo P-256 prime p = 2^256 - 2^224 + 2^192 + 2^96 - 1. */
    private fun fpReduceP256(c: LongArray): IntArray {
        val acc = LongArray(8)
        acc[0] = c[0] + c[8] + c[9] - c[11] - c[12] - c[13] - c[14]
        acc[1] = c[1] + c[9] + c[10] - c[12] - c[13] - c[14] - c[15]
        acc[2] = c[2] + c[10] + c[11] - c[13] - c[14] - c[15]
        acc[3] = c[3] + 2L * c[11] + 2L * c[12] + c[13] - c[15] - c[8] - c[9]
        acc[4] = c[4] + 2L * c[12] + 2L * c[13] + c[14] - c[9] - c[10]
        acc[5] = c[5] + 2L * c[13] + 2L * c[14] + c[15] - c[10] - c[11]
        acc[6] = c[6] + 3L * c[14] + 2L * c[15] + c[13] - c[8] - c[9]
        acc[7] = c[7] + 3L * c[15] + c[8] - c[10] - c[11] - c[12] - c[13]

        val out = IntArray(8)
        var carry = 0L
        for (i in 0 until 8) {
            val v = acc[i] + carry
            out[i] = v.toInt()
            carry = v shr 32 // arithmetic shift preserves sign
        }
        while (carry < 0L) {
            carry += addRaw(out, P256_P, out)
        }
        while (carry > 0L) {
            carry -= subRaw(out, P256_P, out)
        }
        while (cmp256(out, P256_P) >= 0) {
            subRaw(out, P256_P, out)
        }
        return out
    }

    /** Modular inverse in F_p via Fermat's Little Theorem: a^(p-2) mod p. */
    private fun fpInv(a: IntArray): IntArray {
        var result = ONE.copyOf()
        var base = a.copyOf()
        for (limb in 0 until 8) {
            val w = P256_P_MINUS_2[limb]
            for (bit in 0 until 32) {
                if (((w ushr bit) and 1) != 0) result = fpMul(result, base)
                base = fpSqr(base)
            }
        }
        return result
    }

    private class JacobianPoint(val x: IntArray, val y: IntArray, val z: IntArray) {
        val isInfinity: Boolean get() = isZero(z)
    }

    private val INFINITY = JacobianPoint(ZERO, ONE, ZERO)

    private fun pointDouble(p: JacobianPoint): JacobianPoint {
        if (p.isInfinity || isZero(p.y)) return INFINITY
        val delta = fpSqr(p.z)
        val gamma = fpSqr(p.y)
        val beta = fpMul(p.x, gamma)
        val t1 = fpSub(p.x, delta)
        val t2 = fpAdd(p.x, delta)
        val prod = fpMul(t1, t2)
        val alpha = fpAdd(fpAdd(prod, prod), prod) // 3 * (X - Z^2) * (X + Z^2)
        val beta2 = fpAdd(beta, beta)
        val beta4 = fpAdd(beta2, beta2)
        val beta8 = fpAdd(beta4, beta4)
        val x3 = fpSub(fpSqr(alpha), beta8)
        val yPlusZ = fpAdd(p.y, p.z)
        val z3 = fpSub(fpSub(fpSqr(yPlusZ), gamma), delta)
        val gammaSqr = fpSqr(gamma)
        val g2 = fpAdd(gammaSqr, gammaSqr)
        val g4 = fpAdd(g2, g2)
        val g8 = fpAdd(g4, g4)
        val y3 = fpSub(fpMul(alpha, fpSub(beta4, x3)), g8)
        return JacobianPoint(x3, y3, z3)
    }

    private fun pointAdd(p1: JacobianPoint, p2: JacobianPoint): JacobianPoint {
        if (p1.isInfinity) return p2
        if (p2.isInfinity) return p1
        val z1z1 = fpSqr(p1.z)
        val z2z2 = fpSqr(p2.z)
        val u1 = fpMul(p1.x, z2z2)
        val u2 = fpMul(p2.x, z1z1)
        val s1 = fpMul(p1.y, fpMul(p2.z, z2z2))
        val s2 = fpMul(p2.y, fpMul(p1.z, z1z1))
        if (cmp256(u1, u2) == 0) {
            return if (cmp256(s1, s2) == 0) pointDouble(p1) else INFINITY
        }
        val h = fpSub(u2, u1)
        val h2 = fpAdd(h, h)
        val i = fpSqr(h2)
        val j = fpMul(h, i)
        val r0 = fpSub(s2, s1)
        val r = fpAdd(r0, r0)
        val v = fpMul(u1, i)
        val v2 = fpAdd(v, v)
        val x3 = fpSub(fpSub(fpSqr(r), j), v2)
        val s1j = fpMul(s1, j)
        val y3 = fpSub(fpMul(r, fpSub(v, x3)), fpAdd(s1j, s1j))
        val z1PlusZ2 = fpAdd(p1.z, p2.z)
        val z3 = fpMul(fpSub(fpSub(fpSqr(z1PlusZ2), z1z1), z2z2), h)
        return JacobianPoint(x3, y3, z3)
    }

    private fun scalarMul(scalar: IntArray, base: JacobianPoint): JacobianPoint {
        var r0 = INFINITY
        var r1 = base
        // Montgomery ladder over 256 bits
        for (limb in 7 downTo 0) {
            val w = scalar[limb]
            for (bit in 31 downTo 0) {
                val b = (w ushr bit) and 1
                if (b == 0) {
                    r1 = pointAdd(r0, r1)
                    r0 = pointDouble(r0)
                } else {
                    r0 = pointAdd(r0, r1)
                    r1 = pointDouble(r1)
                }
            }
        }
        return r0
    }

    private fun toAffine(p: JacobianPoint): Pair<IntArray, IntArray> {
        require(!p.isInfinity) { "point at infinity" }
        val zInv = fpInv(p.z)
        val zInv2 = fpSqr(zInv)
        val zInv3 = fpMul(zInv2, zInv)
        return fpMul(p.x, zInv2) to fpMul(p.y, zInv3)
    }

    private fun isOnCurve(x: IntArray, y: IntArray): Boolean {
        if (cmp256(x, P256_P) >= 0 || cmp256(y, P256_P) >= 0) return false
        // y^2 == x^3 - 3x + b (mod p)
        val lhs = fpSqr(y)
        val x2 = fpSqr(x)
        val x3 = fpMul(x2, x)
        val threeX = fpAdd(fpAdd(x, x), x)
        val rhs = fpAdd(fpSub(x3, threeX), P256_B)
        return cmp256(lhs, rhs) == 0
    }

    fun publicKeyFromPrivate(privateRaw: ByteArray): ByteArray {
        require(privateRaw.size == 32) { "P-256 private key must be 32 bytes" }
        val d = decodeBE256(privateRaw)
        require(!isZero(d) && cmp256(d, P256_N) < 0) { "P-256 private scalar out of range" }
        val g = JacobianPoint(P256_GX, P256_GY, ONE)
        val (x, y) = toAffine(scalarMul(d, g))
        val out = ByteArray(65)
        out[0] = 0x04
        encodeBE256(x).copyInto(out, 1)
        encodeBE256(y).copyInto(out, 33)
        return out
    }

    fun generateKeyPair(randomBytes: (Int) -> ByteArray): E2ECrypto.KeyPair {
        while (true) {
            val priv = randomBytes(32)
            require(priv.size == 32) { "randomBytes must return requested length" }
            val d = decodeBE256(priv)
            if (!isZero(d) && cmp256(d, P256_N) < 0) {
                return E2ECrypto.KeyPair(privateRaw = priv, publicRaw = publicKeyFromPrivate(priv))
            }
        }
    }

    fun agree(privateRaw: ByteArray, peerPublicRaw: ByteArray): ByteArray {
        require(privateRaw.size == 32) { "P-256 private key must be 32 bytes" }
        require(peerPublicRaw.size == E2ECrypto.PUBLIC_KEY_SIZE && peerPublicRaw[0] == 0x04.toByte()) {
            "P-256 public key must be 65-byte uncompressed point"
        }
        val d = decodeBE256(privateRaw)
        require(!isZero(d) && cmp256(d, P256_N) < 0) { "P-256 private scalar out of range" }
        val x = decodeBE256(peerPublicRaw, 1)
        val y = decodeBE256(peerPublicRaw, 33)
        require(isOnCurve(x, y)) { "peer public key is not on P-256 curve" }
        val shared = scalarMul(d, JacobianPoint(x, y, ONE))
        require(!shared.isInfinity) { "ECDH shared point at infinity" }
        val (sx, _) = toAffine(shared)
        val out = encodeBE256(sx)
        d.fill(0) // the decoded private scalar
        return out
    }
}
