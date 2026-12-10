package dev.ccpocket.app.push

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import dev.ccpocket.app.data.FleetCoordinator
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.epochMillis
import dev.ccpocket.app.pairing.displayName
import dev.ccpocket.app.resources.notif_agent_asks
import dev.ccpocket.app.resources.notif_agent_asks_public
import dev.ccpocket.app.ui.agentName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Process-level glue for local, opt-in background notifications: starts/stops [BackgroundService], turns the
 * daemon-authoritative waiting-approvals set into tray notifications ([ApprovalNotifyTracker] decides what to
 * post/cancel), and posts "finished" alerts. Everything is on-device; nothing is sent anywhere.
 */
object BackgroundNotifyController {
    const val APPROVAL_ID = 1
    private const val FINISHED_ID = 2
    private const val TAG_AP = "ap:"
    private const val TAG_FIN = "fin:"
    const val AGENT_ID = 3
    private const val TAG_AGENT = "agent:"
    private val postedAgent = HashMap<String, String>() // notification tag -> signature already posted

    /** Activity started/stopped (set by MainActivity). Compose-observable. */
    val foreground = mutableStateOf(false)

    @Volatile var connected: Boolean = false; private set
    private var jobs: List<Job> = emptyList()
    private var serviceRunning = false
    private val tracker = ApprovalNotifyTracker()
    private lateinit var appContext: Context

    fun agentTag(accountId: String, id: String) = "$TAG_AGENT$accountId|$id"

    fun tagFor(accountId: String, convoId: String, askId: String) = TAG_AP + "$accountId|$convoId|$askId"

    fun smallIcon(ctx: Context): Int =
        ctx.resources.getIdentifier("ic_launcher_monochrome", "drawable", ctx.packageName).takeIf { it != 0 }
            ?: android.R.drawable.stat_notify_chat

    fun install(ctx: Context, scope: CoroutineScope, fleet: FleetCoordinator) {
        if (jobs.isNotEmpty()) return
        appContext = ctx.applicationContext
        val nm = appContext.getSystemService(NotificationManager::class.java)
        NotificationChannels.ensureChannel(nm)
        jobs = listOf(
            // service on/off: opt-in AND a paired computer
            scope.launch {
                snapshotFlow { BackgroundNotifyPrefs.enabled.value && fleet.primary.pairedList.isNotEmpty() }.collect { want ->
                    if (want && !serviceRunning) { BackgroundService.start(appContext); serviceRunning = true }
                    if (!want && serviceRunning) { BackgroundService.stop(appContext); serviceRunning = false }
                }
            },
            // the "connected" line follows the link
            scope.launch {
                snapshotFlow { fleet.repos().any { it.connected.value } }.collect { c ->
                    connected = c
                    if (serviceRunning) runCatching { nm.notify(BackgroundService.NOTIF_ID, BackgroundService.buildNotification(appContext, c)) }
                }
            },
            // approvals
            scope.launch {
                snapshotFlow { waitingNotices(fleet) to visibleKeys(fleet) to BackgroundNotifyPrefs.enabled.value }.collect { (wv, enabled) ->
                    val (waiting, visible) = wv
                    val plan = tracker.plan(waiting.map { it.first }, visible, enabled && nm.areNotificationsEnabled())
                    plan.cancel.forEach { nm.cancel(TAG_AP + it, APPROVAL_ID) }
                    plan.post.forEach { n ->
                        val expiresAt = waiting.firstOrNull { it.first.key == n.key }?.second
                        runCatching { nm.notify(TAG_AP + n.key, APPROVAL_ID, buildApproval(appContext, n, expiresAt)) }
                    }
                }
            },
            // agent questions (tmux dialogs pushed by the daemon over the kept-alive link)
            scope.launch {
                snapshotFlow {
                    val on = BackgroundNotifyPrefs.enabled.value && BackgroundNotifyPrefs.agentQuestions.value && !foreground.value
                    val muted = BackgroundNotifyPrefs.mutedSessions.value
                    if (!on) emptyMap() else fleet.repos().flatMap { repo ->
                        val acct = repo.paired.value?.accountId ?: return@flatMap emptyList()
                        repo.tmuxDialogEvents.values.filter { it.id !in muted }.map { agentTag(acct, it.id) to (acct to it) }
                    }.toMap()
                }.collect { want ->
                    val allowed = nm.areNotificationsEnabled()
                    (postedAgent.keys - want.keys).toList().forEach { nm.cancel(it, AGENT_ID); postedAgent.remove(it) }
                    if (!allowed) return@collect
                    want.forEach { (tag, v) ->
                        val (acct, e) = v
                        val sig = (e.title ?: "") + e.options.joinToString("|") { it.label }
                        if (postedAgent[tag] == sig) return@forEach
                        postedAgent[tag] = sig
                        runCatching { nm.notify(tag, AGENT_ID, buildAgentQuestion(appContext, acct, e)) }
                    }
                }
            },
            // finished alerts: hook every live link
            scope.launch {
                snapshotFlow { fleet.repos() }.collect { repos -> repos.forEach(::hookFinished) }
            },
            // back in the app: stale "finished" alerts go
            scope.launch {
                snapshotFlow { foreground.value }.collect { fg ->
                    if (fg) nm.activeNotifications.filter { it.tag?.startsWith(TAG_FIN) == true }.forEach { nm.cancel(it.tag, it.id) }
                }
            },
        )
    }

