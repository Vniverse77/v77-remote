package dev.ccpocket.daemon

import dev.ccpocket.protocol.RelayEndpoint
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.int
import dev.ccpocket.daemon.agent.AgentBackendFactory
import dev.ccpocket.daemon.claude.ClaudeBackend
import dev.ccpocket.daemon.claude.ClaudeLauncher
import dev.ccpocket.daemon.codex.CodexBackend
import dev.ccpocket.daemon.codex.CodexLauncher
import dev.ccpocket.daemon.LoopbackCli.withToken
import dev.ccpocket.daemon.identity.Identity
import dev.ccpocket.protocol.AccessTier
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.daemon.relay.LoopbackBridge
import dev.ccpocket.daemon.relay.LoopbackHeadlessCred
import dev.ccpocket.daemon.relay.LoopbackHeadlessReq
import dev.ccpocket.daemon.relay.LoopbackPair
import dev.ccpocket.daemon.relay.LoopbackStatus
import dev.ccpocket.daemon.relay.PairLoopback
import dev.ccpocket.daemon.relay.RelayClient
import dev.ccpocket.daemon.server.DEFAULT_WEB_PORT
import dev.ccpocket.daemon.server.DaemonServer
import dev.ccpocket.daemon.server.LanE2E
import dev.ccpocket.daemon.server.WebUiAssets
import dev.ccpocket.daemon.server.WebUiServer
import dev.ccpocket.daemon.service.ServiceInstaller
import dev.ccpocket.daemon.util.QrTerminal
import dev.ccpocket.protocol.PocketJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * `--relay` default: NOT a hosted relay. "tailnet" means "serve the broker inside this daemon, on this computer's
 * Tailscale address only" (see docs/v77/tailnet-direct.md). An explicit `--relay URL` must also be a tailnet host.
 */
const val DEFAULT_RELAY = "tailnet"

/** Default port of the embedded tailnet broker (pairing + E2E data plane); the direct listener keeps 8765. */
const val DEFAULT_RELAY_PORT = 8766

/** Pick the most likely LAN IPv4 address: a physical, non-virtual site-local (RFC1918) address. */
fun lanIp(): String? {
    // Virtual / overlay / tunnel NICs look like ordinary interfaces to the JVM. On Linux/macOS the
    // hint is in the device name (zt*, utun*, docker0, veth*); on Windows the JVM hands out synthetic
    // names (eth7, net3) and the only hint is the friendly displayName — so we check both.
    val virtualHints = listOf("zt", "tun", "tap", "docker", "veth", "br-", "gif", "stf", "anpi",
        "awdl", "bridge", "llw", "utun", "vmnet", "vmware", "vbox", "virtualbox",
        "zerotier", "tailscale", "wireguard", "hyper-v", "loopback")
    fun looksVirtual(ni: NetworkInterface): Boolean {
        val name = ni.name.lowercase()
        val display = (ni.displayName ?: "").lowercase()
        return virtualHints.any { name.startsWith(it) || display.contains(it) }
    }
    return NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .sortedBy { if (looksVirtual(it)) 1 else 0 } // de-prioritize overlay/tunnel NICs
        .flatMap { it.interfaceAddresses.asSequence() }
        .mapNotNull { it.address as? Inet4Address }
        .filter { it.isSiteLocalAddress } // RFC1918 only: 10/8, 172.16/12, 192.168/16
        .map { it.hostAddress }
        .firstOrNull()
}

/** The host's display name — `V77_REMOTE_NAME` when set, else the OS computer name — advertised in [dev.ccpocket.protocol.DaemonInfo] so a paired client can
 *  show it as the binding's default name (issue #62). COMPUTERNAME on Windows; the resolved local host
 *  name elsewhere; HOSTNAME as a last resort. The domain suffix (.local / FQDN) is stripped for a clean
 *  short name, and "localhost" is treated as no-name (fall through to the account-id fallback). */
fun daemonHostName(): String? {
    // V77_REMOTE_NAME: an owner-chosen display name (e.g. "Thanos") advertised instead of the OS host name
    System.getenv("V77_REMOTE_NAME")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(48) }
    val raw = System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
        ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
    return raw?.substringBefore('.')?.takeIf { it.isNotBlank() && !it.equals("localhost", ignoreCase = true) }
}

/**
 * Startup gate for `run` (issue #130): each agent CLI is optional on its own — a codex-only machine must
 * boot with claude missing (and vice versa) — but with NEITHER resolvable the daemon has nothing to drive,
 * so refuse to start with an actionable message. Null = at least one agent found, start normally.
 */
internal fun missingAgentsMessage(claudeExe: java.nio.file.Path?, codexExe: java.nio.file.Path?, agyExe: java.nio.file.Path? = null): String? =
    if (claudeExe == null && codexExe == null && agyExe == null) {
        "none of claude, codex, or agy was found — install a supported agent CLI, " +
            "or point the daemon at one with --claude-bin / --codex-bin / --agy-bin."
    } else {
        null
    }

private class Root : CliktCommand(name = "v77-remote") {
    // `--version` is where everyone reaches first when asked "which build are you on?" (issue #200);
    // `version` below answers the same question with the install layout and the upgrade command.
    init {
        versionOption(dev.ccpocket.daemon.update.UpdateState.current, names = setOf("--version", "-V"))
    }

    override fun run() {
        runCatching { CliAliases.ensureForManagedInstall() }.onFailure {
            // An optional CLI alias must never prevent the existing daemon from starting.
            System.err.println("v77-remote alias: ${it.message}")
        }
    }
}

/**
 * `v77-remote version` — what's running, how it was installed, and the one command that updates
 * it (issue #200). Deliberately offline and daemon-independent: `status` needs the loopback port (and
 * exits 1 when the daemon is down), `update` needs GitHub — but "which version am I on?" must answer
 * on a plane, with the service stopped. `--check` opts into the network round-trip.
 */
private class VersionCmd : CliktCommand(name = "version") {
    private val check by option("--check", help = "also ask GitHub whether a newer release exists").flag()

    override fun run() {
        val exe = dev.ccpocket.daemon.update.UpdateService.selfExe()
        val kind = dev.ccpocket.daemon.update.UpdateService.installKind(exe)
        echo("v77-remote ${dev.ccpocket.daemon.update.UpdateState.current} (v77-remote-daemon)")
        echo("  install:  ${installLabel(kind)}")
        exe?.let { echo("  path:     $it") }
        echo("  update:   ${dev.ccpocket.daemon.update.UpdateService.updateCommand(kind)}")
        if (!check) return
        val latest = dev.ccpocket.daemon.update.UpdateService.latestRelease()
        if (latest == null) {
            echo("  latest:   (could not reach GitHub releases — check network/proxy)")
            return
        }
        val current = dev.ccpocket.daemon.update.UpdateState.current
        echo(
            if (dev.ccpocket.daemon.update.UpdateService.isNewer(latest.version, current)) {
                "  latest:   ${latest.version} — update available"
            } else {
                "  latest:   ${latest.version} — up to date"
            },
        )
    }
}

