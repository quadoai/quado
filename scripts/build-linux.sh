#!/usr/bin/env bash
# The Linux desktop installers, built on this computer (no GitHub, no cloud):
#   .rpm always (Fedora, Nobara, openSUSE); .deb too when dpkg is installed (sudo dnf install dpkg).
# Copied to ~/Downloads/Quado-<version>.rpm / .deb.
set -euo pipefail
cd "$(dirname "$0")/.."
ver=$(scripts/version.sh)
./gradlew :desktopApp:packageRpm -q
cp desktopApp/build/compose/binaries/main/rpm/*.rpm ~/Downloads/Quado-"$ver".rpm
echo "rpm → ~/Downloads/Quado-$ver.rpm"
if command -v dpkg-deb >/dev/null; then
  ./gradlew :desktopApp:packageDeb -q
  cp desktopApp/build/compose/binaries/main/deb/*.deb ~/Downloads/Quado-"$ver".deb
  echo "deb → ~/Downloads/Quado-$ver.deb"
else
  echo "no .deb: install dpkg first (sudo dnf install dpkg)"
fi
