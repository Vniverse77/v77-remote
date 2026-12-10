<img src="assets/icon/v77-remote-icon.svg" alt="V77 Remote icon" width="64" height="64">

# V77 Remote

**No telemetry. No cloud. No account.**

V77 Remote lets you drive the coding agents running on your own Linux machine from an Android phone, a native Linux desktop app, or a web browser. The agent stays on your computer; the client streams output, answers permission prompts, starts or continues sessions, and reads diffs over an end-to-end encrypted link.

**Site:** <https://v77remote.vniverse77.com/> · **Release:** [v0.4.0](https://github.com/Vniverse77/v77-remote/releases/tag/v0.4.0) · **Changelog:** [CHANGELOG.md](CHANGELOG.md)

**Fork of [Pairlet](https://github.com/heypandax/pairlet) by heypandax (MIT).** The remote-control idea, the protocol, and the foundation are their work. The original copyright notice and MIT license are kept in [LICENSE](LICENSE).

## What is different in V77 Remote

- **No telemetry. No cloud. No account.** No Firebase, GA4, Sentry, analytics, or cloud push (no FCM). Android credentials stay in Keystore-encrypted storage with Android Auto Backup disabled.
- **Tailscale + optional direct LAN (no hosted relay).** The daemon runs its own embedded broker bound to your machine's Tailscale address (`100.64.0.0/10`, `fd7a:115c:a1e0::/48`, `*.ts.net`). Enable `--lan-direct` for automatic LAN-first → Tailscale → relay routing on trusted home networks. End-to-end encryption protects every session. Design: [docs/v77/tailnet-direct.md](docs/v77/tailnet-direct.md).
- **Android, Linux desktop, and built-in Web UI.** Connect from the release-signed Android APK, the native Linux desktop app (`.deb`, `.rpm`, AppImage, AUR `v77-remote-desktop-bin`), or the daemon's CSP-hardened browser Web UI on `:18767`.
- **Start sessions & import history.** Launch persistent Claude Code, Codex, Antigravity (`agy`), or Grok sessions directly from the app, browse past Claude Code & Codex threads read-only, and resume idle threads with live-process conflict protection.
- **Reliable local Android notifications.** Opt-in foreground service delivers approval and agent-question alerts directly over your private E2E link (survives low-memory restarts without FCM).
- **Focused bridge (Git UI removed on purpose).** Source-control panels and worktree flows were removed—V77 Remote is a bridge, and your coding agents handle git directly.
- **No silent auto-updates:** you decide when to upgrade.
- **Languages:** English, Turkish, and Turkmen only.
- **Linux and Android focus:** CLI `v77-remote`, daemon `v77-remote-daemon`, state directory `~/.v77-remote`, link scheme `v77remote://`.

## What you need

- A Linux machine (`x86_64` or `arm64` via Docker) with the coding agent CLI you use already installed and logged in (Claude Code, Codex, Antigravity, or Grok).
- An Android phone, a Linux desktop, or a modern web browser.
- Tailscale signed in to the same tailnet (guided by the built-in first-run wizard). Pairing and end-to-end keys protect the daemon's ports (default `8765`, `8766`, and `18767` for the web UI), and Tailscale ACLs can further restrict access.

## Quickstart (v0.4.0)

1. **Install the daemon on Linux:**
   - **Tarball (bundled Java runtime):** download `v77-remote-daemon-v0.4.0-linux-x86_64.tar.gz` from [Releases](https://github.com/Vniverse77/v77-remote/releases/tag/v0.4.0) (or run `curl -fsSL https://raw.githubusercontent.com/Vniverse77/v77-remote/main/scripts/install.sh | bash`). Verify downloads against `SHA256SUMS`.
   - **Arch Linux (AUR):** `yay -S v77-remote-bin` (daemon) and `yay -S v77-remote-desktop-bin` (desktop app).
   - **Docker:** multi-arch images at `ghcr.io/vniverse77/v77-remote:0.4.0` and `:0.4.0-agents` — see [docs/docker.md](docs/docker.md).
2. **Set up:** run `v77-remote setup` to check Tailscale, detect installed agents (Claude Code, Codex, Antigravity, Grok), configure persistent tmux/systemd RC agents, start the daemon, and display a pairing code. Details: [docs/rc-agents.md](docs/rc-agents.md).
3. **Connect a client:**
   - **Android:** install `v77-remote-0.4.0-android.apk` and scan the QR code (or enter host + 6-digit code).
   - **Linux desktop:** install `.deb`, `.rpm`, `AppImage`, or AUR `v77-remote-desktop-bin`.
   - **Browser Web UI:** open `http://<tailscale-ip>:18767` and enter the `host:port` and 6-digit code from `v77-remote pair`.
4. **First message:** start a new session or open an existing agent and send a prompt.

**Verify the release APK signature:** `apksigner verify --print-certs v77-remote-0.4.0-android.apk` must show certificate SHA-256 `41:37:ED:76:1E:E9:95:64:8A:68:85:41:92:DD:E2:E3:13:84:AF:8E:15:11:F4:63:98:82:1F:5E:B0:97:98:46` (hex without colons in `apksigner` output; see [docs/v77/android-signing.md](docs/v77/android-signing.md)).

### Web UI & Coexistence

The daemon serves the Compose/Wasm Web UI on `http://<tailscale-ip>:18767` (configure with `--web-port` / `V77_REMOTE_WEB_PORT`, or `0` to disable). End-to-end encryption runs in the browser over Tailscale without requiring TLS; pairing identity is stored in `localStorage` per browser profile and origin.

If Pairlet also runs on the same machine, pass alternate ports: `v77-remote run --port 18765 --relay-port 18766 --pair-port 18799` (and pass `--pair-port 18799` to `v77-remote pair`).

## Supported agents

- **Claude Code** (`claude`)
- **OpenAI Codex** (`codex`)
- **Google Antigravity** (`agy` — human-driven prompts only; never auto-resent, queued, or scheduled; details in [docs/v77/agy-backend.md](docs/v77/agy-backend.md))
- **Grok Build CLI** (`grok`, RC agent support)

## Build from source

JDK 17 is required to launch `./gradlew`; Gradle fetches the rest.

```bash
./gradlew --no-daemon :protocol:jvmTest :daemon:test :mobile:composeApp:desktopTest
./gradlew --no-daemon :daemon:installDist
./gradlew --no-daemon :mobile:composeApp:wasmJsBrowserDistribution
./gradlew --no-daemon :mobile:androidApp:assembleDebug
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for prerequisites and test entry points.

## Security

End-to-end encryption between client and daemon uses 4-DH P-256 + HKDF-SHA256 + AES-256-GCM; the threat model is in [docs/SECURITY.md](docs/SECURITY.md). Agents run with your own Linux user permissions, so transport encryption is not a sandbox. Report security issues privately via GitHub Security Advisories on this repository.

## License

MIT. See [LICENSE](LICENSE): Copyright (c) 2026 cc-pocket authors, Copyright (c) 2026 Vniverse77.
