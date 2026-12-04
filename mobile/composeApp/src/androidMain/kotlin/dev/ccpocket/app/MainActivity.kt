package dev.ccpocket.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.fragment.app.FragmentActivity
import dev.ccpocket.app.lock.initAppLock
import dev.ccpocket.app.push.BackgroundNotify
import dev.ccpocket.app.push.BackgroundNotifyController
import dev.ccpocket.app.push.BackgroundNotifyPlatform
import dev.ccpocket.app.push.BackgroundNotifyPrefs
import dev.ccpocket.app.push.NotificationChannels
import dev.ccpocket.app.data.SharedRuntime
import dev.ccpocket.app.secure.initSecureStore
import dev.ccpocket.app.share.initFileExport
import dev.ccpocket.app.ui.App
import dev.ccpocket.app.voice.initVoice

// FragmentActivity (not ComponentActivity) so androidx.biometric BiometricPrompt can host its dialog (issue #109).
class MainActivity : FragmentActivity() {
    private var enableCallback: ((Boolean) -> Unit)? = null
    private val requestNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        enableCallback?.invoke(granted); enableCallback = null
    }

    private val bgPlatform = object : BackgroundNotifyPlatform {
        override fun requestEnable(onResult: (Boolean) -> Unit) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) { onResult(true); return }
            enableCallback = onResult
            requestNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        override fun notificationsAllowed(): Boolean =
            getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: true
        override fun openAppNotificationSettings() {
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        override fun openChannelSettings(channelId: String) {
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channelId))
            }
        }
        // Shows the system list; the app never requests REQUEST_IGNORE_BATTERY_OPTIMIZATIONS itself.
        override fun openBatterySettings() {
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge so Compose owns ALL insets (the root Column pads systemBars + ime itself).
        // Without this, pre-15 devices keep decorFitsSystemWindows=true and the window manager
        // pans/resizes the window for the keyboard ON TOP of imePadding() -> composer floats a
        // full keyboard-height above the IME. Bars stay transparent; the FOREGROUND icon color is
        // (re)driven from the resolved theme by SystemBarAppearance (issue #117) — this initial pick
        // just matches the DARK default so frame 1 is right before the theme resolves.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        initSecureStore(this)
        initAppLock(this) // App Lock (issue #109): the biometric prompt needs this FragmentActivity as host
        initVoice(this)
        initUrlOpener(this)
        initFileExport(this)
        setupNotifications()
        // the link + fleet belong to the process, so a foreground service can keep them alive without the UI
        val fleet = SharedRuntime.ensure()
        BackgroundNotify.platform = bgPlatform
        BackgroundNotifyController.install(this, SharedRuntime.scope!!, fleet)
        setContent {
            val scope = rememberCoroutineScope()
            App(scope)
        }
        routeFromIntent(intent) // cold start: launched by tapping a task-complete notification
    }

    override fun onStart() { super.onStart(); BackgroundNotifyController.foreground.value = true }
    override fun onStop() { BackgroundNotifyController.foreground.value = false; super.onStop() }

    override fun onDestroy() {
        super.onDestroy()
        // finished with background mode off: back to the old model (links die with the UI)
        if (isFinishing && !BackgroundNotifyPrefs.enabled.value) {
            BackgroundNotifyController.uninstall()
            SharedRuntime.shutdown()
        }
    }

    /** Warm start: the activity is already running when a notification is tapped. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        routeFromIntent(intent)
    }

    /**
     * Three ways an intent routes us somewhere:
     *  - a tapped task-complete notification carries `wd`/`sid` extras (FCM `data`) → open that session;
     *  - a tapped Handoff OFFER notification carries only `hid` (§3.4) → select that offer in the incoming
     *    doorway (which still runs the confirm → accept flow; a push never accepts anything);
     *  - a `ccpocket://` VIEW intent → the unified deep-link parser (§7). The manifest has declared this
     *    scheme all along, but nothing ever read `intent.data`, so every Android deep link (pairing,
     *    collaborator and share invites alike) silently did nothing.
     */
    private fun routeFromIntent(intent: Intent?) {
        intent?.data?.takeIf { it.scheme.equals(dev.ccpocket.app.pairing.V77_SCHEME_NAME, ignoreCase = true) }?.let {
            DeepLink.handle(it.toString())
            return
        }
        if (intent?.getBooleanExtra("open_inbox", false) == true) { BackgroundNotify.openInbox.value = true; return }
        intent?.getStringExtra("hid")?.let { PushRoute.openHandoff(it); return }
        val wd = intent?.getStringExtra("wd") ?: return
        val sid = intent.getStringExtra("sid") ?: return
        PushRoute.open(wd, sid)
    }

    /** Create the push channel up front and request POST_NOTIFICATIONS (Android 13+). The token is only
     *  sent to the relay once notifications are on AND a relay link attaches (see PocketRepository). */
    private fun setupNotifications() {
        getSystemService(NotificationManager::class.java)?.let(NotificationChannels::ensureChannel)
        // POST_NOTIFICATIONS is requested when the user turns on Settings > Background notifications (see bgPlatform)
    }
}
