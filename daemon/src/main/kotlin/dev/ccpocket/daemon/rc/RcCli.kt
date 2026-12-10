package dev.ccpocket.daemon.rc

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import dev.ccpocket.daemon.PairCmd
import dev.ccpocket.daemon.ServiceInstallCmd

private fun requireLinux() {
    if (!RcAgentManager.isLinux()) throw CliktError("Linux only for now.")
}

internal class RcAgentListCmd : CliktCommand(name = "list") {
    override fun help(context: Context) = "list the RC agents set up on this computer (systemd + tmux, pinned conversation)"
    override fun run() { requireLinux(); RcAgentManager().printList() }
}

internal class RcAgentAddCmd : CliktCommand(name = "add") {
    override fun help(context: Context) =
        "make an always-on RC agent: claude, codex, agy or grok in tmux under a systemd user unit, with a pinned conversation"
    private val agent by argument("agent", help = "claude | codex | agy | grok")
    private val dir by option("--dir", help = "working folder for the agent (default: your home folder)")
    private val name by option("--name", help = "name of this RC agent (default: the agent name)")
    private val noSystemd by option("--no-systemd", help = "start the tmux session directly, without a systemd unit (it will not survive a reboot)").flag()
    private val dryRun by option("--dry-run", help = "print the unit, script and commands; write and start nothing").flag()

    override fun run() {
        requireLinux()
        val ok = RcAgentManager().add(
            agent, name ?: agent, dir ?: System.getProperty("user.home"),
            if (noSystemd) RcAgentManager.Mode.Foreground else RcAgentManager.Mode.Systemd, dryRun,
        )
        if (!ok) throw com.github.ajalt.clikt.core.ProgramResult(1)
    }
}

internal class RcAgentRemoveCmd : CliktCommand(name = "remove") {
    override fun help(context: Context) = "stop and delete an RC agent (its conversation history is kept by the agent itself)"
    private val name by argument("name")
    override fun run() {
        requireLinux()
        if (!RcAgentManager().remove(name)) throw com.github.ajalt.clikt.core.ProgramResult(1)
    }
}

/** Host-side `agent status`: the same word the remote-task `agent status <run-id>` uses, told apart by the argument. */
internal fun printRcStatus(): Boolean { requireLinux(); return RcAgentManager().printStatus() }

/** Terminal in/out for the wizard; tests script it. */
interface WizardIo {
    fun say(s: String = "")
    fun ask(prompt: String, default: String): String
}

object ConsoleIo : WizardIo {
    override fun say(s: String) = println(s)
    override fun ask(prompt: String, default: String): String {
        print("$prompt [$default] ")
        System.out.flush()
        return readlnOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: default
    }
}

