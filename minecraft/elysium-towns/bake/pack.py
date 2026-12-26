"""Step 2: the files the game reads, one per 32,768 m cell, from what gather.py collected.

    python3 pack.py --raw RAW --out PACKS [--cells CX,CZ ...] [--jobs 4]

FORMAT.md says what is in a file. Nothing here is chosen by place: a building stays when enough is built around it, with a
seeded raggedness, so towns end in frayed edges, and a few lone farms stay in open country.
"""
import argparse, functools, glob, multiprocessing, os, pickle, struct, sys, time, zlib
from collections import defaultdict
import numpy as np
import shapely, shapely.ops
from scipy import ndimage

from gather import CELL, POINTS, STREETS, USE

HERE = os.path.dirname(os.path.abspath(__file__))
BLOCK, BLOCKS = 2048, 16
GRID, CELLS = 128, CELL // 128            # the density map
FAR = 64                                  # metres a pixel in the far view's rasters
TOWN = 0.012                              # share of the ground under roofs, over about a kilometre, where a town begins
LONE = 0.05                               # share of buildings in open country that stay
TALL = 18                                 # metres from which the far view shows a building by itself
MARGIN = 20                               # metres past its own ground that a block knows about
UNKNOWN, HOUSE, FLATS, OFFICE, WORKS, CIVIC, CHURCH, SHED, SHOP = range(9)
KIND = {"residential": HOUSE, "commercial": OFFICE, "industrial": WORKS, "civic": CIVIC, "religious": CHURCH, "education": CIVIC, "medical": CIVIC,
        "outbuilding": SHED, "transportation": WORKS, "agricultural": SHED, "entertainment": CIVIC, "service": WORKS, "military": WORKS}
CLASS = {"apartments": FLATS, "dormitory": FLATS, "hotel": FLATS, "residential": FLATS, "retail": SHOP, "supermarket": SHOP, "garage": SHED, "garages": SHED,
         "shed": SHED, "carport": SHED, "roof": SHED, "static_caravan": SHED, "greenhouse": SHED, "warehouse": WORKS, "parking": WORKS, "hangar": WORKS}
MAJOR = 5                                 # motorway to tertiary: bridges of these stay in open country too
RAIL = STREETS.index("standard_gauge")


def noise(x, z, size, salt):
    """Smooth seeded noise, 0..1."""
    def h(i, j):
        v = (i.astype(np.int64) * 374761393 + j.astype(np.int64) * 668265263 + salt * 1274126177) & 0xffffffff
        v = ((v ^ (v >> 13)) * 1274126177) & 0xffffffff
        return ((v ^ (v >> 16)) & 0xffff) / 65535
    u, v = np.asarray(x) / size, np.asarray(z) / size
    i, j = np.floor(u), np.floor(v); a, b = u - i, v - j; a, b = a * a * (3 - 2 * a), b * b * (3 - 2 * b)
    return (h(i, j) * (1 - a) + h(i + 1, j) * a) * (1 - b) + (h(i, j + 1) * (1 - a) + h(i + 1, j + 1) * a) * b


def chance(x, z, salt):
    return noise(np.round(np.asarray(x) * 2), np.round(np.asarray(z) * 2), 1, salt)


@functools.lru_cache(12)
def raw(folder, kind, cx, cz):
    """(columns, points, first point of each row) of a cell, or None."""
    rows = []
    # One file for each of gather.py's jobs. Asking for them by name spares listing a folder of 40,000.
    for path in (f"{folder}/{kind}/{cx}_{cz}.{job}" for job in range(16)):
        if not os.path.exists(path): continue
        data = open(path, "rb").read(); at = 0
        while at < len(data):
            n = int.from_bytes(data[at:at + 4], "little"); rows += pickle.loads(zlib.decompress(data[at + 4:at + 4 + n])); at += 4 + n
    if not rows: return None
    a = {k: np.concatenate([r[0][k] for r in rows]) for k in rows[0][0]}
    counts = np.concatenate([r[2] for r in rows]).astype(np.int64)
    return a, np.concatenate([r[1] for r in rows]), counts


