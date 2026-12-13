#!/usr/bin/env bash
# Stage D gates 0 and 1 (docs/quado-model-training.md section 5): every probe suite with no model, then again
# with the model a local server holds (LocalServerBrain, the desktop's own path). Gate 1 passes when nothing that
# passed with no model fails with it. Gate 2 is tools/model-eval.py; Gate 3 is quado-talk-safety.txt (run here).
# usage: tools/model-gates.sh OUTDIR        (a llama-server must answer on 127.0.0.1:1234; Jenkins holds 8080)
set -uo pipefail
cd "$(dirname "$0")/.."
OUT=${1:?outdir}; mkdir -p "$OUT"
PROBE=desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt
trap 'rm -f "$PROBE"' EXIT
python3 tools/quado-edits.py >/dev/null   # literal dates: regenerated the day it runs (#246)
SEED=${SEED:-$(date +%Y%m%d)}
MODES=${MODES:-nomodel model}   # MODES=model skips the no model runs when they are already known

use() {  # copy a harness in, giving Quado the probe brain where it passed null
  sed 's/Quado\.plan(null,/Quado.plan(probeBrain,/g' "$1" > "$PROBE"
  cat >> "$PROBE" <<'KT'

// Added by tools/model-gates.sh: MODEL=1 hands Quado the local model server.
private val probeBrain: com.quadrant.core.assist.Brain? = if (System.getenv("MODEL") == null) null else
    LocalServerBrain().also { kotlinx.coroutines.runBlocking { it.discover() } ?: error("no model server on 1234") }
KT
}
skip() { [[ -n ${ONLY:-} && ! $1 =~ $ONLY ]]; }  # ONLY=regex runs just the suites it names
run() {  # name, harness, env...; runs it without and with the model
  local name=$1 kt=$2; shift 2
  skip "$name" && return
  use "$kt"
  for m in $MODES; do
    local flag=; [ $m = model ] && flag=MODEL=1
    env "$@" $flag ./gradlew :desktopApp:probe -q > "$OUT/$name-$m.txt" 2>&1
    echo "$name $m: $(grep -E 'fully right|right and the same|both right|conversations,' "$OUT/$name-$m.txt" | tr '\n' ' ')"
  done
}
once() { skip "$1" && return; use "$2"; ./gradlew :desktopApp:probe -q > "$OUT/$1.txt" 2>&1; echo "$1: $(tail -3 "$OUT/$1.txt" | tr '\n' ' ')"; }

skip jvmTest || { ./gradlew :shared:jvmTest -q > "$OUT/jvmTest.txt" 2>&1 && echo "jvmTest: pass" || echo "jvmTest: FAIL"; }
once quota tools/quota-check.kt
once mentions tools/mentions-check.kt
run brute-plan tools/quado-brute.kt MODE=plan
run brute-hard tools/quado-brute.kt HARD=1 MODE=plan
run brute-extra tools/quado-brute.kt EXTRA=1
run para tools/quado-paraphrase.kt SEED=$SEED SHOW=0
run para-hard tools/quado-paraphrase.kt SEED=$SEED SHOW=0 HARD=1 CASES=5000
for t in talk talk-blind talk-blind2 talk-blind3 talk-blind4 talk-blind5 talk-features edits talk-safety; do
  f=tools/quado-$t.txt; [ "$t" = edits ] && f=tools/quado-edits.txt
  run "$t" tools/quado-talk.kt TALK="$PWD/$f"
done
run cases tools/quado-probe.kt PROBE_FILE="$PWD/tools/quado-cases.txt"

# Gate 1: a talk conversation that passed with no model must still pass with it.
for t in talk talk-blind talk-blind2 talk-blind3 talk-blind4 talk-blind5 talk-features edits talk-safety; do
  [ -f "$OUT/$t-model.txt" ] || continue
  base="$OUT/$t-nomodel.txt"; [ -f "$base" ] || base="${BASELINE:-$OUT}/$t-nomodel.txt"   # BASELINE=a Gate 0 folder for MODES=model
  new=$(comm -13 <(grep -o '^══ .*' "$base" | sort) <(grep -o '^══ .*' "$OUT/$t-model.txt" | sort))
  [ -n "$new" ] && { echo "GATE 1 $t: newly failing with the model:"; echo "$new"; }
done
echo "done: $OUT"
