package dev.ccpocket.protocol.e2e

internal expect object PlatformCrypto {
    fun generateKeyPair(): E2ECrypto.KeyPair
    fun agree(privateRaw: ByteArray, peerPublicRaw: ByteArray): ByteArray
    fun sha256(data: ByteArray): ByteArray
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray
    fun aesGcmSeal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray
    fun aesGcmOpen(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray?
}
