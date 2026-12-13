#!/usr/bin/env python3
"""Quado's mark: the spruce emerald with the Do first corner in coral (the user's pick, 24 Nov 2026).

Two versions of one design:
- detailed: an octagonal cut with a table and sixteen crown facets, each shaded by the light from the top
  left, a glint and the small tangerine spark. For 48 px and up (app icons, big marks).
- simple: the same silhouette and cross, each piece two tones (stone and table) lit from the top
  left. For small sizes (favicon, tab, nav, menus), where facets turn to mush.

    python3 tools/make-gem-logo.py           writes every file below; needs ImageMagick (magick) and Pillow
    python3 tools/make-gem-logo.py --splash  only the Android splash animation (no ImageMagick)
"""
import io, math, os, struct, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
O = [(20,6),(44,6),(58,20),(58,44),(44,58),(20,58),(6,44),(6,20)]
T = [(25.5,15),(38.5,15),(49,25.5),(49,38.5),(38.5,49),(25.5,49),(15,38.5),(15,25.5)]
CLIPS = [(0,0,30.6,30.6),(33.4,0,30.6,30.6),(0,33.4,30.6,30.6),(33.4,33.4,30.6,30.6)]
LIGHT = (-0.62, -0.78)
CORAL, SPRUCE, SPRUCE_DARK, SPARK = "#f99377", "#00696a", "#3fb3b3", "#ff7a45"
LIFT = 0  # the Do first corner sits in line with the other three (the user, 26 Nov)

def hexc(h): h = h.lstrip("#"); return [int(h[i:i+2], 16) for i in (0, 2, 4)]
def mix(a, b, t): return "#" + "".join(f"{round(a[i] + (b[i] - a[i]) * t):02x}" for i in range(3))
def shade(base, k):
    b = hexc(base)
    return mix(b, [255, 255, 255], 0.55 * k) if k >= 0 else mix(b, [6, 26, 28], -0.55 * k)
def pts(p): return " ".join(f"{x:.2f},{y:.2f}" for x, y in p)
def light(poly):
    cx = sum(x for x, _ in poly) / len(poly) - 32; cy = sum(y for _, y in poly) / len(poly) - 32
    n = math.hypot(cx, cy) or 1
    return (cx / n) * LIGHT[0] + (cy / n) * LIGHT[1]

def facets():
    out = []
    for i in range(8):
        A, B = O[i], O[(i + 1) % 8]; a, b = T[i], T[(i + 1) % 8]
        m = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        out += [([A, B, m], 0.0), ([A, m, a], -0.15), ([B, b, m], 0.15)]
    return out

def colors(dark): s = SPRUCE_DARK if dark else SPRUCE; return [CORAL, s, s, s]
SPARK_PATH = "M32 28.6 Q32.6 31.4 35.4 32 Q32.6 32.6 32 35.4 Q31.4 32.6 28.6 32 Q31.4 31.4 32 28.6 Z"
GLINT_PATH = "M21.5 13 Q22 15.5 24.5 16 Q22 16.5 21.5 19 Q21 16.5 18.5 16 Q21 15.5 21.5 13 Z"

def detailed(dark, uid="g"):
    d = [f'<clipPath id="{uid}q{i}"><rect x="{x}" y="{y}" width="{w}" height="{h}"/></clipPath>' for i, (x, y, w, h) in enumerate(CLIPS)]
    d.append(f'<linearGradient id="{uid}t" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".42"/><stop offset=".45" stop-color="#fff" stop-opacity=".08"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient>')
    d.append(f'<filter id="{uid}b" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="1.4"/></filter>')
    body = [f'<g clip-path="url(#{uid}q0)" opacity=".22" filter="url(#{uid}b)" transform="translate(-1.5 -1)"><polygon points="{pts(O)}" fill="#0a2021"/></g>'] if LIFT else []
    for i, base in enumerate(colors(dark)):
        g = [f'<polygon points="{pts(p)}" fill="{shade(base, max(-1, min(1, light(p) * 0.75 + bias)))}"/>' for p, bias in facets()]
        g += [f'<polygon points="{pts(T)}" fill="{shade(base, 0.18)}"/>', f'<polygon points="{pts(T)}" fill="url(#{uid}t)"/>',
              f'<polygon points="{pts(T)}" fill="none" stroke="#fff" stroke-opacity=".35" stroke-width=".5"/>',
              f'<polygon points="{pts(O)}" fill="none" stroke="{shade(base, -0.45)}" stroke-width=".6" stroke-linejoin="round"/>']
        lift = f' transform="translate(-{LIFT} -{LIFT})"' if i == 0 and LIFT else ""
        body.append(f'<g{lift}><g clip-path="url(#{uid}q{i})">' + "".join(g) + "</g></g>")
    body.append(f'<path d="{GLINT_PATH}" fill="#fff" opacity=".9"/><path d="{SPARK_PATH}" fill="{SPARK}"/>')
    return f'<defs>{"".join(d)}</defs>' + "".join(body)

