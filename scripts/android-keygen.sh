#!/usr/bin/env bash
# V77 Remote: create the Android RELEASE signing key. Run by the OWNER in his own terminal, on the build machine.
# keytool asks for the password itself (no echo); it never touches the command line, a log or an env var.
# Key: RSA 4096, PKCS12, validity 100 years, alias "v77remote", DN without personal data.
# Usage: scripts/android-keygen.sh        (env: V77_KEYSTORE_DIR to change the dir, default ~/.config/v77-remote-release)
set -euo pipefail
command -v keytool >/dev/null || { echo "keytool not found (install a JDK)"; exit 1; }

DIR="${V77_KEYSTORE_DIR:-$HOME/.config/v77-remote-release}"
KS="$DIR/v77-remote-release.p12"
ALIAS="v77remote"

# refuse synced / cloud / repo locations
real="$(realpath -m "$DIR")"
blocked=("$HOME/Projects" "$HOME/Documents" "$HOME/Sync" "$HOME/Dropbox" "$HOME/Insync" "$HOME/Google Drive")
if [[ -f "$HOME/.config/syncthing/config.xml" ]]; then   # folder paths only, nothing else is read
  while IFS= read -r p; do p="${p/#\~/$HOME}"; [[ -n "$p" ]] && blocked+=("$p"); done \
    < <(grep -o '<folder [^>]*path="[^"]*"' "$HOME/.config/syncthing/config.xml" | sed 's/.*path="//; s/"$//')
fi
for b in "${blocked[@]}"; do
  b="$(realpath -m "$b")"
  if [[ "$real" == "$b" || "$real" == "$b"/* ]]; then
    echo "REFUSED: $real is inside a synced/cloud/repo folder ($b). Use the default ~/.config/v77-remote-release."; exit 1
  fi
done

[[ ! -e "$KS" ]] || { echo "REFUSED: $KS already exists. Never overwrite a release key. Move it away yourself if you are sure."; exit 1; }
mkdir -p "$DIR"; chmod 700 "$DIR"

echo "Creating the V77 Remote release key at: $KS"
echo "keytool will ask for a password twice. Use a long unique one and store it in your password manager."
echo
umask 077
keytool -genkeypair -v -storetype PKCS12 -keystore "$KS" -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=V77 Remote, O=Vniverse77"
chmod 600 "$KS"

echo
echo "=== Certificate SHA-256 fingerprint (publish this; users verify against it) ==="
echo "(keytool asks for the password once more)"
keytool -list -v -storetype PKCS12 -keystore "$KS" -alias "$ALIAS" | grep -E 'SHA256:|Valid from'
cat <<MSG

NOW, before anything else, make 2 OFFLINE backups of:
  $KS
  + the password (in a password manager)
Examples: an encrypted USB stick, plus an encrypted copy in a second place.
NEVER put them in the repo, Syncthing, or any cloud folder. If the key or password is lost, installed
apps can never be updated again (see docs/v77/android-signing.md).
MSG
