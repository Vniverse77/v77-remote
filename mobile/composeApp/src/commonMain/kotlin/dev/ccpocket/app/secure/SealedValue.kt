package dev.ccpocket.app.secure

import dev.ccpocket.app.util.B64Url

/**
 * At-rest format of a value that a platform store seals with a hardware-backed key (Android Keystore AES-GCM):
 * `v77s1:` + base64url(sealed bytes). A stored string WITHOUT the prefix is a pre-sealing plaintext install;
 * [open] hands it back unchanged so existing users keep their keys, and the store re-seals it in place
 * (security review S2 / H2: the P-256 private key sat in plain SharedPreferences).
 */
object SealedValue {
    const val PREFIX = "v77s1:"

    fun isSealed(stored: String): Boolean = stored.startsWith(PREFIX)

    fun seal(plain: String, sealer: (ByteArray) -> ByteArray): String =
        PREFIX + B64Url.encode(sealer(plain.encodeToByteArray()))

    /** Plaintext of [stored]; null when it is sealed but cannot be opened (e.g. the key was wiped). */
    fun open(stored: String, opener: (ByteArray) -> ByteArray): String? {
        if (!isSealed(stored)) return stored
        return runCatching { opener(B64Url.decode(stored.removePrefix(PREFIX))).decodeToString() }.getOrNull()
    }
}
