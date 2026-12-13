#!/usr/bin/env python3
"""Google Play Developer API for Quado, with the release service account (~/.config/quado/google-play-release.json).

    python3 -I tools/play-api.py status              tracks, bundles, listing and app details
    python3 -I tools/play-api.py get <path>          GET any androidpublisher v3 path under applications/com.quado.app
    python3 -I tools/play-api.py subs                list subscriptions
    python3 -I tools/play-api.py release <aab> <notes.txt> <track:status>...
                                                     upload one bundle and put it on each track, e.g. internal:completed production:draft

Signing is RS256 through openssl, so nothing needs installing. The key never leaves this machine.
"""
import base64, json, os, subprocess, sys, tempfile, time, urllib.error, urllib.parse, urllib.request

# Keepalives: Google can take many minutes to answer after a big bundle upload, and an idle
# connection gets dropped by routers on the way, so the answer never arrives (2026-12-09).
import socket
_connect = socket.create_connection
def _keepalive(*a, **k):
    s = _connect(*a, **k)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)
    for opt, v in (("TCP_KEEPIDLE", 30), ("TCP_KEEPINTVL", 15), ("TCP_KEEPCNT", 8)):
        if hasattr(socket, opt): s.setsockopt(socket.IPPROTO_TCP, getattr(socket, opt), v)
    return s
socket.create_connection = _keepalive

PKG = "com.quado.app"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PKG}"
KEY = os.path.expanduser("~/.config/quado/google-play-release.json")
_token = None


def token() -> str:
    global _token
    if _token: return _token
    sa = json.load(open(KEY))
    b = lambda x: base64.urlsafe_b64encode(x).rstrip(b"=").decode()
    now = int(time.time())
    unsigned = b(json.dumps({"alg": "RS256", "typ": "JWT"}).encode()) + "." + b(json.dumps({
        "iss": sa["client_email"], "scope": "https://www.googleapis.com/auth/androidpublisher",
        "aud": "https://oauth2.googleapis.com/token", "iat": now, "exp": now + 3600}).encode())
    fd, kp = tempfile.mkstemp()
    try:
        os.write(fd, sa["private_key"].encode()); os.close(fd)
        sig = subprocess.run(["openssl", "dgst", "-sha256", "-sign", kp], input=unsigned.encode(), capture_output=True, check=True).stdout
    finally:
        os.unlink(kp)
    body = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": unsigned + "." + b(sig)}).encode()
    _token = json.load(urllib.request.urlopen("https://oauth2.googleapis.com/token", body))["access_token"]
    return _token


def call(method: str, path: str, body=None, base: str = API, raw: bytes | None = None, ctype: str = "application/json"):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(base + path, data=data, method=method, headers={"Authorization": "Bearer " + token(), "Content-Type": ctype})
    try:
        with urllib.request.urlopen(req) as r:
            text = r.read().decode()
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{method} {path}: {e.code} {e.read().decode()[:600]}")


def edit():
    return call("POST", "/edits", {})["id"]


def status():
    e = edit()
    out = {
        "details": call("GET", f"/edits/{e}/details"),
        "tracks": call("GET", f"/edits/{e}/tracks").get("tracks", []),
        "bundles": [{"versionCode": b.get("versionCode"), "sha256": b.get("sha256")} for b in call("GET", f"/edits/{e}/bundles").get("bundles", [])],
        "listings": [{"language": l.get("language"), "title": l.get("title")} for l in call("GET", f"/edits/{e}/listings").get("listings", [])],
    }
    call("DELETE", f"/edits/{e}")
    print(json.dumps(out, indent=1))


def release(aab: str, notes: str, targets: list[str]):
    name = os.path.basename(aab).removeprefix("Quado-").removesuffix(".aab")
    text = open(notes).read().strip()
    if len(text) > 500: raise SystemExit(f"notes are {len(text)} characters, Play allows 500")
    e = edit()
    up = API.replace("/androidpublisher/v3", "/upload/androidpublisher/v3")
    code = call("POST", f"/edits/{e}/bundles?uploadType=media", base=up, raw=open(aab, "rb").read(), ctype="application/octet-stream")["versionCode"]
    for t in targets:
        track, status = t.split(":")
        call("PUT", f"/edits/{e}/tracks/{track}", {"track": track, "releases": [{"name": name, "versionCodes": [str(code)], "status": status,
             "releaseNotes": [{"language": "en-US", "text": text}]}]})
    call("POST", f"/edits/{e}:commit")
    print(f"{name} (version code {code}) on " + ", ".join(targets))


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "status"
    if cmd == "status": status()
    elif cmd == "get": print(json.dumps(call("GET", "/" + sys.argv[2].lstrip("/")), indent=1))
    elif cmd == "subs": print(json.dumps(call("GET", "/subscriptions"), indent=1))
    elif cmd == "release" and len(sys.argv) > 4: release(sys.argv[2], sys.argv[3], sys.argv[4:])
    else: raise SystemExit(__doc__)