def simple(dark, uid="s"):
    """Stone and table per piece; the three spruce pieces stepped by the light (top right lightest)."""
    d = [f'<clipPath id="{uid}q{i}"><rect x="{x}" y="{y}" width="{w}" height="{h}"/></clipPath>' for i, (x, y, w, h) in enumerate(CLIPS)]
    steps = [0.0, 0.05, -0.18, -0.34]  # TL, TR, BL, BR
    body = []
    for i, base in enumerate(colors(dark)):
        stone = shade(base, steps[i]); table = shade(base, steps[i] + 0.32)
        lift = f' transform="translate(-{LIFT} -{LIFT})"' if i == 0 and LIFT else ""
        body.append(f'<g{lift}><g clip-path="url(#{uid}q{i})"><polygon points="{pts(O)}" fill="{stone}"/><polygon points="{pts(T)}" fill="{table}"/></g></g>')
    body.append(f'<path d="{SPARK_PATH}" fill="{SPARK}"/>')
    return f'<defs>{"".join(d)}</defs>' + "".join(body)

def svg(inner, extra=""): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"{extra}>{inner}</svg>'

def plate(inner, inset=0.0, radius=0.0, shadow=False, scale=0.68):
    w = 64 - 2 * inset
    defs = ('<defs><linearGradient id="pg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#003b3d"/><stop offset="1" stop-color="#001e20"/></linearGradient>'
            '<radialGradient id="pb" cx=".28" cy=".25" r=".6"><stop offset="0" stop-color="#ff7a45" stop-opacity=".14"/><stop offset="1" stop-color="#ff7a45" stop-opacity="0"/></radialGradient>'
            '<filter id="ps" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="1"/></filter>'
            f'<clipPath id="pc"><rect x="{inset}" y="{inset}" width="{w}" height="{w}" rx="{radius}"/></clipPath></defs>')
    sh = f'<rect x="{inset}" y="{inset + 1.2}" width="{w}" height="{w}" rx="{radius}" fill="#000" opacity=".28" filter="url(#ps)"/>' if shadow else ""
    m = w * scale; off = inset + (w - m) / 2
    return svg(defs + sh + f'<g clip-path="url(#pc)"><rect width="64" height="64" fill="url(#pg)"/><rect width="64" height="64" fill="url(#pb)"/>'
               f'<g transform="translate({off:.2f} {off:.2f}) scale({m / 64:.4f})">{inner}</g></g>')

def render(svg_text, path, size, bg="none"):
    tmp = path + ".tmp.svg"; open(tmp, "w").write(svg_text)
    subprocess.run(["magick", "-background", bg, "-density", "1600", tmp, "-resize", f"{size}x{size}", path], check=True, stderr=subprocess.DEVNULL)
    os.remove(tmp)

