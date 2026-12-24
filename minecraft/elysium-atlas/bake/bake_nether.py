"""Bake the Nether ground mask: the overworld atlas inverted, for a Nether at 200:1.

Overworld land becomes lava, sea and lakes become ground, and big rivers become ground strips.
The mask is in Equal Earth metres (not blocks), so it does not depend on the atlas scale profile.

usage: python3 bake_nether.py TILE_CACHE NE_DIR [OUT]
  NE_DIR holds Natural Earth ne_10m_rivers_lake_centerlines.geojson, ne_10m_rivers_north_america.geojson
  and ne_10m_lakes.geojson.

File (gzip): b"ENTH", u16 version, u16 pad, u32 width, u32 height, f64 cell_m, f64 xmin_m, f64 ymax_m,
then width*height bytes, row 0 north. 0..240 = ground weight (>=120 is ground), 255 = off the map.
"""
import gzip, json, math, os, struct, sys, urllib.request
from concurrent.futures import ThreadPoolExecutor
import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as ndi

A1, A2, A3, A4 = 1.340264, -0.081106, 0.000893, 0.003796; M3 = math.sqrt(3) / 2
R = 6371008.8; LON0 = 11.0          # same projection as bake_atlas.py
CELL = 3000.0                        # metres: one Nether block at 200:1 and 15 m per overworld block
Z = 5                                # Terrarium zoom, about 5 km per pixel
SEA_RISE = 12.0                      # metres, as the overworld atlas
MAJOR, MINOR, LOCAL = 12, 7, 5       # river strip widths in cells (scalerank <= 3, <= 5, North America supplement <= 10)

def fwd(lon, lat):
    lam = np.radians((np.asarray(lon, float) - LON0 + 180) % 360 - 180); th = np.arcsin(M3 * np.sin(np.radians(lat))); t2 = th * th; t6 = t2 ** 3
    return (R * 2 * math.sqrt(3) * lam * np.cos(th) / (3 * (9 * A4 * t6 * t2 + 7 * A3 * t6 + 3 * A2 * t2 + A1)),
            R * th * (A4 * t6 * t2 + A3 * t6 + A2 * t2 + A1))

def inv(x, y):
    x, y = x / R, y / R; th = y.copy()
    for _ in range(12):
        t2 = th * th; t6 = t2 ** 3
        th -= (th * (A4 * t6 * t2 + A3 * t6 + A2 * t2 + A1) - y) / (9 * A4 * t6 * t2 + 7 * A3 * t6 + 3 * A2 * t2 + A1)
    t2 = th * th; t6 = t2 ** 3; d = 9 * A4 * t6 * t2 + 7 * A3 * t6 + 3 * A2 * t2 + A1
    lam = 3 * x * d / (2 * math.sqrt(3) * np.cos(th)); lon = np.degrees(lam)
    return (lon + LON0 + 180) % 360 - 180, np.degrees(np.arcsin(np.clip(np.sin(th) / M3, -1, 1))), np.abs(lon) <= 180

def terrarium(cache):
    n = 2 ** Z
    def tile(xy):
        x, y = xy; p = os.path.join(cache, f"{Z}_{x}_{y}.png")
        if not os.path.exists(p):
            urllib.request.urlretrieve(f"https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{Z}/{x}/{y}.png", p + ".part"); os.replace(p + ".part", p)
        a = np.asarray(Image.open(p).convert("RGB"), np.float32)
        return x, y, a[..., 0] * 256 + a[..., 1] + a[..., 2] / 256 - 32768
    el = np.zeros((n * 256, n * 256), np.float32)
    with ThreadPoolExecutor(8) as ex:
        for x, y, a in ex.map(tile, [(x, y) for x in range(n) for y in range(n)]):
            el[y * 256:(y + 1) * 256, x * 256:(x + 1) * 256] = a
    return el

def main():
    cache, ne = sys.argv[1:3]
    out = sys.argv[3] if len(sys.argv) > 3 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "data", "elysium_atlas", "nether", "mask.bin.gz")
    os.makedirs(cache, exist_ok=True)
    XM = float(fwd(LON0 + 179.999, 0)[0]); YM = float(fwd(0, 90)[1])
    W, H = int(math.ceil(2 * XM / CELL)), int(math.ceil(2 * YM / CELL))
    el = terrarium(cache); S = el.shape[0]
    ground = np.zeros((H, W), np.float32); inside = np.zeros((H, W), bool)
    xs = (np.arange(W) + 0.5) * CELL - XM
    for r0 in range(0, H, 400):
        ys = YM - (np.arange(r0, min(H, r0 + 400)) + 0.5) * CELL
        X, Y = np.meshgrid(xs, ys); lon, lat, ok = inv(X, Y)
        px = ((lon + 180) / 360 * S).astype(int) % S
        py = np.clip(((1 - np.arcsinh(np.tan(np.radians(np.clip(lat, -85.0511, 85.0511)))) / math.pi) / 2 * S).astype(int), 0, S - 1)
        inside[r0:r0 + len(ys)] = ok
        ground[r0:r0 + len(ys)] = el[py, px] <= SEA_RISE          # overworld sea -> Nether ground

    def cells(coords):
        x, y = fwd([p[0] for p in coords], [p[1] for p in coords]); return list(zip((x + XM) / CELL, (YM - y) / CELL))
    im = Image.new("L", (W, H), 0); d = ImageDraw.Draw(im)
    for f in json.load(open(os.path.join(ne, "ne_10m_lakes.geojson")))["features"]:
        g = f["geometry"]
        for poly in ([g["coordinates"]] if g["type"] == "Polygon" else g["coordinates"]):
            if len(poly[0]) > 2: d.polygon(cells(poly[0]), fill=255)
    # North America is the play area: its supplement adds rivers like the Texas Colorado (scalerank 10) as paths
    rivers = [(f, 5) for f in json.load(open(os.path.join(ne, "ne_10m_rivers_lake_centerlines.geojson")))["features"]]
    rivers += [(f, 10) for f in json.load(open(os.path.join(ne, "ne_10m_rivers_north_america.geojson")))["features"]]
    for f, limit in rivers:
        rank = f["properties"].get("scalerank", 99); g = f["geometry"]
        if rank > limit or not g: continue
        for c in ([g["coordinates"]] if g["type"] == "LineString" else g["coordinates"]):
            if len(c) > 1 and max(p[0] for p in c) - min(p[0] for p in c) < 180:
                d.line(cells(c), fill=255, width=MAJOR if rank <= 3 else MINOR if rank <= 5 else LOCAL, joint="curve")
    ground[np.asarray(im) > 0] = 1.0

    # soften so shores slope into the lava instead of stepping; quantised so the file stays small
    g8 = (np.round(ndi.gaussian_filter(ground, 1.5) * 24) * 10).astype(np.uint8)
    g8[~inside] = 255
    head = b"ENTH" + struct.pack("<HHIIddd", 1, 0, W, H, CELL, -XM, YM)
    with gzip.open(out, "wb", 9) as f:
        f.write(head); f.write(g8.tobytes())
    print(f"{W}x{H} cells, ground {np.mean(g8[inside] >= 120):.1%}, {os.path.getsize(out) / 1e6:.2f} MB -> {out}")

if __name__ == "__main__":
    main()