private fun installLabel(kind: dev.ccpocket.daemon.update.UpdateService.InstallKind): String = when (kind) {
    dev.ccpocket.daemon.update.UpdateService.InstallKind.MANAGED -> "V77 Remote installer (self-update disabled; update manually)"
    dev.ccpocket.daemon.update.UpdateService.InstallKind.HOMEBREW -> "Homebrew cask"
    dev.ccpocket.daemon.update.UpdateService.InstallKind.SCOOP -> "Scoop"
    dev.ccpocket.daemon.update.UpdateService.InstallKind.UNKNOWN -> "unrecognized (dev build or manual copy)"
}

/** [exit] ends the process when another daemon already runs — injectable only so a test can watch a
 *  rejected second start without losing its JVM (see SecondInstanceNoSideEffectsTest). */
internal class RunCmd(
    private val exit: (Int) -> Nothing = { kotlin.system.exitProcess(it) },
) : CliktCommand(name = "run") {
    private val port by option().int().default(8765)
    private val claudeBin by option("--claude-bin", help = "claude executable (default: auto-detect the installed Claude Code)")
    private val codexBin by option("--codex-bin", help = "codex executable (default: auto-detect the installed Codex CLI)")
    private val agyBin by option("--agy-bin", help = "agy executable (default: auto-detect the installed Google Antigravity CLI)")
    private val relayOpt by option("--relay", help = "broker base URL. Default `tailnet`: the daemon serves its own broker on its Tailscale address. A custom URL must be a Tailscale host (100.x.y.z or *.ts.net)").default(DEFAULT_RELAY)
    private val relayPort by option("--relay-port", help = "port of the embedded tailnet broker (bound to the Tailscale IP only)").int().default(DEFAULT_RELAY_PORT)
    // Removed options, kept hidden so an old command line gets an explanation instead of clikt's
    // "no such option": --local (the unencrypted LAN server) refuses to start; --host only ever applied
    // to it, so a launch script still carrying it just gets a warning.
    private val removedLocal by option("--local", hidden = true).flag()
    private val removedHost by option("--host", hidden = true)
    // No clikt default on purpose: null = "not given", so the persisted `config --direct-connect` applies;
    // any value typed here (even 127.0.0.1) overrides it. See DirectConnect.resolveBind.
    private val directBindFlag by option(
        "--direct-bind",
        help = "relay mode: also listen for E2E direct connections on this interface (paired devices skip the relay). " +
            "Default: the `v77-remote config --direct-connect` setting (local = 127.0.0.1, same-machine apps only). " +
            "Values: tailscale (default; this computer's Tailscale IP), a 100.x.y.z / *.ts.net address, local (127.0.0.1) or none. 0.0.0.0 is refused; overrides the setting",
    )
    private val lanDirect by option(
        "--lan-direct", envvar = "V77_REMOTE_LAN_DIRECT",
        help = "also listen on this computer's private LAN address (10/8, 172.16/12, 192.168/16; never 0.0.0.0) so paired devices at home " +
            "prefer it over Tailscale. Same Noise gate: only paired devices get through. Off by default",
    ).flag()
    private val bindOpt by option("--bind", envvar = "V77_REMOTE_BIND",
        help = "container/NAT setups: address the broker and direct listener bind to (e.g. 0.0.0.0 inside Docker). Requires --advertise-host. Default: the Tailscale IP")
    private val advertiseHostOpt by option("--advertise-host", envvar = "V77_REMOTE_ADVERTISE_HOST",
        help = "container/NAT setups: the Tailscale IP or *.ts.net name the phone should dial when this process cannot see a tailscale interface")
    private val pairPort by option("--pair-port", help = "loopback port for the `pair` command").int().default(8799)
    private val webPort by option(
        "--web-port",
        envvar = "V77_REMOTE_WEB_PORT",
        help = "port for the bundled browser web UI (default $DEFAULT_WEB_PORT; 0 disables)",
    ).int().default(DEFAULT_WEB_PORT)
    private val forceWebBind by option(
        "--force-web-bind",
        envvar = "V77_REMOTE_FORCE_WEB_BIND",
        help = "serve the browser web UI on a non-Tailscale address (0.0.0.0, LAN, public). Refused by default: the UI is plain HTTP and holds the device key",
    ).flag()
    private val takeover by option("--takeover", help = "if another V77 Remote daemon is already running, stop it and run this one instead (default: exit and leave it running)").flag()
    private val autoUpdate by option(
        "--auto-update",
        help = "force automatic daemon updates on — already the default for installer-managed macOS/Linux " +
            "installs (Homebrew/Scoop/dev builds and Windows always just get a notification). " +
            "Opt out with `v77-remote config --auto-update off`",
    ).flag()

    override fun run() {
        // Before the single-instance check, so a refused `--local` never probes or takes over a running daemon.
        if (webPort !in 0..65535) throw com.github.ajalt.clikt.core.CliktError("--web-port must be between 0 and 65535")
        if (removedLocal) throw com.github.ajalt.clikt.core.CliktError(
            "`run --local` (unencrypted LAN mode) has been removed: it had no pairing, no authentication and no encryption.\n" +
                "Use `v77-remote run` (relay mode) and pair with `v77-remote pair`. Paired devices on the same network still connect " +
                "directly, end-to-end encrypted — the direct listener binds to your Tailscale address only (`v77-remote config --direct-connect tailscale`).",
        )
        if (removedHost != null) {
            echo("note: --host only applied to the removed --local mode and is ignored; use --direct-bind for the E2E direct listener", err = true)
        }
        // A daemon is a singleton (owns the pair port + one relay identity). If another instance is
        // already up — the cask's KeepAlive LaunchAgent, or a stray dev run — exit cleanly (or --takeover
        // to replace it) BEFORE doing anything else (audit H1). Everything below touches state the running
        // daemon owns: it empties the voice-memo scratch, fires due schedules (whose agents a refused
        // instance would orphan), dials peer inboxes, writes identity/claude-home, binds the direct port.
        // A refused start must leave no trace — launchd replays it every ThrottleInterval.
        val tookOver = SingleInstance.ensureSolo(pairPort, takeover, exit) { echo(it) }
        val prefs = DaemonPrefs.load()
        dev.ccpocket.daemon.diagnostics.DaemonDiagnostics.start(dev.ccpocket.daemon.update.UpdateState.current)
        // Both agent CLIs are optional individually (issue #130): probe each for the banner, but resolve
        // lazily per session so a missing one never blocks startup — codex-only machines used to crash-loop
        // under launchd because claude was a hard dependency. An open on a missing backend fails with a
        // clear PocketError instead. Only BOTH missing refuses to start (nothing this daemon could drive).
        val exe = runCatching { ClaudeLauncher.resolveExecutable(claudeBin) }.getOrNull()
        val codexExe = runCatching { CodexLauncher.resolveExecutable(codexBin) }.getOrNull()
        val agyExe = runCatching { dev.ccpocket.daemon.agy.AgyLauncher.resolveExecutable(agyBin) }.getOrNull()
        if (agyExe == null) echo("agy (Google Antigravity CLI) not found: the Antigravity agent will be unavailable. Install it and run `agy` once to log in.")
        missingAgentsMessage(exe, codexExe, agyExe)?.let { throw com.github.ajalt.clikt.core.CliktError(it) }
        // credential isolation (issue #69, opt-in via `config --isolated-claude-auth on` or the env
        // toggle): the daemon's claude gets its own CLAUDE_CONFIG_DIR — its OAuth token refreshes can't
        // log out a terminal claude sharing the machine. History/settings stay shared (symlinks).
        val wantIsolation = prefs.isolatedClaudeAuth || System.getenv("V77_REMOTE_ISOLATED_CLAUDE_AUTH") == "1"
        val claudeHome = if (wantIsolation) dev.ccpocket.daemon.claude.ClaudeHome.prepare() else null
        if (wantIsolation && claudeHome == null) {
            echo("⚠ claude credential isolation requested but claude-home setup failed — running WITHOUT isolation (see daemon log)")
        }
        // API presets (issue #113): ONE store shared by the service (CRUD/activate over the wire) and
        // every claude backend (per-launch env injection) — two instances would let them diverge
        val presetStore = dev.ccpocket.daemon.presets.PresetStore.load()
        // Codex model catalog: ONE instance for the router (FetchModels) and every Codex backend, so a session
        // normalises its effort/tier against the catalog confirmed for its own workdir — a per-backend instance
        // would never see a confirmed read and would either strip settings on stale data or know nothing.
        val codexModels = dev.ccpocket.daemon.codex.CodexModelService(codexBin = codexBin)
        val core = DaemonCore(
            mapOf(
                AgentKind.CLAUDE to AgentBackendFactory { ClaudeBackend(claudeBin, claudeHome, presetStore::activeEnv) }, // resolves the binary lazily on first launch
                AgentKind.CODEX to AgentBackendFactory { CodexBackend(codexBin, codexModels) }, // resolves the binary lazily on first launch
                AgentKind.AGY to AgentBackendFactory { dev.ccpocket.daemon.agy.AgyBackend(agyBin) }, // human-only; resolves the binary lazily
            ),
            prefs = prefs,
            claudeConfigDir = claudeHome,
            claudeBin = claudeBin,
            codexBin = codexBin, // #348: the allowance reader must resolve the same codex the backend does
            codexModels = codexModels,
            voiceMemoWorkRoot = dev.ccpocket.daemon.memo.MemoWorkDir.defaultRoot(),
            presetStore = presetStore,
            agyModels = dev.ccpocket.daemon.agy.AgyModelService(agyBin),
        )
        if (claudeHome != null) {
            echo("claude credential isolation: ON — daemon login store: $claudeHome")
            echo("(the daemon signs in separately: if sessions report auth errors, sign in from the app's Settings → Account)")
        }
        val identity = Identity.loadOrCreate()
        // Tailscale-only transport: find our tailnet address (waits for tailscaled at boot), then serve the
        // broker on it — never 0.0.0.0, never a hosted relay.
        val adv = ContainerNet.resolve(bindOpt, advertiseHostOpt)?.also { echo("container mode: bind=${it.bind} advertise=${it.advertise}") }
        val tailIp: String? = dev.ccpocket.daemon.net.TailscaleNet.awaitIpv4(timeoutMs = if (relayOpt == DEFAULT_RELAY && adv == null) 60_000 else 0)
        // Embedded broker: phones learn [relay] (the tailnet host). This process may dial loopback
        // instead — a bridge container cannot hairpin to the host's tailnet address. A custom --relay
        // is someone else's broker; dial and advertise stay that URL.
        val embeddedRelay: ContainerNet.EmbeddedRelayUrls? = if (relayOpt == DEFAULT_RELAY) {
            val ip = tailIp ?: adv?.advertise ?: throw com.github.ajalt.clikt.core.CliktError(dev.ccpocket.daemon.net.TailscaleNet.NOT_RUNNING)
            val dbFile = java.io.File(Identity.defaultPath().parentFile, "relay.db").also { it.parentFile?.mkdirs() }
            val store = dev.ccpocket.relay.store.SqliteRelayStore(dev.ccpocket.relay.store.Db.open(dbFile.path))
            runCatching { dev.ccpocket.relay.RelayServer(adv?.bind ?: ip, relayPort, store, corsHosts = setOfNotNull(ip, adv?.advertise)).start() }.getOrElse {
                throw com.github.ajalt.clikt.core.CliktError("could not start the tailnet broker on $ip:$relayPort (${it.message}) — port in use? use --relay-port")
            }
            ContainerNet.embeddedRelayUrls(adv, ip, relayPort).also { urls ->
                if (urls.dial != urls.advertise) echo("embedded broker dial ${urls.dial} (advertised to clients: ${urls.advertise})")
            }
        } else {
            RelayEndpoint.tailnetRefusal(relayOpt)?.let { throw com.github.ajalt.clikt.core.CliktError(it) }
            null
        }
        val relay: String = embeddedRelay?.advertise ?: relayOpt
        val relayDial: String = embeddedRelay?.dial ?: relay
        // Where the direct listener binds: `--direct-bind` if given, else `config --direct-connect`
        // (local / lan / off), else 127.0.0.1. Read once here — a changed setting needs a restart.
        val direct = DirectConnect.resolveBind(directBindFlag, prefs.directConnect)
        val directBind = when (direct.bind) {
            DirectConnect.TAILSCALE_BIND -> adv?.bind ?: tailIp ?: dev.ccpocket.daemon.net.TailscaleNet.findIpv4()
                ?: throw com.github.ajalt.clikt.core.CliktError(dev.ccpocket.daemon.net.TailscaleNet.NOT_RUNNING)
            "0.0.0.0", "::", "" -> if (adv != null && direct.bind == "0.0.0.0") direct.bind else throw com.github.ajalt.clikt.core.CliktError(
                "refusing to listen on all interfaces: V77 Remote binds only to the Tailscale address. Use --direct-bind tailscale (default), local, or none.")
            DirectConnect.NONE, "127.0.0.1", "localhost", "::1" -> direct.bind
            else -> direct.bind.also { b ->
                RelayEndpoint.tailnetRefusal(b)?.let { throw com.github.ajalt.clikt.core.CliktError("--direct-bind: $it") }
            }
        }
        // What DaemonInfo advertises after each handshake: where paired devices can reach us without
        // the relay. Bind-specific IP → advertise it; 0.0.0.0 → advertise the current LAN IP (recomputed
        // per handshake, so a DHCP move heals itself); none/no usable interface → null (devices clear
        // any stored address and stay on the relay).
        val directUrl: () -> String? = {
            adv?.takeIf { directBind != DirectConnect.NONE }?.let { "ws://${it.advertise}:$port/v1/ws" }
                ?: DirectConnect.advertisedUrl(directBind, port, ::lanIp)
        }
        var directListening = false // set once the bind below succeeds; reported by `v77-remote status`
        // the OS computer name — advertised in DaemonInfo so a paired client shows "Pandas-MacBook-Pro"
        // as the default binding name instead of a truncated account-id hash (issue #62). A provider
        // like [directUrl], resolved lazily at the first handshake: getLocalHost() can stall seconds
        // behind fake-IP/TUN DNS setups, which must not delay startup. A user-set nickname still wins
        // client-side.
        val hostNameLazy = lazy { daemonHostName() }
        val hostName: () -> String? = { hostNameLazy.value }
        // third-party gateway detection (issue #139): advertised in DaemonInfo per handshake so the
        // client's model picker surfaces gateway model presets first. Re-evaluated each time (cheap
        // file/env reads) — an activated preset shows up on the device's next connect.
        val gatewayUrl: () -> String? = {
            runCatching {
                dev.ccpocket.daemon.claude.GatewayDetector.resolve(
                    presetBaseUrl = presetStore.activeEnv()?.get(dev.ccpocket.protocol.PresetEnv.BASE_URL),
                    userConfigDir = claudeHome,
                )
            }.getOrNull()
        }
        // Retired 2026-10: the review peer links' key material goes (RetiredPeerLinks); the collaborator
        // credentials are cleared by the credential registry the relay client builds next (BridgeRegistry).
        RetiredPeerLinks.clear(Identity.defaultPath().parentFile)
        val relayClient = RelayClient(
            relay, identity, core, lanUrl = directUrl, hostname = hostName, gatewayBaseUrl = gatewayUrl,
            relayDialBase = relayDial,
        )
        echo("V77 Remote daemon — claude=${exe ?: "(not found)"} — codex=${codexExe ?: "(not found)"} — agy=${agyExe ?: "(not found)"} — relay=$relay")
        echo("account id: ${identity.accountId}")
        echo("(run `v77-remote pair` in another terminal to add a phone)")
        // E2E-gated direct listener beside the relay: paired devices on this machine/LAN connect
        // straight to us (no proxy/relay leg — the fix for flaky-uplink send/receive). It REQUIRES the
        // Noise handshake, so a wide bind stays safe. A bind failure (port taken) degrades to relay-only
        // instead of killing the daemon.
        if (directBind != DirectConnect.NONE) {
            val gate = LanE2E(
                identity, directUrl, hostName, gatewayUrl,
                firstContactPending = relayClient::deviceFirstContactPending,
                restrictedCredential = relayClient::deviceIsRestrictedCredential, // #367
            )
            // after --takeover the old daemon frees its ports from parallel shutdown hooks, so the
            // direct port can lag the pair port the check waited on: retry briefly instead of
            // settling for relay-only for this instance's whole life
            val bindDirect = { DaemonServer(core, directBind, port, gate).start() }
            runCatching { if (tookOver) SingleInstance.retryBind(bind = bindDirect) else bindDirect() }
                .onSuccess {
                    directListening = true
                    echo("direct listener on ws://$directBind:$port/v1/ws (E2E, paired devices only)")
                }
                .onFailure {
                    dev.ccpocket.observability.Diagnostics.report(dev.ccpocket.observability.ErrorPath.STARTUP,
                        dev.ccpocket.observability.Stage.CONNECT, dev.ccpocket.observability.ErrorCode.UNAVAILABLE, it,
                        dev.ccpocket.observability.SafeMetrics(resultQuality = dev.ccpocket.observability.ResultQuality.FALLBACK))
                    echo("direct listener failed to bind $directBind:$port (${it.message}) — relay only") }
        }
        // Route auto-select: an opt-in second listener on ONE specific private LAN address (never 0.0.0.0).
        // The app dials it first when reachable and falls back to the Tailscale address.
        var lanBound: String? = null
        if (lanDirect && directBind != DirectConnect.NONE && adv == null) {
            val ip = lanIp()?.takeIf { dev.ccpocket.daemon.net.HostRoutes.isSiteLocal(it) }
            if (ip == null) {
                echo("lan direct: no private LAN address found — Tailscale/relay only")
            } else {
                val lanGate = LanE2E(
                    identity, directUrl, hostName, gatewayUrl,
                    firstContactPending = relayClient::deviceFirstContactPending,
                    restrictedCredential = relayClient::deviceIsRestrictedCredential,
                )
                runCatching { DaemonServer(core, ip, port, lanGate).start() }
                    .onSuccess { lanBound = ip; echo("lan direct listener on ws://$ip:$port/v1/ws (E2E, paired devices only)") }
                    .onFailure { echo("lan direct listener failed to bind $ip:$port (${it.message}) — Tailscale/relay only") }
            }
        }
        dev.ccpocket.daemon.net.HostRoutes.provider = {
            // LAN is re-read per handshake so a DHCP move heals; the Tailscale address is the bound one
            val lan = if (lanBound != null) lanIp() else null
            val ts = directBind.takeIf { directListening && dev.ccpocket.protocol.net.TailnetHostValidator.isTailnetHost(it) }
            dev.ccpocket.daemon.net.HostRoutes.advertise(lan, ts, port)
        }
        if (webPort == 0) {
            echo("web UI: disabled (--web-port 0)")
        } else {
            val webBind = adv?.bind ?: tailIp ?: dev.ccpocket.daemon.net.TailscaleNet.findIpv4()
            val webHost = adv?.advertise ?: webBind
            val webDir = WebUiAssets.resolveWebDir()
            when {
                webDir == null -> echo("web UI: static files not found in lib/web — disabled")
                webBind == null -> echo("web UI: no Tailscale address — disabled")
                !forceWebBind && !WebUiServer.isSafeWebBind(webBind) ->
                    echo("web UI: refusing to bind $webBind (not a Tailscale or loopback address) — disabled. Pass --force-web-bind (or V77_REMOTE_FORCE_WEB_BIND=1) to override.")
                else -> {
                    WebUiServer.insecureBindWarning(webBind)?.let { echo(it) }
                    val startWeb = { WebUiServer(webBind, webPort, webDir).start() }
                    runCatching { if (tookOver) SingleInstance.retryBind(bind = startWeb) else startWeb() }
                        .onSuccess { echo("web UI on http://$webHost:$webPort (bind=$webBind)") }
                        .onFailure { echo("web UI failed to bind $webBind:$webPort (${it.message}) — continuing without web UI") }
                }
            }
        }
        // Windows: if we're not yet registered as a logon background service, self-install so closing this
        // window no longer takes the daemon offline (issue #16). No-op on macOS/Linux and when already set up.
        ServiceInstaller.selfInstallIfMissingWindows(
            ProcessHandle.current().info().command().orElse(""),
            buildList {
                add("run"); add("--relay"); add(relay)
                claudeBin?.let { add("--claude-bin"); add(it) }
                codexBin?.let { add("--codex-bin"); add(it) }
                },
        )?.let { echo(it) }
        // the single-instance check ran first thing in run(); claim the pair port it probed
        PairLoopback(relayClient, relay, identity.e2ePubB64, pairPort, core, directStatus = {
            dev.ccpocket.daemon.relay.LoopbackDirect(
                mode = DirectConnect.modeOf(directBind), bind = directBind, port = port,
                listening = directListening, url = directUrl(), fromFlag = direct.fromFlag,
            )
        }).start()
        // daily new-version check: log + one phone push per version, and — for installer-managed
        // installs — a hot-swap to the new version. On by default (issue #244); --auto-update / the
        // env toggle / `config --auto-update off` override, see UpdateChecker.resolveAutoApply.
        val auto = dev.ccpocket.daemon.update.UpdateChecker.resolveAutoApply(
            flag = autoUpdate,
            env = System.getenv("V77_REMOTE_AUTO_UPDATE"),
            pref = prefs.autoUpdate,
        )
        dev.ccpocket.daemon.update.UpdateChecker.start(relayClient, auto) {
            runBlocking { core.hasActiveWork() }
        }
        Runtime.getRuntime().addShutdownHook(Thread { runBlocking { core.shutdown() } })
        runBlocking { relayClient.run() }
    }
}