# ---- Android vectors (the detailed cut: one path per facet, clipped per quarter) ----
def android(mono=False):
    def col(c): return "#FFFFFFFF" if mono else "#FF" + c.lstrip("#").upper()
    g = []
    for i, base in enumerate(colors(True)):
        x, y, w, h = CLIPS[i]
        paths = []
        for p, bias in facets():
            c = shade(base, max(-1, min(1, light(p) * 0.75 + bias)))
            paths.append(f'<path android:pathData="M{pts(p).replace(" ", " L")} Z" android:fillColor="{col(c)}"' + (' android:fillAlpha="0.85"' if mono else "") + "/>")
        paths.append(f'<path android:pathData="M{pts(T).replace(" ", " L")} Z" android:fillColor="{col(shade(base, 0.25))}"/>')
        tx = f' android:translateX="-{LIFT}" android:translateY="-{LIFT}"' if i == 0 and LIFT else ""
        g.append(f'<group{tx}><clip-path android:pathData="M{x},{y} h{w} v{h} h-{w} z"/>' + "".join(paths) + "</group>")
    g.append(f'<path android:pathData="{SPARK_PATH}" android:fillColor="{col(SPARK)}"/>')
    head = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- Quado\'s mark (the spruce emerald, 24 Nov 2026), drawn by tools/make-gem-logo.py: never edit by hand.\n'
            '     Adaptive icons show the middle 66 of 108, so the stone sits inside 33 to 75. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n')
    return head + '<group android:translateX="32" android:translateY="32" android:scaleX="0.69" android:scaleY="0.69">' + "".join(g) + "</group>\n</vector>\n"

# ---- Android splash (7.18.1, the user: "the splash screen could look a bit cooler") ----
def android_splash():
    """The launcher mark as an animated vector for the system splash: the four quarters pop in one after another in
    reading order (Do first, Schedule, Delegate, Eliminate), each from its own middle with a small overshoot, then the
    spark turns in. Ends on exactly the launcher icon, so the app's own splash hold and opening carry straight on."""
    def col(c): return "#FF" + c.lstrip("#").upper()
    g = []
    for i, base in enumerate(colors(True)):
        x, y, w, h = CLIPS[i]
        paths = [f'<path android:pathData="M{pts(p).replace(" ", " L")} Z" android:fillColor="{col(shade(base, max(-1, min(1, light(p) * 0.75 + bias))))}"/>' for p, bias in facets()]
        paths.append(f'<path android:pathData="M{pts(T).replace(" ", " L")} Z" android:fillColor="{col(shade(base, 0.25))}"/>')
        # Each quarter grows from the gem's middle corner it touches, so the cut assembles toward the centre.
        px, py = (x + w, y + h) if i == 0 else (x, y + h) if i == 1 else (x + w, y) if i == 2 else (x, y)
        g.append(f'<group android:name="q{i}" android:pivotX="{px}" android:pivotY="{py}" android:scaleX="0" android:scaleY="0">'
                 f'<clip-path android:pathData="M{x},{y} h{w} v{h} h-{w} z"/>' + "".join(paths) + "</group>")
    g.append(f'<group android:name="spark" android:pivotX="32" android:pivotY="32" android:scaleX="0" android:scaleY="0"><path android:pathData="{SPARK_PATH}" android:fillColor="{col(SPARK)}"/></group>')
    def anim(target, start, dur, rot=False):
        sets = "".join(f'<objectAnimator android:propertyName="{prop}" android:valueFrom="0" android:valueTo="1" android:startOffset="{start}" android:duration="{dur}" android:interpolator="@android:interpolator/overshoot"/>' for prop in ("scaleX", "scaleY"))
        if rot: sets += f'<objectAnimator android:propertyName="rotation" android:valueFrom="-135" android:valueTo="0" android:startOffset="{start}" android:duration="{dur + 120}" android:interpolator="@android:interpolator/decelerate_cubic"/>'
        return f'<target android:name="{target}"><aapt:attr name="android:animation"><set>{sets}</set></aapt:attr></target>'
    targets = "".join(anim(f"q{i}", 60 + i * 95, 380) for i in range(4)) + anim("spark", 520, 300, rot=True)
    head = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- The system splash mark, drawn by tools/make-gem-logo.py: never edit by hand. -->\n'
            '<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">\n'
            '<aapt:attr name="android:drawable"><vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">'
            '<group android:translateX="32" android:translateY="32" android:scaleX="0.69" android:scaleY="0.69">')
    return head + "".join(g) + "</group></vector></aapt:attr>\n" + targets + "\n</animated-vector>\n"

