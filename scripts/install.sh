#!/usr/bin/env bash
# One-shot installer for V77 Remote (Linux x86_64/arm64; macOS builds are not published):
#
#   curl -fsSL https://raw.githubusercontent.com/Vniverse77/v77-remote/main/scripts/install.sh | bash
#
# Downloads the daemon build, verifies it against the release's SHA256SUMS, installs it under
#   ~/.local/share/v77-remote/versions/<ver>/          (one dir per version)
#   ~/.local/bin/v77-remote-daemon -> versions/<ver>/… (stable launcher symlink, atomic flip)
# and registers the background service (systemd --user on Linux) pointed at the SYMLINK.
# There is no automatic self-update: re-run this script to upgrade.
#
# Env overrides: V77_REMOTE_VERSION=vX.Y.Z (default latest), V77_REMOTE_ROOT,
# V77_REMOTE_BIN, V77_REMOTE_NO_SERVICE=1 (install files only — used by CI/tests),
# V77_REMOTE_MIRROR=<base URL> (no mirror by default).
set -euo pipefail

REPO="Vniverse77/v77-remote"
BIN="v77-remote-daemon"
ROOT="${V77_REMOTE_ROOT:-$HOME/.local/share/v77-remote}"
BINDIR="${V77_REMOTE_BIN:-$HOME/.local/bin}"
VERSION="${V77_REMOTE_VERSION:-latest}"
# Optional download mirror; "off" (the default) means GitHub only.
MIRROR="${V77_REMOTE_MIRROR:-off}"

say()  { printf '\033[1;36m==>\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33mwarning:\033[0m %s\n' "$*" >&2; }
err()  { printf '\033[1;31merror:\033[0m %s\n'  "$*" >&2; exit 1; }

# --- platform ---
os="$(uname -s)"; arch="$(uname -m)"
case "$os" in
  Darwin) plat="macos" ;;
  Linux)  plat="linux" ;;
  *) err "unsupported OS: $os (V77 Remote publishes Linux x86_64 builds only)" ;;
esac
case "$arch" in
  x86_64|amd64)  arch="x86_64" ;;
  aarch64|arm64) arch="arm64" ;;
  *) err "unsupported architecture: $arch" ;;
esac
# only the Linux x86_64 daemon is published; the file-layout test hook (V77_REMOTE_NO_SERVICE) may override
if [ "${V77_REMOTE_ANY_PLATFORM:-}" != "1" ] && { [ "$plat" != "linux" ] || [ "$arch" != "x86_64" ]; }; then
  err "no published build for $plat/$arch — V77 Remote ships Linux x86_64 only"
fi
for c in curl tar; do command -v "$c" >/dev/null 2>&1 || err "missing required command: $c"; done
shasum_cmd=""
if command -v sha256sum >/dev/null 2>&1; then shasum_cmd="sha256sum"
elif command -v shasum   >/dev/null 2>&1; then shasum_cmd="shasum -a 256"; fi