private class TestClientCmd : CliktCommand(name = "test-client") {
    private val relay by option("--relay", help = "relay ws base, e.g. ws://host:9000").required()
    private val daemonPub by option("--daemon-pub", help = "daemon E2E public key from `pair`").required()
    private val ticket by option("--ticket", help = "pairing ticket from `pair`").required()

    override fun run() {
        TestClient.relay(relay, daemonPub, ticket).run()
    }
}

/** The per-OS way to (re)start the background daemon — shown whenever the loopback port is unreachable. */
private fun daemonStartHint(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("win") -> "start it:  schtasks /Run /TN ${ServiceInstaller.WINDOWS_TASK}    (or run it by hand: v77-remote run)"
        os.contains("mac") -> "start it:  launchctl kickstart -k gui/$(id -u)/dev.ccpocket.daemon    (or run it by hand: v77-remote run)"
        else -> "start it:  systemctl --user start v77-remote-daemon    (or run it by hand: v77-remote run)"
    }
}

internal class PairCmd : CliktCommand(name = "pair") {
    private val pairPort by option("--pair-port", help = "loopback port of the running daemon").int().default(8799)

    // ---- headless bridge issuance (issue #91) ----
    private val headless by option("--headless", help = "mint a RESTRICTED bridge credential for an external automation (IM bot, webhook) instead of a phone pairing QR").flag()
    private val name by option("--name", help = "headless only: a unique name for this bridge, e.g. feishu-bot — shown as \"via <name>\" in the app")
    private val workdir by option("--workdir", help = "headless only (repeatable, required): absolute directory the bridge may open sessions under").multiple()
    private val maxSessions by option("--max-sessions", help = "headless only: concurrent live sessions cap (default ${dev.ccpocket.daemon.bridge.BridgeSpec.DEFAULT_MAX_SESSIONS}, max 8)").int()
    private val opensPerMin by option("--open-per-min", help = "headless only: session.open rate cap (default ${dev.ccpocket.daemon.bridge.BridgeSpec.DEFAULT_OPENS_PER_MIN}/min)").int()
    private val promptsPerMin by option("--prompt-per-min", help = "headless only: prompt rate cap (default ${dev.ccpocket.daemon.bridge.BridgeSpec.DEFAULT_PROMPTS_PER_MIN}/min)").int()
    private val out by option("--out", help = "headless only: write the credential JSON to this file (0600) instead of printing it — the ticket is short-lived, so hand the path straight to the adapter")
    private val tier by option(
        "--tier",
        help = "headless only: what this bridge may do WITHOUT asking you. review (default) = every dangerous action prompts your phone; collaborate/autonomous = file edits apply silently, shell still prompts. Never reaches bypassPermissions.",
    ).choice("review", "collaborate", "autonomous").default("review")

