package dev.ccpocket.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ── imported conversation history as readable threads (V77 Remote 0.4 phase 3B) ───────────────────────
//
// Old Claude Code / Codex conversations of a project show up as threads in the sidebar and open as read-only
// chats. Gated by [DaemonInfo.supportsThreadHistory] (absent on an older daemon, so the app hides the feature).
// Owner credential only. Nothing here starts or resumes an agent: reading is stateless (the daemon opens the
// transcript file with bounded reads, never a live conversation). To continue a FREE thread the app sends the
// existing [SessionStart] with `resume`, and the daemon refuses that when another process holds the thread.
// Every new field is trailing + defaulted; agent ids are plain strings.

/** Most threads one [ThreadList] carries (larger [ThreadListGet.limit] values are clamped). */
const val THREAD_LIST_MAX: Int = 100

/** Most messages one [ThreadTranscript] page carries (larger [ThreadTranscriptGet.limit] values are clamped). */
const val THREAD_PAGE_MAX: Int = 200

/** phone -> daemon: threads of one project ([path] != null) or the newest across projects. Reply: one [ThreadList]. */
@Serializable
@SerialName("pocket/threads.listGet")
data class ThreadListGet(
    val requestId: String,
    val path: String? = null,
    val limit: Int = 40,
) : ToDaemon

/** One imported conversation. [heldBy] != null = another process holds it right now (read-only, name shown). */
@Serializable
data class ThreadEntry(
    val agent: String,
    val threadId: String,
    val path: String,
    val title: String,
    val lastActiveEpochMs: Long? = null,
    val heldBy: String? = null,
)

/** daemon -> phone: reply to [ThreadListGet], newest first. [truncated] = a scan cap or the deadline cut it short. */
@Serializable
@SerialName("pocket/threads.list")
data class ThreadList(
    val requestId: String,
    val path: String? = null,
    val threads: List<ThreadEntry> = emptyList(),
    val truncated: Boolean = false,
) : ToPhone

/**
 * phone -> daemon: one page of a thread's transcript. [beforeSeq] null = the newest page; otherwise the page of
 * messages strictly older than that cursor ([ThreadTranscript.firstSeq] of the page the client holds).
 * Reply: one [ThreadTranscript] with the same [requestId].
 */
@Serializable
@SerialName("pocket/threads.get")
data class ThreadTranscriptGet(
    val requestId: String,
    val agent: String,
    val threadId: String,
    val beforeSeq: Long? = null,
    val limit: Int = 60,
) : ToDaemon

/**
 * daemon -> phone: reply to [ThreadTranscriptGet]. On failure [ok] is false and [error] a short message
 * (`not_found`, `too_large`, `invalid`, `timeout`, `unreadable`). [heldBy] is read FRESH on every page.
 * [messages] are chronological; the client prepends an older page. [hasMore] = older rows exist.
 */
@Serializable
@SerialName("pocket/threads.transcript")
data class ThreadTranscript(
    val requestId: String,
    val ok: Boolean,
    val error: String? = null,
    val agent: String = "",
    val threadId: String = "",
    val path: String? = null,
    val title: String? = null,
    val messages: List<HistoryMessage> = emptyList(),
    val firstSeq: Long? = null,
    val hasMore: Boolean = false,
    val heldBy: String? = null,
    val beforeSeq: Long? = null,
) : ToPhone
