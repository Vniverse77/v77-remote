package dev.ccpocket.app.push

import android.app.NotificationChannel
import android.app.NotificationManager

/** Local notification channels. There is no cloud push in V77 Remote; these serve local, on-device alerts. */
object NotificationChannels {
    const val CHANNEL_ID = "task_complete" // legacy id, kept so an existing channel's user settings survive
    const val APPROVALS_CHANNEL_ID = "approvals" // high importance: a request is waiting for a decision
    const val FINISHED_CHANNEL_ID = "finished"   // default importance: a turn finished while backgrounded
    const val AGENT_CHANNEL_ID = "agent_questions" // high importance: Claude RC / Antigravity RC asks something
    const val SERVICE_CHANNEL_ID = "service"     // min importance: the "connected" ongoing notification

    /** Create the notification channels if absent. minSdk 26 → NotificationChannel always available. */
    fun ensureChannel(nm: NotificationManager) {
        fun make(id: String, name: String, importance: Int, configure: NotificationChannel.() -> Unit = {}) {
            if (nm.getNotificationChannel(id) == null) {
                nm.createNotificationChannel(NotificationChannel(id, name, importance).apply(configure))
            }
        }
        make(CHANNEL_ID, "Task complete", NotificationManager.IMPORTANCE_HIGH) { enableVibration(true) }
        make(APPROVALS_CHANNEL_ID, "Approvals", NotificationManager.IMPORTANCE_HIGH) { enableVibration(true) }
        make(AGENT_CHANNEL_ID, "Agent questions", NotificationManager.IMPORTANCE_HIGH) { enableVibration(true) }
        make(FINISHED_CHANNEL_ID, "Finished", NotificationManager.IMPORTANCE_DEFAULT)
        make(SERVICE_CHANNEL_ID, "Connection", NotificationManager.IMPORTANCE_MIN) { setShowBadge(false) }
    }
}
