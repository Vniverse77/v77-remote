package dev.ccpocket.app.push

import android.app.NotificationChannel
import android.app.NotificationManager

/** Local notification channels. There is no cloud push in V77 Remote; these serve in-app/local alerts only. */
object NotificationChannels {
    const val CHANNEL_ID = "task_complete"
    const val APPROVALS_CHANNEL_ID = "approvals" // independent sound/vibration settings

    /** Create the notification channels if absent. minSdk 26 → NotificationChannel always available. */
    fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Task complete", NotificationManager.IMPORTANCE_HIGH)
                    .apply { enableVibration(true) },
            )
        }
        if (nm.getNotificationChannel(APPROVALS_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(APPROVALS_CHANNEL_ID, "Approvals", NotificationManager.IMPORTANCE_HIGH)
                    .apply { enableVibration(true) },
            )
        }
    }
}