    override fun run() = runBlocking {
        val client = HttpClient(CIO)
        try {
            // pairing security phase 0: every loopback route needs the local control token (see LoopbackCli)
            val token = LoopbackCli.token()
            if (headless) {
                if (token == null) { echo("✗ ${LoopbackCli.missingTokenMessage()}"); return@runBlocking }
                pairHeadless(client, token)
                return@runBlocking
            }
            if (token == null) fail(LoopbackCli.missingTokenMessage())
            // The daemon's relay link may legitimately be mid-reconnect (backoff reaches 30s) while the mint
            // window is only 10s — a one-shot pair failed spuriously on a HEALTHY daemon. Ride it out: retry
            // until the link comes back or the window closes, and only then diagnose.
            val deadline = System.currentTimeMillis() + PAIR_RETRY_WINDOW_MS
            var lastBody = ""
            var waiting = false
            while (true) {
                val reply = runCatching {
                    LoopbackCli.reply(client.post("http://127.0.0.1:$pairPort/pair") { withToken(token) })
                }.getOrElse { fail("no daemon on 127.0.0.1:$pairPort — ${daemonStartHint()}") }
                LoopbackCli.refusal(reply)?.let { fail(it) }
                val body = reply.body
                val info = runCatching { PocketJson.decodeFromString<LoopbackPair>(body) }.getOrNull()
                if (info != null) {
                    echo("")
                    echo("  Open V77 Remote on your phone and scan this — or type the code (valid ${info.ttlSec}s):")
                    echo("")
                    val link = "v77remote://pair?relay=${info.relay}&acct=${info.accountId}&dpk=${info.daemonPub}&ticket=${info.ticket}"
                    echo(QrTerminal.render(link))
                    echo("        host:  ${RelayEndpoint.authorityOf(info.relay)}   (Tailscale must be on, on the phone too)")
                    echo("        code:  ${info.code.chunked(3).joinToString(" ")}")
                    echo("        link:  $link")
                    echo("")
                    awaitPairing(info)
                    return@runBlocking
                }
                lastBody = body
                if (System.currentTimeMillis() > deadline) break
                if (!waiting) {
                    waiting = true
                    echo("daemon is up but its relay link is down — waiting for it to reconnect (up to ${PAIR_RETRY_WINDOW_MS / 1000}s)…")
                }
                kotlinx.coroutines.delay(3_000)
            }
            echo("✗ pairing failed — the daemon can't reach the relay ($lastBody)")
            echo("  likely: Tailscale is down on this computer, or the daemon's tailnet broker is not running.")
            echo("  inspect: v77-remote status")
            throw com.github.ajalt.clikt.core.ProgramResult(1)
        } finally {
            client.close()
        }
    }

