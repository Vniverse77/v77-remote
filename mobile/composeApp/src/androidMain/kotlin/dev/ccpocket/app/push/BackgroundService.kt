package dev.ccpocket.app.push

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import dev.ccpocket.app.data.SharedRuntime
import dev.ccpocket.app.secure.initSecureStore

/**
 * Opt-in foreground service that keeps the app process (and with it the E2E link to the paired daemon, which
 * lives in [dev.ccpocket.app.data.SharedRuntime]) alive while the UI is closed. It does no networking itself:
 * the repository's own reconnect loop (exponential backoff) re-dials after a drop. Type `remoteMessaging`
 * (Android 14+): relaying messages between this phone and the user's own computer; unlike `dataSync` it has
 * no 6 h cap on Android 15.
 */
class BackgroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        NotificationChannels.ensureChannel(nm)
        val n = buildNotification(this, connected = BackgroundNotifyController.connected)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
            else startForeground(NOTIF_ID, n)
        }.onFailure { stopSelf(); return START_NOT_STICKY }
        BackgroundNotifyController.onServiceStarted()
        // START_STICKY restarts this service in a FRESH process after a low-memory kill, with no Activity: nothing
        // would re-create the link, dial the daemon, or attach the notification watchers, so the ongoing line stayed
        // on "reconnecting" and approvals / questions never reached the shade. Bring the runtime + relay up from
        // here (idempotent when an Activity already did it).
        initSecureStore(applicationContext)
        if (!BackgroundNotifyPrefs.enabled.value) { stopSelf(); return START_NOT_STICKY }
        val fleet = SharedRuntime.ensureConnected()
        BackgroundNotifyController.install(applicationContext, SharedRuntime.scope!!, fleet)
        return START_STICKY
    }

    override fun onDestroy() {
        BackgroundNotifyController.onServiceStopped()
        super.onDestroy()
    }

    companion object {
        const val NOTIF_ID = 7701

        fun buildNotification(ctx: Context, connected: Boolean): Notification {
            val open = PendingIntent.getActivity(
                ctx, 0, ctx.packageManager.getLaunchIntentForPackage(ctx.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(ctx, NotificationChannels.SERVICE_CHANNEL_ID)
                .setSmallIcon(BackgroundNotifyController.smallIcon(ctx))
                .setContentTitle(if (connected) "V77 Remote is connected" else "V77 Remote is reconnecting")
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(open)
                .build()
        }

        fun start(ctx: Context) { runCatching { ctx.startForegroundService(Intent(ctx, BackgroundService::class.java)) } }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, BackgroundService::class.java)) }
    }
}
