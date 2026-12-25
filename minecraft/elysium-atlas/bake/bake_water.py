"""Bake rivers and lakes for an existing atlas: writes ATLAS/water.bin.gz and adds "water" to atlas.json.

Rivers: Natural Earth 10m centrelines plus the Europe supplement, oriented and sized from hydro_v2
(5 km grid: Q, A). Water level per vertex = running minimum of atlas terrain from the source, so it
never rises downstream. Lakes: Natural Earth 10m lakes plus the Europe supplement; level = low
percentile of atlas terrain inside the outline (the DEM stores the lake surface).
Streams: the hydro_v2 drainage network below the NE rivers (bake_streams.py).

Usage: python3 bake_water.py ATLAS_DIR NE_DIR HYDRO_NPZ [ATLAS_VERSION]
Water changes terrain, so give the atlas a new version (the mod warns when a world's atlas changes).
"""
import gzip, json, math, os, struct, sys, time
import tile_water
import numpy as np
import shapely
from shapely.geometry import shape, LineString, Polygon, MultiPolygon
from shapely.strtree import STRtree

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from bake_atlas import ee_fwd, ee_inv, plain_m, MPB, SEA_Y, P  # noqa: E402
from bake_streams import bake_streams  # noqa: E402
import pieces  # noqa: E402

# ---- frozen parameters (changing any changes terrain: bump the atlas version)
WATER_FORMAT = 2         # 2: river count after the segment count; segments past it are streams
DENSIFY = 8.0            # blocks between river vertices
SEG_OUT = 16.0           # blocks between output river vertices
MIN_HALF_WIDTH = 4.0     # density terrain is interpolated over 4-block cells, so narrower channels vanish
MAX_HALF_WIDTH = 32.0
Q_FLOOR = 20.0           # m3/s; every NE river is at least this big
MIN_LAKE_AREA = 16 * 16  # blocks^2
BUCKET = 64              # spatial index cell in blocks (Java uses the same)
LAKE_REACH = 128         # lake edges are indexed this far out; interior buckets cover the rest
HYDRO_RES_KM = 5.0


def half_width(q):
    return float(np.clip(1.8 * q ** 0.28, MIN_HALF_WIDTH, MAX_HALF_WIDTH))


def channel_depth(hw):
    return float(np.clip(2.0 + 0.25 * hw, 3.0, 10.0))


def lake_depth(area_blocks):
    return float(np.clip(0.15 * math.sqrt(area_blocks), 3.0, 48.0))


def to_blocks(lon, lat):
    x, y = ee_fwd(np.asarray(lon, np.float64), np.asarray(lat, np.float64))
    return x / MPB, -y / MPB


# ---- atlas sampler (bilinear on cell centres; finest level first, like Atlas.height)
NO_DATA = -32768


