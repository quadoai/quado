#!/usr/bin/env bash
# Sets Quado's version for every platform and moves the build number up by one:
#   scripts/bump.sh 7.7.9
# Android's versionCode, the desktop installers and the iOS app all read these two lines, so a
# release is one bump. The What's New entry (shared/.../WhatsNew.kt) is still written by hand.
set -euo pipefail
cd "$(dirname "$0")/.."
new="${1:?usage: scripts/bump.sh X.Y.Z}"
[[ "$new" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "the version is three numbers, like 7.7.9"; exit 2; }
old=$(scripts/version.sh); build=$(( $(scripts/version.sh --build) + 1 ))
sed -i "s/^quado.version=.*/quado.version=$new/; s/^quado.build=.*/quado.build=$build/" gradle.properties
echo "$old → $new (build $build)"
grep -q "\"$new\"" shared/src/commonMain/kotlin/com/quadrant/core/data/WhatsNew.kt || echo "reminder: add $new to WhatsNew.kt"
