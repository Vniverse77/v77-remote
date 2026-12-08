package dev.ccpocket.daemon.grok

import java.nio.file.Files
import java.nio.file.Path

/**
 * Which processes hold a grok session's `session.sqlite` open, read from `/proc/<pid>/fd` (Linux; elsewhere the
 * answer is "nobody"). Read-only: links are only resolved, never followed into the files.
 */
object GrokLive {
    private val DB = Regex("""/agent-host/sessions/([0-9a-fA-F-]{36})/session\.sqlite$""")

    /** The session id a resolved fd target names, or null. */
    fun sessionOf(fdTarget: String): String? = DB.find(fdTarget)?.groupValues?.get(1)

    /** Session ids whose db any of [pids] holds open. */
    fun sessionsHeldBy(pids: Sequence<Long>, procRoot: Path = Path.of("/proc")): Set<String> =
        pids.flatMap { pid -> fdTargets(procRoot, pid).asSequence() }.mapNotNull(::sessionOf).toSet()

    /** Pids (other than [exclude]) holding [sessionId]'s db open. */
    fun holders(sessionId: String, exclude: Set<Long> = emptySet(), procRoot: Path = Path.of("/proc")): Set<Long> {
        if (!GrokTranscript.isSessionId(sessionId)) return emptySet()
        val pids = runCatching {
            Files.list(procRoot).use { s -> s.toList() }.mapNotNull { it.fileName.toString().toLongOrNull() }
        }.getOrDefault(emptyList())
        return pids.filter { it !in exclude && fdTargets(procRoot, it).any { t -> sessionOf(t) == sessionId } }.toSet()
    }

    /** True when a process that is NOT this daemon or one of its children holds [sessionId]'s db open. */
    fun heldOutsideDaemon(sessionId: String): Boolean {
        val self = ProcessHandle.current()
        val own = (sequenceOf(self) + self.descendants().toList().asSequence()).map { it.pid() }.toSet()
        return holders(sessionId, exclude = own).isNotEmpty()
    }

    private fun fdTargets(procRoot: Path, pid: Long): List<String> = runCatching {
        Files.list(procRoot.resolve(pid.toString()).resolve("fd")).use { s -> s.toList() }
            .mapNotNull { runCatching { Files.readSymbolicLink(it).toString() }.getOrNull() }
    }.getOrDefault(emptyList())
}
