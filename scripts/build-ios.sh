#!/usr/bin/env bash
# The iPhone app, on a Mac with Xcode (the macOS VM, through Jenkins, or by hand in its Terminal):
# archives iosApp, signs it for the App Store and uploads it to TestFlight.
# The App Store Connect API key stays on the Mac, in ~/.quado/ios.env (never in the repo), with
#   export QUADO_KEYCHAIN_PASSWORD="the Mac user's password" (signing over SSH needs the keychain open)
#   export QUADO_TEAM_ID="TEAMID"
#   export QUADO_ASC_KEY_ID="ABC123XYZ"
#   export QUADO_ASC_ISSUER_ID="69a6de7e-...."
#   export QUADO_ASC_KEY_PATH="$HOME/.quado/AuthKey_ABC123XYZ.p8"
#   scripts/build-ios.sh            archive and upload to TestFlight
#   scripts/build-ios.sh --no-upload archive and export the .ipa only
set -euo pipefail
cd "$(dirname "$0")/.."
[ -d iosApp ] || { echo "iosApp isn't in the repo yet (docs/workflow.md, part 5)"; exit 1; }
[ -f "$HOME/.quado/ios.env" ] && . "$HOME/.quado/ios.env"
: "${QUADO_TEAM_ID:?set it in ~/.quado/ios.env}"
# Over SSH (Jenkins) the login keychain is locked, and signing needs it open.
[ -n "${QUADO_KEYCHAIN_PASSWORD:-}" ] && security unlock-keychain -p "$QUADO_KEYCHAIN_PASSWORD" "$HOME/Library/Keychains/login.keychain-db"
upload=1; [ "${1:-}" = "--no-upload" ] && upload=0
ver=$(scripts/version.sh); build=$(scripts/version.sh --build)
out=build/ios; rm -rf "$out"; mkdir -p "$out/out"
auth=()
if [ -n "${QUADO_ASC_KEY_ID:-}" ]; then
  auth=(-allowProvisioningUpdates -authenticationKeyPath "$QUADO_ASC_KEY_PATH"
        -authenticationKeyID "$QUADO_ASC_KEY_ID" -authenticationKeyIssuerID "$QUADO_ASC_ISSUER_ID")
fi
echo "== Archiving Quado $ver ($build) for iPhone"
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Release \
  -destination 'generic/platform=iOS' -archivePath "$out/Quado.xcarchive" \
  DEVELOPMENT_TEAM="$QUADO_TEAM_ID" MARKETING_VERSION="$ver" CURRENT_PROJECT_VERSION="$build" \
  "${auth[@]}" archive | tail -5
dest=export; [ $upload = 1 ] && dest=upload
cat > "$out/ExportOptions.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>method</key><string>app-store-connect</string>
  <key>destination</key><string>$dest</string>
  <key>teamID</key><string>$QUADO_TEAM_ID</string>
  <key>signingStyle</key><string>automatic</string>
  <key>manageAppVersionAndBuildNumber</key><false/>
</dict></plist>
PLIST
echo "== Exporting ($dest)"
xcodebuild -exportArchive -archivePath "$out/Quado.xcarchive" -exportPath "$out/out" \
  -exportOptionsPlist "$out/ExportOptions.plist" "${auth[@]}" | tail -5
[ $upload = 1 ] && echo "uploaded $ver ($build): it shows in TestFlight once Apple has processed it (5 to 30 minutes)"
ls "$out/out" 2>/dev/null || true
