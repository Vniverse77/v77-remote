package dev.ccpocket.app.push

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import dev.ccpocket.app.voice.VoiceHost

/**
 * V77 Remote has no cloud push (no FCM, no relay-side push egress). [requestToken] therefore reports
 * [PushRegistrationFailure.UNSUPPORTED] at once, which the registrar treats as a settled, non-retryable
 * state. Notification permission reading and the system settings shortcut still work for local
 * notifications.
 */
actual object PushController {
    actual fun start(onToken: (PushToken) -> Unit) {}

    actual fun requestToken(prompt: Boolean, onFailed: (PushRegistrationFailure) -> Unit) {
        onFailed(PushRegistrationFailure.UNSUPPORTED)
    }

    /**
     * Whether notifications are allowed, from the OS's own switch — which covers BOTH the runtime
     * POST_NOTIFICATIONS grant and a later toggle-off in system Settings. Never prompts.
     */
    actual fun readAuthorization(cb: (PushAuthorization) -> Unit) {
        val enabled = runCatching {
            VoiceHost.appContext.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled()
        }.getOrNull()
        cb(when (enabled) {
            true -> PushAuthorization.AUTHORIZED
            false -> PushAuthorization.DENIED
            null -> PushAuthorization.UNKNOWN // no context/service yet — never read as a refusal
        })
    }

    actual fun openNotificationSettings() {
        runCatching {
            val ctx = VoiceHost.appContext
            ctx.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    // started from application context, outside any activity task
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
