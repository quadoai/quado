#!/usr/bin/env bash
# Every installer from one command, through Jenkins on this PC:
#   scripts/build-all.sh             builds on every machine that is connected right now
#   scripts/build-all.sh --no-ios    ...leaving one out (--no-linux --no-android --no-windows --no-mac --no-ios)
# It ticks only the platforms whose machine is online (open the VMs first), waits for the run, and
# downloads every installer to ~/Downloads/Quado-<version>/. The iOS build also goes to TestFlight.
# Jenkins builds what is pushed to GitHub's main, so push first.
# Needs ~/.config/quado/jenkins.env (never in the repo):
#   JENKINS_USER=your Jenkins user name
#   JENKINS_TOKEN=an API token (Jenkins → your name → Security → API Token → Add new token)
set -euo pipefail
cd "$(dirname "$0")/.."
J="${JENKINS_URL:-http://127.0.0.1:8080}"; JOB="$J/job/Quado"
env="$HOME/.config/quado/jenkins.env"
[ -f "$env" ] || { echo "make $env first (see the top of this script)"; exit 1; }
. "$env"; auth=(-g -u "$JENKINS_USER:$JENKINS_TOKEN")  # -g: the API's tree=a[b] is not a curl pattern
declare -A want=([LINUX]=1 [ANDROID]=1 [WINDOWS]=1 [MAC]=1 [IOS]=1)
for a in "$@"; do k=$(echo "${a#--no-}" | tr a-z A-Z); [ -n "${want[$k]+x}" ] || { echo "unknown $a"; exit 2; }; want[$k]=0; done

git fetch -q origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || echo "note: this PC's main isn't what GitHub has; Jenkins builds GitHub's"
ver=$(scripts/version.sh)

# Which machines are connected: a label with an online node.
online=$(curl -fsS "${auth[@]}" "$J/computer/api/json?tree=computer[offline,assignedLabels[name]]" |
  jq -r '.computer[] | select(.offline|not) | .assignedLabels[].name')
has() { grep -qx "$1" <<<"$online"; }
has linux || { want[LINUX]=0; want[ANDROID]=0; }
has windows || want[WINDOWS]=0
has mac || { want[MAC]=0; want[IOS]=0; }
[ -d iosApp ] || want[IOS]=0
q=""; for k in LINUX ANDROID WINDOWS MAC IOS; do
  v=false; [ "${want[$k]}" = 1 ] && v=true; q="$q&$k=$v"; printf "  %-8s %s\n" "$k" "$([ $v = true ] && echo building || echo skipped)"
done
grep -q true <<<"$q" || { echo "nothing to build: no machine is connected"; exit 1; }

loc=$(curl -fsS "${auth[@]}" -X POST -D - -o /dev/null "$JOB/buildWithParameters?${q#&}" | grep -i '^location:' | tr -d '\r' | awk '{print $2}')
echo "== Quado $ver queued"
num=""; while [ -z "$num" ] || [ "$num" = null ]; do sleep 5; num=$(curl -fsS "${auth[@]}" "${loc}api/json" | jq -r '.executable.number // empty'); done
echo "== Run $num: $JOB/$num/console"
while [ "$(curl -fsS "${auth[@]}" "$JOB/$num/api/json" | jq -r .building)" = true ]; do sleep 20; done
result=$(curl -fsS "${auth[@]}" "$JOB/$num/api/json" | jq -r .result)
dir="$HOME/Downloads/Quado-$ver"; mkdir -p "$dir"
curl -fsS "${auth[@]}" "$JOB/$num/api/json?tree=artifacts[relativePath,fileName]" | jq -r '.artifacts[] | "\(.relativePath)\t\(.fileName)"' |
while IFS=$'\t' read -r rel name; do curl -fsS "${auth[@]}" -o "$dir/$name" "$JOB/$num/artifact/$rel"; echo "  $dir/$name"; done
echo "== $result"
[ "$result" = SUCCESS ]
