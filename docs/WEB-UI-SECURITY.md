# Browser web UI: security notes

The daemon serves the browser app (Compose/Wasm, pure-Kotlin crypto) on the tailnet address, default port 18767.

## What is enforced
- Every response (assets, SPA routes, errors) carries a Content-Security-Policy, `X-Frame-Options: DENY`,
  `X-Content-Type-Options: nosniff` and `Referrer-Policy: no-referrer`. The CSP is `WebUiServer.CSP`:
  `script-src 'self' 'wasm-unsafe-eval'` (wasm compilation needs the latter), no inline script, `object-src 'none'`,
  `base-uri 'none'`, `frame-ancestors 'none'`. `connect-src` stays wide (`ws: wss: http: https:`) because the app
  dials the broker on another port.
- The web UI binds only to a Tailscale (100.64.0.0/10, `*.ts.net`) or loopback address. 0.0.0.0, LAN and public
  addresses are refused unless `--force-web-bind` is given (the UI is plain HTTP and holds the device key).
- The embedded broker answers CORS only for the daemon's own hosts (its tailnet IP and `--advertise-host`),
  not for every tailnet host. The static web server sends no CORS headers at all (same-origin only).
- HEAD and OPTIONS are answered (OPTIONS: `204`, `Allow: GET, HEAD, OPTIONS`); static files over 128 MiB are refused.

## Known risk: not constant time (MEDIUM, accepted for now)
The pure-Kotlin primitives used on wasm (`PureKotlinCrypto`: P-256 scalar multiplication ladder, AES S-box lookups,
GHASH, modular reduction) are not constant time. Timing and cache side channels need a local attacker that can run
code and measure with high resolution next to the browser tab, which is hard from a normal web page (timer
resolution is coarsened, ephemeral keys are fresh per session). It is still a real property: do not treat the
browser build as hardened against a hostile process on the same machine. Possible later fix: branch-free
conditional swap in the ladder plus scalar blinding, bitsliced or table-free AES. The JVM, Android and iOS builds use the
platform providers (JDK / OpenSSL), not this code. Key byte arrays are wiped after use on a best-effort basis only
(the JS/Wasm heap and the GC can keep copies).

## Plain HTTP outside the tailnet (MEDIUM): warning, not a ban
Over Tailscale the tunnel is encrypted, so plain HTTP there is fine and unchanged. Binding the UI to a LAN, `0.0.0.0` or
public address (`--force-web-bind`, also what Docker bridge mode needs) removes that protection: an active attacker on
the path can rewrite `index.html` or the JS bundle and read the key in `localStorage`. Therefore:
- the daemon prints a `WARNING` at startup for such a bind (`WebUiServer.insecureBindWarning`);
- the page itself shows a red banner (`insecure-warning.js`, English/Turkish/Turkmen) when it is loaded over `http:` from a
  host that is not loopback, a Tailscale address or a `*.ts.net` name;
- Docker: publish the port on the Tailscale address only (`-p <tailscale-ip>:18767:18767`) instead of all interfaces;
- best: `tailscale serve` HTTPS (below). `connect-src` stays wide on purpose: narrowing it to the daemon's own origins
  would stop the web UI pairing with a second machine, and CSP has no "any tailnet address" form.

## Use HTTPS: `tailscale serve`
The UI is served over plain HTTP. WireGuard already encrypts the tailnet, but a browser treats `http://` pages as
an insecure context (no service workers, weaker storage guarantees) and the identity key lives in `localStorage`.
Put HTTPS in front of it with Tailscale:

    tailscale serve --bg --https=443 http://127.0.0.1:18767   # or the tailnet IP and port the daemon prints

and open `https://<machine>.<tailnet>.ts.net`.
