## What & why

<!-- One or two sentences; link the issue if there is one (Fixes #123). -->

## Checklist

- [ ] `./gradlew :protocol:jvmTest :daemon:test :mobile:androidApp:assembleDebug` passes locally
- [ ] If this touches `:protocol`: the wire format stays backward-compatible, the daemon and the apps update on independent schedules
- [ ] If this touches user-facing docs: README updated
