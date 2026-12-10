package dev.ccpocket.daemon.tailscale

import dev.ccpocket.daemon.launch.CmdResult
import dev.ccpocket.protocol.TAILSCALE_INSTALL_PAGE
import dev.ccpocket.protocol.TAILSCALE_LOGGED_OUT
import dev.ccpocket.protocol.TAILSCALE_LOGIN_COMMAND
import dev.ccpocket.protocol.TAILSCALE_MISSING
import dev.ccpocket.protocol.TAILSCALE_OS_LINUX
import dev.ccpocket.protocol.TAILSCALE_OS_MAC
import dev.ccpocket.protocol.TAILSCALE_OS_WINDOWS
import dev.ccpocket.protocol.TAILSCALE_READY
import dev.ccpocket.protocol.TailscaleStatus
import dev.ccpocket.protocol.tailscaleInstallCommand
import dev.ccpocket.protocol.tailscaleLoginCommand
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Read-only Tailscale probe for the first-run wizard.
 *
 * Runs `tailscale status --json` with a timeout. Never `sudo`, never `tailscale up`, never an install.
 * A missing binary is "not installed". Anything else that is not a signed-in tailnet is "not logged in".
 * Login URLs and account names stay on this machine: the frame only carries state, tailnet name and IP.
 */
class TailscaleStatusService(
    private val path: () -> String = { System.getenv("PATH") ?: "" },
    private val osName: () -> String = { System.getProperty("os.name") ?: "Linux" },
    private val run: (List<String>, Long) -> CmdResult? = DEFAULT_RUN,
    private val timeoutMs: Long = STATUS_TIMEOUT_MS,
) {
    fun probe(): TailscaleStatus {
        val os = osFamily(osName())
        val bin = findTailscale(path(), os) ?: return TailscaleStatus(TAILSCALE_MISSING, os = os)
        val argv = listOf(bin, "status", "--json")
        val result = run(argv, timeoutMs) ?: return TailscaleStatus(TAILSCALE_LOGGED_OUT, os = os)
        if (result.code == 127) return TailscaleStatus(TAILSCALE_MISSING, os = os)
        if (result.code != 0) return TailscaleStatus(TAILSCALE_LOGGED_OUT, os = os)
        val reading = readTailscaleStatus(result.out)
        return TailscaleStatus(reading.state, reading.tailnet, reading.ip, os)
    }

    companion object {
        const val STATUS_TIMEOUT_MS = 2_500L
        val DEFAULT_RUN: (List<String>, Long) -> CmdResult? = { argv, ms -> runStatusCommand(argv, ms) }

        /** Lines for `v77-remote setup`. Instructions only: the wizard does not run them. */
        fun wizardLines(status: TailscaleStatus): List<String> = when (status.state) {
            TAILSCALE_READY -> listOf(
                "  tailscale: logged in, ${status.tailnet ?: "tailnet"}${status.ip?.let { ", $it" } ?: ""}",
            )
            TAILSCALE_LOGGED_OUT -> listOf(
                "  tailscale is installed but not logged in. Run:  ${tailscaleLoginCommand(status.os)}",
                *(if (status.os == TAILSCALE_OS_LINUX) arrayOf("      (once: sudo tailscale set --operator=\$USER lets you skip sudo next time)") else emptyArray()),
            )
            else -> listOf(
                "  tailscale is not installed. It is optional, but gives a private path to this computer from your phone: $TAILSCALE_INSTALL_PAGE",
                "      ${tailscaleInstallCommand(status.os)}",
            )
        }
    }
}

internal data class TailscaleReading(val state: String, val tailnet: String?, val ip: String?)

internal fun osFamily(osName: String): String = when {
    osName.contains("win", ignoreCase = true) -> TAILSCALE_OS_WINDOWS
    osName.contains("mac", ignoreCase = true) || osName.contains("darwin", ignoreCase = true) -> TAILSCALE_OS_MAC
    else -> TAILSCALE_OS_LINUX
}

/** `tailscale` (or `tailscale.exe`) on PATH. Never a shell lookup. */
internal fun findTailscale(path: String, os: String): String? {
    val windows = os == TAILSCALE_OS_WINDOWS
    val sep = if (windows) ';' else ':'
    val names = if (windows) listOf("tailscale.exe", "tailscale") else listOf("tailscale")
    return path.split(sep).asSequence()
        .map { it.trim() }
        // a relative PATH entry (`.`, `bin`) would run whatever sits in the daemon's current folder (audit L1)
        .filter { it.isNotEmpty() && File(it).isAbsolute }
        .flatMap { dir -> names.asSequence().map { File(dir, it) } }
        .firstOrNull { file ->
            file.isFile && file.canExecute() && (file.name == "tailscale" || file.name == "tailscale.exe")
        }
        ?.path
}

