#!/usr/bin/env bash
# One command after a push: build every desktop installer on Jenkins and install it everywhere it can.
#
#   scripts/release.sh               build on every connected machine, install on the Mac and Windows VMs
#   scripts/release.sh --no-mac      ...leaving a machine out (any build-all.sh flag passes through)
#   scripts/release.sh --install-only   skip the build, install what is already in ~/Downloads/Quado-<ver>/
#
# What it does not do on its own:
#   Linux    installing an rpm needs sudo, so it prints the one line to run in your own terminal.
#   Android  goes through scripts/ship.sh (emulator first, then --phone), never straight to the Pixel.
#   iPhone   TestFlight, once the App Store Connect key exists.
# Needs: the code pushed to GitHub main (Jenkins builds that), both VMs running, ~/.config/quado/jenkins.env.
set -euo pipefail
cd "$(dirname "$0")/.."
ver=$(scripts/version.sh)
out="$HOME/Downloads/Quado-$ver"
build=1; pass=()
for a in "$@"; do
  case "$a" in
    --install-only) build=0 ;;
    *) pass+=("$a") ;;
  esac
done
skip() { for a in "${pass[@]}"; do [ "$a" = "--no-$1" ] && return 0; done; return 1; }

if [ $build = 1 ]; then
  git fetch -q origin main
  if [ -n "$(git status --porcelain --untracked-files=no)" ] || [ "$(git rev-parse HEAD)" != "$(git rev-parse origin/main)" ]; then
    echo "Commit and push first: Jenkins builds GitHub main, not this folder."; exit 1
  fi
  scripts/build-all.sh --no-android --no-ios "${pass[@]}"
fi

set -a; . "$HOME/.config/quado/jenkins.env"; set +a
J=http://127.0.0.1:8080
jenkins() { curl -sf -u "$JENKINS_USER:$JENKINS_TOKEN" "$@"; }
online() {
  jenkins "$J/computer/$1/api/json?tree=offline" | grep -q '"offline":false'
}

# Windows: runs msiexec on the VM through its Jenkins agent. The msi installs per user with a fixed
# upgrade id, so /qn replaces the old version without asking for admin.
if ! skip windows; then
  if online windows-vm; then
    crumb=$(jenkins "$J/crumbIssuer/api/json" | python3 -c 'import json,sys;d=json.load(sys.stdin);print(d["crumbRequestField"]+":"+d["crumb"])')
    ps="\$m = Get-ChildItem -Path C:\\jenkins -Recurse -Filter 'Quado-$ver.msi' -ErrorAction SilentlyContinue | Select-Object -First 1; if (-not \$m) { 'no msi for $ver on the VM'; exit }; Get-Process -Name Quado -ErrorAction SilentlyContinue | Stop-Process -Force; \$p = Start-Process msiexec.exe -ArgumentList '/i', ('\"' + \$m.FullName + '\"'), '/qn', '/norestart' -Wait -PassThru; 'msiexec exit ' + \$p.ExitCode; Get-ItemProperty HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\* -ErrorAction SilentlyContinue | Where-Object { \$_.DisplayName -like '*Quado*' } | ForEach-Object { 'installed ' + \$_.DisplayName + ' ' + \$_.DisplayVersion }"
    enc=$(printf '%s' "$ps" | iconv -t UTF-16LE | base64 -w0)
    groovy="def ch = jenkins.model.Jenkins.instance.getComputer('windows-vm').getChannel()
def out = new ByteArrayOutputStream()
new hudson.Launcher.RemoteLauncher(hudson.model.TaskListener.NULL, ch, false).launch().cmds('powershell','-NoProfile','-EncodedCommand','$enc').stdout(out).join()
println out.toString()"
    echo "== Windows"
    jenkins -H "$crumb" --data-urlencode "script=$groovy" "$J/scriptText" | grep -E "^(msiexec|installed|no msi)" | sed 's/^/  /'
  else
    echo "== Windows: VM not connected, skipped"
  fi
fi

# Mac: copies the dmg over SSH and replaces Quado.app where it already lives (/Applications if new).
if ! skip mac; then
  dmg=$(ls "$out"/*.dmg 2>/dev/null | head -1 || true)
  if [ -z "$dmg" ]; then
    echo "== Mac: no dmg in $out, skipped"
  elif ! ssh -o ConnectTimeout=5 mac true 2>/dev/null; then
    echo "== Mac: VM not reachable, skipped"
  else
    echo "== Mac"
    scp -q "$dmg" mac:/tmp/Quado.dmg
    ssh mac 'set -e
      dest=$(ls -d "$HOME/Desktop/Quado.app" /Applications/Quado.app 2>/dev/null | head -1); dest=${dest:-/Applications/Quado.app}
      pkill -x Quado 2>/dev/null || true
      mnt=$(hdiutil attach -nobrowse -noverify /tmp/Quado.dmg | grep -o "/Volumes/.*" | head -1)
      rm -rf "$dest"; ditto "$mnt/Quado.app" "$dest"
      hdiutil detach -quiet "$mnt"; rm -f /tmp/Quado.dmg
      echo "  installed $(defaults read "$dest/Contents/Info" CFBundleShortVersionString) at $dest"'
  fi
fi

if ! skip linux; then
  rpm=$(ls "$out"/*.rpm 2>/dev/null | head -1 || true)
  [ -n "$rpm" ] || rpm="$HOME/Downloads/Quado-$ver.rpm"
  echo "== Linux: run this in your own terminal (sudo needs it):"
  echo "  sudo dnf upgrade '$rpm'"
fi
echo "== Android: scripts/ship.sh (emulator check), then scripts/ship.sh --phone"