class AtlasSampler:
    def __init__(self, d):
        self.d = d; m = json.load(open(os.path.join(d, "atlas.json")))
        self.levels = sorted(m["levels"], key=lambda l: (l["cell"], l["name"] == "auto")); self.tile = m["tile_size"]; self.index = {}   # hand boxes beat chosen tiles

    def _level(self, lv):
        """Where a level's tiles are: (first tx, first tz, slot of each tile, tiles). Slot 0 is a tile without data."""
        k = lv["name"]
        if k not in self.index:
            at = np.array([[int(v) for v in f.split(".")[0].split("_")] for f in os.listdir(os.path.join(self.d, lv["dir"])) if f.endswith(".bin.gz")])
            lo, hi = at.min(0), at.max(0)
            slot = np.zeros((hi[1] - lo[1] + 1, hi[0] - lo[0] + 1), np.int32); slot[at[:, 1] - lo[1], at[:, 0] - lo[0]] = np.arange(1, len(at) + 1)
            tiles = np.full((len(at) + 1, self.tile, self.tile), NO_DATA, "<i2")      # memory is only used once a tile is read
            self.index[k] = (lo, slot, tiles, np.vstack(([[0, 0]], at)), np.r_[True, np.zeros(len(at), bool)])
        return self.index[k]

    def _cells(self, lv, i, j):
        T = self.tile; lo, slot, tiles, at, loaded = self._level(lv)
        tx, tz = i // T - lo[0], j // T - lo[1]
        ok = (tx >= 0) & (tx < slot.shape[1]) & (tz >= 0) & (tz < slot.shape[0])
        s = np.where(ok, slot[np.where(ok, tz, 0), np.where(ok, tx, 0)], 0)
        for n in np.unique(s[~loaded[s]]):
            raw = gzip.open(os.path.join(self.d, lv["dir"], f"{at[n][0]}_{at[n][1]}.bin.gz")).read()
            tiles[n] = np.frombuffer(raw[8:8 + 2 * T * T], "<i2").reshape(T, T); loaded[n] = True
        return tiles[s, j % T, i % T].astype(np.int32)

    def reaches(self, b, margin=64):
        """Whether any level has tiles in the block box (xmin, zmin, xmax, zmax)."""
        for lv in self.levels:
            lo, slot = self._level(lv)[:2]; s = self.tile * lv["cell"]
            if b[2] + margin >= lo[0] * s and b[0] - margin <= (lo[0] + slot.shape[1]) * s and b[3] + margin >= lo[1] * s and b[1] - margin <= (lo[1] + slot.shape[0]) * s: return True
        return False

    def height(self, x, z):
        x = np.asarray(x, np.float64); z = np.asarray(z, np.float64); res = np.full(x.shape, np.nan)
        for lv in self.levels:
            todo = np.isnan(res)
            if not todo.any(): break
            c = lv["cell"]; u = x[todo] / c - 0.5; v = z[todo] / c - 0.5
            lo, slot = self._level(lv)[:2]; T = self.tile            # most points are far from most detail boxes
            if u.max() < lo[0] * T - 1 or v.max() < lo[1] * T - 1 or u.min() > (lo[0] + slot.shape[1]) * T or v.min() > (lo[1] + slot.shape[0]) * T: continue
            i = np.floor(u).astype(np.int64); j = np.floor(v).astype(np.int64); fu = u - i; fv = v - j
            h00 = self._cells(lv, i, j); h10 = self._cells(lv, i + 1, j); h01 = self._cells(lv, i, j + 1); h11 = self._cells(lv, i + 1, j + 1)
            ok = (h00 > NO_DATA) & (h10 > NO_DATA) & (h01 > NO_DATA) & (h11 > NO_DATA)
            val = ((h00 * (1 - fu) + h10 * fu) * (1 - fv) + (h01 * (1 - fu) + h11 * fu) * fv) / 8.0
            r = res[todo]; r[ok] = val[ok]; res[todo] = r
        return res


# ---- hydro_v2 grid (5 km Equal Earth, same projection; km units, y up)
class Hydro:
    def __init__(self, path):
        d = np.load(path); self.Q = d["Q"]; self.A = d["A"]
        self.sea, self.ice, self.lake, self.river = d["sea"], d["ice"], d["lake"], d["river"]
        ny, nx = self.Q.shape
        self.XM = float(ee_fwd(np.array(11.0 + 179.999), np.array(0.0))[0]) / 1000; self.YM = float(ee_fwd(np.array(0.0), np.array(90.0))[1]) / 1000
        self.nx, self.ny = nx, ny

    def sample(self, bx, bz, arr, r=1):
        xk, yk = (v / 1000 for v in plain_m(np.asarray(bx) * MPB, -np.asarray(bz) * MPB))
        i = np.floor((xk + self.XM) / HYDRO_RES_KM).astype(int); j = np.floor((self.YM - yk) / HYDRO_RES_KM).astype(int)
        best = np.zeros(i.shape, np.float64)
        for dj in range(-r, r + 1):
            for di in range(-r, r + 1):
                ii = np.clip(i + di, 0, self.nx - 1); jj = np.clip(j + dj, 0, self.ny - 1)
                best = np.maximum(best, arr[jj, ii])
        return best


def load_features(ne, name):
    return json.load(open(os.path.join(ne, name + ".geojson")))["features"]


def project(geom):
    return shapely.transform(geom, lambda c: np.column_stack(to_blocks(c[:, 0], c[:, 1])))