def take(points, counts, keep):
    """Some rows of a ragged table."""
    start = np.cumsum(counts) - counts
    rows = np.flatnonzero(keep) if keep.dtype == bool else keep
    n = counts[rows]
    at = np.repeat(start[rows] - np.r_[0, np.cumsum(n)[:-1]], n) + np.arange(n.sum()) if len(rows) else np.zeros(0, int)
    return points[at], n


def join(parts):
    parts = [p for p in parts if p is not None and len(p[2])]
    if not parts: return None
    return {k: np.concatenate([p[0][k] for p in parts]) for k in parts[0][0]}, np.concatenate([p[1] for p in parts]), np.concatenate([p[2] for p in parts])


def bounds(points, counts):
    start = np.cumsum(counts) - counts
    low = np.minimum.reduceat(points, start) / 2; high = np.maximum.reduceat(points, start) / 2
    return low, high


def around(folder, kind, cx, cz, margin):
    """A cell's rows and those of its neighbours within a margin."""
    out = []
    x0, z0 = cx * CELL - margin, cz * CELL - margin; x1, z1 = x0 + CELL + 2 * margin, z0 + CELL + 2 * margin
    for dz in (-1, 0, 1):
        for dx in (-1, 0, 1):
            r = raw(folder, kind, cx + dx, cz + dz)
            if r is None: continue
            a, p, n = r; low, high = bounds(p, n)
            keep = (high[:, 0] >= x0) & (low[:, 0] < x1) & (high[:, 1] >= z0) & (low[:, 1] < z1)
            if keep.any(): out.append(({k: v[keep] for k, v in a.items()}, *take(p, n, keep)))
    return join(out)


