package dev.ccpocket.daemon.grok

import dev.ccpocket.daemon.agent.AgentSpec
import dev.ccpocket.daemon.agent.ExecutableResolver
import dev.ccpocket.daemon.util.logger
import java.io.File
import java.nio.file.Path

/**
 * Resolves the xAI Grok Build CLI (`grok`) and builds its two launch commands:
 *  - a daemon chat: `grok agent --no-leader stdio` (ACP v1 over stdio; probed against grok 2.0.15);
 *  - a tmux session the phone started: `grok --permission-mode default` in the chosen folder.
 *
 * Never `--always-approve`, never `--permission-mode bypassPermissions` (every tool permission reaches the phone or
 * the person at the pane), never a login flag (log in yourself in a terminal). Never goes through a shell.
 */
object GrokLauncher {
    private val log = logger("GrokLauncher")
    private val envBin: String? = System.getenv("V77_GROK_BIN")

    private val fallbackDirs: List<String> = buildList {
        val home = System.getProperty("user.home")
        add(home + File.separator + ".local" + File.separator + "bin")
        add(home + File.separator + ".grok" + File.separator + "bin")
        add("/usr/local/bin"); add("/usr/bin")
    }

    const val NOT_FOUND = "grok (xAI Grok Build CLI) was not found on this machine. Install it, run `grok` once in a " +
        "terminal to log in, or set V77_GROK_BIN / pass --grok-bin."

    const val LOGIN_HINT = "Grok is not logged in. Open a terminal on the computer, run `grok`, finish the login " +
        "there, then try again (V77 Remote never logs in for you)."

    /** The tmux socket a phone-started grok session lives on (never the owner's own `grok` socket). */
    const val TMUX_SOCKET = "v77-grok"

    fun resolveExecutable(explicit: String? = null): Path =
        ExecutableResolver.resolve(explicit, envBin, listOf("grok"), fallbackDirs, NOT_FOUND)

    /** `grok agent --no-leader stdio`: a private ACP agent per chat (no shared leader process). */
    fun buildArgs(): List<String> = listOf("agent", "--no-leader", "stdio")

    fun processBuilder(exe: Path, spec: AgentSpec): ProcessBuilder {
        val argv = listOf(exe.toString()) + buildArgs()
        log.info("launch argv: ${argv.joinToString(" ")}")
        return ProcessBuilder(argv).apply {
            directory(spec.workdir.toFile())
            redirectErrorStream(false)
        }
    }

    /** The interactive TUI for a tmux session: default permission mode, nothing auto-approved. */
    fun tuiArgs(exe: Path): List<String> = listOf(exe.toString(), "--permission-mode", "default")

    /**
     * `tmux -L v77-grok new-session -d -s <name> -x 200 -y 50 -c <workdir> <grok> --permission-mode default`.
     * The program and its args are separate argv entries, so tmux runs them without a shell.
     */
    fun tmuxStartArgs(tmux: String, exe: Path, session: String, workdir: String): List<String> =
        listOf(tmux, "-L", TMUX_SOCKET, "new-session", "-d", "-s", session, "-x", "200", "-y", "50", "-c", workdir) + tuiArgs(exe)
}
