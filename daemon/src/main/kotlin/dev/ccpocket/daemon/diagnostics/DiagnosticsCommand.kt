package dev.ccpocket.daemon.diagnostics

import com.github.ajalt.clikt.core.CliktCommand

class DiagnosticsCommand : CliktCommand(name = "diagnostics") {
    override fun run() {
        echo("V77 Remote sends no telemetry or crash reports. Diagnostics stay on this machine.")
    }
}
