#!/usr/bin/env python3
"""Builds dist/ from ../site for publishing.

The stylesheet is written into index.html at build time, so the first paint needs no second
request (Lighthouse's "render blocking resources"). Sources stay split in site/ for editing.

    cd site-deploy && python3 build.py && cf deploy dist
"""
import pathlib, re, shutil

here = pathlib.Path(__file__).resolve().parent
src, out = here.parent / "site", here / "dist"
if out.exists():
    shutil.rmtree(out)
shutil.copytree(src, out)

page = out / "index.html"
html = page.read_text()
link = '<link rel="stylesheet" href="/quado.css">'
assert link in html, "index.html no longer links /quado.css"
css = (src / "quado.css").read_text()
# A light minify: comments out, whitespace folded. Spaces inside calc() and strings survive.
css = re.sub(r"/\*.*?\*/", "", css, flags=re.S)
css = re.sub(r"\s+", " ", css)
css = re.sub(r"\s*([{};,])\s*", r"\1", css)
css = re.sub(r";}", "}", css).strip()
page.write_text(html.replace(link, "<style>\n" + css + "\n</style>"))
# Sitemap lastmod = the day each page's source last changed in git, so it stays honest (Google ignores stamps that move every deploy).
import subprocess
PAGES = {"": "index.html", "privacy": "privacy.html", "delete": "delete.html", "terms": "terms.html"}
def day(f):
    return subprocess.run(["git", "log", "-1", "--format=%cs", "--", f], cwd=src, capture_output=True, text=True).stdout.strip()
urls = "".join(f"  <url><loc>https://quadoai.com/{u}</loc>" + (f"<lastmod>{d}</lastmod>" if (d := day(f)) else "") + "</url>\n" for u, f in PAGES.items())
(out / "sitemap.xml").write_text('<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n' + urls + "</urlset>\n")
print(f"dist ready: {sum(1 for _ in out.rglob('*') if _.is_file())} files, index.html {page.stat().st_size // 1024} KB")
