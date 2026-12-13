#!/usr/bin/env bash
# One-command iteration: build the release, install it, launch it, screenshot it.
#
#   scripts/ship.sh                 build + install on the emulator (in place) + launch + screenshot
#   scripts/ship.sh --phone         …and on the Pixel too
#   scripts/ship.sh --fresh         uninstall first (first-run flow: splash, onboarding, tour)
#   scripts/ship.sh --shot NAME     save the screenshot as shots/NAME.png (default: shots/latest.png)
#   scripts/ship.sh --no-launch     just build + install
#
# The APK is also copied to ~/Downloads/Quado-<version>.apk for sharing, and the Play
# bundle to ~/Downloads/Quado-<version>.aab for upload.
set -euo pipefail
cd "$(dirname "$0")/.."

PHONE_SERIAL="4B011FDAS003YW"
EMU="emulator-5554"
PKG="com.quado.app"
# The activity class keeps its original package; only the app id changed with the name.
ACTIVITY="com.quadrant.app.MainActivity"
fresh=0; phone=0; launch=1; shot="latest"
while [ $# -gt 0 ]; do
  case "$1" in
    --fresh) fresh=1 ;;
    --phone) phone=1 ;;
    --no-launch) launch=0 ;;
    --shot) shot="$2"; shift ;;
    *) echo "unknown flag $1"; exit 2 ;;
  esac
  shift
done

# Stop here if the build fails; never push a stale APK.
# The model is a Play asset pack (:modelpack), so the build is the Play bundle (.aab) and the
# APK for direct installs is the universal one bundletool makes from it, model folded back in.
if ! ./gradlew :androidApp:bundleRelease -q >/tmp/quado-build.log 2>&1; then
  grep -v "WARNING: R8" /tmp/quado-build.log | grep -E "^e:|ERROR|What went wrong" -A 3 | head -30
  echo "BUILD FAILED"; exit 1
fi
aab="androidApp/build/outputs/bundle/release/androidApp-release.aab"
bundletool="$HOME/.local/share/bundletool/bundletool.jar"
[ -f "$bundletool" ] || { echo "bundletool missing at $bundletool"; exit 1; }
ks() { grep -oP "^$1=\K.*" keystore.properties; }
# On the build disk, not /tmp (RAM-backed here), and always cleared afterwards — each run
# leaves ~1.2 GB behind otherwise, and twelve of them filled /tmp.
work="androidApp/build/ship-work"
rm -rf "$work"; mkdir -p "$work"
trap 'rm -rf "$work"' EXIT
java -jar "$bundletool" build-apks --mode=universal --bundle="$aab" --output="$work/u.apks" \
  --ks="$(ks storeFile)" --ks-pass=pass:"$(ks storePassword)" \
  --ks-key-alias="$(ks keyAlias)" --key-pass=pass:"$(ks keyPassword)" >/dev/null
unzip -q -o "$work/u.apks" universal.apk -d "$work"
apk="$work/universal.apk"
[ -f "$apk" ] || { echo "no APK"; exit 1; }
ver=$(scripts/version.sh)
cp "$apk" ~/Downloads/Quado-"$ver".apk
cp "$aab" ~/Downloads/Quado-"$ver".aab
echo "built $ver → ~/Downloads/Quado-$ver.apk (direct) and .aab (Play)"

install_to() {
  local serial="$1"
  if ! adb -s "$serial" get-state >/dev/null 2>&1; then echo "  $serial: not connected, skipped"; return; fi
  if [ $fresh = 1 ]; then adb -s "$serial" uninstall "$PKG" >/dev/null 2>&1 || true; fi
  adb -s "$serial" install -r -d "$apk" 2>&1 | tail -1 | sed "s/^/  $serial: /"
}

targets=("$EMU")
[ $phone = 1 ] && targets+=("$PHONE_SERIAL")
for t in "${targets[@]}"; do install_to "$t"; done

if [ $launch = 1 ] && adb -s "$EMU" get-state >/dev/null 2>&1; then
  adb -s "$EMU" shell am start -n "$PKG/$ACTIVITY" >/dev/null 2>&1
  sleep 4
  mkdir -p shots
  adb -s "$EMU" exec-out screencap -p > "shots/$shot.png"
  echo "screenshot → shots/$shot.png"
fi