# --- resolve version: mirror manifest first, then the GitHub /releases/latest redirect (no API quota) ---
if [ "$VERSION" = "latest" ]; then
  if [ "$MIRROR" != "off" ]; then
    say "resolving latest release (mirror)"
    # `|| true`: under `set -euo pipefail` a dead mirror would otherwise kill the script INSIDE
    # the command substitution — before the GitHub fallback this branch exists for
    v="$(curl -fsSL --max-time 5 "$MIRROR/latest.json" 2>/dev/null | sed -n 's/.*"version"[[:space:]]*:[[:space:]]*"v\{0,1\}\([0-9][^"]*\)".*/\1/p' || true)"
    [ -n "$v" ] && VERSION="v$v" || warn "mirror unreachable — resolving via GitHub"
  fi
  if [ "$VERSION" = "latest" ]; then
    say "resolving latest release"
    VERSION="$(curl -fsSL -o /dev/null -w '%{url_effective}' "https://github.com/$REPO/releases/latest" | sed -E 's#.*/tag/##' || true)"
  fi
  { [ -n "$VERSION" ] && [ "$VERSION" != "latest" ]; } || err "could not resolve the latest version (set V77_REMOTE_VERSION=vX.Y.Z to pin one)"
fi
ver="${VERSION#v}"   # directory name under versions/
asset="${BIN}-${VERSION}-${plat}-${arch}.tar.gz"   # release asset names keep the leading v
gh_base="https://github.com/$REPO/releases/download/${VERSION}"

# --- download + verify (mirror first; GitHub is always the fallback AND the authority) ---
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
base=""
if [ "$MIRROR" != "off" ]; then
  say "downloading $asset (mirror)"
  if curl -fSL --progress-bar "$MIRROR/${VERSION}/$asset" -o "$tmp/$asset"; then
    base="$MIRROR/${VERSION}"
  else
    warn "mirror download failed — falling back to GitHub"
  fi
fi
if [ -z "$base" ]; then
  say "downloading $asset (GitHub)"
  curl -fSL --progress-bar "$gh_base/$asset" -o "$tmp/$asset" \
    || err "download failed: $gh_base/$asset — if the URL 404s, release $VERSION predates ${plat}/${arch} builds; retry when the next release is out, or build from source: ./gradlew :daemon:packageDaemon"
  base="$gh_base"
fi
if [ -n "$shasum_cmd" ] && { curl -fsSL "$base/SHA256SUMS" -o "$tmp/SHA256SUMS" 2>/dev/null \
    || curl -fsSL "$gh_base/SHA256SUMS" -o "$tmp/SHA256SUMS" 2>/dev/null; }; then
  expected="$(awk -v a="$asset" '{n=$2; sub(/^\*/,"",n); sub(/^\.\//,"",n)} n==a {print tolower($1)}' "$tmp/SHA256SUMS" | head -1)"
  if [ -n "$expected" ]; then
    actual="$($shasum_cmd "$tmp/$asset" | awk '{print tolower($1)}')"
    [ "$actual" = "$expected" ] || err "checksum mismatch for $asset (expected $expected, got $actual) — corrupted download or tampered artifact"
    say "checksum OK"
  else
    err "SHA256SUMS has no entry for $asset — refusing to install an unverified build"
  fi
else
  err "could not fetch SHA256SUMS (or no sha256 tool) — refusing to install an unverified build"
fi

# --- install into the versioned layout + atomic symlink flip ---
# one rule: versions/<ver>/ holds the archive's top-level entry UNCHANGED — macOS ships a signed
# v77-remote-daemon.app bundle, Linux a v77-remote-daemon/ dir
dest="$ROOT/versions/$ver"
say "installing to $dest"
rm -rf "$dest"; mkdir -p "$dest" "$BINDIR"
tar -xzf "$tmp/$asset" -C "$tmp"
# the release tarball's top-level dir is named after the release (v77-remote-daemon-<tag>-linux-<arch>):
# normalise it to $BIN so the layout below stays the same
if [ ! -d "$tmp/$BIN" ] && [ ! -d "$tmp/$BIN.app" ]; then
  top="$(find "$tmp" -mindepth 1 -maxdepth 1 -type d -name "$BIN-*" | head -1)"
  [ -n "$top" ] && mv "$top" "$tmp/$BIN"
fi
if [ -d "$tmp/$BIN.app" ]; then
  mv "$tmp/$BIN.app" "$dest/"
  launcher="$dest/$BIN.app/Contents/MacOS/$BIN"
elif [ -d "$tmp/$BIN" ]; then
  mv "$tmp/$BIN" "$dest/"
  launcher="$dest/$BIN/bin/$BIN"
else
  err "unexpected tarball layout: no $BIN[.app]/ top-level entry"
fi
[ -x "$launcher" ] || err "unexpected layout: $launcher not found after extraction"
ln -sfn "$launcher" "$BINDIR/$BIN"
# jpackage on macOS can misresolve nested relative symlinks. A tiny script executes the original
# stable launcher instead, preserving its native name and following all future updates.
cat > "$tmp/v77-remote" <<'V77_REMOTE_CLI'
#!/bin/sh
exec "$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)/v77-remote-daemon" "$@"
V77_REMOTE_CLI
CLI="v77-remote"
if [ -e "$BINDIR/v77-remote" ] || [ -L "$BINDIR/v77-remote" ]; then
  if [ -L "$BINDIR/v77-remote" ] || ! cmp -s "$tmp/v77-remote" "$BINDIR/v77-remote"; then
    warn "$BINDIR/v77-remote already exists — keeping it; use $BIN instead"
    CLI="$BIN"
  fi
elif ! (set -o noclobber; cat "$tmp/v77-remote" > "$BINDIR/v77-remote"); then
  warn "could not create v77-remote alias — use $BIN instead"
  CLI="$BIN"
fi
if [ "$CLI" = "v77-remote" ] && ! chmod +x "$BINDIR/v77-remote"; then
  warn "could not make v77-remote executable — use $BIN instead"
  CLI="$BIN"
fi

# --- background service, anchored at the SYMLINK (stable across upgrades) ---
if [ "${V77_REMOTE_NO_SERVICE:-}" = "1" ]; then
  warn "V77_REMOTE_NO_SERVICE=1 — skipping service registration"
elif [ "$plat" = "macos" ]; then
  say "registering launchd agent"
  # service-install rewrites the plist + reload: the running daemon (any origin) is replaced by this one
  "$BINDIR/$BIN" service-install --apply --exec "$BINDIR/$BIN"
else
  if command -v systemctl >/dev/null 2>&1 && systemctl --user show-environment >/dev/null 2>&1; then
    say "registering systemd --user service"
    "$BINDIR/$BIN" service-install --apply --exec "$BINDIR/$BIN"
    # enable --now is a no-op on an already-running service; force onto the new binary
    say "restarting onto the new binary"
    systemctl --user restart "$BIN"
  else
    warn "no systemd --user session detected — skipping service registration"
    warn "start the daemon manually instead: $BINDIR/$BIN run"
  fi
fi

# --- migrate the legacy flat layout (pre-1.2.x installs at ~/.local/opt) ---
legacy="$HOME/.local/opt/$BIN"
if [ -d "$legacy" ]; then
  say "removing legacy install at $legacy (replaced by the versioned layout)"
  rm -rf "$legacy"
fi

# --- prune old versions (keep the newest 2; `head -n -N` is GNU-only, so count explicitly) ---
count="$(ls -1 "$ROOT/versions" 2>/dev/null | wc -l | tr -d ' ')"
if [ "${count:-0}" -gt 2 ]; then
  ls -1 "$ROOT/versions" | sort -t. -k1,1n -k2,2n -k3,3n | head -n "$((count - 2))" | while read -r old; do
    if [ "$old" != "$ver" ]; then
      rm -rf "$ROOT/versions/$old"
      say "pruned old version $old"
    fi
  done
fi

case ":$PATH:" in
  *":$BINDIR:"*) ;;
  *) warn "$BINDIR is not on PATH — add it:  echo 'export PATH=\"\$HOME/.local/bin:\$PATH\"' >> ~/.$(basename "${SHELL:-bash}")rc" ;;
