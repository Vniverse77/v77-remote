package dev.ccpocket.protocol.e2e

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/**
 * Published test vectors for every primitive the browser (wasm) build runs in pure Kotlin. They live in
 * commonTest, so they run on the JVM (against the JDK-backed platform crypto) AND on wasm (against
 * [PureKotlinCrypto]). A failure here is a real crypto bug, not a test problem.
 *
 * Sources: FIPS 180-4 / NIST examples (SHA-256), RFC 4231 (HMAC-SHA256), RFC 5869 (HKDF-SHA256),
 * McGrew and Viega GCM spec test cases 13-16, which NIST SP 800-38D points to (AES-256-GCM),
 * NIST CAVP KAS ECC CDH P-256 (ECDH). Padding-boundary and odd-length values that are not printed in a
 * standard were produced with OpenSSL-backed software and cross-checked against the printed ones.
 */
class PublishedCryptoVectorsTest {

    // ---- SHA-256 ----

    @Test
    fun sha256_nist_examples() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha(ByteArray(0)))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha("abc".encodeToByteArray()))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            sha("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()),
        )
    }

    @Test
    fun sha256_padding_boundaries() {
        // message of n bytes, byte i = (i*7+3) and 0xff. 55 = last length that fits one block, 56 = first that needs two.
        val expected = mapOf(
            1 to "084fed08b978af4d7d196a7446a86b58009e636b611db16211b65a9aadff29c5",
            54 to "160bbf14b458c877b7049e7cb5771dd653930f97d20bdd8ee795c16062906233",
            55 to "e7313d333c272e639f790978283f9eb392e843d0f29b7016828bb1daa4aac70b",
            56 to "4324d65f3c103567f5589c710bc08f8523f929a9272e3af36fc968e52abc6c27",
            57 to "35df609437dcfea3279283ab79fd554e2bf78f8f7ae2de532d8ee300b09e8f73",
            63 to "81c80242132f230c3bd41b3e63bbcff16107339549214a99614ff26664625055",
            64 to "39e3d7b6b5d075d37d053ad89b24b41bef4f3c29760c84447cab3f3be1882241",
            65 to "aacca6ff74fdbb296d165a45cecfa04e5127bc008770fbbdd48006f2d2fae95e",
            119 to "9ce7368e4daf32341631b492e80359dc9f594b48453cd0dd5bf0b19279cc177e",
            120 to "7836b787757e95e58b3ca5aec90b1b004e8deba1e50e9675af9cabf1a13a04b5",
            128 to "d2742f1f4ac6bb7ca2b239ee18402ba8b3f9f8e652d2a72973c2b9ba11c08cf6",
        )
        for ((n, hash) in expected) assertEquals(hash, sha(ByteArray(n) { ((it * 7 + 3) and 0xff).toByte() }), "len=$n")
    }

    // ---- HMAC-SHA256, RFC 4231 ----

    @Test
    fun hmac_sha256_rfc4231() {
        val cases = listOf(
            Triple(ByteArray(20) { 0x0b }, "Hi There".encodeToByteArray(), "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7"),
            Triple("Jefe".encodeToByteArray(), "what do ya want for nothing?".encodeToByteArray(), "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"),
            Triple(ByteArray(20) { 0xaa.toByte() }, ByteArray(50) { 0xdd.toByte() }, "773ea91e36800e46854db8ebd09181a72959098b3ef8c122d9635514ced565fe"),
            Triple(ByteArray(25) { (it + 1).toByte() }, ByteArray(50) { 0xcd.toByte() }, "82558a389a443c0ea4cc819899f2083a85f0faa3e578f8077a2e3ff46729665b"),
            // keys longer than the 64-byte block are hashed first
            Triple(ByteArray(131) { 0xaa.toByte() }, "Test Using Larger Than Block-Size Key - Hash Key First".encodeToByteArray(),
                "60e431591ee0b67f0d8a26aacbf5b77f8e0bc6213728c5140546040f0ee37f54"),
            Triple(ByteArray(131) { 0xaa.toByte() },
                ("This is a test using a larger than block-size key and a larger than block-size data. " +
                    "The key needs to be hashed before being used by the HMAC algorithm.").encodeToByteArray(),
                "9b09ffa71b942fcb27635fbcd5b0e944bfdc63644f0713938a7f51535c3a35e2"),
        )
        cases.forEachIndexed { i, (k, d, mac) -> assertEquals(mac, PureKotlinCrypto.hmacSha256(k, d).toHex(), "case ${i + 1}") }
    }

    // ---- HKDF-SHA256, RFC 5869 ----

    @Test
    fun hkdf_sha256_rfc5869() {
        // test case 1
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            E2ECrypto.hkdf(ByteArray(22) { 0x0b }, ByteArray(13) { it.toByte() }, ByteArray(10) { (0xf0 + it).toByte() }, 42).toHex(),
        )
        // test case 2: longer inputs, 82 bytes of output (3 blocks)
        assertEquals(
            "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71cc30c58179ec3e87c14c01d5c1f3434f1d87",
            E2ECrypto.hkdf(ByteArray(80) { it.toByte() }, ByteArray(80) { (0x60 + it).toByte() }, ByteArray(80) { (0xb0 + it).toByte() }, 82).toHex(),
        )
        // test case 3: empty salt and info
        assertEquals(
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
            E2ECrypto.hkdf(ByteArray(22) { 0x0b }, ByteArray(0), ByteArray(0), 42).toHex(),
        )
    }

    // ---- AES-256-GCM (McGrew and Viega cases 13-16, the SP 800-38D reference vectors) ----

    private val zeroKey = ByteArray(32)
    private val zeroIv = ByteArray(12)
    private val key16 = hex("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308")
    private val iv16 = hex("cafebabefacedbaddecaf888")
    private val pt60 = hex(
        "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
            "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39",
    )
    private val aad20 = hex("feedfacedeadbeeffeedfacedeadbeefabaddad2")

    @Test
    fun gcm_empty_plaintext_and_one_block() {
        // case 13: empty plaintext, tag only
        assertEquals("530f8afbc74536b9a963b4f1c4cb738b", PureKotlinCrypto.aesGcmSeal(zeroKey, zeroIv, ByteArray(0), ByteArray(0)).toHex())
        assertContentEquals(ByteArray(0), PureKotlinCrypto.aesGcmOpen(zeroKey, zeroIv, hex("530f8afbc74536b9a963b4f1c4cb738b"), ByteArray(0)))
        // case 14: one zero block
        val c14 = hex("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919")
        assertContentEquals(c14, PureKotlinCrypto.aesGcmSeal(zeroKey, zeroIv, ByteArray(16), ByteArray(0)))
        assertContentEquals(c14, E2ECrypto.seal(zeroKey, zeroIv, ByteArray(16), ByteArray(0)))
        assertContentEquals(ByteArray(16), E2ECrypto.open(zeroKey, zeroIv, c14, ByteArray(0)))
    }

    @Test
    fun gcm_multi_block_and_aad_with_odd_length() {
        // case 15: 64 bytes, no AAD
        val pt64 = pt60 + hex("1aafd255")
        val c15 = hex(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
                "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662898015ad" + "b094dac5d93471bdec1a502270e3cc6c",
        )
        assertContentEquals(c15, PureKotlinCrypto.aesGcmSeal(key16, iv16, pt64, ByteArray(0)))
        assertContentEquals(pt64, PureKotlinCrypto.aesGcmOpen(key16, iv16, c15, ByteArray(0)))
        // case 16: 60-byte plaintext (not a block multiple) with 20-byte AAD
        val c16 = hex(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
                "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662" + "76fc6ece0f4e1768cddf8853bb2d551b",
        )
        assertContentEquals(c16, PureKotlinCrypto.aesGcmSeal(key16, iv16, pt60, aad20))
        assertContentEquals(c16, E2ECrypto.seal(key16, iv16, pt60, aad20))
        assertContentEquals(pt60, PureKotlinCrypto.aesGcmOpen(key16, iv16, c16, aad20))
        assertContentEquals(pt60, E2ECrypto.open(key16, iv16, c16, aad20))
    }

    @Test
    fun gcm_odd_lengths_with_aad() {
        // plaintext byte i = (i*5+1) and 0xff, AAD = 0,1,2,... (n%7+3 bytes); key16/iv16
        val vectors = listOf(
            Triple(1, 4, "8acc2180712ab14cf1aff15f238a917b5b"),
            Triple(15, 4, "8a1af8c574c864c678080d5eb83323cbaa843b6bca11b1c56a29350fa1cbd6"),
            Triple(17, 6, "8a1af8c574c864c678080d5eb83323abb35f23815c802c4d6374f35bbb6a305c56"),
            Triple(31, 6, "8a1af8c574c864c678080d5eb83323abb3cb7eefcfbb586722aa110822f6cc0e1e185286fde03a51571ed268365db4"),
            Triple(33, 8, "8a1af8c574c864c678080d5eb83323abb3cb7eefcfbb586722aa110822f6cc4431c20f0c041bbf85d7ad83385ac379c030"),
        )
        for ((n, aadLen, ct) in vectors) {
            val pt = ByteArray(n) { ((it * 5 + 1) and 0xff).toByte() }
            val aad = ByteArray(aadLen) { it.toByte() }
            assertContentEquals(hex(ct), PureKotlinCrypto.aesGcmSeal(key16, iv16, pt, aad), "seal n=$n")
            // platform open only: the JDK refuses to seal twice with one key and nonce
            assertContentEquals(pt, E2ECrypto.open(key16, iv16, hex(ct), aad), "platform open n=$n")
            assertContentEquals(pt, PureKotlinCrypto.aesGcmOpen(key16, iv16, hex(ct), aad), "open n=$n")
        }
    }

    @Test
    fun gcm_rejects_any_tag_aad_nonce_key_or_length_mismatch() {
        val c16 = hex(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
                "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662" + "76fc6ece0f4e1768cddf8853bb2d551b",
        )
        // every single-bit flip in the tag, and a few in the body, must be rejected
        for (i in c16.size - 16 until c16.size) for (bit in 0..7) {
            val bad = c16.copyOf().also { it[i] = (it[i].toInt() xor (1 shl bit)).toByte() }
            assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, bad, aad20), "tag byte $i bit $bit")
            assertNull(E2ECrypto.open(key16, iv16, bad, aad20), "platform tag byte $i bit $bit")
        }
        for (i in listOf(0, 7, 30, 59)) {
            val bad = c16.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, bad, aad20), "body byte $i")
        }
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, c16, aad20.copyOf(19)), "truncated AAD")
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, c16, ByteArray(0)), "missing AAD")
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, hex("cafebabefacedbaddecaf889"), c16, aad20), "wrong nonce")
        assertNull(PureKotlinCrypto.aesGcmOpen(zeroKey, iv16, c16, aad20), "wrong key")
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, c16.copyOf(c16.size - 1), aad20), "truncated tag")
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, c16.copyOf(15), aad20), "shorter than a tag")
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, ByteArray(0), aad20), "empty input")
        assertNull(PureKotlinCrypto.aesGcmOpen(key16, iv16, c16 + byteArrayOf(0), aad20), "appended byte")
    }

    // ---- ECDH P-256 ----

    @Test
    fun ecdh_nist_cavp_kas_ecc_cdh_p256() {
        // NIST CAVP KAS_ECC_CDH_PrimitiveTest P-256, COUNT=0
        val qCavs = hex(
            "04" + "700c48f77f56584c5cc632ca65640db91b6bacce3a4df6b42ce7cc838833d287" +
                "db71e509e3fd9b060ddb20ba5c51dcc5948d46fbf640dfe0441782cab85fa4ac",
        )
        val dIut = hex("7d7dc5f71eb29ddaf80d6214632eeae03d9058af1fb6d22ed80badb62bc1a534")
        val qIut = hex(
            "04" + "ead218590119e8876b29146ff89ca61770c4edbbf97d38ce385ed281d8a6b230" +
                "28af61281fd35e2fa7002523acc85a429cb06ee6648325389f59edfce1405141",
        )
        val zIut = "46fc62106420ff012e54a434fbdd2d25ccc5852060561e68040dd7778997bd7b"
        assertContentEquals(qIut, PureKotlinCrypto.publicKeyFromPrivate(dIut))
        assertEquals(zIut, PureKotlinCrypto.agree(dIut, qCavs).toHex())
        assertEquals(zIut, E2ECrypto.agree(dIut, qCavs).toHex())
    }

    @Test
    fun p256_public_key_derivation_known_multiples_of_g() {
        fun d(v: Long) = ByteArray(32).also { for (i in 0 until 8) it[31 - i] = (v ushr (8 * i)).toByte() }
        val gx = "6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296"
        val gy = "4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5"
        assertEquals("04$gx$gy", PureKotlinCrypto.publicKeyFromPrivate(d(1)).toHex())
        assertEquals("047cf27b188d034f7e8a52380304b51ac3c08969e277f21b35a60b48fc4766997807775510db8ed040293d9ac69f7430dbba7dade63ce982299e04b79d227873d1",
            PureKotlinCrypto.publicKeyFromPrivate(d(2)).toHex())
        assertEquals("045ecbe4d1a6330a44c8f7ef951d4bf165e6c6b721efada985fb41661bc6e7fd6c8734640c4998ff7e374b06ce1a64a2ecd82ab036384fb83d9a79b127a27d5032",
            PureKotlinCrypto.publicKeyFromPrivate(d(3)).toHex())
        // n-1 = -G: same x, y negated
        val nMinus1 = hex("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632550")
        assertEquals("046b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296b01cbd1c01e58065711814b583f061e9d431cca994cea1313449bf97c840ae0a",
            PureKotlinCrypto.publicKeyFromPrivate(nMinus1).toHex())
        assertEquals("04a8f0e39d3458785dce9b51b1d9b3e9bd1a6d239e81f4b692c9afdd01b58e82690d1c67d01e5adc5d23785c32c557d05121ff8ac1b5ba03ffe1f02a23a6b9f40a",
            PureKotlinCrypto.publicKeyFromPrivate(d(0x7fffffffffffffffL)).toHex())
    }

    @Test
    fun ecdh_rejects_invalid_public_points_and_scalars() {
        val dIut = hex("7d7dc5f71eb29ddaf80d6214632eeae03d9058af1fb6d22ed80badb62bc1a534")
        val goodX = "700c48f77f56584c5cc632ca65640db91b6bacce3a4df6b42ce7cc838833d287"
        val goodY = "db71e509e3fd9b060ddb20ba5c51dcc5948d46fbf640dfe0441782cab85fa4ac"
        val p = "ffffffff00000001000000000000000000000000ffffffffffffffffffffffff"
        val zero = "00".repeat(32)
        val good = hex("04$goodX$goodY")
        // sanity: the unmodified point works, so each failure below is caused by the modification
        assertEquals(32, PureKotlinCrypto.agree(dIut, good).size)
        val bad = mapOf(
            "y off by one (not on curve)" to "04$goodX${goodY.dropLast(2)}ad",
            "x off by one (not on curve)" to "04${goodX.dropLast(2)}88$goodY",
            "x = p" to "04$p$goodY",
            "x = p + x_good would wrap (x >= p)" to "04${"ff".repeat(32)}$goodY",
            "y >= p" to "04$goodX${"ff".repeat(32)}",
            "all zero (point at infinity encoding)" to "04$zero$zero",
            "x = 0, y = 0" to "04${zero}$zero",
            "compressed prefix 02" to "02$goodX" + "00".repeat(32),
            "hybrid prefix 06" to "06$goodX$goodY",
            "prefix 00" to "00$goodX$goodY",
        )
        for ((name, h) in bad) {
            assertFails("peer point accepted: $name") { PureKotlinCrypto.agree(dIut, hex(h)) }
            assertFails("platform accepted peer point: $name") { E2ECrypto.agree(dIut, hex(h)) }
        }
        assertFails("short point") { PureKotlinCrypto.agree(dIut, good.copyOf(64)) }
        assertFails("long point") { PureKotlinCrypto.agree(dIut, good + byteArrayOf(0)) }
        assertFails("empty point") { PureKotlinCrypto.agree(dIut, ByteArray(0)) }
        // private scalar must be in [1, n-1]
        assertFails("scalar 0") { PureKotlinCrypto.agree(ByteArray(32), good) }
        assertFails("scalar n") { PureKotlinCrypto.agree(hex("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551"), good) }
        assertFails("scalar > n") { PureKotlinCrypto.agree(hex("ff".repeat(32)), good) }
        assertFails("scalar wrong length") { PureKotlinCrypto.agree(dIut.copyOf(31), good) }
        assertFails("public key of scalar 0") { PureKotlinCrypto.publicKeyFromPrivate(ByteArray(32)) }
    }

    private fun sha(b: ByteArray) = PureKotlinCrypto.sha256(b).toHex()
    private fun ByteArray.toHex() = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