/**
 * Parse `tailscale status --json`. A missing or unreadable payload is "not logged in" (the binary was
 * found, or the caller would not be here). Auth URLs and login names are ignored on purpose.
 */
internal fun readTailscaleStatus(json: String): TailscaleReading {
    val root = runCatching { STATUS_JSON.parseToJsonElement(json) as? JsonObject }.getOrNull()
        ?: return TailscaleReading(TAILSCALE_LOGGED_OUT, null, null)
    val backend = (root["BackendState"] as? JsonPrimitive)?.contentOrNull
    val ips = ipsOf(root["TailscaleIPs"]) + ipsOf((root["Self"] as? JsonObject)?.get("TailscaleIPs"))
    val ip = ips.firstOrNull(::isTailscaleIpv4) ?: ips.firstOrNull(::isTailscaleIpv6)
    if (backend != "Running" || ip == null) return TailscaleReading(TAILSCALE_LOGGED_OUT, null, null)
    val tailnetObj = root["CurrentTailnet"] as? JsonObject
    val self = root["Self"] as? JsonObject
    val tailnet = cleanTailnet((tailnetObj?.get("Name") as? JsonPrimitive)?.contentOrNull)
        ?: cleanTailnet((tailnetObj?.get("MagicDNSSuffix") as? JsonPrimitive)?.contentOrNull)
        ?: tailnetFromDns((self?.get("DNSName") as? JsonPrimitive)?.contentOrNull)
    return TailscaleReading(TAILSCALE_READY, tailnet, ip)
}

internal fun isTailscaleIpv4(s: String): Boolean {
    val parts = s.split('.')
    if (parts.size != 4 || parts.any { it.length !in 1..3 || (it.length > 1 && it.startsWith('0')) }) return false
    val nums = parts.map { it.toIntOrNull() ?: return false }
    if (nums.any { it !in 0..255 }) return false
    return nums[0] == 100 && nums[1] in 64..127
}

internal fun isTailscaleIpv6(s: String): Boolean {
    val t = s.lowercase()
    if (!t.startsWith("fd7a:") || t.length !in 6..45) return false
    return t.all { it in '0'..'9' || it in 'a'..'f' || it == ':' }
}

private fun ipsOf(el: kotlinx.serialization.json.JsonElement?): List<String> =
    (el as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        ?: emptyList()

private fun cleanTailnet(raw: String?): String? {
    val s = raw?.trim()?.trimEnd('.') ?: return null
    if (s.length !in 3..80 || !s.contains('.')) return null
    if (!s.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return null
    return s
}

private fun tailnetFromDns(dns: String?): String? {
    val s = dns?.trim()?.trimEnd('.') ?: return null
    val parts = s.split('.')
    if (parts.size < 3) return null
    return cleanTailnet(parts.drop(1).joinToString("."))
}

private val STATUS_JSON = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * The only command this probe is allowed to start. A timeout is exit 124 and the child is destroyed.
 * Stdin is closed. Output is capped so a huge peer list cannot sit in memory unbounded.
 */
internal fun runStatusCommand(argv: List<String>, timeoutMs: Long): CmdResult? = runCatching {
    check(argv.size == 3 && argv[1] == "status" && argv[2] == "--json") { "tailscale probe is status --json only" }
    check(argv.none { it == "up" || it == "login" || it.equals("sudo", ignoreCase = true) })
    val process = ProcessBuilder(argv).redirectErrorStream(true).start()
    process.outputStream.close()
    val reader = java.util.concurrent.CompletableFuture.supplyAsync {
        runCatching { dev.ccpocket.daemon.util.readBounded(process.inputStream, MAX_STATUS_CHARS) }.getOrDefault("")
    }
    if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
        process.destroyForcibly()
        return@runCatching CmdResult(124, "")
    }
    val out = runCatching { reader.get(500, TimeUnit.MILLISECONDS) }.getOrDefault("")
    CmdResult(process.exitValue(), out.take(MAX_STATUS_CHARS))
}.getOrNull()

private const val MAX_STATUS_CHARS = 2_000_000
