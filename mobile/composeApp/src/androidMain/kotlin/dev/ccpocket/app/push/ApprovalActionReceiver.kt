package dev.ccpocket.app.push

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.ccpocket.app.data.FleetRuntime

/**
 * "Allow once" / "Deny" notification buttons. They answer through exactly the path the in-app inbox buttons
 * use ([dev.ccpocket.app.data.PocketRepository.resolvePendingApproval] → PermissionVerdict). The actions are
 * authentication-required on Android 12+, so a locked phone must be unlocked first. If the link is gone the
 * request is NOT answered; the app is opened on the inbox instead.
 */
class ApprovalActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT) ?: return
        val convoId = intent.getStringExtra(EXTRA_CONVO) ?: return
        val askId = intent.getStringExtra(EXTRA_ASK) ?: return
        val allow = intent.getBooleanExtra(EXTRA_ALLOW, false)
        // App Lock on: "Deny" stays harmless, but an "Allow" must wait for the app's unlock gate.
        if (allow && ActionGate.appLockEnabled(context)) { BackgroundNotifyController.openInbox(context); return }
        val repo = FleetRuntime.coordinator?.repoFor(accountId)
        if (repo != null && repo.pendingApprovals.keys.any { it.convoId == convoId && it.askId == askId }) {
            repo.resolvePendingApproval(convoId, askId, allow)
            context.getSystemService(NotificationManager::class.java)
                ?.cancel(BackgroundNotifyController.tagFor(accountId, convoId, askId), BackgroundNotifyController.APPROVAL_ID)
        } else {
            BackgroundNotifyController.openInbox(context)
        }
    }

    companion object {
        const val ACTION = "dev.ccpocket.app.APPROVAL_ANSWER"
        const val EXTRA_ACCOUNT = "acct"
        const val EXTRA_CONVO = "convo"
        const val EXTRA_ASK = "ask"
        const val EXTRA_ALLOW = "allow"
    }
}
