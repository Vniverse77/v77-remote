package dev.ccpocket.app.push

import dev.ccpocket.app.data.ToolTarget

/**
 * What a local approval notification may say (V77 Remote has no cloud push; these are posted by the device
 * itself while a link to the daemon is kept alive). Pure and platform-free so the rules are unit-tested:
 * the notification text is built ONLY from the tool name and a short, redacted target, never from file
 * contents, diffs or command output.
 */
data class ApprovalNotice(
    /** Stable identity of the request: accountId|convoId|askId. */
    val key: String,
    val accountId: String,
    val convoId: String,
    val askId: String,
    val title: String,
    val text: String,
    val project: String,
)

object ApprovalNoticeText {
    const val MAX_TARGET = 60
    const val PUBLIC_TEXT = "Approval needed"

    private val FILE_TOOLS = setOf("Write", "Edit", "MultiEdit", "NotebookEdit", "Read", "write_file", "edit_file", "apply_patch")
    private val SECRET_ASSIGN = Regex("""(?i)\b([A-Za-z0-9_.-]*(?:secret|token|passw(?:or)?d|passwd|api[_-]?key|auth|credential|private[_-]?key)[A-Za-z0-9_.-]*)(\s*[=:]\s*)\S+""")
    private val BEARER = Regex("""(?i)\b(bearer|basic)\s+\S+""")
    private val LONG_BLOB = Regex("""[A-Za-z0-9+/=_-]{24,}""")
    private val URL_CREDS = Regex("""(?i)(https?://)[^/\s@]+@""")
    private val FLAG_SECRET = Regex("""(?i)(--?(?:password|passwd|token|secret|api-key|apikey|auth)[= ])\S+""")

    fun redact(s: String): String = s
        .replace(URL_CREDS, "$1***@")
        .replace(BEARER) { "${it.groupValues[1]} ***" }
        .replace(FLAG_SECRET) { "${it.groupValues[1]}***" }
        .replace(SECRET_ASSIGN) { "${it.groupValues[1]}${it.groupValues[2]}***" }
        .replace(LONG_BLOB) { m -> if ('/' in m.value && m.value.length < 60 && m.value.contains('.')) m.value else "***" }

    fun clip(s: String, max: Int = MAX_TARGET): String {
        val one = s.replace(Regex("\\s+"), " ").trim()
        return if (one.length <= max) one else one.take(max - 1).trimEnd() + "…"
    }

    /** "Write test.txt", "Bash: npm test", "WebFetch: example.com". */
    fun summary(tool: String, inputPreview: String, workdir: String?): String {
        val target = ToolTarget.of(inputPreview, workdir)
        return if (tool in FILE_TOOLS) {
            val name = target.trimEnd('/').substringAfterLast('/')
            clip("$tool ${redact(name)}")
        } else {
            val t = clip(redact(target))
            if (t.isEmpty()) clip(tool) else clip("$tool: $t", MAX_TARGET + tool.length + 2)
        }
    }

    fun project(workdir: String?, machine: String): String =
        workdir?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: machine

    fun notice(
        accountId: String, convoId: String, askId: String, agent: String?, tool: String, inputPreview: String,
        workdir: String?, machine: String,
    ): ApprovalNotice = ApprovalNotice(
        key = "$accountId|$convoId|$askId", accountId = accountId, convoId = convoId, askId = askId,
        title = "${agent?.takeIf { it.isNotBlank() } ?: "Agent"} needs approval",
        text = summary(tool, inputPreview, workdir),
        project = clip(project(workdir, machine), 40),
    )
}

/** What to do to the tray right now. */
data class NotifyPlan(val post: List<ApprovalNotice>, val cancel: List<String>)

/**
 * Keeps track of which requests are currently shown and decides, from the daemon-authoritative waiting set,
 * what to post and what to cancel. A request leaves [waiting] when it is answered anywhere (this phone,
 * another device, the desktop), withdrawn or timed out — that cancels its notification. A request the user
 * is already looking at ([visible]: app in the foreground on that very session) is not posted, and a posted
 * one is withdrawn once it becomes visible.
 */
class ApprovalNotifyTracker {
    private val shown = LinkedHashSet<String>()

    fun plan(waiting: List<ApprovalNotice>, visible: Set<String>, enabled: Boolean = true): NotifyPlan {
        val wanted = if (enabled) waiting.filter { it.key !in visible } else emptyList()
        val wantedKeys = wanted.map { it.key }.toSet()
        val cancel = shown.filter { it !in wantedKeys }
        shown.removeAll(cancel.toSet())
        val post = wanted.filter { shown.add(it.key) }
        return NotifyPlan(post, cancel)
    }

    fun reset() = shown.clear()
}

/** "<agent> finished in <project>" — no assistant text, only the names. */
fun finishedNoticeText(agent: String?, project: String): Pair<String, String> =
    "${agent?.takeIf { it.isNotBlank() } ?: "Agent"} finished" to "in ${ApprovalNoticeText.clip(project, 40)}"
