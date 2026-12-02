Title: New app: V77 Remote

## Abstract for new app inclusion

### Please introduce the functions and usage of your app in summary, and also attach some screenshots.

V77 Remote is an Android client for driving command line coding agents (Claude Code, OpenAI Codex, Google Antigravity preview and others) that run on the user's own Linux computer. The agent stays on the computer; the phone shows the output, answers permission prompts, continues sessions and shows diffs.

The phone connects directly to a small daemon on the user's computer over Tailscale. There is no hosted relay, no account and no server run by the developer. Traffic is end-to-end encrypted. Pairing is done by scanning a QR code printed by the daemon. The app contains no analytics, crash reporting, ads or push service, and no Google services. A built-in demo mode ("Explore the demo instead") lets reviewers look at the UI without a computer.

Screenshots are in the upstream repo under `fastlane/metadata/android/en-US/images/phoneScreenshots/`.

### Please elaborate why you wrote this app. Please highlight the unique functions it provides over other similar apps in F-Droid.

I wanted to follow and approve my own agent sessions from the phone without sending anything through a third party server. This is a fork of Pairlet by heypandax (MIT, original copyright notice kept in LICENSE). The fork removes Firebase, analytics and the hosted relay, and restricts connections to Tailscale addresses (100.64.0.0/10, fd7a:115c:a1e0::/48, `*.ts.net`). I am not aware of another app on F-Droid that remote-controls coding agents with an approval workflow.

## Disclosures

* **AI assistance:** This fork was developed with the help of AI coding assistants (Claude); every change was reviewed and tested by the maintainer. Many commits carry `Co-Authored-By` trailers saying so. The upstream Pairlet part of the history is human-written.
* **Fork:** upstream is https://github.com/heypandax/pairlet (MIT). The app has its own name, application id (`com.vniverse77.v77remote`), icon and metadata.
* **Companion software:** the app needs the V77 Remote daemon (same repo, JVM, MIT) on a Linux computer. It is open source and documented in the README; without it only the demo mode works.
* **Network:** the app connects only to the computer the user paired it with, reached through the user's own Tailscale network. It makes no other connections. Tailscale is a separate app the user installs; its coordination service is proprietary, but V77 Remote does not talk to it and does not bundle it. The user can use a self-hosted Headscale coordination server instead, because the app only needs routable tailnet addresses.

## Anti-features

None declared. Reasoning, for the reviewers to correct if they disagree:

* NonFreeNet: the app does not depend on a proprietary network service of its own; it connects to the user's own computer. It needs a VPN overlay that the user provides (Tailscale or a Headscale server).
* Tracking: none. No analytics SDK is in the build (the `Telemetry` facade is a no-op on Android, see `mobile/composeApp/src/androidMain/.../Telemetry.android.kt`).
* NonFreeDep / NonFreeAdd / NonFreeAssets: none known. Dependencies come from Maven Central and Google Maven; the project is MIT; icon and graphics are original.
* Tethered network services: not applicable, there is no developer-run server.

## Build notes

* Gradle (AGP 9, Kotlin Multiplatform, JDK 17), module `mobile/androidApp`, version passed with `-PappVersion` (in newer tags it is also in the root `gradle.properties`, together with `appVersionCode`, which is what `UpdateCheckData` reads).
* `dependenciesInfo` is disabled for APK and bundle.
* The only prebuilt binary in the repository is `gradle/wrapper/gradle-wrapper.jar`.
* Reproducible builds: not enabled in this MR (the release key is held by the maintainer and a byte-identical rebuild has not been verified yet). F-Droid signs the APK. Users of the GitHub APK have to reinstall to switch channel. I can add `Binaries` / `AllowedAPKSigningKeys` once a rebuild is verified.

## Checklist

### Policy

* [x] The app complies with the inclusion policy (FLOSS, no tracking, no non-free dependencies as far as I can tell).
* [x] The original app author (of this fork) is the submitter.
* [x] The upstream repo contains Fastlane metadata (`fastlane/metadata/android`, locales en-US and tr-TR) with summary, description, icon, feature graphic, 4 screenshots and changelogs.

### Docs / MR setup / Metadata

* [x] Read the guides and the Build Metadata Reference. `fdroid lint`, `fdroid readmeta` and `fdroid rewritemeta` pass locally.
* [x] Title follows "New app: app name". One app in this MR.
* [x] Metadata is `metadata/com.vniverse77.v77remote.yml`, LF endings, no summary/description/images in it.
* [x] Releases are tagged, `AutoUpdateMode: Version`, `UpdateCheckMode: Tags`.
* [x] Issue tracker and AuthorName are set.
* [ ] Reproducible builds: not enabled, see build notes.
* [x] Only the latest version is listed; commit is the full hash.

Closes rfp#<RFP issue number, if one exists, otherwise remove this line>

/label ~"New App"
