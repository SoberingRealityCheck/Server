"""Bake the Nether's map of North America: the overworld inverted at 200:1, one pixel per Nether block.

usage: python3 bake_nether.py TILES NATURAL_EARTH GAZETTEER OUT [--preview PNG]
  TILES          folder of level 4 elevation tiles ({tx}_{tz}.elt) covering the whole box, from minecraft/elysium-tiles
  NATURAL_EARTH  folder with ne_10m_rivers_*.geojson, used only for the rivers' names
  GAZETTEER      minecraft/elysium-atlas/bake/cities/gazetteer.json.gz
needs numpy, scipy, numba, pyproj, pillow; about 6 GB of memory

Sea and lakes are ground, land is lava. At true scale the middle of the continent would be one lava sea some 15,000
blocks across, and real rivers are thinner than a Nether block. So the drainage is worked out from the elevation, and
every river that drains more than AREA is laid as a causeway, wider the more it drains and never of one even width.
The frozen line follows the rivers that drain more than ICE.

OUT/ground.bin, little endian: b"ENGR", i32 first tile x, z, tiles across, tiles down, then per tile (rows from the
north) i32 length: 0 = all lava, -1 = all ground, else a raw deflate stream of 512 x 512 bits follows after the table,
in table order, low bit first. A tile is 512 x 512 Nether blocks and starts at block (tx * 512, tz * 512).
OUT/lines.bin.gz, OUT/cities.tsv.gz: as elysium-atlas/bake/bake_nether_lines.py and bake_nether_cities.py write them,
but in Nether blocks.
"""
import argparse, gzip, json, math, os, struct, zlib
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from numba import njit
from scipy import ndimage
from scipy.spatial import cKDTree
from pyproj import Transformer

SCALE = 200
BOX = (-6_200_000, -6_200_000, 5_000_000, 4_200_000)      # blocks: x0, z0, x1, z1
SPACING, SIZE = 256, 512                                   # level 4
POOL = 4                                                   # pixels to a drainage cell: 1,024 m
AREA, ICE = 2_500e6, 25_000e6                              # square metres
SEED = 20261226
TX0, TZ0 = (math.floor(v / (SPACING * SIZE)) for v in BOX[:2])
TX1, TZ1 = (math.ceil(v / (SPACING * SIZE)) for v in BOX[2:])
to_map = Transformer.from_crs("EPSG:4326", "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84", always_xy=True)

def project(lon, lat):
    x, y = to_map.transform(lon, lat)
    return x, -np.asarray(y)

def read(path):
    """Ground in metres and the water surface (NaN where dry) of an .elt tile."""
    b = open(path, "rb").read()
    scale, offset = struct.unpack_from("<ff", b, 16)
    raw = np.frombuffer(zlib.decompress(b[24:]), np.uint8)
    def raster(at):
        n = SIZE * SIZE
        d = (raw[at:at + n].astype(np.uint16) | raw[at + n:at + 2 * n].astype(np.uint16) << 8).reshape(SIZE, SIZE)
        d[:, 0] = np.cumsum(d[:, 0], dtype=np.uint16)
        return np.cumsum(d, axis=1, dtype=np.uint16).view(np.int16)
    ground = raster(512) * scale + offset
    if not b[5] & 1: return ground, np.full_like(ground, np.nan)
    w = raster(512 + 2 * SIZE * SIZE)
    return ground, np.where(w == -32768, np.nan, w * scale + offset)