    /**
     * Pairing security phase 0: stay until THIS pairing has an outcome and show who joined. Success prints
     * the new device's fingerprint for the owner to compare with the phone; an expired code or a refused
     * device exits non-zero. Ctrl-C only stops this wait — the daemon is untouched and the code stays valid
     * until it expires. An older daemon hands out no pairing id: say so instead of guessing.
     */
    private suspend fun awaitPairing(info: LoopbackPair) {
        val pairingId = info.pairingId
        if (pairingId == null) {
            echo("  (the running daemon is older than this CLI, so it can't report which device pairs —")
            echo("   restart the daemon, then check what paired with: v77-remote devices)")
            return
        }
        echo("  Waiting for a device to pair… (Ctrl-C stops waiting; the code stays valid until it expires)")
        val control = dev.ccpocket.daemon.control.LocalControlClient(
            pairPort, daemonStartHintText(),
            routeMissingHint = "the running daemon is older than this CLI and can't report pairing results — restart it",
        )
        // the daemon bounds the pairing itself; this only guards against a reply that never says so
        val deadline = System.currentTimeMillis() + info.ttlSec * 1000L + 60_000L
        while (System.currentTimeMillis() < deadline) {
            val res = control.get(
                "/pairing/$pairingId", dev.ccpocket.daemon.control.LocalPairingRes.serializer(),
                mapOf("waitMs" to dev.ccpocket.daemon.control.MAX_PAIRING_WAIT_MS.toString()),
            )
            when (res.state) {
                "pending" -> continue
                "paired" -> {
                    val id = res.deviceId.orEmpty()
                    echo("")
                    echo("  ✓ Paired: device ${id.take(8)}…")
                    echo("      device fingerprint:    ${res.fingerprint}")
                    res.computerFingerprint?.let { echo("      computer fingerprint:  $it") }
                    echo("    In the app (Settings → Support & about → About; desktop App: Settings → About) check that")
                    echo("    \"This device's fingerprint\" and \"Computer fingerprint\" show these SAME values — all five groups.")
                    echo("    Device value differs: that is not your device — v77-remote devices revoke ${id.take(8)}")
                    echo("    Computer value differs: the app is not talking to this computer — delete it in the app and pair again.")
                    return
                }
                "expired" -> fail("no device paired before the code expired — run `v77-remote pair` again")
                "refused" -> fail("a device redeemed this code but was refused (another pairing or bridge was in progress) — run `v77-remote pair` again")
                else -> fail("the daemon no longer knows this pairing (was it restarted?) — run `v77-remote pair` again; `v77-remote devices` shows what is paired")
            }
        }
        fail("no answer from the daemon about this pairing — check with: v77-remote devices")
    }