class RcSetupWizard(
    private val env: RcEnv,
    private val io: WizardIo,
    private val user: String = System.getenv("USER") ?: "user",
    /** Ensures the daemon service runs; null result = fine, otherwise a hint. Replaced in tests. */
    private val ensureDaemon: (dryRun: Boolean) -> String? = { null },
    /** Runs the pairing flow (shows the code). Replaced in tests. */
    private val pair: () -> Unit = {},
) {
    private val mgr = RcAgentManager(env, io::say)

    /** @param agents explicit agent list (non-interactive) or null to ask; [dir] default folder. */
    fun run(agents: List<String>?, dir: String?, yes: Boolean, dryRun: Boolean, skipPair: Boolean = false): Boolean {
        if (!RcAgentManager.isLinux()) { io.say("Linux only for now."); return false }
        if (dryRun) io.say("[dry-run] nothing will be written, started or paired.")
        io.say("== 1/6  Tailscale")
        tailscale().forEach(io::say)

        io.say("== 2/6  Agents")
        val found = RcAgents.detect(env.path)
        val chosen: List<String> = if (agents != null) {
            agents.filter { it in RcAgents.SUPPORTED }.also { bad ->
                (agents - bad.toSet()).forEach { io.say("  unknown agent '$it' (supported: ${RcAgents.SUPPORTED.joinToString()})") }
            }
        } else {
            RcAgents.SUPPORTED.forEach { a ->
                if (found[a] != null) io.say("  [x] $a  (${found[a]})")
                else io.say("  \u001b[2m[ ] $a  — not installed: ${RcAgents.INSTALL_HINT[a]}\u001b[0m")
            }
            val installed = RcAgents.SUPPORTED.filter { found[it] != null }
            if (installed.isEmpty()) { io.say("  No supported agent is installed yet. Install one (hints above) and run `v77-remote setup` again."); return false }
            if (yes) installed else io.ask("Agents to set up (comma separated)", installed.joinToString(",")).split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
        val usable = chosen.filter { a -> (found[a] != null).also { if (!it) io.say("  skipping $a: not installed — ${RcAgents.INSTALL_HINT[a]}") } }
        if (usable.isEmpty()) { io.say("Nothing to set up."); return false }

        io.say("== 3/6  Working folders")
        val home = env.home
        val dirs = usable.associateWith { a -> dir ?: if (yes) home else io.ask("Working folder for $a", home) }

        io.say("== 4/6  Create and start")
        var ok = true
        usable.forEach { a -> if (!mgr.add(a, a, dirs.getValue(a), RcAgentManager.Mode.Systemd, dryRun)) ok = false }

        io.say("== 5/6  Daemon service")
        ensureDaemon(dryRun)?.let(io::say)

        io.say("== 6/6  Start at boot")
        linger().forEach(io::say)

        if (dryRun || skipPair) io.say("[dry-run] would now run: v77-remote pair") else { io.say("Pairing:"); pair() }
        return ok
    }

    fun tailscale(): List<String> {
        // Read-only status. The printed install / `tailscale up` lines are instructions; this never runs them.
        val status = dev.ccpocket.daemon.tailscale.TailscaleStatusService(
            path = { env.path },
            osName = { System.getProperty("os.name") ?: "Linux" },
            // Real runs use the service's own 2.5 s timeout; tests inject their fake exec.
            run = if (env.exec === SystemExec) dev.ccpocket.daemon.tailscale.TailscaleStatusService.DEFAULT_RUN
            else { argv, _ -> val r = env.exec.run(argv); dev.ccpocket.daemon.launch.CmdResult(r.code, r.out) },
        ).probe()
        return dev.ccpocket.daemon.tailscale.TailscaleStatusService.wizardLines(status)
    }

    fun linger(): List<String> {
        val r = env.exec.run(listOf("loginctl", "show-user", user, "-p", "Linger"))
        if (r.ok && r.out.trim() == "Linger=yes") return listOf("  linger is on: your agents start at boot without a login.")
        return listOf(
            "  Without linger your agents only start after you log in. To start them at boot, run this once (needs admin rights, so I do not run it):",
            "      loginctl enable-linger $user",
        )
    }
}

/** Makes sure the daemon's systemd user service exists and runs. Returns a line to print, or null. */
internal fun ensureDaemonService(env: RcEnv, dryRun: Boolean): String? {
    val unit = "v77-remote-daemon"
    if (env.exec.run(listOf("systemctl", "--user", "is-active", unit)).out.trim() == "active") return "  daemon service is running."
    val exists = java.io.File(env.unitDir, "$unit.service").exists()
    if (dryRun) return if (exists) "  [dry-run] would run: systemctl --user enable --now $unit" else "  [dry-run] would run: v77-remote service-install --apply"
    return if (exists) {
        val r = env.exec.run(listOf("systemctl", "--user", "enable", "--now", unit))
        if (r.ok) "  daemon service started." else "  could not start the daemon service: ${r.out.trim()}"
    } else {
        runCatching { ServiceInstallCmd().parse(listOf("--apply")) }.exceptionOrNull()?.let { "  could not install the daemon service: ${it.message}" }
            ?: "  daemon service installed and started."
    }
}

internal class SetupCmd : CliktCommand(name = "setup") {
    override fun help(context: Context) =
        "guided setup: check Tailscale, create always-on RC agents (claude/codex/agy/grok), start the daemon, pair your phone"
    private val agents by option("--agents", help = "comma separated agents to set up, skips the question (e.g. claude,agy)")
    private val dir by option("--dir", help = "working folder for every agent (default: ask, or your home folder with --yes)")
    private val yes by option("--yes", "-y", help = "do not ask anything; use defaults").flag()
    private val dryRun by option("--dry-run", help = "print the units and commands; write, start and pair nothing").flag()

    override fun run() {
        requireLinux()
        val env = RcEnv()
        val ok = RcSetupWizard(
            env, ConsoleIo,
            ensureDaemon = { dry -> ensureDaemonService(env, dry) },
            pair = { PairCmd().parse(emptyList()) },
        ).run(agents?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }, dir, yes, dryRun)
        if (!ok) throw com.github.ajalt.clikt.core.ProgramResult(1)
    }
}
