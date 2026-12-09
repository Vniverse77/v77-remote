package dev.ccpocket.protocol.e2e

/**
 * Multiplatform crypto primitives for the end-to-end channel, backed by cryptography-kotlin on
 * JVM/Android/iOS and pure-Kotlin P-256 + SHA-256 + AES-256-GCM on wasmJs (so plain HTTP tailnet
 * browser sessions work without WebCrypto subtle). Suite: P-256 ECDH + HKDF(HMAC-SHA256) + AES-256-GCM.
 */
object E2ECrypto {
    /** P-256 keypair as raw bytes: private = 32-byte scalar, public = 65-byte uncompressed point. */
    class KeyPair(val privateRaw: ByteArray, val publicRaw: ByteArray)

    fun generateKeyPair(): KeyPair = PlatformCrypto.generateKeyPair()

    /** A raw uncompressed P-256 point is 65 bytes: the `0x04` prefix plus two 32-byte coordinates. */
    const val PUBLIC_KEY_SIZE = 65
    private const val UNCOMPRESSED_PREFIX: Byte = 0x04

    /**
     * Is [publicRaw] a real P-256 public key this build could actually agree with?
     *
     * Length and the `0x04` prefix are only the cheap first half: 65 well-shaped bytes whose coordinates
     * are not a point on the curve pass both, and on the JDK backend they pass DECODING too — that
     * provider defers point validation to the agreement itself. So the check runs the agreement: the
     * question "will a handshake with this key work" is answered by attempting the handshake's own
     * primitive rather than by a proxy for it.
     *
     * The probe keypair is generated fresh and discarded with the shared secret, which is never used,
     * returned or compared — so this cannot become an oracle about any real key, and the classic
     * invalid-curve attack has nothing to read.
     *
     * Callers use this at the ESTABLISHMENT boundary (an invite naming a daemon's static key). A pinned
     * key no handshake can complete is not a slightly-wrong link, it is a link that reconnects and fails
     * until a human deletes it.
     */
    fun isValidPublicKey(publicRaw: ByteArray): Boolean {
        if (publicRaw.size != PUBLIC_KEY_SIZE || publicRaw[0] != UNCOMPRESSED_PREFIX) return false
        return runCatching { agree(generateKeyPair().privateRaw, publicRaw) }.isSuccess
    }

    /** ECDH: raw 32-byte shared secret from our private key and the peer's public key. */
    fun agree(privateRaw: ByteArray, peerPublicRaw: ByteArray): ByteArray =
        PlatformCrypto.agree(privateRaw, peerPublicRaw)

    /** HKDF-SHA256 (RFC 5869) built on HMAC, to avoid the value-class output-size API. */
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmacSha256(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val out = ArrayList<Byte>(length)
        var t = ByteArray(0)
        var counter = 1
        while (out.size < length) {
            t = hmacSha256(prk, t + info + byteArrayOf(counter.toByte()))
            for (b in t) { if (out.size < length) out.add(b) }
            counter++
        }
        prk.fill(0); t.fill(0)
        return out.toByteArray()
    }

    /** AES-256-GCM seal. [nonce] is 12 bytes; returns ciphertext‖tag. */
    fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray =
        PlatformCrypto.aesGcmSeal(key, nonce, plaintext, aad)

    /** AES-256-GCM open. Returns null on any authentication/format failure. */
    fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? =
        PlatformCrypto.aesGcmOpen(key, nonce, ciphertext, aad)

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        PlatformCrypto.hmacSha256(key, data)
}
