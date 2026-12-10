package dev.ccpocket.app.push

import android.content.Context
import dev.ccpocket.app.lock.SecureStoreLockPrefs
import dev.ccpocket.app.secure.initSecureStore

/**
 * Notification buttons answer from the shade without the app in front, so they would skip the biometric App Lock
 * (security review S2 / L6). While the lock is enabled, an approving tap is not executed: it opens the app, where
 * the gate asks for the unlock first. Fails closed: if the preference cannot be read the lock counts as on.
 */
internal object ActionGate {
    fun appLockEnabled(ctx: Context): Boolean = runCatching {
        initSecureStore(ctx.applicationContext)
        SecureStoreLockPrefs().enabled
    }.getOrDefault(true)
}
