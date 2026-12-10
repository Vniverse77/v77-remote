# Changelog

All notable user-facing changes to V77 Remote are documented here.

## [Unreleased]

### Removed
- **LAN direct connect is gone** (daemon `--lan-direct`, the LAN route and the "LAN only" route override). The network is Tailscale only; the desktop app on the same computer still connects over loopback.

## [0.4.4] - 2026-12-11

First stable release (no longer a preview). No telemetry. No cloud. No account. Tailscale only.

### Added
- **Agent setup screen:** every supported agent (Claude Code, Codex, Antigravity, Grok) with its state (Ready, Sign in needed, Not installed), copyable install and sign-in commands, a link to the official page, and Refresh. Settings > Providers can also set a custom program path.
- **Usage sheet:** tap the ring in the chat header to see the context window, the current 5-hour session, weekly limits with reset times and a pace warning.

### Changed
- **Start a chat from the app:** a new session has a message box right away; your first message goes to the agent and the chat opens by itself.
- **Enter sends** on web and desktop (Shift+Enter for a new line).
- **Tool blocks** show the full command and its output.
- **Network:** Tailscale only. The local-network (LAN) direct mode is removed.
- Uploaded files now go to `.v77-remote/inbox`.

### Fixed
- Sessions you started from the app no longer open as read-only "Imported".
- "Continue here" keeps the conversation history.
- Android Back returns to the session list instead of closing the app.
- Safer handling of custom agent paths, no second agent on the same conversation, and no hang when an agent's usage command does not answer.
- The web app explains what is missing instead of showing a blank page.

## [0.4.2] - 2026-12-10

### Added
- **Image paste on desktop and web:** paste a screenshot with Ctrl+V (or attach a file) in the Linux desktop app and the browser Web UI, the same as on Android.
- **Session rename and archive** from the sessions list (right-click on desktop).

### Changed
- **Messenger-style chat:** your messages are right-aligned bubbles, agent replies, tools and approvals stay on the left.
- **Sent images** show as a "Photo" chip (or the picture itself) instead of a long file path.
- **One chat header everywhere:** the same round buttons on phone, desktop and web, with a single usage ring (tap for %, tokens and model) like the official Claude app.
- Composer controls fit on small phones: short mode labels, full model name.

### Fixed
- Tool output and approvals no longer show literal `\n`.
- Removed every "Coming soon" placeholder: unfinished settings pages and menu items are gone until they really work.

## [0.4.1] - 2026-12-10

### Fixed
- **Linux desktop pairing:** the first-run Connect screen and the Add computer dialog now ask for the computer's Tailscale address (100.x.y.z, host:port or name.ts.net) next to the 6-digit code. Before, desktop pairing could not find the computer and always failed.

### Notes
- Desktop (`.deb`, AppImage, AUR `v77-remote-desktop-bin`) and daemon only. The Android app is unchanged: keep using the signed 0.4.0 APK (also attached to this release).

## [0.4.0] - 2026-12-10

**No telemetry. No cloud. No account.**

### Highlights
- **Linux desktop & built-in web apps:** Native Linux desktop client (`.deb`, AppImage, and AUR `v77-remote-desktop-bin`) plus the browser Web UI served directly by your daemon (`:18767`) with end-to-end encryption over Tailscale—no TLS setup or external server required.
- **Redesigned dark UI:** Unified Compose Multiplatform look across Android, Linux desktop, and browser with real agent brand logos, integrated desktop window controls, grouped settings, and adaptive 48 dp touch targets on Android.
- **Start agent sessions from the app:** Inspect installed agents (Claude Code, Codex, Antigravity, Grok), pick a model and project folder, and launch persistent tmux/systemd sessions directly from your phone, desktop, or browser.
- **Imported history & resume guard:** Browse past Claude Code and Codex conversations as read-only threads, see tool run durations, and safely continue any idle thread while blocking accidental double-writes to sessions held by another process.
- **Tailscale first-run wizard:** Guided read-only Tailscale status check and setup hints on first pairing (never runs privileged commands on its own).
- **Automatic route selection:** Opt-in direct LAN listener (`--lan-direct`) with automatic LAN-first → Tailscale → embedded relay fallback, active route indicator, and manual route override in Settings.
- **Reliable Android background notifications:** Fixed headless `START_STICKY` process restart recovery so approval and agent-question notifications reliably arrive in the notification shade after low-memory kills.
- **Security hardening:** Hardened embedded relay rate limits and CSRF/Origin guards, strict Web UI CSP and bind policies, Android Keystore-encrypted credential storage with Auto Backup disabled, lock-screen approval guards, and tightened agent launch path validation.

### Removed on Purpose
- **Git UI & worktree features removed:** Source control panels, commit/push/PR dialogs, and worktree toggles were removed. V77 Remote stays a clean, private bridge—your coding agents handle git directly.

### Languages & Platforms
- **Languages:** English, Turkish, and Turkmen only.
- **Release targets:** Release-signed Android APK, Linux x86_64 daemon tarball, Linux desktop `.deb` / AppImage, AUR (`v77-remote-bin`, `v77-remote-desktop-bin`), and the site v77remote.vniverse77.com.
