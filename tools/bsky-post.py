#!/usr/bin/env python3
"""Post to Quado's Bluesky account (@quadoai.com). Credentials: ~/.config/quado/bluesky (handle, app password).
  python3 -I tools/bsky-post.py check                         log in only
  python3 -I tools/bsky-post.py dry  "text" [img.png "alt"]... show what would be posted
  python3 -I tools/bsky-post.py post "text" [img.png "alt"]... post it (only after the user said yes)"""
import json, re, sys, urllib.request, urllib.error
from datetime import datetime, timezone
from pathlib import Path

PDS = "https://bsky.social/xrpc/"
LIMIT, IMG_MAX = 300, 976_560  # Bluesky's post length and blob size caps

def call(method, body=None, token=None, raw=None, ctype="application/json"):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(PDS + method, data=data, method="POST" if data is not None else "GET")
    if data is not None: req.add_header("Content-Type", ctype)
    if token: req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=60) as r: return json.load(r)
    except urllib.error.HTTPError as e:
        sys.exit(f"{method}: {e.code} {e.read().decode(errors='replace')[:300]}")

def facets(text):
    """Links (full URLs and bare quadoai.com style domains) and #tags, with UTF-8 byte offsets."""
    out, b = [], lambda i: len(text[:i].encode())
    for m in re.finditer(r"https?://[^\s]+|\b[a-z0-9-]+\.(?:com|app|dev|org)(?:/[^\s]*)?", text):
        s = m.group().rstrip(".,!?:;)")
        uri = s if s.startswith("http") else "https://" + s
        out.append({"index": {"byteStart": b(m.start()), "byteEnd": b(m.start() + len(s))},
                    "features": [{"$type": "app.bsky.richtext.facet#link", "uri": uri}]})
    for m in re.finditer(r"(?<!\w)#([A-Za-z][A-Za-z0-9_]*)", text):
        out.append({"index": {"byteStart": b(m.start()), "byteEnd": b(m.end())},
                    "features": [{"$type": "app.bsky.richtext.facet#tag", "tag": m.group(1)}]})
    return out

def check_text(text, imgs):
    # shortcut: counts code points, not graphemes; fine for plain text, recheck if posts carry emoji
    if len(text) > LIMIT: sys.exit(f"too long: {len(text)} of {LIMIT}")
    if re.search(r"[–—]", text): sys.exit("has a dash: house rule says no")
    if len(imgs) > 4: sys.exit("at most 4 pictures")
    for p, alt in imgs:
        if not Path(p).is_file(): sys.exit(f"no such picture: {p}")
        if Path(p).stat().st_size > IMG_MAX: sys.exit(f"picture over 976 KB: {p}")
        if not alt.strip(): sys.exit(f"every picture needs alt text: {p}")

def main():
    if len(sys.argv) < 2 or sys.argv[1] not in ("check", "dry", "post"): sys.exit(__doc__)
    mode, text, rest = sys.argv[1], (sys.argv[2] if len(sys.argv) > 2 else ""), sys.argv[3:]
    if len(rest) % 2: sys.exit("pictures come in pairs: path then alt text")
    imgs = list(zip(rest[0::2], rest[1::2]))
    if mode != "check":
        if not text.strip(): sys.exit("no text")
        check_text(text, imgs)
    if mode == "dry":
        print(f"{len(text)}/{LIMIT} characters, {len(imgs)} picture(s)\n---\n{text}\n---")
        for f in facets(text): print("link/tag:", f["features"][0].get("uri") or "#" + f["features"][0]["tag"])
        return
    handle, password = Path.home().joinpath(".config/quado/bluesky").read_text().split("\n")[:2]
    s = call("com.atproto.server.createSession", {"identifier": handle, "password": password})
    if mode == "check": print("logged in as", s["handle"]); return
    record = {"$type": "app.bsky.feed.post", "text": text, "langs": ["en"],
              "createdAt": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")}
    if f := facets(text): record["facets"] = f
    if imgs:
        from PIL import Image
        images = []
        for p, alt in imgs:
            blob = call("com.atproto.repo.uploadBlob", token=s["accessJwt"], raw=Path(p).read_bytes(),
                        ctype="image/png" if p.lower().endswith(".png") else "image/jpeg")["blob"]
            w, h = Image.open(p).size
            images.append({"alt": alt, "image": blob, "aspectRatio": {"width": w, "height": h}})
        record["embed"] = {"$type": "app.bsky.embed.images", "images": images}
    r = call("com.atproto.repo.createRecord", {"repo": s["did"], "collection": "app.bsky.feed.post", "record": record},
             token=s["accessJwt"])
    print("posted:", f"https://bsky.app/profile/{s['handle']}/post/{r['uri'].rsplit('/', 1)[1]}")

if __name__ == "__main__":
    main()
