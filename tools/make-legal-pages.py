#!/usr/bin/env python3
"""Writes site/privacy.html and site/terms.html from the app's own Terms text
(shared/.../data/Terms.kt), so the website can never promise something the app doesn't.

    python3 tools/make-legal-pages.py

Run it whenever Terms.kt changes; tools/publish-site.sh then puts both pages online.
Google Play's listing needs the privacy page's address (Launch guide, Play section).
"""
import html, pathlib, re

ROOT = pathlib.Path(__file__).resolve().parent.parent
terms_kt = (ROOT / "shared/src/commonMain/kotlin/com/quadrant/core/data/Terms.kt").read_text()
text = re.search(r'const val TEXT = """(.*?)"""', terms_kt, re.S).group(1)

# The Terms text: a title line, a copyright line, then CAPITAL headings over paragraphs.
blocks = [b.strip() for b in text.split("\n\n") if b.strip()]
sections, current = [], None
for b in blocks[1:]:
    if b.startswith("©"):
        continue
    if b.isupper():
        current = [b.capitalize(), []]
        sections.append(current)
    elif current is not None:
        current[1].append(b)

PAGE = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>{title} · Quado</title>
<meta name="description" content="{description}">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@400;500;600;700&display=swap">
<style>
:root {{ --bg: #f3f4f6; --panel: #ffffff; --ink: #16191e; --soft: #4a515c; --muted: #7a818c; --rule: #dfe2e7; }}
@media (prefers-color-scheme: dark) {{
  :root:not([data-theme="light"]) {{ --bg: #0f1114; --panel: #171a1f; --ink: #eef0f3; --soft: #b3b9c2; --muted: #7d848f; --rule: #272b32; color-scheme: dark; }}
}}
:root[data-theme="dark"] {{ --bg: #0f1114; --panel: #171a1f; --ink: #eef0f3; --soft: #b3b9c2; --muted: #7d848f; --rule: #272b32; color-scheme: dark; }}
* {{ box-sizing: border-box; }}
body {{ margin: 0; background: var(--bg); color: var(--ink); font-family: "Space Grotesk", "Helvetica Neue", Arial, sans-serif; font-size: 17px; line-height: 1.65; }}
main {{ max-width: 720px; margin: 0 auto; padding: 48px 16px 64px; }}
a {{ color: inherit; }}
.back {{ color: var(--muted); text-decoration: none; font-size: 15px; }}
h1 {{ font-size: 40px; line-height: 1.1; margin: 18px 0 6px; letter-spacing: -0.02em; }}
.lead {{ color: var(--soft); margin: 0 0 28px; }}
section {{ background: var(--panel); border: 1px solid var(--rule); border-radius: 18px; padding: 20px 22px; margin-bottom: 14px; }}
h2 {{ font-size: 19px; margin: 0 0 8px; }}
p {{ margin: 0 0 10px; color: var(--soft); }}
p:last-child {{ margin-bottom: 0; }}
footer {{ color: var(--muted); font-size: 14px; margin-top: 28px; }}
</style>
</head>
<body>
<main>
<a class="back" href="./">‹ Quado</a>
<h1>{title}</h1>
<p class="lead">{lead}</p>
{body}
<footer>The same words are in the app, under Settings, Help and about, Terms. Questions: the support address on the <a href="./">Quado page</a>.</footer>
</main>
</body>
</html>
"""

def render(chosen):
    out = []
    for heading, paras in chosen:
        out.append("<section>\n<h2>" + html.escape(heading) + "</h2>\n" + "\n".join("<p>" + html.escape(p) + "</p>" for p in paras) + "\n</section>")
    return "\n".join(out)

privacy = [s for s in sections if s[0].lower().startswith("your things")]
privacy.append(["What Google Play sees", [
    "If you get Quado from Google Play, Google handles the download and any payment under its own privacy policy. Quado itself still sends nothing about you or your things anywhere.",
]])
(ROOT / "site/privacy.html").write_text(PAGE.format(
    title="Privacy",
    description="No sign up, no analytics, no ads. Your tasks, events, notes and what you say to Quado stay on your own devices.",
    lead="Short version: no sign up, no analytics, no advertising. What you put in Quado stays on your devices, and our server only ever sees scrambled codes.",
    body=render(privacy),
))
(ROOT / "site/terms.html").write_text(PAGE.format(
    title="Terms",
    description="The terms for using Quado: your things stay yours, the app stays ours, prices with nothing hidden.",
    lead="Plain words, the same as in the app.",
    body=render(sections),
))
print("wrote site/privacy.html and site/terms.html,", len(sections), "sections")
