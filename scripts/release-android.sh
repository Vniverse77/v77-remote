#!/usr/bin/env bash
# V77 Remote: build the SIGNED release APK (run on the build machine, e.g. Thanos, in a real terminal).
# Usage: scripts/release-android.sh X.Y.Z
# Env (all optional, defaults match scripts/android-keygen.sh):
#   V77_ANDROID_KEYSTORE   default ~/.config/v77-remote-release/v77-remote-release.p12
#   V77_ANDROID_KEY_ALIAS  default v77remote
#   V77_ANDROID_KS_PASS    leave unset: asked once (hidden). Set only for non-interactive runs.
# The password reaches Gradle and apksigner through the environment only, never a command line or a log.
set -euo pipefail
VER="${1:?usage: scripts/release-android.sh X.Y.Z}"
cd "$(dirname "$0")/.."

export V77_ANDROID_KEYSTORE="${V77_ANDROID_KEYSTORE:-$HOME/.config/v77-remote-release/v77-remote-release.p12}"
export V77_ANDROID_KEY_ALIAS="${V77_ANDROID_KEY_ALIAS:-v77remote}"
[[ -f "$V77_ANDROID_KEYSTORE" ]] || { echo "keystore not found: $V77_ANDROID_KEYSTORE (create it with scripts/android-keygen.sh)"; exit 2; }
if [[ -z "${V77_ANDROID_KS_PASS:-}" ]]; then
  [[ -t 0 ]] || { echo "need a terminal to ask the keystore password (or export V77_ANDROID_KS_PASS)"; exit 2; }
  read -rsp "Android release keystore password: " V77_ANDROID_KS_PASS; echo
fi
export V77_ANDROID_KS_PASS

./gradlew --no-daemon -PappVersion="$VER" :mobile:androidApp:assembleRelease

OUTDIR="mobile/androidApp/build/outputs/apk/release"
APK="$(ls "$OUTDIR"/*.apk | head -1)"
OUT="$OUTDIR/v77-remote-$VER-android.apk"
[[ "$APK" == "$OUT" ]] || cp "$APK" "$OUT"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
[[ -d "$SDK/build-tools" ]] && PATH="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1):$PATH"
command -v apksigner >/dev/null || { echo "apksigner not found (Android SDK build-tools)"; exit 3; }
apksigner verify --verbose --print-certs "$OUT" | tee "$OUT.certs.txt" | grep -E "Verified using|Signer #1 certificate (DN|SHA-256)"
echo
echo "APK: $OUT"
echo "Publish the SHA-256 above next to the download; it is the same for every release signed with this key."
