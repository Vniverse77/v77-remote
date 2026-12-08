@file:OptIn(DelicateCryptographyApi::class)

package dev.ccpocket.protocol.e2e

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.HMAC
import dev.whyoleg.cryptography.algorithms.SHA256

internal actual object PlatformCrypto {
    private val provider = CryptographyProvider.Default
    private val ecdh get() = provider.get(ECDH)
    private val aes get() = provider.get(AES.GCM)
    private val hmac get() = provider.get(HMAC)
    private val sha256Hasher by lazy { provider.get(SHA256).hasher() }

    actual fun generateKeyPair(): E2ECrypto.KeyPair {
        val kp = ecdh.keyPairGenerator(EC.Curve.P256).generateKeyBlocking()
        return E2ECrypto.KeyPair(
            privateRaw = kp.privateKey.encodeToByteArrayBlocking(EC.PrivateKey.Format.RAW),
            publicRaw = kp.publicKey.encodeToByteArrayBlocking(EC.PublicKey.Format.RAW),
        )
    }

    actual fun agree(privateRaw: ByteArray, peerPublicRaw: ByteArray): ByteArray {
        val priv = ecdh.privateKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PrivateKey.Format.RAW, privateRaw)
        val pub = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArrayBlocking(EC.PublicKey.Format.RAW, peerPublicRaw)
        return priv.sharedSecretGenerator().generateSharedSecretToByteArrayBlocking(pub)
    }

    actual fun sha256(data: ByteArray): ByteArray = sha256Hasher.hashBlocking(data)

    actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        hmac.keyDecoder(SHA256).decodeFromByteArrayBlocking(HMAC.Key.Format.RAW, key)
            .signatureGenerator().generateSignatureBlocking(data)

    actual fun aesGcmSeal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray =
        gcm(key).encryptWithIvBlocking(nonce, plaintext, aad)

    actual fun aesGcmOpen(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? =
        runCatching { gcm(key).decryptWithIvBlocking(nonce, ciphertext, aad) }.getOrNull()

    private fun gcm(key: ByteArray) =
        aes.keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, key).cipher()
}
