package dev.ccpocket.app.push

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.ccpocket.app.data.FleetRuntime

/**
 * Option buttons of an "Agent questions" notification. A tap sends the same [dev.ccpocket.protocol.ChooseTmuxOption]
 * the in-app dialog card sends, over the background connection; the daemon re-checks the pane before pressing a key.
 * If the link is gone nothing is sent and the chat is opened instead.
 */
class TmuxAnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT) ?: return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val index = intent.getIntExtra(EXTRA_INDEX, -1).takeIf { it >= 0 } ?: return
        // App Lock on: never answer from the shade (any option may approve); the app's gate asks for the unlock first.
        if (ActionGate.appLockEnabled(context)) { BackgroundNotifyController.openApp(context); return }
        val repo = FleetRuntime.coordinator?.repoFor(accountId)
        if (repo != null && repo.connected.value && repo.tmuxDialogEvents.containsKey(id)) {
            repo.chooseTmuxOption(id, index)
            context.getSystemService(NotificationManager::class.java)
                ?.cancel(BackgroundNotifyController.agentTag(accountId, id), BackgroundNotifyController.AGENT_ID)
        } else {
            BackgroundNotifyController.openApp(context)
        }
    }

    companion object {
        const val ACTION = "dev.ccpocket.app.TMUX_ANSWER"
        const val EXTRA_ACCOUNT = "acct"
        const val EXTRA_ID = "tmux_id"
        const val EXTRA_INDEX = "idx"
    }
}
