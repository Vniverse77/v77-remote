<img src="assets/icon/v77-remote-icon.svg" alt="V77 Remote icon" width="64" height="64">

# V77 Remote

V77 Remote lets you drive the coding agents that run on your own Linux machine from an Android phone or a web browser. The agent stays on your computer; the client shows the output, answers permission prompts, continues sessions and reads diffs. Traffic is end-to-end encrypted. This is a prototype.

**Site:** <https://v77remote.vniverse77.com/>

**Fork of [Pairlet](https://github.com/heypandax/pairlet) by heypandax (MIT).** The remote-control idea, the protocol and the app are their work. The original copyright notice and MIT license are kept in [LICENSE](LICENSE).

## What is different from Pairlet

- **No telemetry:** no Firebase, GA4, Sentry or analytics in the app or daemon, and no cloud push in the app (no FCM). No account.
- **Tailscale only, no hosted relay.** The daemon runs its own small broker bound to your machine's Tailscale address, and the phone connects to it directly over your tailnet. Pairing codes and links carry the tailnet host. Hosts outside Tailscale (100.64.0.0/10, fd7a:115c:a1e0::/48, `*.ts.net`) are refused. Pairlet's end-to-end encryption is kept unchanged. Design: [docs/v77/tailnet-direct.md](docs/v77/tailnet-direct.md).
- **No push notifications for now** (the hosted push path is gone; a local Android notification service is planned).
- **No automatic updates:** you install new builds yourself.
- **Linux and Android only.** iOS, macOS, Windows and HarmonyOS packaging are not maintained here.
- **Renamed:** app "V77 Remote", CLI `v77-remote`, daemon `v77-remote-daemon`, state directory `~/.v77-remote`, link scheme `v77remote://`.
- **Google Antigravity CLI (`agy`) backend (preview).** Pick "Antigravity" and a Gemini model when you start a session. Human-driven prompts only, as Google requires: the app and daemon never re-send, queue, schedule or retry a prompt for agy. Run `agy` once in a terminal to log in first. Details: [docs/v77/agy-backend.md](docs/v77/agy-backend.md).
- **Blue V77 theme.**
- **Languages:** English, Turkish and Turkmen (Chinese removed).

## What you need

- A Linux machine (x86_64) with the coding agent CLI you want to use already installed and logged in.
- An Android phone or a modern desktop/mobile web browser.
- Tailscale on both, signed in to the same tailnet (required). Anything on your tailnet can reach the daemon's ports (default 8765, 8766, and 18767 for the web UI); pairing and end-to-end keys protect them, and Tailscale ACLs can limit who reaches them.

## Quickstart

1. **Install.** `curl -fsSL https://raw.githubusercontent.com/Vniverse77/v77-remote/main/scripts/install.sh | bash` (or unpack the tarball from [Releases](https://github.com/Vniverse77/v77-remote/releases/latest); it bundles its own Java runtime). Verify files with `SHA256SUMS`. These are prototype builds and the APK is debug-signed.
2. **Set up.** `v77-remote setup`: checks Tailscale, finds your installed agents (Claude Code, Codex, Antigravity, Grok), makes each one an always-on "RC agent" (tmux + systemd user unit, pinned conversation, restarts after crashes and reboots), starts the daemon and shows a pairing code. Details: [docs/rc-agents.md](docs/rc-agents.md).
3. **Pair.** Install the APK on your phone, open it and scan the QR code (or type the host and 6-digit code). `v77-remote pair` prints a new code any time.
4. **First message.** Your agents appear in the app. Open one and send a prompt.

Without the installer: `bin/v77-remote setup` from the unpacked tarball does the same. To only run the daemon as a service: `bin/v77-remote service-install --apply`, then `bin/v77-remote pair`.

**Verify the APK:** once releases are signed with the release key, `apksigner verify --print-certs <apk>` must show certificate SHA-256 `41:37:ED:76:1E:E9:95:64:8A:68:85:41:92:DD:E2:E3:13:84:AF:8E:15:11:F4:63:98:82:1F:5E:B0:97:98:46` (hex without colons in apksigner's output; see [docs/v77/android-signing.md](docs/v77/android-signing.md)).

### Web UI

The daemon also serves the same app in the browser at `http://<tailscale-ip>:18767` (configure with `--web-port` / `V77_REMOTE_WEB_PORT`, or set `0` to disable). Open it from any device on your tailnet and pair with the `host:port` and 6-digit code from `v77-remote pair`. Browser pairing identity and settings are stored in `localStorage` (per browser profile and origin).

If the Pairlet daemon also runs on the same machine, its ports collide with the defaults: run V77 Remote with `run --port 18765 --relay-port 18766 --pair-port 18799` and pass the same `--pair-port` to `pair`.

## Docker

Run the daemon as a container (`docker compose up -d`, then `docker exec -it v77-remote v77-remote pair`).
See [docs/docker.md](docs/docker.md).

## Supported agents

V77 Remote supports exactly three agents, each as a per-machine session: Claude Code, OpenAI Codex and Google Antigravity (`agy`, preview). The Pairlet backends for other agents (OpenCode, Kimi, ZCode, DeepSeek) and the Feishu bridge engine were removed.

## Build from source

JDK 17 is needed to launch `./gradlew`; it fetches the rest.

```bash
./gradlew :protocol:check                                 # protocol tests (JVM, Android, wasmJs)
./gradlew :daemon:installDist                             # daemon, output in daemon/build/install/
./gradlew :mobile:composeApp:wasmJsBrowserDistribution    # web UI bundle
./gradlew :mobile:androidApp:assembleDebug                # Android APK
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for prerequisites and test entry points.

## Security

End-to-end encryption between phone and daemon is kept from upstream; the threat model is in [docs/SECURITY.md](docs/SECURITY.md). The agent still runs with your own user permissions, so encryption is not a sandbox. Report security issues privately through GitHub security advisories on this repository (Security tab, "Report a vulnerability").

## Upstream documentation

For detailed documentation, architecture and the full feature list, see the upstream project, Pairlet:

- Repository: <https://github.com/heypandax/pairlet>
- Website and docs: <https://pairlet.org/> (user manual: <https://pairlet.org/manual/en/>)

Upstream docs use the names `pairlet` and `cc-pocket-daemon` for the commands, and their store links and mirrors do not apply to V77 Remote.

## License

MIT. See [LICENSE](LICENSE): Copyright (c) 2026 cc-pocket authors, Copyright (c) 2026 Vniverse77.
