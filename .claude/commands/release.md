---
description: Ship a Quado release everywhere (phone, desktops, site) the way this repo does it
argument-hint: X.Y.Z
---
Release Quado $ARGUMENTS. Follow CLAUDE.md "Build, ship, release" exactly:

1. Run `tools/quado-suites.sh` if anything under `shared/` changed since the last tag; stop and report on any new failure (compare against the last tag with `BASE=<last tag>` when unsure).
2. Add the release to `WhatsNew.releases` (plain points for people, no dashes), then `scripts/bump.sh $ARGUMENTS`.
3. `scripts/ship.sh --no-launch` (emulator). Never ship an APK from `assembleRelease`.
4. Commit, `git tag v$ARGUMENTS`, push `main` and that one tag. Never `git push --tags`.
5. Only if the user said the VMs are up: `scripts/release.sh`, then give the user the Linux `sudo dnf upgrade` line it prints.
6. Ask the user to plug in the Pixel, then `adb -s 4B011FDAS003YW install -r ~/Downloads/Quado-$ARGUMENTS.apk`.
7. Update the Quado reminders memory with what shipped and what still needs a check on a real device.
