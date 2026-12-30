#!/usr/bin/env python3
"""Find the commanding summits and cliff edges of North America, where the old radio towers may stand (data/summits.tsv).

usage: bake_summits.py CACHE_DIR [OUT]        needs numpy, scipy, pillow; about 3 GB of tiles, a few minutes

From the public Terrain Tiles (terrarium). Zoom 8 finds the places; zoom 12 gives the exact
top and must bear the place out, for the coarse map has false spikes. Two kinds count:
  peak   nothing higher within 20 km, and RISE metres over the land for 10 km about, on the whole
  cliff  the brink of a DROP metre fall within 700 m, with nothing much higher within 3 km
Lines are: x and z in the world's frame (WorldFrame.java), metres over today's sea, how far it commands the land, kind.
"""
import concurrent.futures as cf, io, math, pathlib, sys, time, urllib.request
import numpy as np
from PIL import Image
from scipy import ndimage

URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{}/{}/{}.png"
WEST, EAST, SOUTH, NORTH = -170, -52, 7, 75
Z, FINE = 8, 12
RISE, DROP, APART = 500, 450, 20_000

cache = pathlib.Path(sys.argv[1])
out = pathlib.Path(sys.argv[2]) if len(sys.argv) > 2 else pathlib.Path(__file__).parent.parent / "data/summits.tsv"


def tile(z, x, y):
    file = cache / f"{z}_{x}_{y}.png"
    if not file.exists():
        for wait in (1, 3, 9, 0):
            try:
                data = urllib.request.urlopen(URL.format(z, x, y), timeout=30).read()
                break
            except OSError:
                if not wait: raise
                time.sleep(wait)
        part = file.with_suffix(".part"); part.write_bytes(data); part.rename(file)
    a = np.asarray(Image.open(file).convert("RGB"), dtype=np.float32)
    return a[..., 0] * 256 + a[..., 1] + a[..., 2] / 256 - 32768


def pixel(z, lon, lat):
    n = 256 << z
    s = np.sin(np.radians(lat))
    return (lon + 180) / 360 * n, (0.5 - np.log((1 + s) / (1 - s)) / (4 * math.pi)) * n
def place(z, px, py):
    n = 256 << z
    return px / n * 360 - 180, np.degrees(np.arctan(np.sinh(math.pi * (1 - 2 * py / n))))
def metres(z, lat): return 40075017 / (256 << z) * np.cos(np.radians(lat))


# The world's frame: Lambert conformal conic, true at 30 and 50 N, block (0, 0) at 40 N 100 W.
A, F = 6378137, 1 / 298.257223563
E = math.sqrt(F * (2 - F))
m = lambda lat: math.cos(lat) / math.sqrt(1 - (E * math.sin(lat)) ** 2)
def t(lat):
    s = E * np.sin(lat)
    return np.tan(math.pi / 4 - lat / 2) / ((1 - s) / (1 + s)) ** (E / 2)
P1, P2 = math.radians(30), math.radians(50)
N = math.log(m(P1) / m(P2)) / math.log(t(P1) / t(P2))
C = A * m(P1) / (N * t(P1) ** N)
R0 = C * t(math.radians(40)) ** N
def block(lon, lat):
    r, a = C * t(np.radians(lat)) ** N, N * np.radians(lon + 100)
    return r * np.sin(a), r * np.cos(a) - R0