    /** Print a `✗` line and exit non-zero — the interactive pair's failures (headless keeps its own style). */
    private fun fail(message: String): Nothing {
        echo("✗ $message")
        throw com.github.ajalt.clikt.core.ProgramResult(1)
    }

    /** Mint a headless bridge credential and hand it to the adapter — written to [out] (0600) or printed. */
    private suspend fun pairHeadless(client: HttpClient, token: String) {
        val n = name?.trim().orEmpty()
        if (n.isEmpty()) { echo("✗ --headless requires --name <bridge-name> (e.g. --name feishu-bot)"); return }
        if (workdir.isEmpty()) {
            echo("✗ --headless requires at least one --workdir <absolute dir> — the ONLY directories this bridge may open sessions in.")
            echo("  (This is the blast-radius limiter: prompts arriving from the IM side can read whatever the agent")
            echo("  can read under these roots in its default mode. Point it at a dedicated, low-sensitivity checkout.)")
            return
        }
        val grantedTier = when (tier) {
            "collaborate" -> AccessTier.COLLABORATE
            "autonomous" -> AccessTier.AUTONOMOUS
            else -> AccessTier.REVIEW
        }
        val req = LoopbackHeadlessReq(n, workdir.toList(), maxSessions, opensPerMin, promptsPerMin, grantedTier)
        val reply = runCatching {
            LoopbackCli.reply(
                client.post("http://127.0.0.1:$pairPort/pair/headless") { withToken(token); setBody(PocketJson.encodeToString(req)) },
            )
        }.getOrElse {
            echo("✗ no daemon on 127.0.0.1:$pairPort — ${daemonStartHint()}")
            return
        }
        LoopbackCli.refusal(reply)?.let { echo("✗ headless pairing failed: $it"); return }
        val body = reply.body
        val cred = runCatching { PocketJson.decodeFromString<LoopbackHeadlessCred>(body) }.getOrNull()
        if (cred == null) {
            echo("✗ headless pairing failed: $body")
            return
        }
        val json = PocketJson.encodeToString(cred)
        val outPath = out?.trim().orEmpty()
        echo("")
        if (outPath.isEmpty()) {
            echo("  Bridge credential for \"${cred.name}\" — single-use, expires in ${cred.ttlSec}s.")
            echo("  Hand this JSON to the bridge adapter NOW (it redeems the ticket on first start, e.g.")
            echo("  save it as bridge-credential.json for examples/feishu-bridge — or re-run with --out to")
            echo("  skip the copy/paste):")
            echo("")
            echo(json)
        } else {
            val f = java.io.File(outPath).absoluteFile
            val written = runCatching {
                f.parentFile?.mkdirs()
                // Create 0600 BEFORE the secret lands: writeText on a fresh file would briefly expose the
                // ticket at the umask default. Pre-creating and chmod-ing an empty file closes that window.
                if (!f.exists()) f.createNewFile()
                runCatching {
                    java.nio.file.Files.setPosixFilePermissions(
                        f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))
                }
                f.writeText(json)
            }.isSuccess
            if (!written) {
                echo("✗ could not write ${f.path} — falling back to stdout. The credential:")
                echo("")
                echo(json)
                echo("")
            } else {
                echo("  ✓ Bridge credential for \"${cred.name}\" written to ${f.path} (0600).")
                echo("    Single-use, expires in ${cred.ttlSec}s — start the adapter NOW; it redeems the")
                echo("    ticket on first start and caches its own device key from there on.")
            }
        }
        echo("")
        echo("  The bridge can ONLY: open sessions under ${cred.workdirs} / send prompts / read its own")
        echo("  sessions' replies. Permission prompts still go to YOUR phone; it cannot approve anything.")
        echo(
            when (grantedTier) {
                AccessTier.REVIEW -> "  Tier: review — every dangerous action (shell, writes) prompts your phone first."
                else -> "  Tier: $tier — file edits under those roots apply WITHOUT prompting you; shell still prompts."
            },
        )
        echo("  Manage it later:  v77-remote bridges   |   v77-remote bridges --revoke ${cred.name}")
    }

    private companion object { const val PAIR_RETRY_WINDOW_MS = 60_000L }
}

/** List / revoke headless bridge credentials (issue #91). */
private class BridgesCmd : CliktCommand(name = "bridges") {
    private val pairPort by option("--pair-port", help = "loopback port of the running daemon").int().default(8799)
    private val revoke by option("--revoke", help = "revoke a bridge by name or deviceId (cuts its live link and deletes its key)")

    override fun run() = runBlocking {
        val client = HttpClient(CIO)
        try {
            val token = LoopbackCli.token()
                ?: run { echo("✗ ${LoopbackCli.missingTokenMessage()}"); return@runBlocking }
            val toRevoke = revoke
            if (toRevoke != null) {
                val reply = runCatching {
                    LoopbackCli.reply(client.post("http://127.0.0.1:$pairPort/bridge/revoke") { withToken(token); setBody("""{"idOrName":"$toRevoke"}""") })
                }.getOrElse { echo("✗ no daemon on 127.0.0.1:$pairPort — ${daemonStartHint()}"); return@runBlocking }
                LoopbackCli.refusal(reply)?.let { echo("✗ revoke failed: $it"); return@runBlocking }
                val body = reply.body
                if ("\"revoked\"" in body) echo("✓ revoked: $body") else echo("✗ revoke failed: $body")
                return@runBlocking
            }
            val reply = runCatching { LoopbackCli.reply(client.get("http://127.0.0.1:$pairPort/bridges") { withToken(token) }) }
                .getOrElse { echo("✗ no daemon on 127.0.0.1:$pairPort — ${daemonStartHint()}"); return@runBlocking }
            LoopbackCli.refusal(reply)?.let { echo("✗ $it"); return@runBlocking }
            val body = reply.body
            val rows = runCatching { PocketJson.decodeFromString<List<LoopbackBridge>>(body) }.getOrNull()
            when {
                rows == null -> echo("✗ unexpected reply: $body")
                rows.isEmpty() -> echo("no bridge credentials — mint one with: v77-remote pair --headless --name <n> --workdir <dir>")
                else -> {
                    echo("")
                    rows.forEach { b ->
                        echo("  ${b.name}")
                        echo("    deviceId:  ${b.deviceId}")
                        echo("    workdirs:  ${b.workdirs.joinToString(", ")}")
                        echo("    limits:    ${b.maxSessions} concurrent · ${b.opensPerMin} opens/min · ${b.promptsPerMin} prompts/min")
                    }
                    echo("")
                    echo("  revoke one:  v77-remote bridges --revoke <name|deviceId>")
                }
            }
        } finally {
            client.close()
        }
    }
}

