package dev.ccpocket.daemon.launch

import dev.ccpocket.daemon.codex.CodexPaths
import dev.ccpocket.daemon.disk.ProjectPaths
import dev.ccpocket.protocol.ProjectEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Recent project directories across agents. Claude: each `~/.claude/projects/<key>` folder holds transcripts that
 * record their real `cwd` (the folder name itself is lossy: every non-alphanumeric char became '-'), so the path
 * comes from the newest transcript, never from decoding the name. Codex: the `cwd` in each rollout's first line.
 * agy: its conversations are opaque `.db` files with no recorded folder, so agy contributes nothing until the
 * CLI exposes one. Paths that no longer exist are dropped. Stops scanning at [budgetMs].
 */
class ProjectHistoryService(
    private val claudeProjects: () -> Path = ProjectPaths::projectsRoot,
    private val codexSessions: () -> Path = CodexPaths::sessionsRoot,
    private val clock: () -> Long = System::currentTimeMillis,
    private val budgetMs: Long = 4_000,
    private val maxClaudeDirs: Int = 400,
    private val maxCodexFiles: Int = 800,
    private val home: () -> String = { System.getProperty("user.home") },
    private val ttlMs: Long = 30_000,
    private val maxTranscriptBytes: Long = 256 * 1024,
) {
    @Volatile private var cached: Pair<Long, List<ProjectEntry>>? = null
    private val cacheLock = Any()

    private class Acc(var last: Long = 0, val agents: MutableSet<String> = linkedSetOf(), var threads: Int = 0)

    /** Scans at most every [ttlMs]; repeated phone requests are served from the cache (each scan reads many files).
     *  The store is locked and stamped when the scan finishes, so an older scan cannot overwrite a newer one.
     *  A hit re-checks that each path still exists as a real directory under home. */
    fun get(limit: Int): List<ProjectEntry> {
        val n = limit.coerceIn(1, 200)
        synchronized(cacheLock) {
            val now = clock()
            cached?.takeIf { now - it.first in 0 until ttlMs }?.let { return it.second.filter(::stillUnderHome).take(n) }
            val all = scan()
            cached = clock() to all
            return all.take(n)
        }
    }

    /** A directory deleted or replaced by a symlink (or whose real path left home) is not served from the cache. */
    private fun stillUnderHome(entry: ProjectEntry): Boolean {
        val homeCanon = runCatching { File(home()).canonicalPath }.getOrNull() ?: return false
        val p = Path.of(entry.path)
        if (!Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) return false
        val canon = runCatching { File(entry.path).canonicalPath }.getOrNull() ?: return false
        return canon == homeCanon || canon.startsWith("$homeCanon/")
    }

    private fun scan(): List<ProjectEntry> {
        val n = 200
        val deadline = clock() + budgetMs
        val homeCanon = runCatching { File(home()).canonicalPath }.getOrNull() ?: return emptyList()
        val by = LinkedHashMap<String, Acc>()
        fun add(path: String, agent: String, mtime: Long, threads: Int) {
            val canon = runCatching { File(path).canonicalPath }.getOrNull() ?: return
            if (canon != homeCanon && !canon.startsWith("$homeCanon/")) return // never leak paths outside home
            if (!File(canon).isDirectory) return
            val a = by.getOrPut(canon) { Acc() }
            a.last = maxOf(a.last, mtime); a.agents += agent; a.threads += threads
        }
        runCatching { scanClaude(deadline, ::add) }
        runCatching { scanCodex(deadline, ::add) }
        return by.entries.sortedByDescending { it.value.last }.take(n).map { (p, a) ->
            ProjectEntry(path = p, name = File(p).name.ifEmpty { p }, lastUsedEpochMs = a.last.takeIf { it > 0 },
                agents = a.agents.toList(), threadCount = a.threads.takeIf { it > 0 })
        }
    }

    private val noFollow = LinkOption.NOFOLLOW_LINKS
    private fun mtime(p: Path) = runCatching { Files.getLastModifiedTime(p, noFollow).toMillis() }.getOrDefault(0L)

    private fun scanClaude(deadline: Long, add: (String, String, Long, Int) -> Unit) {
        val root = claudeProjects()
        if (!Files.isDirectory(root)) return
        // cap BEFORE any stat: never stat more than maxClaudeDirs entries of a huge folder
        val dirs = Files.newDirectoryStream(root).use { s -> s.asSequence().take(maxClaudeDirs).toList() }
            .filter { Files.isDirectory(it, noFollow) }
            .sortedByDescending { mtime(it) }
        for (d in dirs) {
            if (clock() > deadline) return
            val files = runCatching { Files.newDirectoryStream(d, "*.jsonl").use { it.asSequence().take(maxFilesPerDir).filter { f -> Files.isRegularFile(f, noFollow) }.toList() } }.getOrNull().orEmpty()
            val newest = files.maxByOrNull { mtime(it) } ?: continue
            val cwd = ProjectPaths.homeCwd(newest, maxTranscriptBytes, { clock() > deadline }, followLinks = false) ?: continue
            add(cwd, "claude", mtime(newest), files.size)
        }
    }

    private fun scanCodex(deadline: Long, add: (String, String, Long, Int) -> Unit) {
        for (f in CodexPaths.sessionFiles(maxCodexFiles, codexSessions())) {
            if (clock() > deadline) return
            val head = runCatching { Files.newInputStream(f, noFollow).use { it.readNBytes(8192).toString(Charsets.UTF_8) } }.getOrNull() ?: continue
            val raw = CWD_RE.find(head)?.groupValues?.get(1) ?: continue
            val cwd = runCatching { (Json.parseToJsonElement("\"$raw\"") as JsonPrimitive).content }.getOrNull() ?: continue
            add(cwd, "codex", mtime(f), 1)
        }
    }

    private companion object {
        const val maxFilesPerDir = 2000
        val CWD_RE = Regex("\"cwd\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    }
}
