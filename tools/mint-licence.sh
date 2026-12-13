#!/usr/bin/env bash
# Mints a Quadrant key.
#
#   tools/mint-licence.sh plus "Ada Lovelace" month     # a month of Plus
#   tools/mint-licence.sh ultra "Ada Lovelace" year     # a year of Ultra
#   tools/mint-licence.sh ultra "Ada Lovelace" 90       # any number of days
#   tools/mint-licence.sh ultra "Ada Lovelace" forever  # never expires (gifts, testers)
#
# Keys are passes for a term, checked offline: renewing is buying the next term and pasting
# the new key. A month runs 33 days and a year 372, so a renewal that arrives a day or two late
# never switches anybody's widgets off.
#
# The signing key lives at ~/.quadrant/licence/signing-key.pem and must never be committed.
# The app carries only the public half (Keys.PUBLIC_SPKI_BASE64 in shared/.../licence/Licence.kt).
set -euo pipefail

TIER="${1:?tier: plus or ultra}"
HOLDER="${2:?who it is for, e.g. \"Ada Lovelace\"}"
TERM="${3:-month}"
case "$TERM" in
  month) DAYS=33 ;;
  year) DAYS=372 ;;
  forever) DAYS=0 ;;
  ''|*[!0-9]*) echo "Term must be month, year, forever or a number of days" >&2; exit 1 ;;
  *) DAYS="$TERM" ;;
esac
# The names people see changed; the words inside a key did not, or every key already sold
# would stop working.
case "$TIER" in plus) TIER=student ;; ultra|pro) TIER=scholar ;; esac
KEY="${QUADRANT_SIGNING_KEY:-$HOME/.quadrant/licence/signing-key.pem}"

[ -f "$KEY" ] || { echo "No signing key at $KEY" >&2; exit 1; }
case "$TIER" in student|scholar) ;; *) echo "Tier must be plus or ultra" >&2; exit 1 ;; esac

ISSUED=$(( $(date -u +%s) / 86400 ))
if [ "$DAYS" -gt 0 ]; then EXPIRES=$(( ISSUED + DAYS )); else EXPIRES=0; fi
ID=$(head -c 3 /dev/urandom | od -An -tx1 | tr -d ' \n' | tr 'a-f' 'A-F')
HOLDER_CLEAN="${HOLDER//;/ }"

PAYLOAD="QD1;${TIER};${ISSUED};${EXPIRES};${ID};${HOLDER_CLEAN}"

b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

PAYLOAD_B64=$(printf '%s' "$PAYLOAD" | b64url)
SIG_B64=$(printf '%s' "$PAYLOAD" | openssl dgst -sha256 -sign "$KEY" | b64url)

echo "QD1.${PAYLOAD_B64}.${SIG_B64}"