# ---- city lenses: real water outlines
LENS_WATER_M = 40000.0      # how far from a lens's centre the real outlines replace the coarse sources
LENS_MIN_M2 = 150000.0      # smaller ponds are left out
LENSES = [s for s in P.get("city_patches") or [] if s.get("ring") == "lens"]


def near_lens(x, z):
    """Which atlas block positions lie where a city lens takes its water from real outlines."""
    lon, lat, _ = ee_inv(np.asarray(x, np.float64) * MPB, -np.asarray(z, np.float64) * MPB)
    out = np.zeros(np.shape(x), bool)
    for s in LENSES:
        clon, clat = s["lonlat"]
        out |= np.hypot((lon - clon) * 111320 * math.cos(math.radians(clat)), (lat - clat) * 110540) < LENS_WATER_M
    return out


def overture_water(cache, s):
    """Lake, reservoir and river polygons (lon, lat) round a lens from Overture Maps, kept beside the atlas."""
    path = f"{cache}.{s['name']}.water.json.gz"
    if not os.path.exists(path):
        import pyarrow.fs as pfs, pyarrow.dataset as ds, pyarrow.compute as pc
        from fetch_overture import newest_release
        fs = pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)
        clon, clat = s["lonlat"]; dlat = LENS_WATER_M / 110540; dlon = LENS_WATER_M / (111320 * math.cos(math.radians(clat)))
        box = ((pc.field("bbox", "xmax") > clon - dlon) & (pc.field("bbox", "xmin") < clon + dlon)
               & (pc.field("bbox", "ymax") > clat - dlat) & (pc.field("bbox", "ymin") < clat + dlat))
        t = ds.dataset(f"overturemaps-us-west-2/release/{newest_release(fs)}/theme=base/type=water/", filesystem=fs, format="parquet").to_table(
            filter=box, columns=["geometry", "subtype", "is_intermittent", "names"]).to_pylist()
        m2 = 111320 * math.cos(math.radians(clat)) * 110540
        out = []
        for r in t:
            if r["is_intermittent"] or r["subtype"] not in ("lake", "reservoir", "river", "water"): continue
            g = shapely.from_wkb(r["geometry"])
            if g.geom_type in ("Polygon", "MultiPolygon") and g.area * m2 >= LENS_MIN_M2:
                out.append([(r["names"] or {}).get("primary") or "", shapely.geometry.mapping(shapely.make_valid(g))])
        with gzip.open(path, "wt") as f: json.dump(out, f)
    with gzip.open(path, "rt") as f: return [(n, shape(g)) for n, g in json.load(f)]