    internal fun onServiceStarted() { serviceRunning = true }
    internal fun onServiceStopped() { serviceRunning = false }

    fun uninstall() {
        jobs.forEach { it.cancel() }; jobs = emptyList()
        if (serviceRunning) { runCatching { BackgroundService.stop(appContext) }; serviceRunning = false }
        tracker.reset()
        postedAgent.clear()
    }

    /** All waiting (non-question) approvals on every live link, with each one's deadline when known. */
    private fun waitingNotices(fleet: FleetCoordinator): List<Pair<ApprovalNotice, Long?>> =
        fleet.repos().flatMap { repo ->
            val d = repo.paired.value ?: return@flatMap emptyList()
            repo.pendingApprovals.values.map { row ->
                val ask = row.ask
                val open = repo.convoId.value == ask.convoId
                ApprovalNoticeText.notice(
                    accountId = d.accountId, convoId = ask.convoId, askId = ask.askId,
                    agent = if (open) repo.sessionAgent.value?.let(::agentName) else null,
                    tool = ask.tool, inputPreview = ask.inputPreview,
                    workdir = row.workdir ?: if (open) repo.workdir.value else null,
                    machine = d.displayName(),
                ) to row.expiresAt
            }
        }

    /** Requests the user is looking at right now: app in front, that very conversation open on a live link. */
    private fun visibleKeys(fleet: FleetCoordinator): Set<String> {
        if (!foreground.value) return emptySet()
        return fleet.repos().mapNotNull { repo ->
            val d = repo.paired.value ?: return@mapNotNull null
            val c = repo.convoId.value?.takeIf { repo.connected.value } ?: return@mapNotNull null
            repo.pendingApprovals.keys.filter { it.convoId == c }.map { "${d.accountId}|${it.convoId}|${it.askId}" }
        }.flatten().toSet()
    }