private class UpdateCmd : CliktCommand(name = "update") {
    private val check by option("--check", help = "only report whether a newer release exists").flag()
    private val pairPort by option(
        "--pair-port",
        help = "loopback port of the running daemon (used for the Windows update handoff)",
    ).int().default(8799)

    override fun run() {
        val current = dev.ccpocket.daemon.update.UpdateService.currentVersion()
        echo("current: $current")
        if (dev.ccpocket.daemon.update.UpdateChecker.SELF_UPDATE_DISABLED) {
            echo("self-update is disabled in V77 Remote: install new builds manually.")
            return
        }
        val latest = dev.ccpocket.daemon.update.UpdateService.latestRelease()
            ?: throw com.github.ajalt.clikt.core.CliktError("could not reach GitHub releases — check network/proxy")
        if (!dev.ccpocket.daemon.update.UpdateService.isNewer(latest.version, current)) {
            echo("already up to date (latest: ${latest.version})")
            return
        }
        echo("newer release available: ${latest.version}")
        if (check) return
        val exe = dev.ccpocket.daemon.update.UpdateService.selfExe()
        val install = dev.ccpocket.daemon.update.UpdateService.managedInstallOf(exe)
            ?: throw com.github.ajalt.clikt.core.CliktError(dev.ccpocket.daemon.update.UpdateService.ownerHint(exe))
        // progress goes to stderr (redrawn in place only on a real terminal); stdout lines stay as before (#381)
        val newLauncher = dev.ccpocket.daemon.update.UpdateService.apply(
            latest, install, dev.ccpocket.daemon.update.TerminalUpdateProgress.forStderr(),
        )
        echo("installed ${latest.version} → ${install.versionsDir.resolve(latest.version)}")
        echo("restarting the background service onto it…")
        if (System.getProperty("os.name").lowercase().contains("win")) {
            // Keep the installed task's --port/--pair-port/--relay/--*-bin (#415) instead of the defaults.
            dev.ccpocket.daemon.update.WindowsServiceArgs.restartKeepingArgs(newLauncher, pairPort)
        } else {
            dev.ccpocket.daemon.update.UpdateService.restartService(newLauncher, pairPort)
        }
        echo("✅ updated to ${latest.version}")
    }
}

private class StatusCmd : CliktCommand(name = "status") {
    private val pairPort by option("--pair-port", help = "loopback port of the running daemon").int().default(8799)

    override fun run() = runBlocking {
        val client = HttpClient(CIO)
        var healthy = true
        val installKind = dev.ccpocket.daemon.update.UpdateService.installKind(dev.ccpocket.daemon.update.UpdateService.selfExe())
        echo("  version:  ${dev.ccpocket.daemon.update.UpdateState.current} (${installLabel(installKind)})")
        echo("  update:   ${dev.ccpocket.daemon.update.UpdateService.updateCommand(installKind)}")
        try {
            // 1. daemon process + relay link (via the loopback /status the running daemon serves; it needs the
            // local control token — sent when this user has one, and a refusal is reported as such)
            val token = LoopbackCli.token()
            val reply = runCatching {
                LoopbackCli.reply(client.get("http://127.0.0.1:$pairPort/status") { token?.let { withToken(it) } })
            }.getOrNull()
            val st = reply?.body?.let { runCatching { PocketJson.decodeFromString<LoopbackStatus>(it) }.getOrNull() }
            val refused = reply?.let { LoopbackCli.refusal(it) }
            if (st == null && refused != null) {
                healthy = false
                echo("  daemon:   ✓ running, but it refused this CLI — $refused")
            } else if (st == null) {
                healthy = false
                echo("  daemon:   ✗ not reachable on 127.0.0.1:$pairPort — ${daemonStartHint()}")
            } else {
                echo("  daemon:   ✓ running (account ${st.accountId.take(8)}…, relay ${st.relay})")
                if (st.attached) {
                    echo("  relay:    ✓ attached${st.lastPongAgeMs?.let { " — liveness ${it / 1000}s ago" } ?: ""}")
                } else {
                    healthy = false
                    echo("  relay:    ✗ link down (reconnecting — backoff reaches 30s; check that Tailscale is running)")
                }
            }
            // 1b. the E2E direct listener: what the daemon runs vs what `config --direct-connect` asks for
            val configuredDirect = runCatching { DaemonPrefs.load().directConnect }.getOrNull()
            DirectConnect.statusLines(st?.direct, configuredDirect, daemonUp = st != null).forEach { echo(it) }
            // 2. background service registered?
            val os = System.getProperty("os.name").lowercase()
            val service = when {
                os.contains("win") -> if (ServiceInstaller.isWindowsTaskInstalled()) "✓ logon Scheduled Task '${ServiceInstaller.WINDOWS_TASK}'" else "✗ no Scheduled Task — v77-remote service-install --apply"
                os.contains("mac") -> {
                    val plist = java.io.File(System.getProperty("user.home"), "Library/LaunchAgents/dev.ccpocket.daemon.plist")
                    if (plist.exists()) "✓ launchd agent (${plist.path})" else "✗ no launchd agent — v77-remote service-install --apply"
                }
                else -> {
                    val unit = java.io.File(System.getProperty("user.home"), ".config/systemd/user/v77-remote-daemon.service")
                    if (unit.exists()) "✓ systemd user unit (${unit.path})" else "✗ no systemd unit — v77-remote service-install --apply"
                }
            }
            echo("  service:  $service")
            // 3. agent CLIs resolvable?
            val claude = runCatching { ClaudeLauncher.resolveExecutable(null) }.getOrNull()
            echo("  claude:   ${claude?.let { "✓ $it" } ?: "✗ not found — install Claude Code first"}")
            if (claude == null) healthy = false
            val codex = runCatching { CodexLauncher.resolveExecutable(null) }.getOrNull()
            echo("  codex:    ${codex?.let { "✓ $it" } ?: "– not found (optional; Codex sessions unavailable)"}")
        } finally {
            client.close()
        }
        if (!healthy) throw com.github.ajalt.clikt.core.ProgramResult(1)
    }
}

