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

    private const val K_AGENT = "bg_notify_agent"
    private const val K_MUTED = "bg_notify_agent_muted"
    private const val K_ASKED = "bg_notify_agent_asked"

    /** Agent question / permission notifications for tmux agent sessions. Default on (only matters when [enabled]). */
    val agentQuestions = mutableStateOf(runCatching { SecureStore.getString(K_AGENT) != "0" }.getOrDefault(true))
    /** tmux session ids whose notifications the user muted from the chat menu. */
    val mutedSessions = mutableStateOf(runCatching { SecureStore.getString(K_MUTED)?.split('\n')?.filter { it.isNotBlank() }?.toSet() }.getOrNull() ?: emptySet())
    /** The one-time "get notified about agent questions?" prompt has been shown. */
    val permissionAsked = mutableStateOf(runCatching { SecureStore.getString(K_ASKED) == "1" }.getOrDefault(false))

    fun setAgentQuestions(on: Boolean) { agentQuestions.value = on; runCatching { SecureStore.putString(K_AGENT, if (on) "1" else "0") } }
    fun setMuted(id: String, muted: Boolean) {
        mutedSessions.value = if (muted) mutedSessions.value + id else mutedSessions.value - id
        runCatching { SecureStore.putString(K_MUTED, mutedSessions.value.joinToString("\n")) }
    }
    fun markPermissionAsked() { permissionAsked.value = true; runCatching { SecureStore.putString(K_ASKED, "1") } }

    fun setEnabled(on: Boolean) { enabled.value = on; runCatching { SecureStore.putString(K_ENABLED, if (on) "1" else "0") } }
    fun setFinished(on: Boolean) { finished.value = on; runCatching { SecureStore.putString(K_FINISHED, if (on) "1" else "0") } }
}

/** Platform hooks, installed by the Android entry point; null elsewhere (the Settings rows then stay hidden). */
interface BackgroundNotifyPlatform {
    /** Ask POST_NOTIFICATIONS when needed; [onResult] true = switch may turn on. */
    fun requestEnable(onResult: (Boolean) -> Unit)
    fun openChannelSettings(channelId: String)
    fun openBatterySettings()
    /** The system currently lets this app post notifications (always true below Android 13 unless blocked). */
    fun notificationsAllowed(): Boolean = true
    /** Open the app's system notification settings (to re-enable after a denial). */
    fun openAppNotificationSettings() {}
}

object BackgroundNotify {
    var platform: BackgroundNotifyPlatform? = null
    /** Set by the tapped notification body: the Compose root opens the approval inbox. */
    val openInbox = kotlinx.coroutines.flow.MutableStateFlow(false)
}
