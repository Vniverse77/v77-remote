# V77 Remote

V77 Remote lets you drive the coding agents that run on your own Linux machine from an Android phone. The agent stays on your computer; the phone shows the output, answers permission prompts, continues sessions and reads diffs. Traffic is end-to-end encrypted. This is a prototype.

**Site:** <https://v77remote.vniverse77.com/>

**Fork of [Pairlet](https://github.com/heypandax/pairlet) by heypandax (MIT).** The remote-control idea, the protocol and the app are their work. The original copyright notice and MIT license are kept in [LICENSE](LICENSE).

## What is different from Pairlet

- **No telemetry:** no Firebase, GA4, Sentry or analytics in the app or daemon, and no cloud push in the app (no FCM). No account.
- **Upstream relay is still used for now.** Until the Tailscale-only phase lands, the daemon still connects through the upstream Pairlet relay. Message content stays end-to-end encrypted, but that relay can see metadata such as your IP address and when you connect. The daemon may also still ask it to send push notifications.
- **No automatic updates:** you install new builds yourself.
- **Linux and Android only.** iOS, macOS, Windows and HarmonyOS packaging are not maintained here.
- **Renamed:** app "V77 Remote", CLI `v77-remote`, daemon `v77-remote-daemon`, state directory `~/.v77-remote`, link scheme `v77remote://`.
- **Tailscale-only transport: in development.** The goal is devices connecting only over your tailnet, with no hosted relay. Not finished yet.
- **Google Antigravity CLI (`agy`) backend: in development.** Human-driven prompts only. Not available yet.
- **Blue V77 theme.**

## What you need

- A Linux machine (x86_64) with the coding agent CLI you want to use already installed and logged in.
- An Android phone.
- Tailscale on both is recommended; it will be required once Tailscale-only mode ships.

## Install

Download the Android APK and the Linux daemon tarball from [Releases](https://github.com/Vniverse77/v77-remote/releases/latest). These are prototype builds and the APK is debug-signed. Verify the files with `SHA256SUMS`. The tarball bundles its own Java runtime.

```bash
tar -xzf v77-remote-daemon-*-linux-x86_64.tar.gz
cd v77-remote-daemon-*-linux-x86_64
bin/v77-remote service-install --apply   # optional: run the daemon as a service
bin/v77-remote pair
```

Install the APK on your phone, open it and scan the QR code that `pair` prints.

## Supported agents

Claude Code, OpenAI Codex, OpenCode, Kimi Code (preview), ZCode and DeepSeek, as inherited from Pairlet. They are not equivalent (for example, OpenCode has no interactive approval and several agents have no diff view); the upstream capability matrix is the reference. The `agy` backend is in development.

## Build from source

JDK 17 is needed to launch `./gradlew`; it fetches the rest.

```bash
./gradlew :protocol:check                  # protocol tests
./gradlew :daemon:installDist              # daemon, output in daemon/build/install/
./gradlew :mobile:androidApp:assembleDebug # Android APK
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for prerequisites and test entry points.

## Security

End-to-end encryption between phone and daemon is kept from upstream; the threat model is in [docs/SECURITY.md](docs/SECURITY.md). The agent still runs with your own user permissions, so encryption is not a sandbox. Report security issues privately through GitHub security advisories on this repository (Security tab, "Report a vulnerability").

## Upstream documentation

For detailed documentation, architecture and the full feature list, see the upstream project, Pairlet:

- Repository: <https://github.com/heypandax/pairlet>
- Website and docs: <https://pairlet.org/> (user manual: <https://pairlet.org/manual/en/>)

Upstream docs use the names `pairlet` and `cc-pocket-daemon` for the commands, and their store links and mirrors do not apply to V77 Remote. `README.zh-CN.md` is the upstream Chinese README.

## License

MIT. See [LICENSE](LICENSE): Copyright (c) 2026 cc-pocket authors, Copyright (c) 2026 Vniverse77.
