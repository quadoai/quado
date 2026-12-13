#!/usr/bin/env python3
"""The site's sunburst (quado.css .art-burst) as still banners: 3:1 for Bluesky and X, YouTube, LinkedIn.
python3 tools/make-social-banner.py  ->  store/social-banner-<W>x<H>.png for each size in SIZES"""
import numpy as np
from PIL import Image
from pathlib import Path

S = 2                             # supersampling for clean ray edges
SIZES = [(3000, 1000), (1500, 500), (2560, 1440), (1128, 191)]  # Bluesky, X, YouTube, LinkedIn
CX, CY = 0.40, 0.55               # same centre as the site
STOPS = [(5, "#f99377"), (9, "#00696a"), (13, "#ffcd9f"), (17, "#4bc6d9"), (22, "#0a2021"), (26, "#ff7a45")]
TURN = -8.0                       # a still frame of the slow spin, so a coral ray isn't dead centre

def render(W, H):
    w, h = W * S, H * S
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    dx, dy = x - CX * w, y - CY * h
    ang = (np.degrees(np.arctan2(dx, -dy)) - TURN) % 26.0      # conic starts at 12 o'clock, clockwise
    img = np.zeros((h, w, 3), np.float32)
    lo = 0
    for hi, hexc in STOPS:
        rgb = [int(hexc[i:i + 2], 16) for i in (1, 3, 5)]
        img[(ang >= lo) & (ang < hi)] = rgb
        lo = hi

    # halftone dots, multiplied (::after), scaled so they survive the banner being shown small
    tile, r0, r1 = 14 * S, 2.2 * S, 3.4 * S
    d = np.hypot((x % tile) - tile / 2, (y % tile) - tile / 2)
    a = (0.55 * np.clip((r1 - d) / (r1 - r0), 0, 1))[..., None]
    img *= 1 - a + a * (np.array([7, 26, 27], np.float32) / 255)

    # soft white glow over everything (::before), farthest corner ellipse fading out at 55%
    rx, ry = np.sqrt(2) * max(CX, 1 - CX) * w, np.sqrt(2) * max(CY, 1 - CY) * h
    t = np.hypot(dx / rx, dy / ry)
    g = (0.55 * np.clip(1 - t / 0.55, 0, 1))[..., None]
    img = img * (1 - g) + 255 * g
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).resize((W, H), Image.LANCZOS)

store = Path(__file__).resolve().parent.parent / "store"
for W, H in SIZES:
    render(W, H).save(store / f"social-banner-{W}x{H}.png", optimize=True)
    print("wrote", store / f"social-banner-{W}x{H}.png")
