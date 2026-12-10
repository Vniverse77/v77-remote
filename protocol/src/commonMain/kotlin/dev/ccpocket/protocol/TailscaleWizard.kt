package dev.ccpocket.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ── Tailscale step in the first-run wizard (V77 Remote 0.4 phase 3D) ──────────────────────────────
//
// The daemon reports whether Tailscale is installed and signed in. The app never installs or logs in:
// it only shows the command. Gated by [DaemonInfo.supportsTailscaleWizard] (absent on an older daemon).
// The probe is read-only (`tailscale status --json`), timed, and never `sudo` / `tailscale up`.

/** Not on PATH. The app shows an install command for [TailscaleStatus.os]. */
const val TAILSCALE_MISSING = "missing"

/** Binary found, but not signed in / not running. The app shows `tailscale up` and does not run it. */
const val TAILSCALE_LOGGED_OUT = "logged_out"

/** Signed in. [TailscaleStatus.tailnet] and [TailscaleStatus.ip] are set when the probe could read them. */
const val TAILSCALE_READY = "ready"

const val TAILSCALE_OS_LINUX = "linux"
const val TAILSCALE_OS_MAC = "mac"
const val TAILSCALE_OS_WINDOWS = "windows"

/** Public install page. Desktop draws this as a QR; the app never fetches it. */
const val TAILSCALE_INSTALL_PAGE = "https://tailscale.com/download"

/** Shown, never executed by the app or the daemon. */
const val TAILSCALE_LOGIN_COMMAND = "tailscale up"

/** Linux needs root for `tailscale up` unless an operator is set; shown, never executed. */
fun tailscaleLoginCommand(os: String): String =
    if (os == TAILSCALE_OS_LINUX) "sudo $TAILSCALE_LOGIN_COMMAND" else TAILSCALE_LOGIN_COMMAND

/** Install command for the computer's OS family. Shown to the operator; never executed here. */
fun tailscaleInstallCommand(os: String): String = when (os) {
    TAILSCALE_OS_MAC -> "brew install --cask tailscale"
    TAILSCALE_OS_WINDOWS -> "winget install --id Tailscale.Tailscale -e"
    else -> "curl -fsSL https://tailscale.com/install.sh | sh"
}

/** phone -> daemon: read-only Tailscale probe. Reply: one [TailscaleStatus]. Owner only. */
@Serializable
@SerialName("pocket/tailscale.statusGet")
data object TailscaleStatusGet : ToDaemon

/**
 * daemon -> phone: reply to [TailscaleStatusGet].
 * [state] is [TAILSCALE_MISSING], [TAILSCALE_LOGGED_OUT] or [TAILSCALE_READY].
 * [os] is [TAILSCALE_OS_LINUX], [TAILSCALE_OS_MAC] or [TAILSCALE_OS_WINDOWS].
 * No login URL, account name or e-mail: those can be secrets, and the wizard does not need them.
 */
@Serializable
@SerialName("pocket/tailscale.status")
data class TailscaleStatus(
    val state: String = TAILSCALE_MISSING,
    val tailnet: String? = null,
    val ip: String? = null,
    val os: String = TAILSCALE_OS_LINUX,
) : ToPhone
