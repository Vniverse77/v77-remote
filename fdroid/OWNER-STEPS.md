# Owner steps: submit V77 Remote to F-Droid

Do these yourself. Nothing here has been pushed, tagged or opened for you.

## 0. Before you start

1. Merge `feat/fdroid` into main (together with the other branches you want in the release).
2. Bump the version everywhere for the release you want F-Droid to build, for example 0.3.0: the `appVersion` and `appVersionCode` lines in `gradle.properties` (0.3.0 -> 300; the formula is major*10000+minor*100+patch, so 0.3.0 gives 300) and whatever your release script already bumps. Add `fastlane/metadata/android/*/changelogs/300.txt`.
3. Create an annotated tag on main and push it: `git tag -a v0.3.0 -m "V77 Remote 0.3.0"` then `git push origin main v0.3.0`. F-Droid needs the fastlane metadata to be part of the tagged commit.
4. Get the full commit hash: `git rev-parse v0.3.0^{commit}`.
5. Edit `fdroid/com.vniverse77.v77remote.yml`: set `versionName`, `versionCode`, `commit` (full hash), `CurrentVersion`, `CurrentVersionCode`. Delete the `gradleprops` block (the tag now carries the version in `gradle.properties`). If you keep the 0.2.2 build in the test, `gradleprops: appVersion=0.2.2` is required for it.
6. Optional but recommended: look at the screenshots in `fastlane/metadata/android/en-US/images/phoneScreenshots/` once more and edit the AI disclosure sentence in `MR-description.md` as you like (keep it truthful).

## 1. Accounts and fork

1. Create or log in to a GitLab.com account (https://gitlab.com).
2. Open https://gitlab.com/fdroid/fdroiddata and click **Fork** (top right). Choose your own namespace, visibility **Public**, keep the project name, click **Fork project**.
3. Do not protect your branch (Settings > Repository > Protected branches).

## 2. Add the metadata

Easiest through the web editor, no git needed:

1. In your fork, make a new branch: left menu **Code > Branches > New branch**, name `com.vniverse77.v77remote`, based on `master`.
2. On that branch open the `metadata` folder, click the **+** menu > **New file**, name it exactly `metadata/com.vniverse77.v77remote.yml`.
3. Paste the content of `fdroid/com.vniverse77.v77remote.yml`. Commit message: `New app: V77 Remote`. Commit to the branch `com.vniverse77.v77remote`.

Or with git on your computer:

```
git clone https://gitlab.com/<you>/fdroiddata.git && cd fdroiddata
git checkout -b com.vniverse77.v77remote
cp /path/to/v77-remote/fdroid/com.vniverse77.v77remote.yml metadata/
git add metadata/com.vniverse77.v77remote.yml
git commit -m "New app: V77 Remote"
git push -u origin com.vniverse77.v77remote
```

## 3. Open the merge request

1. GitLab shows a banner "Create merge request" after the push. Click it (or Merge requests > New).
2. Source: your fork, branch `com.vniverse77.v77remote`. Target: `fdroid/fdroiddata`, branch `master`.
3. Title: `New app: V77 Remote`. Pick the **Default** template if it is not loaded, and fill the description from `fdroid/MR-description.md` (tick the boxes that are true).
4. Leave "Allow commits from members who can merge to the target branch" ticked, so maintainers can fix small things. Leave the squash option as it is. Submit.
5. If an RFP issue exists, or if you want one: you may open one at https://gitlab.com/fdroid/rfp/-/issues (optional; the MR alone is enough), then reference it in `Closes rfp#NNN`.

## 4. The pipeline and reviewers

* A CI pipeline starts. Open the **Pipelines** tab and the **Reports** tab. Fix every error. Read warnings and either fix or explain them in a comment. If GitLab asks you for a phone number or a credit card, do not give any, write a comment in the MR instead; the maintainers can trigger the CI.
* To fix something: change the file on your branch (web editor or push). The MR updates itself and CI re-runs. Do not rebase unless there is a conflict.
* Reviewers (fdroid-bot, then a human) comment on the MR. Answer each comment briefly and honestly, click **Resolve thread** when you have done what they asked. Typical questions: why Tailscale counts or not as a non-free network service, the AI disclosure, reproducible builds, license of dependencies, the gradle wrapper jar. Be patient: reviews take days to weeks.
* If asked about AI use, repeat the statement from the MR description. Do not deny or minimise it.
* If they ask you to remove something from the app (for example a non-free dependency), do it in the v77-remote repo, make a new tag, update `commit`/`versionName`/`versionCode` in the MR.
* After the merge the app shows up on f-droid.org in 1 to 3 days. New releases are then picked up from new `v*` git tags automatically (check `gradle.properties` is bumped in each release).

## 5. After inclusion

* Users who installed the GitHub APK cannot update to the F-Droid build (different signing key). They have to uninstall first. Say so in the README.
* To get the same signature on both channels later, enable reproducible builds (`Binaries` and `AllowedAPKSigningKeys` in the yml) in a follow-up MR.

## Planned v0.3.0 entry in the yml (replace the v0.2.2 test entry)

```
Builds:
  - versionName: 0.3.0
    versionCode: 300
    commit: <full hash of v0.3.0^{commit}>
    subdir: mobile/androidApp
    gradle:
      - yes

CurrentVersion: 0.3.0
CurrentVersionCode: 300
```

Only the latest version should stay in the file for a new-app MR. The v0.2.2 entry is only what was used for the local test build.

## Important: v0.2.2 cannot be accepted, v0.3.0 can

The v0.2.2 APK bundles Google ML Kit (through the qr-kit library) and Play Services pieces. F-Droid's APK scanner reports 2761 problems on it. Branch feat/fdroid replaces the Android QR scanner with CameraX + ZXing; after that the scanner reports nothing. So the first tag you submit must contain this branch (v0.3.0). The v0.2.2 entry in the draft yml exists only because its source scan and its build pass; its APK scan does not.

The prebuild line in the yml removes the Gradle foojay toolchain plugin and the JetBrains maven repo (desktop only) from settings.gradle.kts, because the F-Droid scanner rejects both. The rm line removes support/openclaw (a package.json without lockfile). If you do not want to patch at build time, remove these things from the repo in a later release and drop the lines.
