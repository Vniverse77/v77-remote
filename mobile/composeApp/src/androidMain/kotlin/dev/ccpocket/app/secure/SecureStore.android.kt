package dev.ccpocket.app.secure

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Call once from Application/Activity onCreate before any SecureStore use. */
fun initSecureStore(context: Context) {
    AndroidSecureStore.prefs = context.applicationContext.getSharedPreferences("v77-remote", Context.MODE_PRIVATE)
    AndroidSecureStore.migratePlaintext()
}

/**
 * SharedPreferences whose values are sealed with an AES-256-GCM key that lives in the Android Keystore (not
 * extractable, not part of any backup). Older installs hold plaintext: those values still read fine and are
 * re-sealed in place by [migratePlaintext], so nobody has to re-pair. If the Keystore itself is unusable the
 * store degrades to the old plaintext behaviour rather than losing data.
 */
internal object AndroidSecureStore {
    lateinit var prefs: SharedPreferences
    private const val ALIAS = "v77-remote-secure-store"
    private const val IV_LEN = 12

    private fun key(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }.getOrNull()

    private fun sealer(k: SecretKey): (ByteArray) -> ByteArray = { plain ->
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k) }
        c.iv + c.doFinal(plain)
    }

    private fun opener(k: SecretKey): (ByteArray) -> ByteArray = { blob ->
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, blob, 0, IV_LEN))
        }
        c.doFinal(blob, IV_LEN, blob.size - IV_LEN)
    }

    fun read(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        if (!SealedValue.isSealed(stored)) return stored
        val k = key() ?: return null
        return SealedValue.open(stored, opener(k))
    }

    fun write(name: String, value: String) {
        val out = key()?.let { k -> runCatching { SealedValue.seal(value, sealer(k)) }.getOrNull() } ?: value
        prefs.edit().putString(name, out).apply()
    }

    fun migratePlaintext() {
        val k = key() ?: return
        val seal = sealer(k)
        val ed = prefs.edit()
        var changed = false
        prefs.all.forEach { (name, v) ->
            if (v is String && !SealedValue.isSealed(v)) {
                runCatching { SealedValue.seal(v, seal) }.getOrNull()?.let { ed.putString(name, it); changed = true }
            }
        }
        if (changed) ed.commit()
    }
}

actual object SecureStore {
    actual fun getString(key: String): String? = AndroidSecureStore.read(key)
    actual fun putString(key: String, value: String) { AndroidSecureStore.write(key, value) }
    actual fun remove(key: String) { AndroidSecureStore.prefs.edit().remove(key).apply() }
}
