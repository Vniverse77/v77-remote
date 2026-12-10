package dev.ccpocket.daemon.launch

/**
 * ONE rule for "is this process claude / agy / codex / grok", shared by the tmux pane probe and the resume guard
 * ([ThreadHolders]) so the two can never disagree. Real install layouts only:
 *  - a native binary: argv[0] (or the resolved executable) is exactly `claude`, or lives under `.../claude/versions/<v>`;
 *  - an npm / wrapper script behind an interpreter: `node .../@anthropic-ai/claude-code/cli.js`,
 *    `node .../@openai/codex/...`, or the package manager's `bin/<name>` shim (`node ~/.npm-global/bin/claude`).
 * An arbitrary script that merely carries the name (`node /tmp/claude.js`) is NOT an agent.
 */
object AgentProcess {
    val KNOWN = setOf("claude", "agy", "codex", "grok")
    private val INTERPRETERS = setOf("node", "nodejs", "bun", "deno", "bash", "sh", "env", "python", "python3")
    private val NPM_PACKAGES = mapOf("claude" to ("@anthropic-ai" to "claude-code"), "codex" to ("@openai" to "codex"))

    private fun segments(p: String) = p.replace('\\', '/').split('/').filter { it.isNotEmpty() }
    private fun baseOf(p: String) = segments(p).lastOrNull().orEmpty().lowercase().removeSuffix(".exe")

    /** The agent an argv (argv[0] or the executable first, then arguments) runs, or null. */
    fun nameOf(argv: List<String>): String? {
        val head = argv.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val b = baseOf(head)
        if (b in KNOWN) return b
        val segs = segments(head).map { it.lowercase() }
        // native layout, resolved from the symlink: .../share/claude/versions/2.1.5
        val v = segs.indexOf("versions")
        if (v > 0 && segs[v - 1] in KNOWN && segs.size == v + 2) return segs[v - 1]
        if (b !in INTERPRETERS) return null
        val script = argv.drop(1).firstOrNull { a ->
            !a.startsWith("-") && baseOf(a) !in INTERPRETERS && !(a.contains('=') && !a.contains('/'))
        } ?: return null
        return scriptAgent(script)
    }

    private fun scriptAgent(script: String): String? {
        val segs = segments(script)
        val low = segs.map { it.lowercase() }
        val base = low.lastOrNull() ?: return null
        for ((agent, pkg) in NPM_PACKAGES) {
            val i = segs.indexOf(pkg.second)
            if (i > 0 && segs[i - 1] == pkg.first && i < segs.size - 1) return agent
        }
        // package-manager shim: <prefix>/bin/<name>, no extension
        if (base in KNOWN && low.getOrNull(low.size - 2) == "bin") return base
        return null
    }
}
