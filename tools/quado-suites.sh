#!/usr/bin/env bash
# Runs every Quado harness through desktopApp's Probe.kt, one at a time, and prints one line per suite.
#   tools/quado-suites.sh [OUTDIR]            all suites (about 2 minutes)
#   BASE=v7.18.3 tools/quado-suites.sh        also runs the same suites on that tag in a temporary worktree
#                                              and says which outputs differ (date artefacts show on both)
# Regenerates tools/quado-edits.txt first (it holds literal dates). Probe.kt is always removed afterwards.
set -uo pipefail
cd "$(dirname "$0")/.."
REPO="$PWD"
OUT="${1:-$REPO/build/quado-suites}"
SUITES=(quado-talk quado-talk-blind quado-talk-blind2 quado-talk-blind3 quado-talk-blind4 quado-talk-blind5 quado-talk-blind6 quado-talk-features quado-talk-golden quado-talk-safety quado-edits)

run_all() {  # run_all REPO OUTDIR
  local r="$1" o="$2" p="$1/desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt"
  mkdir -p "$o"; rm -f "$o"/*.txt
  trap 'rm -f "$p"' RETURN
  one() { local name="$1" src="$2"; shift 2; cp "$r/$src" "$p"; (cd "$r" && env "$@" ./gradlew :desktopApp:probe -q > "$o/$name.txt" 2>&1); }
  one brute-plan tools/quado-brute.kt MODE=plan
  one brute-hard tools/quado-brute.kt HARD=1 MODE=plan
  one brute-extra tools/quado-brute.kt EXTRA=1
  one paraphrase tools/quado-paraphrase.kt X=1
  for t in "${SUITES[@]}"; do one "talk-$t" tools/quado-talk.kt "TALK=$r/tools/$t.txt"; done
  one quota tools/quota-check.kt X=1
  one mentions tools/mentions-check.kt X=1
  one cases tools/quado-probe.kt "PROBE_FILE=$r/tools/quado-cases.txt"
}

summary() {  # summary OUTDIR
  for f in "$1"/*.txt; do
    printf "%-26s %s\n" "$(basename "$f" .txt)" "$(grep -E 'fully right|right and the same|conversations,|ALL PASS|all passed|BUILD FAILED|Exception' "$f" | tail -n 1 | cut -c1-100)"
  done
}

python3 tools/quado-edits.py > /dev/null
run_all "$REPO" "$OUT"
echo "== $(git rev-parse --short HEAD) (working tree)"; summary "$OUT"

if [[ -n "${BASE:-}" ]]; then
  WT="$(mktemp -d)/base"
  git worktree add -q "$WT" "$BASE" && cp local.properties "$WT/" 2>/dev/null; cp tools/quado-edits.txt "$WT/tools/"
  run_all "$WT" "$OUT-base"
  echo "== $BASE"; summary "$OUT-base"
  echo "== outputs that differ from $BASE"
  for f in "$OUT"/*.txt; do n=$(basename "$f"); diff -q <(grep -v 'BUILD\|ms$' "$f") <(grep -v 'BUILD\|ms$' "$OUT-base/$n") > /dev/null || echo "  $n"; done
  git worktree remove --force "$WT"; git worktree prune
fi
