import math, sys
from shapely.geometry import LineString, Point, Polygon, MultiPolygon
from shapely.ops import unary_union
OUT = sys.argv[1]

def squircle(cx, cy, r, n=4.2, steps=160):
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps
        c, s = math.cos(t), math.sin(t)
        x = cx + r * math.copysign(abs(c) ** (2 / n), c)
        y = cy + r * math.copysign(abs(s) ** (2 / n), s)
        pts.append((x, y))
    return Polygon(pts)

CELL = squircle(12, 12, 10.2)
def line(w, *pts): return LineString(list(zip(pts[0::2], pts[1::2]))).buffer(w / 2, cap_style='round', join_style='round', quad_segs=8)
def dot(x, y, r): return Point(x, y).buffer(r, quad_segs=12)
def rrect(x, y, w, h, r):
    from shapely.geometry import box
    return box(x + r, y + r, x + w - r, y + h - r).buffer(r, quad_segs=12)
def arc(cx, cy, r, a0, a1, w, steps=40):
    pts = [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / steps)), cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / steps))) for i in range(steps + 1)]
    return LineString(pts).buffer(w / 2, cap_style='round', join_style='round', quad_segs=8)

W = 1.9
CAL_TOP = unary_union([line(W, 0, 8.6, 24, 8.6), line(W, 8, 0, 8, 5.2), line(W, 16, 0, 16, 5.2)])
icons = {
    # The four cells of the mark: the matrix is Quado's own shape.
    'matrix': unary_union([squircle(7, 7, 4.6), squircle(17, 7, 4.6), squircle(7, 17, 4.6), squircle(17, 17, 4.6)]),
    # The mark as it is: two cells and two lit points.
    'quado': unary_union([squircle(7, 7, 4.6), squircle(17, 17, 4.6), dot(17, 7, 2.6), dot(7, 17, 2.6)]),
    'listen': CELL.difference(unary_union([rrect(9.3, 4.6, 5.4, 9.4, 2.7), arc(12, 10.6, 5.4, 15, 165, W), line(W, 12, 16.2, 12, 19.4)])),
    'calendar': CELL.difference(unary_union([CAL_TOP, dot(8, 13.2, 1.35), dot(12, 13.2, 1.35), dot(16, 13.2, 1.35), dot(8, 17.4, 1.35), dot(12, 17.4, 1.35)])),
    'notes': CELL.difference(unary_union([line(W, 7, 8, 17, 8), line(W, 7, 12, 17, 12), line(W, 7, 16, 13, 16)])),
    'add_task': CELL.difference(line(2.2, 7, 12.6, 10.6, 16.2, 17.2, 8.6)),
    'add_event': CELL.difference(unary_union([CAL_TOP, line(2.1, 12, 11.6, 12, 18.6), line(2.1, 8.5, 15.1, 15.5, 15.1)])),
    'add_note': CELL.difference(unary_union([line(W, 7, 7.4, 17, 7.4), line(W, 7, 11.2, 11.6, 11.2), line(2.1, 15, 11.4, 15, 18.4), line(2.1, 11.5, 14.9, 18.5, 14.9)])),
    # Quick capture (7.2.0): a spark, for saving a thought the moment it comes.
    'capture': CELL.difference(line(2.1, 13.4, 5.2, 8.6, 12.6, 15.4, 11.4, 10.6, 18.8)),
    # Quick scan (7.5.0): the scanner's four corners and the line across the page.
    'scan': CELL.difference(unary_union([line(W, 6.6, 9.8, 6.6, 6.6, 9.8, 6.6), line(W, 14.2, 6.6, 17.4, 6.6, 17.4, 9.8),
                                          line(W, 17.4, 14.2, 17.4, 17.4, 14.2, 17.4), line(W, 9.8, 17.4, 6.6, 17.4, 6.6, 14.2),
                                          line(W, 9, 12, 15, 12)])),
}

def ring(coords):
    pts = list(coords)[:-1]
    return 'M' + ' L'.join(f'{x:.2f},{y:.2f}' for x, y in pts) + 'Z'
def path(g):
    polys = [g] if isinstance(g, Polygon) else list(g.geoms)
    out = []
    for p in polys:
        out.append(ring(p.exterior.coords))
        out += [ring(i.coords) for i in p.interiors]
    return ' '.join(out)

for name, g in icons.items():
    g = g.simplify(0.02)
    xml = f'''<?xml version="1.0" encoding="utf-8"?>
<!-- A Quick Settings tile icon in the Quado look: a cell of the mark with its sign cut out of it.
     Made by tools/make-tile-icons.py; change it there, not here. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:fillType="evenOdd"
        android:pathData="{path(g)}" />
</vector>
'''
    open(f'{OUT}/ic_tile_q_{name}.xml', 'w').write(xml)
    print(name, len(xml))