esac

logs="journalctl --user -u $BIN -f"
[ "$plat" = "macos" ] && logs="tail -f ~/Library/Logs/v77-remote/daemon.err.log"
cat <<EOF

  Installed V77 Remote $VERSION (command: $CLI, daemon: $BIN)

  Next — guided setup (always-on agents, then pairing):

      $CLI setup

  Or just pair your phone:  $CLI pair   (prints a QR + 6-digit code)

  Logs:    $logs
  Upgrade: re-run this installer (V77 Remote has no automatic updates)
EOF

# --- offer the guided setup (RC agents + pairing) when a person is at the keyboard ---
# `curl | bash` leaves stdin on the pipe, so also accept a controlling terminal and read answers from it.
if [ "${V77_REMOTE_NO_SERVICE:-}" != "1" ] && [ "$plat" = "linux" ]; then
  tty_in=""
  if [ -t 0 ]; then tty_in="/dev/stdin"; elif [ -t 1 ] && [ -r /dev/tty ]; then tty_in="/dev/tty"; fi
  if [ -n "$tty_in" ]; then
    printf '\nRun the guided setup now (always-on agents + pairing)? [Y/n] '
    ans=""; read -r ans < "$tty_in" || true
    case "${ans:-y}" in
      [Nn]*) echo "Skipped. Run it any time:  $CLI setup" ;;
      *) "$BINDIR/$CLI" setup < "$tty_in" || warn "setup did not finish; run it again with:  $CLI setup" ;;
    esac
  fi
fi