def bake_lakes(ne, atlas):
    main = [f for f in load_features(ne, "ne_10m_lakes") if f["geometry"]]
    eu = [f for f in load_features(ne, "ne_10m_lakes_europe") if f["geometry"]]
    polys = []
    for src, fs in (("main", main), ("eu", eu)):
        for f in fs:
            g = shape(f["geometry"])
            if not g.is_valid: g = g.buffer(0)
            polys.append((src, f["properties"].get("name") or "", g))
    main_tree = STRtree([g for s, _, g in polys if s == "main"])
    lakes, t0 = [], time.time()
    for src, name, g in polys:
        if src == "eu":
            rp = g.representative_point()
            if len(main_tree.query(rp, predicate="within")): continue
        pb = project(g)
        if not pb.is_valid: pb = pb.buffer(0)
        for p in (pb.geoms if isinstance(pb, MultiPolygon) else [pb]):
            if p.area < MIN_LAKE_AREA or not atlas.reaches(p.bounds): continue      # no terrain under it: dropped below anyway
            lakes.append((name, shapely.geometry.polygon.orient(p, 1.0)))
    for s in LENSES:
        real = []
        for name, g in overture_water(os.path.normpath(atlas.d), s):
            pb = project(g)
            if not pb.is_valid: pb = pb.buffer(0)
            for p in getattr(pb, "geoms", [pb]):
                if p.geom_type != "Polygon" or p.area < MIN_LAKE_AREA or not atlas.reaches(p.bounds): continue
                real.append((name, shapely.geometry.polygon.orient(p, 1.0)))
        if real:      # they stand in for the coarse lakes they cover
            tree = STRtree([p for _, p in real])
            lakes = [(n, p) for n, p in lakes if not len(tree.query(p, predicate="intersects"))] + real
            print(f"lens {s['name']}: {len(real)} real water outlines", flush=True)
    # level: the DEM stores either the flat lake surface or (big lakes) bathymetry. Flat interior -> its
    # median; otherwise just under the shore. Never above the low shore points, or the water spills.
    out = []
    for name, p in lakes:
        minx, minz, maxx, maxz = p.bounds; step = max(4.0, math.sqrt(p.area) / 24)
        gx, gz = np.meshgrid(np.arange(minx + step / 2, maxx, step), np.arange(minz + step / 2, maxz, step))
        inside = shapely.contains_xy(p, gx, gz)
        if not inside.any():
            c = p.representative_point(); gx, gz, inside = np.array([c.x]), np.array([c.y]), np.array([True])
        hi = atlas.height(gx[inside], gz[inside]); hi = hi[~np.isnan(hi)]
        ring = p.buffer(3).exterior; n = int(max(16, ring.length / 8))
        sp = shapely.get_coordinates(shapely.line_interpolate_point(ring, np.linspace(0, 1, n, endpoint=False), normalized=True))
        hs = atlas.height(sp[:, 0], sp[:, 1]); hs = hs[~np.isnan(hs)]
        if len(hi) == 0 or len(hs) == 0: continue
        p20, p50 = np.percentile(hi, [20, 50]); shore = math.floor(np.percentile(hs, 5))
        level = min(math.floor(p50) + 1 if p50 - p20 < 1.5 else shore - 1, shore)
        level = max(level, SEA_Y)  # a lake at sea level merges with the sea
        out.append({"name": name, "poly": p, "level": level, "depth": lake_depth(p.area)})
    print(f"lakes: {len(out)} kept of {len(polys)} ({time.time() - t0:.0f} s)", flush=True)
    return out


def densify(coords, step):
    c = np.asarray(coords, np.float64)
    if len(c) < 2: return c
    d = np.diff(c, axis=0); n = np.maximum(1, np.ceil(np.hypot(*d.T) / step)).astype(np.int64)   # pieces per segment
    k = np.repeat(np.arange(len(n)), n); t = np.arange(len(k)) - np.repeat(np.cumsum(n) - n, n) + 1
    return np.vstack((c[:1], c[k] + d[k] * t[:, None] / n[k][:, None]))


# ---- entrenched rivers (profile key snap_rivers)
SNAP_REACH = 60          # detail cells: how far from the Natural Earth line the valley floor is searched for
SNAP_REF = 121           # detail cells: window of the local floor a path's height is measured against


