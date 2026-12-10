package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.codex.CodexPaths
import dev.ccpocket.daemon.codex.CodexTranscriptReplay
import dev.ccpocket.daemon.codex.CodexTranscriptScanner
import dev.ccpocket.daemon.disk.ProjectPaths
import dev.ccpocket.daemon.disk.ReplaySlice
import dev.ccpocket.daemon.disk.TranscriptReplay
import dev.ccpocket.daemon.disk.TranscriptScanner
import dev.ccpocket.protocol.THREAD_LIST_MAX
import dev.ccpocket.protocol.THREAD_PAGE_MAX
import dev.ccpocket.protocol.ThreadEntry
import dev.ccpocket.protocol.ThreadList
import dev.ccpocket.protocol.ThreadListGet
import dev.ccpocket.protocol.ThreadTranscript
import dev.ccpocket.protocol.ThreadTranscriptGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Imported history as readable threads (phase 3B): lists a project's old Claude Code / Codex conversations and reads
 * one transcript a page at a time. Stateless and read-only: it never opens a live conversation, never starts or
 * resumes an agent. Hardened like [ProjectHistoryService]: the first [maxClaudeDirs] project folders are listed
 * before any stat, regular files only ([LinkOption.NOFOLLOW_LINKS]), the recorded cwd of every thread must resolve
 * under the user's home, ids are validated, reads stop at [budgetMs] and a transcript above its size cap is refused
 * (`too_large`) instead of read. A long transcript is served as a tail window and then older pages by cursor (the
 * Claude reader seeks raw newlines past 2 MiB and parses only the window).
 */
