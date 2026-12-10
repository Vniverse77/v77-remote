# V77 Remote: Tailscale-only transport (design note)

## What changed
- No hosted relay. `RelayEndpoint` has no default host and rewrites nothing. The daemon never dials an internet host.
- `v77-remote run` (default `--relay tailnet`) finds this computer's Tailscale IPv4 (100.64.0.0/10, interface
  enumeration, waits up to 60 s for tailscaled at boot) and serves the **existing relay broker in-process**,
  bound to that IP only, port 8766 (`--relay-port`). The daemon's own relay client connects to it.
  The direct E2E listener (port 8765) also binds only to the Tailscale IP. `0.0.0.0` is refused, and there is no LAN mode.
- The phone connects straight to `ws://100.x.y.z:8766` (pairing + data) or `:8765` (direct, after pairing).
- `v77-remote pair` prints a full link `v77remote://pair?relay=ws://100.x.y.z:8766&acct=..&dpk=..&ticket=..` as QR,
  plus host and 6-digit code for manual entry (`100.64.1.2 123456` in the app's code field).
- Push: `notifyPhone` is a no-op. The embedded broker only logs push requests; nothing leaves the machine.

## What is validated
Every host the daemon (`--relay URL`, `--direct-bind`) or the app (pair redeem/code resolve, relay dial, control
dial, direct dial) uses must pass `TailnetHostValidator` (100.64/10 minus 100.100.100.100, fd7a:115c:a1e0::/48,
`*.ts.net`). Others are refused with: "V77 Remote only connects over Tailscale ...". Loopback is allowed only for
the direct dial (desktop app on the same machine).

## Crypto
Unchanged: same Noise-style E2E handshake, ticket-PSK first contact, key formats and storage. The embedded broker
is the unmodified relay code and only forwards ciphertext.

## Threat model notes (for owner review)
- Anyone on the tailnet (per Tailscale ACLs) can reach ports 8765/8766. Pairing codes are single use, 120 s, with
  the broker's existing rate limits; data frames need the paired E2E keys. Use Tailscale ACLs to limit who may reach the daemon.
- Pairing, redeem and the relay handshake travel over HTTP/WS inside the WireGuard tunnel (no TLS); first-contact
  binding relies on the ticket PSK exactly as before.
- Android already allows cleartext (`usesCleartextTraffic`); the app refuses non-tailnet hosts before dialing.
- The embedded broker keeps `~/.v77-remote/relay.db` (fingerprints, public keys, hashes).