def snap_to_floor(lines, atlas):
    """Move river lines onto the valley floor of the finest level.

    Natural Earth centrelines are kilometres coarse against a 15 m atlas: in a canyon the line climbs the walls, and
    carving it there cuts a slot through them. Inside the finest level each run of a line is replaced by the cheapest
    path between its two ends, where a cell costs more the higher it stands above the lowest ground around it."""
    from scipy import ndimage as ndi
    from scipy.sparse import coo_matrix
    from scipy.sparse.csgraph import dijkstra
    lv = atlas.levels[0]; c = lv["cell"]; i0, j0, i1, j1 = lv["cells"]
    W, H = i1 - i0, j1 - j0
    jj, ii = np.mgrid[j0:j1, i0:i1]
    h = atlas._cells(lv, ii.ravel(), jj.ravel()).reshape(H, W).astype(np.float32) / 8.0
    floor = ndi.minimum_filter(h, SNAP_REF)

    def path(run):
        cells = np.column_stack((run[:, 0] / c - i0, run[:, 1] / c - j0)).astype(int)
        lo = np.maximum(cells.min(0) - SNAP_REACH, 0); hi = np.minimum(cells.max(0) + SNAP_REACH + 1, (W, H))
        w, ht = hi - lo
        mask = np.ones((ht, w), bool); mask[cells[:, 1] - lo[1], cells[:, 0] - lo[0]] = False
        mask = ndi.distance_transform_edt(mask) <= SNAP_REACH
        sub = h[lo[1]:hi[1], lo[0]:hi[0]]
        cost = np.exp(np.clip(sub - floor[lo[1]:hi[1], lo[0]:hi[0]], 0, 96) / 8.0)
        ids = np.full((ht, w), -1); n = int(mask.sum()); ids[mask] = np.arange(n)
        src, dst, val = [], [], []
        for dy, dx in ((0, 1), (1, 0), (1, 1), (1, -1)):
            a = (slice(0, ht - dy), slice(max(-dx, 0), w - max(dx, 0))); b = (slice(dy, ht), slice(max(dx, 0), w - max(-dx, 0)))
            ok = mask[a] & mask[b]
            src.append(ids[a][ok]); dst.append(ids[b][ok]); val.append((cost[a][ok] + cost[b][ok]) * 0.5 * math.hypot(dx, dy))
        g = coo_matrix((np.concatenate(val), (np.concatenate(src), np.concatenate(dst))), (n, n)).tocsr()
        first, last = (ids[q[1] - lo[1], q[0] - lo[0]] for q in (cells[0], cells[-1]))
        _, pred = dijkstra(g, directed=False, indices=first, return_predecessors=True)
        out, k = [], last
        while k >= 0 and k != first: out.append(k); k = pred[k]
        if k < 0: return run
        out.append(first)
        ys, xs = np.nonzero(mask)
        pts = np.column_stack(((xs[out[::-1]] + lo[0] + i0 + 0.5) * c, (ys[out[::-1]] + lo[1] + j0 + 0.5) * c))
        k = 5                                   # smooth the grid steps out of the path
        if len(pts) > k:
            sm = np.column_stack([np.convolve(pts[:, a], np.ones(k) / k, mode="valid") for a in (0, 1)])
            pts = np.vstack((pts[:1], sm, pts[-1:]))
        return pts

    out, moved = [], 0
    for name, lb in lines:
        pts = densify(lb.coords, c * 4)
        inside = (pts[:, 0] >= (i0 + 1) * c) & (pts[:, 0] < (i1 - 1) * c) & (pts[:, 1] >= (j0 + 1) * c) & (pts[:, 1] < (j1 - 1) * c)
        if inside.sum() < 8:
            out.append((name, lb)); continue
        parts, k = [], 0
        while k < len(pts):
            e = k
            while e < len(pts) and inside[e] == inside[k]: e += 1
            run = pts[k:e]
            if inside[k] and len(run) >= 8:
                run = path(run); moved += 1
            parts.append(run); k = e
        out.append((name, LineString(np.vstack(parts))))
    print(f"snapped {moved} river runs to the valley floor", flush=True)
    return out


