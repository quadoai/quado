#!/usr/bin/env bash
# The macOS .dmg, on a Mac (the macOS VM, through Jenkins, or by hand in its Terminal).
# With ~/.quado/mac.env on the Mac (never in the repo) it is signed and notarized:
#   export QUADO_MAC_SIGN_ID="Developer ID Application: Your Name (TEAMID)"
#   export QUADO_NOTARY_APPLE_ID="you@example.com"
#   export QUADO_NOTARY_PASSWORD="app specific password from account.apple.com"
#   export QUADO_NOTARY_TEAM_ID="TEAMID"
#   export QUADO_KEYCHAIN_PASSWORD="the Mac user's password" (signing over SSH needs the keychain open)
set -euo pipefail
cd "$(dirname "$0")/.."
[ -f "$HOME/.quado/mac.env" ] && . "$HOME/.quado/mac.env"
# Over SSH (Jenkins) the login keychain is locked, and signing needs it open.
[ -n "${QUADO_KEYCHAIN_PASSWORD:-}" ] && security unlock-keychain -p "$QUADO_KEYCHAIN_PASSWORD" "$HOME/Library/Keychains/login.keychain-db"
export QUADRANT_DESKTOP_ONLY=1
if [ -n "${QUADO_NOTARY_APPLE_ID:-}" ]; then
  ./gradlew --no-daemon :desktopApp:notarizeDmg
else
  echo "no ~/.quado/mac.env: building an unsigned .dmg for testing"
  ./gradlew --no-daemon :desktopApp:packageDmg
fi
ls desktopApp/build/compose/binaries/main*/dmg/*.dmg
