"""Launch day (Sun 2026-12-13): swaps the site's deep statement block for the official slogan.
Run it only once the model weights are published and the repo is public, because the block says both.
    python3 tools/launch/slogan.py && (cd site-deploy && npm run -s deploy)"""
import pathlib, re, sys
page = pathlib.Path(__file__).resolve().parents[2] / "site" / "index.html"
html = page.read_text()
NEW = '''<section class="block" id="statement" aria-labelledby="statement-h">
      <h2 class="stmt" id="statement-h"><span>Out in the open.</span><span class="it">Check it yourself.</span></h2>
      <p><b>Quado's model and code are out in the open for anyone to check.</b> The model it runs is published, so anyone can download it, look inside and run it. The source is public to read, and each release becomes Apache 2.0 two years after it ships. And it plans with you, never about you: no sign up, no tracking, and none of your things sent to us.</p>
    </section>'''
old = re.search(r'<section class="block" id="statement".*?</section>', html, re.S)
if not old: sys.exit("statement block not found")
if "Out in the open." in old.group(0): sys.exit("already swapped")
html = html[:old.start()] + NEW + html[old.end():]
# The hero's pill says it's out (2026-12-04 redesign).
html = html.replace('<span class="js-launch">Launching Sunday, December 13</span>', '<span class="js-launch">Available now</span>')
page.write_text(html)
print("slogan in; now deploy the site")
