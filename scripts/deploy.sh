#!/usr/bin/env bash
# Deploy the production Cloudflare Workers: the keys Worker (accounts, plans, sync) and the website.
#   scripts/deploy.sh            both
#   scripts/deploy.sh --worker   keys Worker only
#   scripts/deploy.sh --site     website only
# Uses this machine's `cf` sign in and the secrets in ~/.config/quado (never in the repo).
# Guards: the Worker's tests must pass, and before launch day the site's buy links must be blank.
set -euo pipefail
cd "$(dirname "$0")/.."

worker=1; site=1
case "${1:-}" in
  --worker) site=0 ;;
  --site) worker=0 ;;
  "") ;;
  *) echo "usage: scripts/deploy.sh [--worker|--site]" >&2; exit 2 ;;
esac

if (( worker )); then
  echo "== keys Worker: tests"
  (cd keys-worker && npm test --silent)
  echo "== keys Worker: deploy"
  (cd keys-worker && cf deploy --secrets-file ~/.config/quado/keys-worker-production.json) | tail -4
  # An empty request must be refused (401/400), not crash (5xx) or vanish (404).
  for p in /v1/devices /v1/trial; do
    code=$(curl -s -o /dev/null -w '%{http_code}' -X POST "https://keys.quadoai.com$p" -H 'content-type: application/json' -d '{}')
    [[ "$code" == 4* && "$code" != 404 ]] || { echo "keys Worker check failed: $p -> $code" >&2; exit 1; }
  done
  echo "   live and answering"
fi

if (( site )); then
  # Buy links stay blank until launch (Sun Dec 13); a filled one before then is a mistake.
  if [[ "$(date +%F)" < "2026-12-13" ]] && grep -E 'checkout:.*"https?:' site/site.js >/dev/null; then
    echo "site/site.js has live buy links before launch day; blank them first" >&2; exit 1
  fi
  echo "== website: deploy"
  (cd site-deploy && npm run -s deploy) | tail -4
  [[ "$(curl -s -o /dev/null -w '%{http_code}' https://quadoai.com/)" == 200 ]] || { echo "quadoai.com did not answer 200" >&2; exit 1; }
  echo "   live"
  # IndexNow (Bing, Yandex, Seznam, Naver, Yep): ping only pages whose source changed since the last ping.
  key=$(ls site | sed -nE 's/^([0-9a-f]{32})\.txt$/\1/p' | head -1)
  last=$(cat site-deploy/.indexnow-last 2>/dev/null || true)
  changed=$(git diff --name-only ${last:-HEAD~50} HEAD -- site/index.html site/privacy.html site/terms.html site/delete.html 2>/dev/null)
  urls=$(for f in $changed; do n=$(basename "$f" .html); [[ $n == index ]] && n=""; printf '"https://quadoai.com/%s",' "$n"; done)
  if [[ -n "$key" && -n "$urls" ]]; then
    code=$(curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json; charset=utf-8' https://api.indexnow.org/indexnow \
      -d "{\"host\":\"quadoai.com\",\"key\":\"$key\",\"keyLocation\":\"https://quadoai.com/$key.txt\",\"urlList\":[${urls%,}]}")
    echo "   IndexNow: $code for ${urls%,}"
    [[ $code == 200 || $code == 202 ]] && git rev-parse HEAD > site-deploy/.indexnow-last
  fi
fi