    private fun hookFinished(repo: PocketRepository) {
        repo.onTurnFinished = { title, _, sessionId ->
            if (!foreground.value && BackgroundNotifyPrefs.enabled.value && BackgroundNotifyPrefs.finished.value) {
                val nm = appContext.getSystemService(NotificationManager::class.java)
                if (nm.areNotificationsEnabled()) {
                    val wd = repo.workdir.value
                    val project = wd?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: title
                    val (t, text) = finishedNoticeText(repo.sessionAgent.value?.let(::agentName), project)
                    val open = Intent(appContext, Class.forName("dev.ccpocket.app.MainActivity"))
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    if (wd != null && sessionId != null) open.putExtra("wd", wd).putExtra("sid", sessionId)
                    val pi = PendingIntent.getActivity(
                        appContext, (TAG_FIN + sessionId).hashCode(), open,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    val n = Notification.Builder(appContext, NotificationChannels.FINISHED_CHANNEL_ID)
                        .setSmallIcon(smallIcon(appContext)).setContentTitle(t).setContentText(text)
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setPublicVersion(publicVersion(appContext, NotificationChannels.FINISHED_CHANNEL_ID, "Turn finished"))
                        .setContentIntent(pi).setAutoCancel(true).build()
                    runCatching { nm.notify(TAG_FIN + (sessionId ?: title), FINISHED_ID, n) }
                }
            }
        }
    }

    fun openApp(ctx: Context) {
        runCatching { ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    private fun shortLabel(s: String) = s.trim().let { if (it.length <= 22) it else it.take(21) + "…" }

    private fun buildAgentQuestion(ctx: Context, accountId: String, e: dev.ccpocket.protocol.TmuxDialogEvent): Notification {
        val rc = (accountId + e.id).hashCode()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = Intent(ctx, Class.forName("dev.ccpocket.app.MainActivity"))
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val wd = e.workdir; val sid = e.sessionId
        if (wd != null && sid != null) open.putExtra("wd", wd).putExtra("sid", sid)
        val body = PendingIntent.getActivity(ctx, rc, open, flags)
        val title = runCatching {
            kotlinx.coroutines.runBlocking { org.jetbrains.compose.resources.getString(dev.ccpocket.app.resources.Res.string.notif_agent_asks, e.label) }
        }.getOrDefault("${e.label} asks")
        val publicText = runCatching {
            kotlinx.coroutines.runBlocking { org.jetbrains.compose.resources.getString(dev.ccpocket.app.resources.Res.string.notif_agent_asks_public) }
        }.getOrDefault("An agent is waiting for your answer")
        val b = Notification.Builder(ctx, NotificationChannels.AGENT_CHANNEL_ID)
            .setSmallIcon(smallIcon(ctx))
            .setContentTitle(title)
            .setContentText(e.title ?: e.options.firstOrNull()?.label.orEmpty())
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(
                Notification.Builder(ctx, NotificationChannels.AGENT_CHANNEL_ID).setSmallIcon(smallIcon(ctx))
                    .setContentTitle("V77 Remote").setContentText(publicText).build(),
            )
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(body)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        // Android shows at most 3 actions. A permission prompt has 4 (Yes / Always in chat / Always / No):
        // keep the first two and the LAST one so Deny/No is always reachable from the notification.
        val shown = if (e.options.size <= 3) e.options else listOf(e.options[0], e.options[1], e.options.last())
        shown.forEach { o ->
            // Android 8-11 cannot require unlock for an action (setAuthenticationRequired is API 31+): a tap on the
            // lock screen would answer a shell-permission prompt without unlocking, so there the button only opens the app.
            val pi = if (Build.VERSION.SDK_INT >= 31) PendingIntent.getBroadcast(
                ctx, rc * 31 + o.index,
                Intent(TmuxAnswerReceiver.ACTION).setComponent(ComponentName(ctx.packageName, TmuxAnswerReceiver::class.java.name))
                    .putExtra(TmuxAnswerReceiver.EXTRA_ACCOUNT, accountId)
                    .putExtra(TmuxAnswerReceiver.EXTRA_ID, e.id)
                    .putExtra(TmuxAnswerReceiver.EXTRA_INDEX, o.index),
                flags,
            ) else body
            b.addAction(
                Notification.Action.Builder(Icon.createWithResource(ctx, smallIcon(ctx)), shortLabel(o.label), pi)
                    .also { if (Build.VERSION.SDK_INT >= 31) it.setAuthenticationRequired(true) }.build(),
            )
        }
        return b.build()
    }

    fun openInbox(ctx: Context) {
        runCatching { ctx.startActivity(inboxIntent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun inboxIntent(ctx: Context) =
        Intent().setComponent(ComponentName(ctx.packageName, "dev.ccpocket.app.MainActivity"))
            .putExtra("open_inbox", true).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun publicVersion(ctx: Context, channel: String, text: String): Notification =
        Notification.Builder(ctx, channel).setSmallIcon(smallIcon(ctx)).setContentTitle("V77 Remote").setContentText(text).build()

    private fun buildApproval(ctx: Context, n: ApprovalNotice, expiresAt: Long?): Notification {
        val rc = n.key.hashCode()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val body = PendingIntent.getActivity(ctx, rc, inboxIntent(ctx), flags)
        fun action(label: String, allow: Boolean, salt: Int): Notification.Action {
            val pi = if (Build.VERSION.SDK_INT >= 31) {
                PendingIntent.getBroadcast(
                    ctx, rc * 31 + salt,
                    Intent(ApprovalActionReceiver.ACTION).setComponent(ComponentName(ctx.packageName, ApprovalActionReceiver::class.java.name))
                        .putExtra(ApprovalActionReceiver.EXTRA_ACCOUNT, n.accountId)
                        .putExtra(ApprovalActionReceiver.EXTRA_CONVO, n.convoId)
                        .putExtra(ApprovalActionReceiver.EXTRA_ASK, n.askId)
                        .putExtra(ApprovalActionReceiver.EXTRA_ALLOW, allow),
                    flags,
                )
            } else body // older Android cannot require unlock for an action: open the app instead
            return Notification.Action.Builder(Icon.createWithResource(ctx, smallIcon(ctx)), label, pi)
                .also { if (Build.VERSION.SDK_INT >= 31) it.setAuthenticationRequired(true) }
                .build()
        }
        return Notification.Builder(ctx, NotificationChannels.APPROVALS_CHANNEL_ID)
            .setSmallIcon(smallIcon(ctx))
            .setContentTitle(n.title)
            .setContentText(n.text)
            .setSubText(n.project)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(ctx, NotificationChannels.APPROVALS_CHANNEL_ID, ApprovalNoticeText.PUBLIC_TEXT))
            .setCategory(Notification.CATEGORY_MESSAGE) // a decision somebody is waiting for, not a reminder
            .setContentIntent(body)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true) // a re-post of the same request updates the card, it does not buzz again
            .addAction(action("Allow once", true, 1))
            .addAction(action("Deny", false, 2))
            .also { b ->
                expiresAt?.let { val ms = it - epochMillis(); if (ms > 0) b.setTimeoutAfter(ms + 2_000) }
            }
            .build()
    }
}
