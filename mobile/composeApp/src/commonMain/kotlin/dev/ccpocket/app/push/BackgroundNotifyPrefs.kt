package dev.ccpocket.app.push

import androidx.compose.runtime.mutableStateOf
import dev.ccpocket.app.secure.SecureStore

/** Opt-in switches for local notifications while the app is in the background (Android only for now). */
object BackgroundNotifyPrefs {
    private const val K_ENABLED = "bg_notify_enabled"
    private const val K_FINISHED = "bg_notify_finished"

    /** Master switch: keep the link alive in a foreground service and post approval notifications. Default off. */
    val enabled = mutableStateOf(runCatching { SecureStore.getString(K_ENABLED) == "1" }.getOrDefault(false))
    /** "Turn finished" notifications while backgrounded. Default on (only matters when [enabled]). */
    val finished = mutableStateOf(runCatching { SecureStore.getString(K_FINISHED) != "0" }.getOrDefault(true))

    fun setEnabled(on: Boolean) { enabled.value = on; runCatching { SecureStore.putString(K_ENABLED, if (on) "1" else "0") } }
    fun setFinished(on: Boolean) { finished.value = on; runCatching { SecureStore.putString(K_FINISHED, if (on) "1" else "0") } }
}

/** Platform hooks, installed by the Android entry point; null elsewhere (the Settings rows then stay hidden). */
interface BackgroundNotifyPlatform {
    /** Ask POST_NOTIFICATIONS when needed; [onResult] true = switch may turn on. */
    fun requestEnable(onResult: (Boolean) -> Unit)
    fun openChannelSettings(channelId: String)
    fun openBatterySettings()
}

object BackgroundNotify {
    var platform: BackgroundNotifyPlatform? = null
    /** Set by the tapped notification body: the Compose root opens the approval inbox. */
    val openInbox = kotlinx.coroutines.flow.MutableStateFlow(false)
}
