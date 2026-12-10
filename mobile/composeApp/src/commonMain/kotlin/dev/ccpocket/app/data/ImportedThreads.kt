package dev.ccpocket.app.data

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import dev.ccpocket.protocol.ThreadEntry

/**
 * One imported conversation (an old Claude Code / Codex thread) open as a READ-ONLY chat (phase 3B). It owns its own
 * rows: nothing here is a live conversation, the daemon only reads the transcript file a page at a time.
 * [heldBy] != null = another process or RC agent holds the thread, so it cannot be continued from here.
 */
class ImportedThreadState(val entry: ThreadEntry) {
    val title = mutableStateOf(entry.title)
    val items = mutableStateListOf<ChatItem>()
    val loading = mutableStateOf(true)
    /** Short daemon code (`not_found`, `too_large`, `timeout`, ...) or `unsupported`; null = fine. */
    val error = mutableStateOf<String?>(null)
    val hasMore = mutableStateOf(false)
    val loadingOlder = mutableStateOf(false)
    val heldBy = mutableStateOf(entry.heldBy)
    /** A "Continue here" start is in flight. */
    val continuing = mutableStateOf(false)
    val continueError = mutableStateOf<String?>(null)
    /** Cursor of the oldest row held: the `beforeSeq` of the next older page. */
    internal var firstSeq: Long? = null
    internal var pendingRequest: String? = null
    internal var olderRequest: String? = null
    /** Bumped when older rows were prepended, so the list keeps the reader's place. */
    val prependGen = mutableStateOf(0)
    var lastPrependCount: Int = 0
}

/** Sidebar order: newest first, one row per (agent, thread). */
fun mergeThreads(existing: Collection<ThreadEntry>, fresh: List<ThreadEntry>): List<ThreadEntry> {
    val by = LinkedHashMap<String, ThreadEntry>()
    existing.forEach { by["${it.agent}:${it.threadId}"] = it }
    fresh.forEach { by["${it.agent}:${it.threadId}"] = it }
    return by.values.sortedByDescending { it.lastActiveEpochMs ?: 0L }.take(300)
}
