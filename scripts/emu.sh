#!/usr/bin/env bash
# Boot the headless `pixel` AVD and wait until it has finished booting.
# Usage: scripts/emu.sh
set -euo pipefail
SDK="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
if adb devices | grep -q '^emulator-'; then echo "emulator already running"; exit 0; fi
nohup "$SDK/emulator/emulator" -avd pixel -no-window -gpu swiftshader_indirect -no-snapshot-save \
  >/tmp/quadrant-emulator.log 2>&1 &
echo "booting…"
until adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | grep -q 1; do sleep 3; done
echo "emulator ready"
