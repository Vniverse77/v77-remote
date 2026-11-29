package dev.ccpocket.daemon.diagnostics

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option

class DiagnosticsCommand : CliktCommand(name = "diagnostics") {
    private val dsh by option(
        "--dsh",
        help = "Print a redacted DeepSeek Harness profile/plugin summary (package names and versions only — no " +
            "settings, keys or paths) to paste into a support thread",
    ).flag()
    override fun run() {
        if (dsh) {
            val exe = runCatching { dev.ccpocket.daemon.dsh.DshLauncher.resolveExecutable() }.getOrNull()
            echo(
                dev.ccpocket.daemon.dsh.DshProfiles.report(
                    home = dev.ccpocket.daemon.dsh.DshPaths.dshHome(),
                    dshVersion = exe?.let(dev.ccpocket.daemon.dsh.DshProfiles::dshVersion),
                    homeOverridden = !System.getenv("DSH_HOME").isNullOrBlank(),
                ).trimEnd(),
            )
            return
        }
        echo("V77 Remote sends no telemetry or crash reports. Diagnostics stay on this machine.")
    }
}
