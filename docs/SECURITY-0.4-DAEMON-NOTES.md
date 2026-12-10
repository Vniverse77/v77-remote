# 0.4 daemon / relay hardening notes (stage 2 security review)

Fixed in code (see git log of `fix/04-s2-daemon`): relay client-IP trust (`--trusted-proxy`, embedded relay trusts
none), bounded rate-limit map, per-source share of the pair-code failure budget, enforced `auth:ip` lockout, pairing POST
body cap (16 KiB, 413) and Origin check (403 for a browser origin the relay would not allow), `/v1/ws` Origin check,
per-peer cap on pre-auth handshakes and LAN-connect counted only after auth, exact tmux targets and argv-word
wrapper command, resume guard inside the add lock (agy/grok/codex flags covered), bounded child output, absolute PATH
entries only, owner-only RC files, per-device ordered seal+send, key zeroisation and `E2ESession.wipe()`.

## Standalone relay behind a reverse proxy
`X-Forwarded-For` is honoured only when the TCP peer is a trusted proxy. `relay --host 127.0.0.1` (the systemd unit)
trusts loopback automatically; otherwise pass `--trusted-proxy <ip[,ip]>`. The embedded relay in the daemon trusts none.

## Not changed on purpose
- Pairing POSTs still accept `text/plain` bodies: the 0.3 and 0.4 mobile clients send no JSON content type, so requiring
  one would stop them pairing. The Origin check (browsers always send Origin cross-site) closes the CSRF instead.
- `auth:acct` lockout is not enforced: the account id is public in the pairing QR, so enforcing it would let anyone lock
  a daemon out of its own relay. Only the per-IP lockout is enforced.
- L3 transcript open TOCTOU: only `sizeOf` is made NOFOLLOW; a symlink swap needs a same-user attacker, who can already
  read the transcripts directly.
- L4 non-constant-time `PureKotlinCrypto` on wasm: documented in `WEB-UI-SECURITY.md` (needs a SubtleCrypto port).
- M4 `connect-src` stays wide: see `WEB-UI-SECURITY.md`.