class ThreadHistoryService(
    private val holders: ThreadHolders = ThreadHolders(),
    private val claudeProjects: () -> Path = ProjectPaths::projectsRoot,
    private val codexSessions: () -> Path = CodexPaths::sessionsRoot,
    private val clock: () -> Long = System::currentTimeMillis,
    private val home: () -> String = { System.getProperty("user.home") },
    private val budgetMs: Long = 4_000,
    private val readTimeoutMs: Long = 8_000,
    private val maxClaudeDirs: Int = 400,
    private val maxScanDirs: Int = 40,
    private val maxFilesPerDir: Int = 2_000,
    private val maxCodexFiles: Int = 800,
    /** Summarising (title) reads the whole file: above this a thread gets a generic title instead. */
    private val maxSummaryBytes: Long = 16L * 1024 * 1024,
    private val maxClaudeBytes: Long = 512L * 1024 * 1024,
    /** The Codex reader parses the whole rollout, so its cap is far lower. */
    private val maxCodexBytes: Long = 64L * 1024 * 1024,
    private val maxHeadBytes: Long = 256 * 1024,
) {
    private val noFollow = LinkOption.NOFOLLOW_LINKS

    private fun homeCanon(): String? = runCatching { File(home()).canonicalPath }.getOrNull()

    private fun underHome(canon: String, h: String) = canon == h || canon.startsWith("$h/")

    private fun canonUnderHome(path: String?, h: String): String? {
        if (path.isNullOrBlank() || path.length > 4096 || path.indexOf('\u0000') >= 0) return null
        val canon = runCatching { File(path).canonicalPath }.getOrNull() ?: return null
        return canon.takeIf { underHome(it, h) }
    }

    private fun mtime(p: Path) = runCatching { Files.getLastModifiedTime(p, noFollow).toMillis() }.getOrDefault(0L)
    private fun isRegular(p: Path) = runCatching { Files.isRegularFile(p, noFollow) }.getOrDefault(false)
    // NOFOLLOW: a symlink swapped in after isRegular() must not be sized (or later read) as the transcript (audit L3)
    private fun sizeOf(p: Path) = runCatching { Files.readAttributes(p, java.nio.file.attribute.BasicFileAttributes::class.java, noFollow).takeIf { it.isRegularFile }?.size() ?: Long.MAX_VALUE }.getOrDefault(Long.MAX_VALUE)

    // ── list ─────────────────────────────────────────────────────────────────────────────────────────

    suspend fun list(req: ThreadListGet): ThreadList = withContext(Dispatchers.IO) { listBlocking(req) }

    internal fun listBlocking(req: ThreadListGet): ThreadList {
        val n = req.limit.coerceIn(1, THREAD_LIST_MAX)
        val h = homeCanon() ?: return ThreadList(req.requestId, req.path)
        val target = if (req.path == null) null else (canonUnderHome(req.path, h) ?: return ThreadList(req.requestId, req.path))
        val deadline = clock() + budgetMs
        var truncated = false
        val rows = ArrayList<Row>()
        runCatching { truncated = scanClaude(target, h, n, deadline, rows) or truncated }
        runCatching { truncated = scanCodex(target, h, n, deadline, rows) or truncated }
        val snap = holders.snapshot()
        val threads = rows.sortedByDescending { it.last }.take(n).map {
            ThreadEntry(it.agent, it.id, it.cwd, it.title, it.last.takeIf { t -> t > 0 }, snap.heldBy(it.agent, it.id))
        }
        return ThreadList(req.requestId, req.path, threads, truncated)
    }

    private class Row(val agent: String, val id: String, val cwd: String, val title: String, val last: Long)

    private fun scanClaude(target: String?, h: String, n: Int, deadline: Long, out: MutableList<Row>): Boolean {
        val root = claudeProjects()
        if (!Files.isDirectory(root, noFollow)) return false
        var cut = false
        // cap BEFORE any stat: never stat more than maxClaudeDirs entries of a huge folder
        val dirs: List<Path> = if (target != null) {
            listOfNotNull(ProjectPaths.dirForUnder(root, target).takeIf { it.parent == root && Files.isDirectory(it, noFollow) })
        } else {
            val all = Files.newDirectoryStream(root).use { s -> s.asSequence().take(maxClaudeDirs + 1).toList() }
            if (all.size > maxClaudeDirs) cut = true
            all.take(maxClaudeDirs).filter { Files.isDirectory(it, noFollow) }.sortedByDescending { mtime(it) }.take(maxScanDirs)
        }
        val candidates = ArrayList<Pair<Path, Long>>()
        for (d in dirs) {
            if (clock() > deadline) return true
            val files = runCatching {
                Files.newDirectoryStream(d, "*.jsonl").use { s -> s.asSequence().take(maxFilesPerDir + 1).toList() }
            }.getOrDefault(emptyList())
            if (files.size > maxFilesPerDir) cut = true
            files.take(maxFilesPerDir).filter { isRegular(it) && ID_RE.matches(it.fileName.toString().removeSuffix(".jsonl")) }
                .map { it to mtime(it) }.sortedByDescending { it.second }.take(n).forEach { candidates += it }
        }
        for ((f, m) in candidates.sortedByDescending { it.second }.take(n * 2)) {
            if (clock() > deadline) return true
            val id = f.fileName.toString().removeSuffix(".jsonl")
            val summary = if (sizeOf(f) <= maxSummaryBytes) runCatching { TranscriptScanner.summarize(f) }.getOrNull() else null
            val cwdRaw = summary?.cwd?.takeIf { it.isNotBlank() }
                ?: ProjectPaths.homeCwd(f, maxHeadBytes, { clock() > deadline }, followLinks = false)
            val cwd = canonUnderHome(cwdRaw, h) ?: continue // never leak paths outside home
            if (target != null && cwd != target) continue
            if (summary == null && sizeOf(f) <= maxSummaryBytes) continue // an empty transcript is not a thread
            out += Row("claude", id, cwd, summary?.title?.takeIf { it.isNotBlank() } ?: "Conversation ${id.take(8)}", m)
        }
        return cut
    }

    private fun scanCodex(target: String?, h: String, n: Int, deadline: Long, out: MutableList<Row>): Boolean {
        val root = codexSessions()
        val names = runCatching { CodexTranscriptScanner.threadNames() }.getOrDefault(emptyMap())
        val files = CodexPaths.sessionFiles(maxCodexFiles, root)
        val seen = HashSet<String>()
        var added = 0
        for (f in files) {
            if (clock() > deadline) return true
            if (added >= n * 2) break
            val id = UUID_RE.findAll(f.fileName.toString()).lastOrNull()?.value ?: continue
            if (!seen.add(id)) continue // a resumed rollout shares its thread id: the newest file won
            if (!isRegular(f)) continue
            val head = runCatching { Files.newInputStream(f, noFollow).use { it.readNBytes(8192).toString(Charsets.UTF_8) } }.getOrNull() ?: continue
            val raw = CWD_RE.find(head)?.groupValues?.get(1) ?: continue
            val cwdRaw = runCatching { (Json.parseToJsonElement("\"$raw\"") as JsonPrimitive).content }.getOrNull()
            val cwd = canonUnderHome(cwdRaw, h) ?: continue
            if (target != null && cwd != target) continue
            out += Row("codex", id, cwd, names[id]?.takeIf { it.isNotBlank() } ?: "Conversation ${id.take(8)}", mtime(f))
            added++
        }
        return false
    }

    // ── transcript page ──────────────────────────────────────────────────────────────────────────────

    suspend fun transcript(req: ThreadTranscriptGet): ThreadTranscript {
        return try {
            withTimeout(readTimeoutMs) { runInterruptible(Dispatchers.IO) { transcriptBlocking(req) } }
        } catch (_: TimeoutCancellationException) {
            fail(req, "timeout")
        }
    }

    private fun fail(req: ThreadTranscriptGet, why: String) =
        ThreadTranscript(req.requestId, ok = false, error = why, agent = req.agent, threadId = req.threadId)

    internal fun transcriptBlocking(req: ThreadTranscriptGet): ThreadTranscript {
        if (req.agent != "claude" && req.agent != "codex") return fail(req, "invalid")
        if (!ID_RE.matches(req.threadId)) return fail(req, "invalid")
        val before = req.beforeSeq
        if (before != null && before < 0) return fail(req, "invalid")
        val limit = req.limit.coerceIn(1, THREAD_PAGE_MAX)
        val h = homeCanon() ?: return fail(req, "unreadable")
        val deadline = clock() + readTimeoutMs
        val file = (if (req.agent == "claude") findClaude(req.threadId) else findCodex(req.threadId)) ?: return fail(req, "not_found")
        val cwdRaw = if (req.agent == "claude") ProjectPaths.homeCwd(file, maxHeadBytes, { clock() > deadline }, followLinks = false)
        else codexCwd(file)
        val cwd = canonUnderHome(cwdRaw, h) ?: return fail(req, "not_found") // outside home or no recorded cwd
        val size = sizeOf(file)
        if (size > (if (req.agent == "claude") maxClaudeBytes else maxCodexBytes)) return fail(req, "too_large")
        val slice: ReplaySlice = try {
            when {
                req.agent == "claude" && before != null -> TranscriptReplay.page(file, before, limit)
                req.agent == "claude" && size > TAIL_THRESHOLD -> TranscriptReplay.Tail(initialMaxMessages = limit).slice(file, null)
                req.agent == "claude" -> TranscriptReplay.slice(file, null, limit)
                before != null -> CodexTranscriptReplay.page(file, before, limit)
                else -> CodexTranscriptReplay.slice(file, null, limit)
            }
        } catch (_: Exception) {
            return fail(req, "unreadable")
        }
        if (slice.readError != null) return fail(req, "unreadable")
        val title = if (before != null) null else if (req.agent == "claude") {
            if (size <= maxSummaryBytes) runCatching { TranscriptScanner.summarize(file)?.title }.getOrNull() else null
        } else runCatching { CodexTranscriptScanner.threadNames()[req.threadId] }.getOrNull()
        return ThreadTranscript(
            req.requestId, ok = true, agent = req.agent, threadId = req.threadId, path = cwd,
            title = title?.takeIf { it.isNotBlank() }, messages = slice.messages, firstSeq = slice.firstSeq, hasMore = slice.hasMore,
            heldBy = holders.heldBy(req.agent, req.threadId), beforeSeq = req.beforeSeq,
        )
    }

    private fun findClaude(id: String): Path? {
        val root = claudeProjects()
        if (!Files.isDirectory(root, noFollow)) return null
        val dirs = Files.newDirectoryStream(root).use { s -> s.asSequence().take(maxClaudeDirs).toList() }
        for (d in dirs) {
            if (!Files.isDirectory(d, noFollow)) continue
            val f = d.resolve("$id.jsonl")
            if (f.parent == d && isRegular(f)) return f
        }
        return null
    }

    private fun findCodex(id: String): Path? {
        val root = codexSessions()
        val f = CodexPaths.findSession(id, root) ?: return null
        val real = runCatching { f.toRealPath() }.getOrNull() ?: return null
        val rootReal = runCatching { root.toRealPath() }.getOrNull() ?: return null
        return f.takeIf { isRegular(it) && real.startsWith(rootReal) }
    }

    private fun codexCwd(f: Path): String? {
        val head = runCatching { Files.newInputStream(f, noFollow).use { it.readNBytes(8192).toString(Charsets.UTF_8) } }.getOrNull() ?: return null
        val raw = CWD_RE.find(head)?.groupValues?.get(1) ?: return null
        return runCatching { (Json.parseToJsonElement("\"$raw\"") as JsonPrimitive).content }.getOrNull()
    }

    private companion object {
        const val TAIL_THRESHOLD = 2L * 1024 * 1024
        val ID_RE = Regex("[A-Za-z0-9_-]{8,64}")
        val UUID_RE = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
        val CWD_RE = Regex("\"cwd\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    }
}
