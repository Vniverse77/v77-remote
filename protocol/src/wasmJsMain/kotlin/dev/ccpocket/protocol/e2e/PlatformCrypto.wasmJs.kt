@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ccpocket.protocol.e2e

// crypto.getRandomValues is available in all browser contexts, including plain HTTP over Tailscale
// (unlike crypto.subtle, which requires a secure context).
@JsFun("(n) => { const a = new Uint8Array(n); globalThis.crypto.getRandomValues(a); let s = ''; for (let i = 0; i < n; i++) s += a[i].toString(16).padStart(2, '0'); return s; }")
private external fun jsRandomHex(n: Int): String

private fun secureRandomBytes(n: Int): ByteArray {
    val hex = jsRandomHex(n)
    return ByteArray(n) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

internal actual object PlatformCrypto {
    actual fun generateKeyPair(): E2ECrypto.KeyPair = PureKotlinCrypto.generateKeyPair(::secureRandomBytes)

    actual fun agree(privateRaw: ByteArray, peerPublicRaw: ByteArray): ByteArray =
        PureKotlinCrypto.agree(privateRaw, peerPublicRaw)

    actual fun sha256(data: ByteArray): ByteArray = PureKotlinCrypto.sha256(data)

    actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray = PureKotlinCrypto.hmacSha256(key, data)

    actual fun aesGcmSeal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray =
        PureKotlinCrypto.aesGcmSeal(key, nonce, plaintext, aad)

    actual fun aesGcmOpen(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? =
        PureKotlinCrypto.aesGcmOpen(key, nonce, ciphertext, aad)
}
