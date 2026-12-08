package dev.ccpocket.protocol.e2e

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Fixed-vector compatibility tests proving [PureKotlinCrypto] (used on wasmJs over plain HTTP)
 * produces byte-for-byte identical outputs to the JVM JDK crypto actual across P-256 ECDH,
 * SHA-256, HMAC-SHA256, HKDF, AES-256-GCM, and [PairingFingerprint].
 */
class PureKotlinCryptoVectorsTest {

    @Test
    fun fixed_jvm_vectors_match_pure_kotlin_and_e2e_crypto() {
        val privA = hex("c9afa9d845ba75166b5c215767b1d6934e50c3db36e89b127b8a622b120f6721")
        val privB = hex("203d494428b8399352665ddca42f9de8fef600908e0d461cb021f8c538345dd7")
        val expectedPubA = hex("0460fed4ba255a9d31c961eb74c6356d68c049b8923b61fa6ce669622e60f29fb67903fe1008b8bc99a41ae9e95628bc64f2f1b20c2d7e9f5177a3c294d4462299")
        val expectedPubB = hex("044e6297c3125086d88288a36f8884ae7018ce141f470fff345bbf7270794784743a80556f60dc8c52fb24a4a0576f582063112f058bf37360db4401905a3befc1")
        val expectedShared = hex("1e817c17b424c99eb5667b93c2d8f1b97599cc8823a6dce6c9b4abd272d21731")
        val expectedKey = hex("6a1e162901f495e788485d0bbcaa19c99409bd905c94be3aeedc5290530aa04e")
        val expectedCt = hex("1a0900c67f168abbffaf7a41fcd6fdddb6576114185d90cdebc16b6daecf73d4fde0ef562608fafb3c")
        val expectedSha256 = hex("bc0ca2ba1c674f74b893b43b183ff669bd813c1cdcdd3e87f46f845af4db031f")

        val pt = "V77 Remote web E2E vector".encodeToByteArray()
        val aad = "ccpocket-e2e-v1".encodeToByteArray()
        val nonce = hex("000102030405060708090a0b")

        assertContentEquals(expectedSha256, PureKotlinCrypto.sha256(pt))
        assertContentEquals(expectedPubA, PureKotlinCrypto.publicKeyFromPrivate(privA))
        assertContentEquals(expectedPubB, PureKotlinCrypto.publicKeyFromPrivate(privB))

        // Both PureKotlinCrypto and active platform E2ECrypto must match the JVM-produced vectors
        assertContentEquals(expectedShared, PureKotlinCrypto.agree(privA, expectedPubB))
        assertContentEquals(expectedShared, PureKotlinCrypto.agree(privB, expectedPubA))
        assertContentEquals(expectedShared, E2ECrypto.agree(privA, expectedPubB))
        assertContentEquals(expectedShared, E2ECrypto.agree(privB, expectedPubA))

        assertContentEquals(expectedKey, PureKotlinCrypto.hmacSha256("salt".encodeToByteArray(), expectedShared))
        assertContentEquals(expectedCt, PureKotlinCrypto.aesGcmSeal(expectedKey, nonce, pt, aad))
        assertContentEquals(expectedCt, E2ECrypto.seal(expectedKey, nonce, pt, aad))
        assertContentEquals(pt, PureKotlinCrypto.aesGcmOpen(expectedKey, nonce, expectedCt, aad))
        assertContentEquals(pt, E2ECrypto.open(expectedKey, nonce, expectedCt, aad))

        val badCt = expectedCt.copyOf().also { it[0] = (it[0].toInt() xor 0x80).toByte() }
        assertNull(PureKotlinCrypto.aesGcmOpen(expectedKey, nonce, badCt, aad))
        assertNull(E2ECrypto.open(expectedKey, nonce, badCt, aad))

        assertEquals("5bb5-9567-81fc-8378-1b15", PairingFingerprint.of(expectedPubA))
    }

    private fun hex(s: String): ByteArray =
        ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