if __name__ == "__main__":
    if sys.argv[1:] == ["--splash"]:
        # Only the splash, without ImageMagick (the rest of the marks are unchanged by it).
        open(os.path.join(ROOT, "androidApp", "src", "main", "res", "drawable", "splash_gem.xml"), "w").write(android_splash())
        sys.exit(print("splash written"))
    site = os.path.join(ROOT, "site")
    # The small mark follows the reader's light or dark (a media query inside the SVG).
    light_simple, dark_simple = simple(False, "l"), simple(True, "d")
    open(os.path.join(site, "mark.svg"), "w").write(svg(f'<style>.d{{display:none}}@media (prefers-color-scheme: dark){{.l{{display:none}}.d{{display:inline}}}}</style><g class="l">{light_simple}</g><g class="d">{dark_simple}</g>'))
    open(os.path.join(site, "favicon.svg"), "w").write(open(os.path.join(site, "mark.svg")).read())
    open(os.path.join(site, "mark-detailed.svg"), "w").write(svg(detailed(False)))
    open(os.path.join(site, "mark-detailed-dark.svg"), "w").write(svg(detailed(True)))
    # App icons: the detailed cut on the spruce night plate.
    full = plate(detailed(True)); small_plate = plate(simple(True), scale=0.74)
    for n in (192, 512): render(full, os.path.join(site, f"icon-{n}.png"), n)
    render(full, os.path.join(site, "apple-touch-icon.png"), 180)
    for n in (16, 32, 48): render(small_plate, f"/tmp/fav{n}.png", n)
    subprocess.run(["magick", "/tmp/fav16.png", "/tmp/fav32.png", "/tmp/fav48.png", os.path.join(site, "favicon.ico")], check=True)
    icons = os.path.join(ROOT, "desktopApp", "icons")
    render(plate(detailed(True), 6.25, 14.4, True), os.path.join(icons, "quado-mac.png"), 1024)
    render(plate(detailed(True), 2.5, 13), os.path.join(icons, "quado.png"), 1024)
    render(plate(simple(True), 2.5, 13, scale=0.74), "/tmp/quado-small.png", 256)
    from PIL import Image
    big = Image.open(os.path.join(icons, "quado.png")); small = Image.open("/tmp/quado-small.png")
    sizes = [(256, big), (128, big), (64, big), (48, big), (32, small), (24, small), (16, small)]
    for n, src in sizes: src.resize((n, n), Image.LANCZOS).save(f"/tmp/ico{n}.png")
    subprocess.run(["magick"] + [f"/tmp/ico{n}.png" for n, _ in sizes] + [os.path.join(icons, "quado.ico")], check=True)
    mac = Image.open(os.path.join(icons, "quado-mac.png")); body = b""
    for t, n in [(b"ic10",1024),(b"ic09",512),(b"ic14",512),(b"ic08",256),(b"ic13",256),(b"ic07",128),(b"ic12",64),(b"ic11",32)]:
        b = io.BytesIO(); mac.resize((n, n), Image.LANCZOS).save(b, "PNG"); x = b.getvalue(); body += t + struct.pack(">I", len(x) + 8) + x
    open(os.path.join(icons, "quado.icns"), "wb").write(b"icns" + struct.pack(">I", len(body) + 8) + body)
    # The window and tray icon (no plate): the simple mark in the dark spruce reads on light and dark bars.
    render(svg(simple(True)), os.path.join(ROOT, "desktopApp", "src", "main", "resources", "mark-icon.png"), 512)
    ext = os.path.join(ROOT, "extension", "src", "icons")
    for n in (16, 32): small.resize((n, n), Image.LANCZOS).save(os.path.join(ext, f"icon{n}.png"))
    for n in (48, 128): big.resize((n, n), Image.LANCZOS).save(os.path.join(ext, f"icon{n}.png"))
    res = os.path.join(ROOT, "androidApp", "src", "main", "res", "drawable")
    open(os.path.join(res, "ic_launcher_foreground.xml"), "w").write(android())
    open(os.path.join(res, "ic_launcher_monochrome.xml"), "w").write(android(mono=True))
    open(os.path.join(res, "splash_gem.xml"), "w").write(android_splash())
    print("marks written")
