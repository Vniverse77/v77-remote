# Android release signing

## Why
Android only installs an update if it is signed with the same key as the installed app. Until now the APK was
signed with the build machine's auto-generated **debug key**: it is not under the owner's control, not backed up on
purpose, and anyone holding that machine's file could sign a fake "update". A real key, created and kept by the
owner, fixes that. It must never be replaced afterwards (a new key means every user must uninstall and pair again).

## Create the key (owner, once, in his own terminal, on the build machine)
```
scripts/android-keygen.sh
```
It refuses synced folders (`~/Projects`, `~/Documents`, `~/Sync`, Syncthing folders) and refuses to overwrite an
existing key. keytool asks for the password itself (no echo). Result:

- file `~/.config/v77-remote-release/v77-remote-release.p12` (PKCS12, mode 600, directory mode 700)
- RSA 4096, valid 100 years, alias `v77remote`, DN `CN=V77 Remote, O=Vniverse77` (no personal data)
- one password for store and key (PKCS12 default); keep it in the password manager, never in the repo

The plain command it wraps:
```
keytool -genkeypair -v -storetype PKCS12 -keystore ~/.config/v77-remote-release/v77-remote-release.p12 \
  -alias v77remote -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=V77 Remote, O=Vniverse77"
```

## Backups (do this immediately)
Two offline copies of the `.p12` AND the password (in the password manager): for example an encrypted USB stick
plus a second encrypted medium kept elsewhere. Never in the repo, Syncthing or any cloud folder. If the key or the
password is lost, installed apps can never be updated again.

## Build a signed release APK
On the build machine (Thanos), in a real terminal:
```
scripts/release-android.sh 0.3.0
```
It reads the key from the environment (defaults match the keygen script) and asks for the password once, hidden:

| variable | meaning | default |
|---|---|---|
| `V77_ANDROID_KEYSTORE` | path to the `.p12` | `~/.config/v77-remote-release/v77-remote-release.p12` |
| `V77_ANDROID_KEY_ALIAS` | key alias | `v77remote` |
| `V77_ANDROID_KS_PASS` | password (store and key) | asked; set it only for non-interactive runs |

`mobile/androidApp/build.gradle.kts` creates the `release` signing config only from those variables. If they are not
set, `assembleRelease` produces an UNSIGNED APK (F-Droid and other packagers sign it themselves) and logs a
line saying so; it never falls back to the debug key. `scripts/release-android.sh` refuses to run without the
key, so our own releases are always signed. Debug builds are unchanged
(they keep using the debug key). Release builds do not use R8/minify (as upstream), so there are no keep rules to
maintain. Output: `mobile/androidApp/build/outputs/apk/release/v77-remote-X.Y.Z-android.apk`, verified at the end with
`apksigner verify --print-certs`.

## Publish the fingerprint
The script prints `Signer #1 certificate SHA-256`. Publish that value next to the download (release notes, website).
It is identical for every release signed with this key, so users can compare it with
`apksigner verify --print-certs <apk>`. Anytime from the key itself:
```
keytool -list -v -storetype PKCS12 -keystore ~/.config/v77-remote-release/v77-remote-release.p12 -alias v77remote | grep SHA256
```

## One-time switch for existing installs
A phone that has the app from a debug-signed APK cannot be updated by a release-signed APK (different certificate):
Android refuses with "app not installed / signatures do not match". Once:

1. Uninstall V77 Remote on the phone. App data and the pairing identity on the phone are removed.
2. Install the release-signed APK.
3. Pair again with `v77-remote pair` on the computer (the old phone entry can be removed with `v77-remote devices`).

Every later release signed with the same key updates in place.

## Verify the official APK
Official release APKs are signed with the V77 Remote release key. Its certificate SHA-256 fingerprint is:

```
41:37:ED:76:1E:E9:95:64:8A:68:85:41:92:DD:E2:E3:13:84:AF:8E:15:11:F4:63:98:82:1F:5E:B0:97:98:46
```

Check an APK you downloaded (`apksigner` is in the Android SDK build-tools):
```
apksigner verify --print-certs v77-remote-X.Y.Z-android.apk | grep "SHA-256"
```
The `Signer #1 certificate SHA-256 digest` line must equal the fingerprint above (apksigner prints it as lowercase
hex without colons). If it does not match, do not install the file.