def bake_rivers(ne, atlas, hydro, lakes):
    main = [f for f in load_features(ne, "ne_10m_rivers_lake_centerlines") if f["geometry"]]
    eu = [f for f in load_features(ne, "ne_10m_rivers_europe") if f["geometry"]]
    lines = []
    for src, fs in (("main", main), ("eu", eu)):
        for f in fs:
            g = shape(f["geometry"])
            for ls in (g.geoms if g.geom_type == "MultiLineString" else [g]):
                lb = project(ls)
                if lb.length >= 16: lines.append((src, f["properties"].get("name") or "", lb))
    # Europe lines that retrace a main line would cut a second channel beside it
    main_geoms = [g for s, _, g in lines if s == "main"]; eu_geoms = [g for s, _, g in lines if s == "eu"]
    env = shapely.union_all(eu_geoms).envelope.buffer(64)
    near_main = shapely.union_all([g for g in main_geoms if g.intersects(env)]).buffer(12)
    shapely.prepare(near_main)
    kept = []
    for src, name, lb in lines:
        if src == "eu":
            pts = densify(lb.coords, 64)
            if shapely.contains_xy(near_main, pts[:, 0], pts[:, 1]).mean() > 0.5: continue
        kept.append((name, lb))
    if P.get("snap_rivers"): kept = snap_to_floor(kept, atlas)
    lake_tree = STRtree([l["poly"] for l in lakes])
    segs, t0 = [], time.time()
    for name, lb in kept:
        c = densify(lb.coords, DENSIFY)
        if len(c) < 2: continue
        # orient downstream: drainage area grows downstream
        a_end = hydro.sample(c[[0, -1], 0], c[[0, -1], 1], hydro.A, r=2)
        h_end = atlas.height(c[[0, -1], 0], c[[0, -1], 1])
        if a_end[0] > a_end[1] * 1.05 or (abs(a_end[0] - a_end[1]) <= a_end[1] * 0.05 and np.nan_to_num(h_end[0]) < np.nan_to_num(h_end[1])):
            c = c[::-1]
        h = atlas.height(c[:, 0], c[:, 1])
        if np.isnan(h).all(): continue
        h = np.where(np.isnan(h), SEA_Y - 8, h)
        q = np.maximum.accumulate(np.maximum(hydro.sample(c[:, 0], c[:, 1], hydro.Q, r=1), Q_FLOOR))
        # lake membership per vertex
        in_lake = np.full(len(c), -1)
        for k in lake_tree.query(lb.buffer(1)):
            m = shapely.contains_xy(lakes[k]["poly"], c[:, 0], c[:, 1]); in_lake[m] = k
        level = np.empty(len(c)); cur = np.inf
        for k in range(len(c)):
            if in_lake[k] >= 0: cur = lakes[in_lake[k]]["level"]
            else: cur = min(cur, math.floor(h[k]) - 1)
            level[k] = max(cur, SEA_Y)
        # resample to output spacing, keep runs outside lakes
        step = max(1, int(round(SEG_OUT / DENSIFY)))
        idx = list(range(0, len(c), step))
        if idx[-1] != len(c) - 1: idx.append(len(c) - 1)
        for a, b in zip(idx[:-1], idx[1:]):
            if in_lake[a] >= 0 and in_lake[b] >= 0: continue
            hw0, hw1 = half_width(q[a]), half_width(q[b])
            segs.append((c[a, 0], c[a, 1], c[b, 0], c[b, 1], level[a], level[b], hw0, hw1, channel_depth(max(hw0, hw1))))
    print(f"rivers: {len(kept)} lines, {len(segs)} segments ({time.time() - t0:.0f} s)", flush=True)
    return segs


def lake_edges_and_interior(lakes):
    edges, interior = [], {}
    for li, l in enumerate(lakes):
        p = l["poly"]
        for ring in [p.exterior] + list(p.interiors):
            c = np.asarray(ring.coords)
            for k in range(len(c) - 1): edges.append((c[k, 0], c[k, 1], c[k + 1, 0], c[k + 1, 1], li))
        # buckets entirely inside: centre inside and farther than the half-diagonal from the shore
        minx, minz, maxx, maxz = p.bounds
        bx = np.arange(math.floor(minx / BUCKET), math.ceil(maxx / BUCKET)); bz = np.arange(math.floor(minz / BUCKET), math.ceil(maxz / BUCKET))
        if len(bx) * len(bz) == 0: continue
        gx, gz = np.meshgrid(bx, bz); cx = (gx + 0.5) * BUCKET; cz = (gz + 0.5) * BUCKET
        ins = shapely.contains_xy(p, cx, cz)
        if not ins.any(): continue
        d = shapely.distance(p.exterior, shapely.points(cx[ins], cz[ins]))
        for h in p.interiors: d = np.minimum(d, shapely.distance(h, shapely.points(cx[ins], cz[ins])))
        for X, Z, dd in zip(gx[ins], gz[ins], d):
            if dd > BUCKET * 0.7072: interior[(int(X), int(Z))] = li
    return edges, interior