def one(job):
    folder, tx, tz = job
    path = os.path.join(folder, f"{tx}_{tz}.elt")
    ground, water = read(path)
    wet = ~np.isnan(water)
    sea = wet & (water == 0)
    pool = lambda a: a.reshape(SIZE // POOL, POOL, SIZE // POOL, POOL)
    low = pool(np.where(wet, np.fmin(water, ground + 1e4), ground)).min((1, 3)).astype(np.float32)
    low[pool(sea).mean((1, 3)) > 0.5] = -9999
    # Some open sea has no water in the tiles, only ground at zero or below.
    unsure = ~wet & (ground <= 0.5)
    return tx, tz, np.packbits(wet), low, np.packbits(unsure) if unsure.any() else None, pool(unsure | sea).mean((1, 3)) > 0.5

@njit(cache=True)
def drain(h, order, down):
    """Priority flood from the sea and the map's edge: each cell drains to the one it was reached from."""
    H, W = h.shape
    seen = np.zeros((H, W), np.bool_)
    cap = H * W + 16
    keys, vals = np.empty(cap, np.float32), np.empty(cap, np.int64)
    n = 0; k = 0
    def _up(keys, vals, i):
        a, b = keys[i], vals[i]
        while i and keys[(i - 1) >> 1] > a:
            p = (i - 1) >> 1; keys[i] = keys[p]; vals[i] = vals[p]; i = p
        keys[i] = a; vals[i] = b
    for z in range(H):
        for x in range(W):
            if h[z, x] < -9000: seen[z, x] = True; down[z, x] = -1
    for z in range(H):
        for x in range(W):
            if seen[z, x]: continue
            edge = z == 0 or x == 0 or z == H - 1 or x == W - 1
            if not edge:
                for d in range(8):
                    if h[z + DZ[d], x + DX[d]] < -9000: edge = True; down[z, x] = (z + DZ[d]) * W + x + DX[d]; break
            else: down[z, x] = -1
            if edge:
                seen[z, x] = True; keys[n] = h[z, x]; vals[n] = z * W + x; _up(keys, vals, n); n += 1
    while n:
        level, at = keys[0], vals[0]; n -= 1
        a, b = keys[n], vals[n]; i = 0
        while True:
            c = 2 * i + 1
            if c >= n: break
            if c + 1 < n and keys[c + 1] < keys[c]: c += 1
            if keys[c] >= a: break
            keys[i] = keys[c]; vals[i] = vals[c]; i = c
        keys[i] = a; vals[i] = b
        order[k] = at; k += 1
        z, x = at // W, at % W
        for d in range(8):
            zz, xx = z + DZ[d], x + DX[d]
            if zz < 0 or xx < 0 or zz >= H or xx >= W or seen[zz, xx]: continue
            seen[zz, xx] = True; down[zz, xx] = at
            # On filled ground and flats the way out wanders a little instead of running straight.
            keys[n] = max(h[zz, xx], level + 1e-3); vals[n] = zz * W + xx; _up(keys, vals, n); n += 1
    return k

DZ = np.array([-1, 0, 0, 1, -1, -1, 1, 1]); DX = np.array([0, -1, 1, 0, -1, 1, -1, 1])

@njit(cache=True)
def gather(order, k, down, cell, area):
    for i in range(k): area[order[i]] = cell
    for i in range(k - 1, -1, -1):
        d = down[order[i]]
        if d >= 0: area[d] += area[order[i]]

def simplify(p, tol):
    """Douglas-Peucker."""
    keep = np.zeros(len(p), bool); keep[[0, -1]] = True; todo = [(0, len(p) - 1)]
    while todo:
        i, j = todo.pop()
        if j - i < 2: continue
        ab = p[j] - p[i]; q = p[i + 1:j] - p[i]; L2 = ab @ ab
        t = np.clip(q @ ab / L2, 0, 1) if L2 else np.zeros(len(q))
        d = np.hypot(*(q - t[:, None] * ab).T); m = int(np.argmax(d))
        if d[m] > tol: keep[i + 1 + m] = True; todo += [(i, i + 1 + m), (i + 1 + m, j)]
    return p[keep]

def smooth(p):
    """One round of Chaikin corner cutting; the ends stay where they are."""
    if len(p) < 3: return p
    q = 0.75 * p[:-1] + 0.25 * p[1:]; r = 0.25 * p[:-1] + 0.75 * p[1:]
    return np.vstack([p[:1], np.stack([q, r], 1).reshape(-1, 2)[1:-1], p[-1:]])

def rivers(down, area, W, least, x0, z0):
    """Lines of (points in Nether blocks, area drained at each end), each from its spring or confluence to where it joins a larger one."""
    main = np.flatnonzero(area >= least)
    main = main[down.ravel()[main] != -2]
    # The largest inflow of each cell carries the river's name on; the others end there.
    d = down.ravel()[main]; ok = d >= 0
    best = {}
    for a, c, t in zip(area[main[ok]].tolist(), main[ok].tolist(), d[ok].tolist()):
        if a > best.get(t, (0, 0))[0]: best[t] = (a, c)
    inflow = {t: c for t, (a, c) in best.items()}
    out = []
    flat = down.ravel()
    for c in main.tolist():
        t = int(flat[c])
        if t >= 0 and inflow.get(t) == c and area[t] >= least: continue      # not a mouth
        path = [t, c] if t >= 0 else [c]
        while (up := inflow.get(path[-1])) is not None: path.append(up)
        if len(path) < 6: continue
        path = np.array(path[::-1])
        pts = np.column_stack([(path % W + 0.5) * SPACING * POOL + x0, (path // W + 0.5) * SPACING * POOL + z0]) / SCALE
        out.append((pts, area[path]))
    return out

class Wobble:
    """Smooth noise along a line, -1..1."""
    def __init__(self, rng): self.rng = rng
    def __call__(self, s, wave):
        n = int(s[-1] / wave) + 3
        return np.interp(s / wave, np.arange(n), self.rng.uniform(-1, 1, n))

def main():
    a = argparse.ArgumentParser(); a.add_argument("tiles"); a.add_argument("ne"); a.add_argument("gazetteer"); a.add_argument("out"); a.add_argument("--preview")
    a = a.parse_args(); os.makedirs(a.out, exist_ok=True)
    jobs = [(a.tiles, tx, tz) for tz in range(TZ0, TZ1) for tx in range(TX0, TX1) if os.path.exists(os.path.join(a.tiles, f"{tx}_{tz}.elt"))]
    print(len(jobs), "of", (TX1 - TX0) * (TZ1 - TZ0), "tiles")
    n = SIZE // POOL
    low = np.full(((TZ1 - TZ0) * n, (TX1 - TX0) * n), -9999, np.float32); wet, unsure = {}, {}
    maybe = np.ones(low.shape, bool)
    with ProcessPoolExecutor() as pool:
        for tx, tz, bits, l, u, m in pool.map(one, jobs, chunksize=16):
            wet[tx, tz] = bits
            at = np.s_[(tz - TZ0) * n:(tz - TZ0 + 1) * n, (tx - TX0) * n:(tx - TX0 + 1) * n]
            low[at] = l; maybe[at] = m
            if u is not None: unsure[tx, tz] = u
    # It is sea where it touches the sea, or it would be a basin below sea level such as Death Valley.
    parts, _ = ndimage.label(maybe)
    touching = np.zeros(parts.max() + 1, bool); touching[np.unique(parts[(low < -9000) & maybe])] = True; touching[0] = False
    sea = touching[parts]; low[sea] = -9999
    for (tx, tz), u in unsure.items():
        here = ndimage.binary_dilation(sea[(tz - TZ0) * n:(tz - TZ0 + 1) * n, (tx - TX0) * n:(tx - TX0 + 1) * n], iterations=2)
        wet[tx, tz] = wet[tx, tz] | u & np.packbits(np.repeat(np.repeat(here, POOL, 0), POOL, 1))
    del parts, maybe, sea
    H, W = low.shape
    down, order = np.full((H, W), -2, np.int64), np.empty(H * W, np.int64)
    k = drain(low, order, down)
    area = np.zeros(H * W, np.float64)
    gather(order, k, down.ravel(), float(SPACING * POOL) ** 2, area)
    area[low.ravel() < -9000] = 0
    x0, z0 = TX0 * SIZE * SPACING, TZ0 * SIZE * SPACING
    lines = rivers(down, area, W, AREA, x0, z0)
    print(k, "land cells,", len(lines), "rivers")

    # Ground, one bit per Nether block.
    gx0, gz0 = math.floor(BOX[0] / SCALE / 512), math.floor(BOX[1] / SCALE / 512)
    gx1, gz1 = math.ceil(BOX[2] / SCALE / 512), math.ceil(BOX[3] / SCALE / 512)
    discs = {}
    rng = np.random.default_rng(SEED); wobble = Wobble(rng)
    count = 0
    for pts, drained in lines:
        s = np.r_[0, np.cumsum(np.hypot(*np.diff(pts, axis=0).T))]
        pts = smooth(smooth(simplify(pts, 3.0)))
        t = np.r_[0, np.cumsum(np.hypot(*np.diff(pts, axis=0).T))]
        at = np.arange(0, t[-1], 1.0)
        if len(at) < 2: continue
        x, z = np.interp(at, t, pts[:, 0]), np.interp(at, t, pts[:, 1])
        big = np.log2(np.interp(at / t[-1] * s[-1], s, drained) / AREA)      # 0 at the spring, about 10 on the Mississippi
        half = np.clip(3.6 + 0.75 * np.maximum(big, 0), 3.6, 11) * (1 + 0.28 * wobble(at, 45) + 0.18 * wobble(at, 13))
        side = 2.5 * wobble(at, 30)
        dx, dz = np.gradient(x), np.gradient(z); L = np.hypot(dx, dz) + 1e-9
        for px, pz, r in zip((x - dz / L * side).tolist(), (z + dx / L * side).tolist(), np.maximum(half, 3.2).tolist()):
            discs.setdefault((math.floor(px / 512), math.floor(pz / 512)), []).append((px, pz, r))
        count += 1
    table, blobs, shown = [], [], []
    idx = (np.arange(512) + 0.5) * SCALE
    for gz in range(gz0, gz1):
        row = []
        for gx in range(gx0, gx1):
            X = np.floor((gx * 512 * SCALE + idx) / SPACING).astype(int); Z = np.floor((gz * 512 * SCALE + idx) / SPACING).astype(int)
            g = np.ones((512, 512), bool)                                    # tiles without data are open sea
            for tz in np.unique(Z // SIZE):
                for tx in np.unique(X // SIZE):
                    bits = wet.get((tx, tz))
                    if bits is None: continue
                    zi, xi = np.flatnonzero(Z // SIZE == tz), np.flatnonzero(X // SIZE == tx)
                    g[np.ix_(zi, xi)] = np.unpackbits(bits).reshape(SIZE, SIZE)[np.ix_(Z[zi] % SIZE, X[xi] % SIZE)]
            for nz in range(-1, 2):
                for nx in range(-1, 2):
                    for px, pz, r in discs.get((gx + nx, gz + nz), ()):
                        px, pz = px - gx * 512, pz - gz * 512
                        i0, i1 = max(0, int(px - r)), min(512, int(px + r) + 2); j0, j1 = max(0, int(pz - r)), min(512, int(pz + r) + 2)
                        if i0 >= i1 or j0 >= j1: continue
                        xx, zz = np.arange(i0, i1) + 0.5 - px, np.arange(j0, j1) + 0.5 - pz
                        g[j0:j1, i0:i1] |= xx[None] ** 2 + zz[:, None] ** 2 <= r * r
            row.append(g[::8, ::8])
            if g.all() or not g.any(): table.append(-1 if g.all() else 0); continue
            c = zlib.compressobj(9, zlib.DEFLATED, -15); b = c.compress(np.packbits(g, bitorder="little").tobytes()) + c.flush()
            table.append(len(b)); blobs.append(b)
        shown.append(np.hstack(row))
    with open(os.path.join(a.out, "ground.bin"), "wb") as f:
        f.write(b"ENGR" + struct.pack("<4i", gx0, gz0, gx1 - gx0, gz1 - gz0) + struct.pack(f"<{len(table)}i", *table) + b"".join(blobs))
    print(f"ground {sum(map(len, blobs)) / 1e6:.1f} MB, {len(blobs)} mixed tiles")

    # The frozen line, with the real rivers' names where one runs close by.
    named, where = [], []
    for file, limit in (("ne_10m_rivers_lake_centerlines", 8), ("ne_10m_rivers_north_america", 11)):
        for f in json.load(open(os.path.join(a.ne, file + ".geojson")))["features"]:
            g, p = f["geometry"], f["properties"]
            if not g or not p.get("name") or p.get("scalerank", 99) > limit: continue
            for c in [g["coordinates"]] if g["type"] == "LineString" else g["coordinates"]:
                c = np.array(c)[:, :2]
                if c[:, 0].max() < -172 or c[:, 0].min() > -50 or c[:, 1].min() < 6: continue
                px, pz = project(c[:, 0], c[:, 1]); s = np.r_[0, np.cumsum(np.hypot(np.diff(px), np.diff(pz)))]
                q = np.arange(0, s[-1], 3000)
                where.append(np.column_stack([np.interp(q, s, px), np.interp(q, s, pz)])); named += [p["name"][:40]] * len(q)
    tree = cKDTree(np.vstack(where) / SCALE)
    names, recs = [""], []
    ice = rivers(down, area, W, ICE, x0, z0)
    for pts, drained in ice:
        pts = smooth(smooth(simplify(pts, 3.0)))
        d, i = tree.query(pts, distance_upper_bound=50)
        near = [named[j] for j in i[d < 50]]
        s = 0.0
        # A river changes its name on the way: name each stretch by most of what lies within 200 points of it.
        for n0 in range(len(pts) - 1):
            around = [named[j] for j, dd in zip(i[max(0, n0 - 20):n0 + 21], d[max(0, n0 - 20):n0 + 21]) if dd < 50] or near
            name = max(sorted(set(around)), key=around.count) if around else ""
            if name not in names: names.append(name)
            (xa, za), (xb, zb) = pts[n0], pts[n0 + 1]
            recs.append(struct.pack(">5fI", xa, za, xb, zb, s, names.index(name))); s += math.hypot(xb - xa, zb - za)
    with gzip.GzipFile(os.path.join(a.out, "lines.bin.gz"), "wb", 9, mtime=0) as f:
        f.write(b"ENTL" + struct.pack(">I", len(names)) + b"".join(struct.pack(">H", len(m.encode())) + m.encode() for m in names) + struct.pack(">I", len(recs)) + b"".join(recs))
    print(len(ice), "frozen lines,", len(recs), "segments,", len(names) - 1, "names")

    # Hanging cities, spaced and sized by population with some chance in both.
    rng = np.random.default_rng(SEED + 1); kept, rows = [], []
    size = lambda c: max(c.get("metro") or 0, c.get("pop") or 0)
    for c in sorted(json.load(gzip.open(a.gazetteer)), key=size, reverse=True):
        if size(c) < 150_000: break
        if not (-172 < c["lon"] < -50 and 6 < c["lat"] < 72): continue
        x, z = (float(v) / SCALE for v in project(c["lon"], c["lat"]))
        if not (BOX[0] < x * SCALE < BOX[2] and BOX[1] < z * SCALE < BOX[3]): continue
        radius = float(np.clip(30 * (size(c) / 400_000) ** 0.36, 24, 95) * rng.uniform(0.82, 1.18))
        if any(math.hypot(x - u, z - v) < 120 + radius + r for u, v, r in kept): continue
        kept.append((x, z, radius)); rows.append(f"{c['name']}\t{x:.0f}\t{z:.0f}\t{radius:.0f}\n")
    with gzip.GzipFile(os.path.join(a.out, "cities.tsv.gz"), "wb", 9, mtime=0) as f: f.write("".join(rows).encode())
    print(len(rows), "hanging cities")

    if a.preview:
        from PIL import Image, ImageDraw
        g = np.vstack(shown); rgb = np.where(g[..., None], np.uint8([92, 40, 44]), np.uint8([232, 104, 24]))
        im = Image.fromarray(rgb.astype(np.uint8)); d = ImageDraw.Draw(im); at = lambda x, z: ((x - gx0 * 512) / 8, (z - gz0 * 512) / 8)
        for r in recs:
            xa, za, xb, zb, _, _ = struct.unpack(">5fI", r); d.line([at(xa, za), at(xb, zb)], fill=(150, 220, 255))
        for x, z, r in kept: u, v = at(x, z); d.ellipse([u - r / 8, v - r / 8, u + r / 8, v + r / 8], outline=(255, 255, 160))
        im.save(a.preview)

if __name__ == "__main__":
    main()