def main():
    cache.mkdir(parents=True, exist_ok=True)
    x0, y0 = (int(v // 256) for v in pixel(Z, WEST, NORTH))
    x1, y1 = (int(v // 256) for v in pixel(Z, EAST, SOUTH))
    H = np.zeros(((y1 - y0 + 1) * 256, (x1 - x0 + 1) * 256), np.float32)
    def put(at):
        x, y = at
        H[(y - y0) * 256:(y - y0 + 1) * 256, (x - x0) * 256:(x - x0 + 1) * 256] = tile(Z, x, y)
    with cf.ThreadPoolExecutor(48) as pool:
        list(pool.map(put, [(x, y) for y in range(y0, y1 + 1) for x in range(x0, x1 + 1)]))
    print("read", H.shape, flush=True)
    np.maximum(H, 0, out=H)

    found = []   # score, lon, lat, kind
    # In bands, for a pixel is worth fewer metres the farther north it is.
    band, edge = 256, 200
    def scan(top):
        a, b = max(0, top - edge), min(H.shape[0], top + band + edge)
        part, mid = H[a:b], slice(top - a, min(top + band, H.shape[0]) - a)
        lat = place(Z, 0, y0 * 256 + top + band / 2)[1]
        px = metres(Z, lat)
        w = lambda metre: 2 * max(1, round(metre / px)) + 1
        # How far it stands over the land for 10 km about, on the whole.
        rise = part - ndimage.uniform_filter(part, w(10_000), mode="nearest")
        peak = (part >= ndimage.maximum_filter(part, w(APART), mode="nearest")) & (rise >= RISE)
        fall = part - ndimage.minimum_filter(part, w(700), mode="nearest")
        cliff = (fall >= DROP) & (part >= ndimage.maximum_filter(part, w(3000), mode="nearest") - 25)
        got = []
        for kind, mask, score in (("peak", peak, rise), ("cliff", cliff & ~peak, np.maximum(rise, fall * 0.8))):
            for y, x in zip(*np.nonzero(mask[mid])):
                lon, la = place(Z, x0 * 256 + x + 0.5, y0 * 256 + top + y + 0.5)
                got.append((float(score[mid][y, x]), float(lon), float(la), kind))
        return got
    with cf.ThreadPoolExecutor(4) as pool:
        for got in pool.map(scan, range(0, H.shape[0], band)): found += got
    print(len(found), "pixels qualify", flush=True)

    # The strongest first; whatever is close to one taken already goes.
    found.sort(reverse=True)
    grid, kept = {}, []
    for score, lon, lat, kind in found:
        x, z = block(lon, lat)
        i, j = int(x // APART), int(z // APART)
        if any(math.hypot(x - a, z - b) < APART for di in (-1, 0, 1) for dj in (-1, 0, 1) for a, b in grid.get((i + di, j + dj), ())): continue
        grid.setdefault((i, j), []).append((x, z))
        kept.append((score, lon, lat, kind))
    print(len(kept), "places", flush=True)

    def exact(one):
        """The true top: the highest within a kilometre and a half on the fine map."""
        score, lon, lat, kind = one
        px, py = pixel(FINE, lon, lat)
        r = int((1500 if kind == "peak" else 700) / metres(FINE, lat))
        ax, ay, bx, by = int(px - r) // 256, int(py - r) // 256, int(px + r) // 256, int(py + r) // 256
        G = np.block([[tile(FINE, x, y) for x in range(ax, bx + 1)] for y in range(ay, by + 1)])
        cx, cy = int(px) - ax * 256, int(py) - ay * 256
        sub = G[cy - r:cy + r + 1, cx - r:cx + r + 1]
        # A lone high pixel is a fault, not a summit.
        solid = ndimage.median_filter(sub, 3)
        y, x = np.unravel_index(np.argmax(solid), sub.shape)
        top = float(sub[y, x])
        cx8, cy8 = (int(v) - o * 256 for v, o in zip(pixel(Z, lon, lat), (x0, y0)))
        w = round(10_000 / metres(Z, lat))
        rise = float(solid[y, x]) - float(np.median(H[max(0, cy8 - w):cy8 + w + 1, max(0, cx8 - w):cx8 + w + 1]))
        d = int(700 / metres(FINE, lat))
        near = ndimage.median_filter(G[max(0, cy - r + y - d):cy - r + y + d + 1, max(0, cx - r + x - d):cx - r + x + d + 1], 3)
        fall = float(solid[y, x]) - max(0, float(near.min()))
        if rise < RISE if kind == "peak" else fall < DROP: return None
        lon, lat = place(FINE, ax * 256 + cx - r + x + 0.5, ay * 256 + cy - r + y + 0.5)
        X, Zz = block(lon, lat)
        return round(float(X)), round(float(Zz)), round(top), round(max(rise, fall * 0.8 if kind == "cliff" else 0)), kind
    with cf.ThreadPoolExecutor(48) as pool:
        lines = sorted(set(pool.map(exact, kept)) - {None})
    out.write_text("# bake/bake_summits.py: x, z, metres over the sea, metres it commands, kind\n" + "".join("\t".join(map(str, l)) + "\n" for l in lines))
    print(len(lines), "written to", out)


main()
