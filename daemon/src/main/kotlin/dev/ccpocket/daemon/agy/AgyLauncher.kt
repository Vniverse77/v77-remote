package dev.ccpocket.daemon.agy

import dev.ccpocket.daemon.agent.AgentSpec
import dev.ccpocket.daemon.agent.ExecutableResolver
import dev.ccpocket.daemon.util.logger
import java.io.File
import java.nio.file.Path

/**
 * Resolves the real `agy` (Google Antigravity CLI) binary and builds the `agy acp` launch command.
 *
 * Never goes through a shell, never passes `--dangerously-skip-permissions` (every tool permission must reach the
 * phone), and never `--login` (logging in is the owner's own interactive step, never automated here).
 * Model, thinking level and mode are ACP per-session settings, not launch flags (`agy acp` has no `--model`).
 */
object AgyLauncher {
    private val log = logger("AgyLauncher")
    private val envBin: String? = System.getenv("V77_AGY_BIN") ?: System.getenv("CC_POCKET_AGY_BIN")

    private val fallbackDirs: List<String> = buildList {
        val home = System.getProperty("user.home")
        add(home + File.separator + ".local" + File.separator + "bin")
        add(home + File.separator + ".antigravity" + File.separator + "bin")
        add("/usr/local/bin"); add("/usr/bin")
    }

    const val NOT_FOUND = "agy (Google Antigravity CLI) was not found on this machine. Install it, run `agy` once " +
        "in a terminal to log in with Google, or set V77_AGY_BIN / pass --agy-bin."

    /** Shown when the CLI is there but Google rejected the login / no login exists yet. */
    const val LOGIN_HINT = "Antigravity is not logged in. Open a terminal on the computer, run `agy`, finish the " +
        "Google login there, then try again (V77 Remote never logs in for you)."

    fun resolveExecutable(explicit: String? = null): Path =
        ExecutableResolver.resolve(explicit, envBin, listOf("agy"), fallbackDirs, NOT_FOUND)

    /** `agy acp` only. Telemetry stays off; permissions are never auto-approved. */
    fun buildArgs(): List<String> = listOf("acp", "--disable-telemetry")

    fun processBuilder(exe: Path, spec: AgentSpec): ProcessBuilder {
        val argv = listOf(exe.toString()) + buildArgs()
        log.info("launch argv: ${argv.joinToString(" ")}")
        return ProcessBuilder(argv).apply {
            directory(spec.workdir.toFile())
            redirectErrorStream(false)
        }
    }
}
