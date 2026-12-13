#!/usr/bin/env bash
# Puts the Quado page on the internet, free, on GitHub Pages.
#
#   tools/publish-site.sh                # uses a public repo called quado-releases
#   tools/publish-site.sh my-repo-name
#
# The page is served from a separate PUBLIC repository that holds only the page and the
# installers — never the app's source, which stays in the private repo. Running this again
# updates the page. It also tells the private repo's CI where to publish installers, so the
# page's download buttons work from the next tagged release on.
#
# One thing it cannot do for you: CI needs a token that may write to the public repo.
# Make a fine-grained token (GitHub → Settings → Developer settings → Fine-grained tokens,
# repository access: only the public repo, permission: Contents read and write), then:
#   gh secret set RELEASES_TOKEN --repo <you>/QuadrantApp
set -euo pipefail

REPO_NAME="${1:-quado-releases}"
OWNER="$(gh api user --jq .login)"
PUBLIC="$OWNER/$REPO_NAME"
HERE="$(cd "$(dirname "$0")/.." && pwd)"

if ! gh repo view "$PUBLIC" >/dev/null 2>&1; then
  gh repo create "$PUBLIC" --public --description "Quado — the page and the downloads" >/dev/null
  echo "made $PUBLIC (public)"
fi

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cd "$work"
git init -q -b main
git remote add origin "https://github.com/$PUBLIC.git"
git fetch -q origin main 2>/dev/null && git checkout -q -B main origin/main || true
cp "$HERE/site/index.html" index.html
# The privacy and terms pages come from the app's own Terms text (tools/make-legal-pages.py).
python3 "$HERE/tools/make-legal-pages.py" >/dev/null
cp "$HERE/site/privacy.html" privacy.html
cp "$HERE/site/terms.html" terms.html
touch .nojekyll   # serve the file exactly as written
git add -A
git -c user.email="$(gh api user --jq '.email // "noreply@github.com"')" commit -qm "The Quado page" || echo "page unchanged"
git push -q origin main

# Turn Pages on (first run) or leave it as it is (later runs).
gh api -X POST "repos/$PUBLIC/pages" -f "source[branch]=main" -f "source[path]=/" >/dev/null 2>&1 || true

# Point the private repo's CI at the public one.
gh variable set RELEASES_REPO --body "$PUBLIC" --repo "$OWNER/QuadrantApp" >/dev/null

echo
echo "The page will be live within a minute or two at:"
echo "  https://$OWNER.github.io/$REPO_NAME/"
echo "Downloads will appear there from the next tagged release, once RELEASES_TOKEN is set."