@functools.lru_cache(12)
def built(folder, cx, cz):
    """Square metres under roofs per GRID square of a cell."""
    r = raw(folder, "building", cx, cz)
    out = np.zeros((CELLS, CELLS), np.float32)
    if r is None: return out
    a, p, n = r; low, high = bounds(p, n); mid = (low + high) / 2
    i = np.clip(((mid - (cx * CELL, cz * CELL)) // GRID).astype(int), 0, CELLS - 1)
    np.add.at(out, (i[:, 1], i[:, 0]), np.minimum(a["area"], 6000))
    return out


def density(folder, cx, cz):
    """Share of the ground under roofs, smoothed over about a kilometre, with one square to spare on each side."""
    m = 16; big = np.zeros((CELLS + 2 * m,) * 2, np.float32)
    for dz in (-1, 0, 1):
        for dx in (-1, 0, 1):
            b = built(folder, cx + dx, cz + dz)
            z = slice(max(0, m + dz * CELLS), min(CELLS + 2 * m, m + (dz + 1) * CELLS)); x = slice(max(0, m + dx * CELLS), min(CELLS + 2 * m, m + (dx + 1) * CELLS))
            big[z, x] = b[slice(z.start - m - dz * CELLS, z.stop - m - dz * CELLS), slice(x.start - m - dx * CELLS, x.stop - m - dx * CELLS)]
    return ndimage.gaussian_filter(big / GRID ** 2, 2.6)[m - 1:-m + 1, m - 1:-m + 1]


def look(d, cx, cz, x, z):
    """The density at places, straight between squares."""
    u = np.clip((np.asarray(x) - cx * CELL) / GRID - 0.5 + 1, 0, CELLS + 1); v = np.clip((np.asarray(z) - cz * CELL) / GRID - 0.5 + 1, 0, CELLS + 1)
    return ndimage.map_coordinates(d, [v, u], order=1, mode="nearest")


def ragged(d, x, z):
    """How far inside a town a place is: above 1 it stays."""
    return d / TOWN * np.exp(1.5 * (noise(x, z, 700, 1) - 0.5) + 1.2 * (noise(x, z, 190, 2) - 0.5))


def heights(a, d, x, z):
    """Metres. What the map lacks is drawn from what such buildings usually measure."""
    h = np.where(np.isfinite(a["height"]) & (a["height"] > 0), a["height"], a["floors"] * 3.5)
    r = chance(x, z, 5); size = a["area"]
    guess = np.where(size < 350, 4 + 4 * r, 4.5 + 7 * r ** 2 + np.minimum(1, d / 0.3) * np.where(r > 0.6, 20 * (r - 0.6), 0) * (size > 400))
    # Rows of the oldest, densest quarters
    guess = np.where((size < 350) & (d > 0.35), 5 + 7 * r, guess)
    return np.where(np.isfinite(h) & (h > 0), h, guess)


def kinds(a):
    use = np.array([KIND.get(u, 0) for u in USE], np.uint8)[a["use"]]
    names, back = np.unique(a["cls"], return_inverse=True)
    return np.where((c := np.array([CLASS.get(n.decode(), 0) for n in names], np.uint8)[back]) > 0, c, use)


def rgb(c):
    """4 bits a channel with the top bit set, or 0 for none."""
    return np.where(c < 0, 0, 0x8000 | (c >> 12 & 0xf00) | (c >> 8 & 0xf0) | (c >> 4 & 0xf)).astype(np.uint16)


def table(points, counts, columns, x0, z0):
    """A ragged table: row count, point count, columns one after the other, then points as steps from the one before."""
    start = np.cumsum(counts) - counts
    step = np.diff(points, axis=0, prepend=points[:1]) if len(points) else points
    if len(points): step[start] = 0
    first = points[start] - (2 * x0, 2 * z0) if len(counts) else points
    step = np.clip(step, -32768, 32767).astype("<i2"); b = step.T.reshape(-1).view(np.uint8).reshape(-1, 2)
    return b"".join([struct.pack("<II", len(counts), len(points)), counts.astype("<u2").tobytes(), first[:, 0].astype("<i4").tobytes(), first[:, 1].astype("<i4").tobytes(),
                     *(c.tobytes() for c in columns), b[:, 0].tobytes(), b[:, 1].tobytes()])


def houses(folder, cx, cz, d):
    """Every building that stays, with its parts right after it."""
    r = around(folder, "building", cx, cz, 200)
    if r is None: return None
    a, p, n = r; low, high = bounds(p, n); mid = (low + high) / 2; x, z = mid.T
    here = look(d, cx, cz, x, z); inside = ragged(here, x, z) > 1
    a["h"] = heights(a, here, x, z); a["kind"] = kinds(a); a["density"] = np.clip(np.round(here * 400), 0, 254).astype(np.uint8)
    keep = (a["area"] >= 24) & (inside | (chance(x, z, 6) < LONE) | (a["h"] > 25))
    a["density"][~inside] = 0
    a["part"] = np.zeros(len(n), np.uint8); a["order"] = np.arange(len(n)) * 2.0
    a = {k: v[keep] for k, v in a.items()}; p, n = take(p, n, keep)
    q = around(folder, "building_part", cx, cz, 400)
    if q is not None and len(n):
        b, pp, pn = q
        by = {i: k for k, i in enumerate(a["id"]) if a["parts"][k]}
        of = np.array([by.get(i, -1) for i in b["id"]]); ok = of >= 0
        if ok.any():
            b = {k: v[ok] for k, v in b.items()}; pp, pn = take(pp, pn, ok); of = of[ok]
            h = np.where(np.isfinite(b["height"]) & (b["height"] > 0), b["height"], b["floors"] * 3.5)
            # A part without a height tells nothing; a building with parts stands only as tall as its lowest one outside them.
            ok = np.isfinite(h) & (h > 0); b = {k: v[ok] for k, v in b.items()}; pp, pn = take(pp, pn, ok); of, h = of[ok], h[ok]
            lowest = np.full(len(n), np.inf); np.minimum.at(lowest, of, h)
            whole = np.isfinite(lowest); a["h"][whole] = np.minimum(a["h"][whole], lowest[whole])
            extra = {k: a[k][of] for k in ("kind", "density", "id")}
            extra |= {"h": h, "part": np.ones(len(of), np.uint8), "order": a["order"][of] + 1, "area": b["area"]}
            extra |= {k: np.where(b[k] > 0, b[k], a[k][of]) for k in ("material", "roof")} | {k: np.where(b[k] >= 0, b[k], a[k][of]) for k in ("wall_colour", "roof_colour")}
            a = {k: np.concatenate([a[k], extra[k]]) for k in extra}; p, n = np.concatenate([p, pp]), np.concatenate([n, pn])
            order = np.argsort(a["order"], kind="stable"); p, n = take(p, n, order); a = {k: v[order] for k, v in a.items()}
    return a, p, n


def columns(a):
    return [np.clip(np.round(a["h"] * 10), 10, 65535).astype("<u2"), a["kind"], (a["material"] << 4 | a["roof"]).astype(np.uint8), a["density"], a["part"].astype(np.uint8),
            rgb(a["wall_colour"]).astype("<u2"), rgb(a["roof_colour"]).astype("<u2")]


def anchor(bridges, ground):
    """
    Where a bridge's ends hang: on the ground, or, where bridges meet in the air, between the nearest two places on
    the ground that they lead to. For each bridge and end: (in the air, [(x, z, share), (x, z, share)]).
    """
    import heapq
    graph = defaultdict(list)
    for p in bridges:
        a, b = tuple(p[0]), tuple(p[-1]); length = float(np.hypot(*np.diff(p, axis=0).T).sum()) / 2
        graph[a].append((b, length)); graph[b].append((a, length))
    def at(node):
        if node in ground or len(graph[node]) == 1: return 0, [(*node, 1.0), (*node, 0.0)]
        best, seen, found = [(0.0, node)], set(), []
        while best and len(found) < 2 and len(seen) < 400:
            far, here = heapq.heappop(best)
            if here in seen: continue
            seen.add(here)
            if here != node and (here in ground or len(graph[here]) == 1): found.append((here, far)); continue
            for there, length in graph[here]: heapq.heappush(best, (far + length, there))
        if not found: return 1, [(*node, 1.0), (*node, 0.0)]
        if len(found) == 1: found.append((found[0][0], 1e9))
        w = 1 / max(1, found[0][1]); v = 1 / max(1, found[1][1])
        return 1, [(*found[0][0], w / (w + v)), (*found[1][0], v / (w + v))]
    return [(at(tuple(p[0])), at(tuple(p[-1]))) for p in bridges]


def ways(folder, cx, cz, d):
    """Streets and railways of towns, and every larger bridge: (class, flag, points, ends or None)."""
    r = around(folder, "segment", cx, cz, 1500)
    if r is None: return []
    a, p, n = r; start = np.cumsum(n) - n
    low, high = bounds(p, n); mid = (low + high) / 2
    # In a town where its middle is; past the cell's own density map the edge's value stands in.
    town = ragged(look(d, cx, cz, *mid.T), *mid.T) > 1
    bridge, tunnel = a["flag"] == 1, a["flag"] == 2
    ground = {tuple(q) for i in np.flatnonzero(~bridge) for q in (p[start[i]], p[start[i] + n[i] - 1])}
    big = (a["cls"] < MAJOR) | (a["cls"] >= RAIL)
    out = [(a["cls"][i], a["flag"][i], p[start[i]:start[i] + n[i]], None) for i in np.flatnonzero(~bridge & town)]
    spans = defaultdict(list)
    for i in np.flatnonzero(bridge & (town | big)): spans[int(a["cls"][i])].append(p[start[i]:start[i] + n[i]])
    made = []
    for c, lines in spans.items():
        whole = shapely.ops.linemerge([shapely.LineString(q) for q in lines if len(q) > 1 and not np.array_equal(q[0], q[-1])] or [shapely.LineString()])
        made += [(c, np.round(shapely.get_coordinates(q)).astype(np.int32)) for q in getattr(whole, "geoms", [whole]) if not q.is_empty]
    for (c, q), ends in zip(made, anchor([q for _, q in made], ground)): out.append((c, 1, q, ends))
    return out


def ways_table(rows, x0, z0):
    if not rows: return struct.pack("<II", 0, 0)
    n = np.array([len(r[2]) for r in rows]); p = np.concatenate([r[2] for r in rows])
    data = table(p, n, [np.array([r[0] for r in rows], np.uint8), np.array([r[1] for r in rows], np.uint8)], x0, z0)
    for r in rows:
        if r[1] == 1:
            for air, anchors in r[3]:
                data += struct.pack("<B", air) + b"".join(struct.pack("<iif", x, z, w) for x, z, w in anchors)
    return data


def cell(args):
    folder, out, cx, cz = args
    d = density(folder, cx, cz); x0, z0 = cx * CELL, cz * CELL
    h = houses(folder, cx, cz, d); w = ways(folder, cx, cz, d); t = around(folder, "infrastructure", cx, cz, 60)
    if h is None and not w: return None
    blocks = [b""] * (BLOCKS * BLOCKS)
    empty = struct.pack("<II", 0, 0)
    if h is not None:
        a, p, n = h; low, high = bounds(p, n)
        # A building's parts go wherever the building does.
        group = np.cumsum(a["part"] == 0) - 1; first = np.flatnonzero(a["part"] == 0)
        glow, ghigh = np.minimum.reduceat(low, first)[group], np.maximum.reduceat(high, first)[group]
        i0, i1 = np.floor((glow - MARGIN - (x0, z0)) / BLOCK).astype(int), np.floor((ghigh + MARGIN - (x0, z0)) / BLOCK).astype(int)
    wb = [shapely.LineString(r[2] / 2).bounds for r in w]; wb = np.array(wb) if wb else np.zeros((0, 4))
    point = None
    if t is not None: point = (t[0]["cls"], t[1][np.cumsum(t[2]) - t[2]]); keep = (point[0] != POINTS.index("pier")); point = (point[0][keep], point[1][keep])
    for bz in range(BLOCKS):
        for bx in range(BLOCKS):
            ox, oz = x0 + bx * BLOCK, z0 + bz * BLOCK
            some = np.zeros(0, int)
            if h is not None: some = np.flatnonzero((i0[:, 0] <= bx) & (i1[:, 0] >= bx) & (i0[:, 1] <= bz) & (i1[:, 1] >= bz))
            near = np.flatnonzero((wb[:, 0] < ox + BLOCK + MARGIN) & (wb[:, 2] > ox - MARGIN) & (wb[:, 1] < oz + BLOCK + MARGIN) & (wb[:, 3] > oz - MARGIN))
            lines = [w[i] for i in near]
            # A straight tunnel or bridge's box can miss the block by a lot
            square = shapely.box(ox - MARGIN, oz - MARGIN, ox + BLOCK + MARGIN, oz + BLOCK + MARGIN)
            lines = [r for r in lines if len(r[2]) > 1 and shapely.intersects(shapely.LineString(r[2] / 2), square)]
            if not len(some) and not lines: continue
            data = empty
            if len(some): pp, nn = take(p, n, some); data = table(pp, nn, columns({k: v[some] for k, v in a.items()}), ox, oz)
            data += ways_table(lines, ox, oz)
            marks = b"\0\0\0\0"
            if point is not None:
                m = np.all((point[1] / 2 >= (ox - 40, oz - 40)) & (point[1] / 2 < (ox + BLOCK + 40, oz + BLOCK + 40)), axis=1)
                q = point[1][m] - (2 * ox, 2 * oz); marks = struct.pack("<I", int(m.sum())) + point[0][m].astype(np.uint8).tobytes() + q[:, 0].astype("<i4").tobytes() + q[:, 1].astype("<i4").tobytes()
            blocks[bz * BLOCKS + bx] = zlib.compress(data + marks, 9)
    # The far view: how built-up, how far inside a town, and the tall buildings.
    size = CELL // FAR; roofs = np.zeros((size, size), np.float32)
    at = (np.arange(size) + 0.5) * FAR; gx, gz = np.meshgrid(x0 + at, z0 + at)
    town = np.clip(np.round(64 * np.log2(np.maximum(1e-3, ragged(look(d, cx, cz, gx.ravel(), gz.ravel()), gx.ravel(), gz.ravel()))) / 4 + 64), 0, 255).astype(np.uint8)
    tall = empty
    if h is not None:
        mid = (low + high) / 2; i = ((mid - (x0, z0)) // FAR).astype(int); ok = np.all((i >= 0) & (i < size), axis=1) & (a["part"] == 0)
        np.add.at(roofs, (i[ok, 1], i[ok, 0]), a["area"][ok])
        group_tall = np.maximum.reduceat(a["h"], first)[group] >= TALL
        big = np.flatnonzero((a["h"] >= TALL) & group_tall)
        if len(big):
            lines = shapely.simplify(shapely.linearrings(*[(take(p, n, big))[0] / 2], indices=np.repeat(np.arange(len(big)), n[big])), 1.5)
            q, of = shapely.get_coordinates(lines, return_index=True); last = np.r_[of[1:] != of[:-1], True]
            tall = table(np.round(q[~last] * 2).astype(np.int32), np.bincount(of[~last], minlength=len(big)), columns({k: v[big] for k, v in a.items()}), x0, z0)
    far = zlib.compress(np.clip(roofs / FAR ** 2 * 255, 0, 255).astype(np.uint8).tobytes() + town.tobytes() + tall, 9)
    head = 12 + 8 * (BLOCKS * BLOCKS + 1); offset, index = head, b""
    for b in [far, *blocks]: index += struct.pack("<II", offset if b else 0, len(b)); offset += len(b)
    os.makedirs(out, exist_ok=True)
    with open(f"{out}/{cx}_{cz}.etn", "wb") as f: f.write(b"ETN1" + struct.pack("<ii", cx, cz) + index + far + b"".join(blocks))
    return cx, cz, offset, 0 if h is None else len(h[2]), len(w)


def cells(folder):
    out = set()
    for kind in ("building", "segment"):
        for path in glob.glob(f"{folder}/{kind}/*"): out.add(tuple(map(int, os.path.basename(path).split(".")[0].split("_"))))
    return sorted(out, key=lambda c: (c[1], c[0]))


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--raw", required=True); ap.add_argument("--out", required=True); ap.add_argument("--jobs", type=int, default=4)
    ap.add_argument("--cells", nargs="*"); ap.add_argument("--new", action="store_true", help="leave out cells already made")
    a = ap.parse_args()
    todo = [tuple(map(int, c.split(","))) for c in a.cells] if a.cells else cells(a.raw)
    if a.new: todo = [c for c in todo if not os.path.exists(f"{a.out}/{c[0]}_{c[1]}.etn")]
    begin, size, many = time.time(), 0, 0
    with multiprocessing.get_context("spawn").Pool(a.jobs, maxtasksperchild=200) as pool:
        for k, r in enumerate(pool.imap_unordered(cell, [(a.raw, a.out, *c) for c in todo], chunksize=4 if not a.cells else 1)):
            if r: size += r[2]; many += r[3]
            if (k + 1) % 100 == 0 or a.cells: print(f"{k + 1} of {len(todo)} cells, {size / 1e6:.0f} MB, {many / 1e6:.2f} M buildings, {time.time() - begin:.0f} s", r if a.cells else "", flush=True)
    # The list of files, so that the game need not ask for those that do not exist.
    made = sorted(tuple(map(int, os.path.basename(p)[:-4].split("_"))) for p in glob.glob(f"{a.out}/*.etn"))
    with open(f"{a.out}/cells.bin", "wb") as f: f.write(np.array(made, "<i4").tobytes())


if __name__ == "__main__":
    main()