/** [prefsFile] / [osName] are injectable only so a test can drive it against a temp file and a fixed OS. */
internal class ConfigCmd(
    private val prefsFile: java.io.File = DaemonPrefs.defaultPath(),
    private val osName: String = System.getProperty("os.name"),
) : CliktCommand(name = "config") {
    private val isolatedClaudeAuth by option(
        "--isolated-claude-auth",
        help = "on|off — give the daemon's claude its own login (separate CLAUDE_CONFIG_DIR; history and " +
            "settings stay shared). Fixes the terminal claude being logged out by token-refresh races " +
            "while the phone drives sessions (issue #69). Takes effect on daemon restart; sign in once " +
            "from the app afterwards (macOS — file-based credentials elsewhere migrate automatically).",
    )

    private val autoUpdate by option(
        "--auto-update",
        help = "on|off — apply new daemon versions automatically (issue #244). ON by default for " +
            "installer-managed installs; turn it off to pick your own upgrade moment. Homebrew/Scoop/dev " +
            "builds and Windows never auto-apply regardless. Takes effect on daemon restart.",
    )

    private val directConnect by option(
        "--direct-connect",
        help = "tailscale|local|off — who can reach the daemon's end-to-end encrypted direct listener (port 8765), " +
            "which lets paired devices connect directly. tailscale (default) = only on this computer's Tailscale " +
            "address (every connection must pass the paired-device handshake); local = only apps on this computer; " +
            "off = everything goes through the embedded broker. `lan` is not supported. `run --direct-bind` overrides it. " +
            "Takes effect on daemon restart.",
        metavar = "tailscale|local|off",
    )

    override fun run() {
        val prefs = DaemonPrefs.load(prefsFile)
        when (isolatedClaudeAuth?.lowercase()) {
            null -> {}
            "on", "true", "1" -> prefs.setIsolatedClaudeAuth(true)
            "off", "false", "0" -> prefs.setIsolatedClaudeAuth(false)
            else -> throw com.github.ajalt.clikt.core.CliktError("--isolated-claude-auth takes on|off")
        }
        when (autoUpdate?.lowercase()) {
            null -> {}
            "on", "true", "1" -> prefs.setAutoUpdate(true)
            "off", "false", "0" -> prefs.setAutoUpdate(false)
            "default", "unset" -> prefs.setAutoUpdate(null)
            else -> throw com.github.ajalt.clikt.core.CliktError("--auto-update takes on|off")
        }
        directConnect?.let { raw ->
            when (raw.trim().lowercase()) {
                "default", "unset" -> prefs.setDirectConnect(null)
                else -> prefs.setDirectConnect(
                    DirectConnectMode.parse(raw)?.takeIf { it != DirectConnectMode.LAN }
                        ?: throw com.github.ajalt.clikt.core.CliktError("--direct-connect takes tailscale|local|off (lan is not supported: V77 Remote never listens on all interfaces)"),
                )
            }
        }
        echo("isolated-claude-auth: ${if (prefs.isolatedClaudeAuth) "on" else "off"}")
        val autoEffective = dev.ccpocket.daemon.update.UpdateChecker.resolveAutoApply(
            flag = false, // the `run` flag isn't in scope here; show what a plain `run` would resolve to
            env = System.getenv("V77_REMOTE_AUTO_UPDATE"),
            pref = prefs.autoUpdate,
        )
        echo("auto-update: ${if (autoEffective) "on" else "off"}${if (prefs.autoUpdate == null) " (default)" else ""}")
        val directMode = prefs.directConnect ?: DirectConnect.DEFAULT
        echo("direct-connect: ${directMode.wire}${if (prefs.directConnect == null) " (default)" else ""}")
        if (directConnect != null) {
            when (directMode) {
                DirectConnectMode.LAN -> DirectConnect.lanNotice().forEach { echo(it) }
                DirectConnectMode.OFF -> echo("direct-connect off: the desktop App on this computer will use the relay too.")
                DirectConnectMode.LOCAL, DirectConnectMode.TAILSCALE -> {}
            }
        }
        if (isolatedClaudeAuth != null || autoUpdate != null || directConnect != null) {
            // The background service has to be RESTARTED (not just started — it is already running), and never
            // replaced by a hand-run `v77-remote run` next to it: that makes two daemons fight over one account.
            echo("restart the daemon for this to take effect:")
            echo("  ${DirectConnect.restartCommand(osName)}")
            if (directConnect != null) echo("  (a daemon started with `run --direct-bind` keeps that value instead)")
        }
    }
}

internal class ServiceInstallCmd : CliktCommand(name = "service-install") {
    private val exec by option("--exec", help = "path to the v77-remote-daemon launcher (default: auto-detect)")
    private val pairPort by option("--pair-port", help = "loopback control port; choose a different port for each OS user").int()
    private val port by option("--port", help = "encrypted direct-listener port; choose a different port for each OS user").int()
    private val relay by option("--relay").default(DEFAULT_RELAY)
    private val claudeBin by option("--claude-bin")
    private val codexBin by option("--codex-bin")
    private val apply by option("--apply", help = "actually write + load the service (default: print only)").flag()

    override fun run() {
        if (pairPort != null && pairPort !in 1..65535) throw com.github.ajalt.clikt.core.CliktError("--pair-port must be between 1 and 65535")
        if (port != null && port !in 1..65535) throw com.github.ajalt.clikt.core.CliktError("--port must be between 1 and 65535")
        if ((pairPort ?: 8799) == (port ?: 8765)) throw com.github.ajalt.clikt.core.CliktError("--pair-port and --port must be different")
        val launcher = exec ?: resolveLauncher()
        // Every backend `run` accepts a --*-bin for must pass through here (issue #286): the launcher
        // resolvers tell users to pass a --*-bin flag, and for a service-managed daemon THIS command is the
        // only place that flag can be baked in.
        val runArgs = buildList {
            add("run")
            add("--relay"); add(relay)
            pairPort?.let { add("--pair-port"); add(it.toString()) }
            port?.let { add("--port"); add(it.toString()) }
            claudeBin?.let { add("--claude-bin"); add(it) }
            codexBin?.let { add("--codex-bin"); add(it) }
        }
        echo(ServiceInstaller.install(launcher, runArgs, apply))
    }

    /**
     * Find the launcher to put in the service's ExecStart. Prefer a stable on-PATH symlink (survives
     * `brew upgrade`); the Homebrew prefix differs by arch (/opt/homebrew on arm64, /usr/local on Intel).
     * Fall back to THIS process's own launcher (the jpackage native binary inside the .app).
     */
    private fun resolveLauncher(): String {
        listOf(
            "/opt/homebrew/bin/v77-remote-daemon",            // Homebrew on Apple Silicon
            "/home/linuxbrew/.linuxbrew/bin/v77-remote-daemon", // Homebrew on Linux
            "/usr/local/bin/v77-remote-daemon",               // manual installs
            "/usr/bin/v77-remote-daemon",                     // distro package / manual install on Linux
        ).firstOrNull { java.io.File(it).canExecute() }?.let { return it }
        return ProcessHandle.current().info().command().orElse("/usr/local/bin/v77-remote-daemon")
    }
}

fun main(args: Array<String>) {
    // BEFORE the first logger materializes: slf4j-simple freezes its config at init, and bare
    // timestamp-less lines made the 07-04 observe/fork incident unreconstructable from the logs
    System.setProperty("org.slf4j.simpleLogger.showDateTime", "true")
    System.setProperty("org.slf4j.simpleLogger.dateTimeFormat", "MM-dd HH:mm:ss.SSS")
    Root().subcommands(
        RunCmd(), TestClientCmd(), PairCmd(), dev.ccpocket.daemon.rc.SetupCmd(), BridgesCmd(), StatusCmd(), VersionCmd(),
        UpdateCmd(), ConfigCmd(), ServiceInstallCmd(), dev.ccpocket.daemon.diagnostics.DiagnosticsCommand(),
        // retired names, hidden: they only say so and exit non-zero (see RetiredCli)
        retiredCollaboratorCommand(), retiredReviewCommand(), retiredShareCommand(),
        // #367: drive an already-authorised OTHER computer's agent, and manage those authorisations here.
        // It only ever talks to the running daemon's token-authenticated loopback control API.
        agentCommand(),
        // pairing security phase 0: list / fingerprint / revoke the full-access devices, over the same API
        devicesCommand(),
    ).main(args)
}
