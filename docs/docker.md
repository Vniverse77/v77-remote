# Run the V77 Remote daemon with Docker

The daemon (server side of V77 Remote) ships as a container image, so you can run it on a server or your
PC with `docker compose up -d`, then pair the phone app with a code.

Images (multi-arch amd64 + arm64): `ghcr.io/vniverse77/v77-remote:<version>` / `:latest` (attach mode) and
`:<version>-agents` / `:latest-agents` (Claude Code + Codex CLI included).

> **Security.** Never expose ports 8765/8766/18767 to the internet. Use Tailscale (or a LAN you trust). Every
> connection also needs a paired client: pairing code plus end-to-end encryption. The pairing port (8799)
> listens on the container's loopback only and is never published.

## Quickstart

1. Install Docker and Tailscale on the machine (the phone needs Tailscale too).
2. **On the host, run `v77-remote setup` first.** It creates the always-on agents inside tmux that attach mode (the default) shows in the app; see [rc-agents.md](rc-agents.md). Without it there is nothing to attach to.
3. Get the compose file and start attach mode (server mode is advanced, see below):
   ```sh
   curl -O https://raw.githubusercontent.com/Vniverse77/v77-remote/main/docker/compose.yml
   export PUID=$(id -u) PGID=$(id -g) HOST_HOME=$HOME
   docker compose --profile attach up -d
   ```
4. Pair: `docker exec -it v77-remote v77-remote pair`, then scan the QR code or type the code in the phone app or the browser web UI at `http://<tailscale-ip>:18767`.

## Modes

**Attach mode (profile `attach`, the default).** Your agents run on the host inside tmux. Create them with `v77-remote setup` (or `v77-remote agent add claude`) on the host first. The container uses
`network_mode: host`, `pid: host` (without it sessions show "does not report its conversation" and cannot open as a chat), the same UID/GID, the host's tmux socket directory (`/tmp/tmux-<uid>`) and your home
directory mounted at the *same path*, so pane working directories and agent transcripts (`~/.claude`,
`~/.codex`, ...) resolve. Antigravity (agy) is supported in this mode only: it has no non-interactive Linux
install, so it cannot be installed in the image. If your tmux sockets are elsewhere, set `TMUX_TMPDIR` and
mount that directory.

**Server mode (profile `server`, advanced).** Use this only if you do not want agents on the host. Agents run inside the container (`-agents` image). Volumes: `/data`
(daemon identity and state, keep it!), `/home/v77` (agent logins, config) and `/workspace` (your projects).
Sign in once: `docker exec -it v77-remote claude` (and `codex login`).

## Networking and pairing

The phone dials a Tailscale address. With `network_mode: host` the daemon finds the host's Tailscale IP by
itself. Without host networking (bridge), give the daemon the address to advertise:

| Variable | Meaning |
| --- | --- |
| `V77_REMOTE_ADVERTISE_HOST` | Tailscale IP (100.x.y.z) or `*.ts.net` name the phone dials. Must be a tailnet host. |
| `V77_REMOTE_BIND` | Interface to bind inside the container, usually `0.0.0.0`. Requires the variable above. |
| `V77_REMOTE_NAME` | Name shown in the app. |
| `V77_REMOTE_WEB_PORT` | Port for the bundled browser web UI (default `18767`; set `0` to disable). |
| `V77_REMOTE_FORCE_WEB_BIND` | Set to `1` to let the web UI bind `0.0.0.0` inside the container (see Web UI below). Off by default. |
| `V77_REMOTE_IDENTITY` | Identity file, default `/data/identity.json`. |
| `PUID` / `PGID` | User the daemon runs as (default 1000). |

Then publish the ports on the host's Tailscale IP only, e.g. `ports: ["100.64.0.5:8765:8765", "100.64.0.5:8766:8766", "100.64.0.5:18767:18767"]`.
`pair` prints the advertised host, a code and a `v77remote://` link.

| Port | Use |
| --- | --- |
| 8765 | Direct E2E listener (paired devices only) |
| 8766 | Embedded broker used for pairing and relayed connections |
| 18767 | Bundled browser web UI (`http://<tailscale-ip>:18767`, disable with `--web-port 0` / `V77_REMOTE_WEB_PORT=0`) |
| 8799 | Pairing CLI, loopback inside the container (do not publish) |

## Web UI

**Bridge networking (container with `V77_REMOTE_BIND=0.0.0.0`).** The daemon refuses to serve the web UI on `0.0.0.0` by default (it is plain HTTP and holds the device key), so the UI stays disabled until you opt in with `V77_REMOTE_FORCE_WEB_BIND=1` (or `--force-web-bind`). Inside a container that bind is only the container namespace; what is exposed is decided by the publish. So publish the web port on the host's tailnet IP only, never on `0.0.0.0`:

```yaml
environment:
  V77_REMOTE_FORCE_WEB_BIND: "1"
ports:
  - "100.64.0.5:18767:18767"   # your 100.x.y.z tailnet IP
```

With `network_mode: host` no flag is needed.

Open `http://<tailscale-ip>:18767` from any device on your tailnet and pair with the host:port and 6-digit code from `docker exec -it v77-remote v77-remote pair`. End-to-end encryption runs in the browser over plain HTTP without requiring TLS. The browser stores its device identity and pairings in `localStorage` (per browser profile and origin).

If you changed the pairing port, pass it to the CLI: `docker exec -it v77-remote v77-remote pair --pair-port 28799`. The code is valid for 120 s.

Daemon flags can be appended to `command:` (for example `["run", "--port", "28765", "--relay-port", "28766"]`).

## Upgrading

```sh
docker compose pull && docker compose --profile attach up -d   # advanced: --profile server
```
Identity and pairings live in the `v77-data` volume and survive upgrades and restarts. Do not delete that
volume unless you want to pair every phone again.

## Build locally

```sh
docker build -t v77-remote:dev .                       # attach image
docker build --target agents -t v77-remote:dev-agents .
```