def bake(atlas_dir, ne, hydro_npz):
    atlas = AtlasSampler(atlas_dir); hydro = Hydro(hydro_npz)
    lakes = bake_lakes(ne, atlas)
    rivers = bake_rivers(ne, atlas, hydro, lakes)
    bbox = [float(v) for v in os.environ["STREAMS_BBOX"].split(",")] if os.environ.get("STREAMS_BBOX") else None   # blocks
    if bbox is None and P["extent"] != "globe":   # a windowed atlas has nowhere to put streams outside its box
        b = json.load(open(os.path.join(atlas_dir, "atlas.json")))["bounds_blocks"]; bbox = [b["xmin"], b["zmin"], b["xmax"], b["zmax"]]
    streams = bake_streams(atlas, hydro, rivers, lakes, bbox)
    if LENSES and streams:       # 5 km stream chords cross hills once a lens stretches them
        e = np.asarray(streams, np.float64)
        streams = [s for s, drop in zip(streams, near_lens((e[:, 0] + e[:, 2]) / 2, (e[:, 1] + e[:, 3]) / 2)) if not drop]
    segs = rivers + streams
    edges, interior = lake_edges_and_interior(lakes)
    out = os.path.join(atlas_dir, "water.bin.gz")
    with gzip.open(out, "wb", compresslevel=6) as f:
        f.write(b"EWAT" + struct.pack("<HHi", WATER_FORMAT, BUCKET, LAKE_REACH))
        f.write(struct.pack("<ii", len(segs), len(rivers)))
        f.write(np.asarray(segs, "<f4").tobytes())
        f.write(struct.pack("<i", len(lakes)))
        for l in lakes: f.write(struct.pack("<if", l["level"], l["depth"]))
        f.write(struct.pack("<i", len(edges)))
        e = np.asarray(edges, np.float64).reshape(-1, 5)   # a box with no lakes has no edges
        f.write(e[:, :4].astype("<f4").tobytes()); f.write(e[:, 4].astype("<i4").tobytes())
        f.write(struct.pack("<i", len(interior)))
        f.write(np.asarray([(k[0], k[1], v) for k, v in interior.items()], "<i4").reshape(-1, 3).tobytes())
    m = json.load(open(os.path.join(atlas_dir, "atlas.json")))
    m["water"] = {"file": "water.bin.gz", "format": WATER_FORMAT, "rivers": len(rivers), "streams": len(segs) - len(rivers), "lakes": len(lakes),
                  "sources": "Natural Earth 10m rivers, lakes and Europe supplements; hydro_v2 warm Q and A; streams from the hydro_v2 network"}
    json.dump(m, open(os.path.join(atlas_dir, "atlas.json"), "w"), indent=1)
    summary_bytes = os.path.getsize(out)
    tile_water.convert(atlas_dir)       # the mod reads tiles (format 3); this removes water.bin.gz
    summary = {"segments": len(segs), "streams": len(segs) - len(rivers), "lakes": len(lakes), "edges": len(edges), "interior_buckets": len(interior),
               "bytes": summary_bytes}
    for l in lakes:
        if l["name"] in ("Lake Geneva", "Bodensee", "Lago di Garda", "Lake Superior"): summary[l["name"]] = {"level": l["level"], "depth": round(l["depth"], 1)}
    print(json.dumps(summary, indent=1))


def key(atlas_dir, ne, hydro_npz):
    log = pieces.read_log(atlas_dir)
    if not (pieces.WHERE and log): return None
    return pieces.digest("water", pieces.code("bake_water", "bake_streams", "tile_water", "bake_atlas", "citypatch"), pieces.versions(), shapely.__version__,
                         shapely.geos_version_string, pieces.settings(P), P.get("snap_rivers"), P.get("city_patches"), P["extent"], os.environ.get("STREAMS_BBOX"),
                         log["levels"], pieces.files(hydro_npz, *(os.path.join(ne, f) for f in sorted(os.listdir(ne)) if f.endswith(".geojson"))))


def main():
    atlas_dir, ne, hydro_npz = sys.argv[1:4]
    pieces.step(atlas_dir, "water", key(atlas_dir, ne, hydro_npz), lambda: bake(atlas_dir, ne, hydro_npz), ["water"])
    if len(sys.argv) > 4:
        mpath = os.path.join(atlas_dir, "atlas.json"); m = json.load(open(mpath)); m["atlas_version"] = sys.argv[4]; json.dump(m, open(mpath, "w"), indent=1)


if __name__ == "__main__":
    main()
