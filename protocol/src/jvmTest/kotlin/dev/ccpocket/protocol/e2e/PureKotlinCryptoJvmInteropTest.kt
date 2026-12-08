package dev.ccpocket.protocol.e2e

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class PureKotlinCryptoJvmInteropTest {

    @Test
    fun sha256_and_hmac_match_jdk() {
        val inputs = listOf(
            ByteArray(0),
            "abc".encodeToByteArray(),
            ByteArray(55) { it.toByte() },
            ByteArray(56) { (it * 3).toByte() },
            ByteArray(64) { (it * 7).toByte() },
            ByteArray(129) { (it * 11).toByte() },
        )
        for (input in inputs) {
            assertContentEquals(PlatformCrypto.sha256(input), PureKotlinCrypto.sha256(input))
            assertContentEquals(
                PlatformCrypto.hmacSha256("short-key".encodeToByteArray(), input),
                PureKotlinCrypto.hmacSha256("short-key".encodeToByteArray(), input),
            )
            val longKey = ByteArray(100) { (it + 5).toByte() }
            assertContentEquals(
                PlatformCrypto.hmacSha256(longKey, input),
                PureKotlinCrypto.hmacSha256(longKey, input),
            )
        }
    }

    @Test
    fun aes_gcm_matches_jdk_across_lengths_and_aad() {
        val key = PureKotlinCrypto.sha256("v77-remote-aes-key".encodeToByteArray())
        val aads = listOf(ByteArray(0), "ccpocket-e2e-v1".encodeToByteArray(), ByteArray(37) { it.toByte() })
        val pts = listOf(ByteArray(0), "hi".encodeToByteArray(), ByteArray(16) { it.toByte() }, ByteArray(73) { (it * 5).toByte() })

        var idx = 0
        for (aad in aads) {
            for (pt in pts) {
                idx++
                val nonce = ByteArray(12) { (it + idx).toByte() }
                val jdkCt = PlatformCrypto.aesGcmSeal(key, nonce, pt, aad)
                val pureCt = PureKotlinCrypto.aesGcmSeal(key, nonce, pt, aad)
                assertContentEquals(jdkCt, pureCt)
                assertContentEquals(pt, PureKotlinCrypto.aesGcmOpen(key, nonce, jdkCt, aad))
                assertContentEquals(pt, PlatformCrypto.aesGcmOpen(key, nonce, pureCt, aad))

                // Tamper check
                val tampered = pureCt.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
                assertNull(PureKotlinCrypto.aesGcmOpen(key, nonce, tampered, aad))
            }
        }
    }

    @Test
    fun p256_ecdh_matches_jdk_and_rejects_invalid_points() {
        val rng = Random(42)
        repeat(8) {
            val jdkKp = PlatformCrypto.generateKeyPair()
            val pureKp = PureKotlinCrypto.generateKeyPair { n -> rng.nextBytes(n) }

            // Pure public key derived from JDK private scalar matches JDK public key byte-for-byte
            assertContentEquals(jdkKp.publicRaw, PureKotlinCrypto.publicKeyFromPrivate(jdkKp.privateRaw))

            // Cross-agreement: JDK private x Pure public == Pure private x JDK public == JDK(purePriv, jdkPub)
            val s1 = PlatformCrypto.agree(jdkKp.privateRaw, pureKp.publicRaw)
            val s2 = PureKotlinCrypto.agree(pureKp.privateRaw, jdkKp.publicRaw)
            val s3 = PureKotlinCrypto.agree(jdkKp.privateRaw, pureKp.publicRaw)
            assertEquals(32, s1.size)
            assertContentEquals(s1, s2)
            assertContentEquals(s1, s3)
        }

        // Invalid curve point (flip a bit of Y) must fail closed
        val valid = PlatformCrypto.generateKeyPair()
        val offCurve = valid.publicRaw.copyOf().also { it[64] = (it[64].toInt() xor 1).toByte() }
        assertFails { PureKotlinCrypto.agree(valid.privateRaw, offCurve) }
    }
}
