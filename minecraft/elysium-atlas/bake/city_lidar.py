#!/usr/bin/env python3
"""Real roof heights for a city from public lidar, so towers keep their shape (setbacks, slopes, curves).

    python3 city_lidar.py OVERTURE_DIR --city CITY_JSON

Source: USGS 3DEP point clouds (US only), read straight from the public bucket as Entwine Point Tiles. The newest
collection covering the city centre is picked; only tree nodes over buildings that could be tall are downloaded.
Writes OVERTURE_DIR/lidar.parquet (lon, lat, metres above ground, one row per ~1 m roof cell) and lidar.json (the
report). A city with no coverage writes only the report, and the bake keeps the map's heights.
bake_city.py decides building by building whether to believe the lidar (see apply()).
"""
import argparse, hashlib, io, json, math, multiprocessing, os, random, re, shutil, struct, sys, time, urllib.request, zipfile
from concurrent.futures import ProcessPoolExecutor, ThreadPoolExecutor
import numpy as np

INDEX = "https://raw.githubusercontent.com/hobuinc/usgs-lidar/master/boundaries/resources.geojson"
RES = 1.2          # grid cell and finest point spacing, Web Mercator units (about 1 m on the ground)
OVER = (1.15, 5.0) # a reading above 1.15 x the mapped height + 5 m is noise, not roof
SETBACKS = 60.0    # metres: a plain outline this tall gets an invented shape
TALL = 20.0        # metres: the lidar's shape is used from here up
STATES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "cities", "lidar_states.json")   # newer state surveys


def get(url):
    for attempt in range(5):
        try: return urllib.request.urlopen(url, timeout=90).read()
        except Exception:
            if attempt == 4: raise
            time.sleep(2 ** attempt)


def collections(lon, lat):
    """[(year, name, ept url)] of the point clouds over (lon, lat), newest first."""
    import shapely.geometry as sg
    p = sg.Point(lon, lat); out = []
    for f in json.loads(get(INDEX))["features"]:
        if sg.shape(f["geometry"]).contains(p):
            name = f["properties"]["name"]; years = [int(y) for y in re.findall(r"(?<!\d)(20[012]\d)(?!\d)", name)]
            out.append((min(years) if years else 0, name, f["properties"]["url"]))
    return sorted(out, reverse=True)


def mercator(lon, lat):
    r = 6378137.0
    return r * np.radians(lon), r * np.log(np.tan(np.pi / 4 + np.radians(lat) / 2))


def lonlat(x, y):
    r = 6378137.0
    return np.degrees(x / r), np.degrees(2 * np.arctan(np.exp(y / r)) - np.pi / 2)


def wanted(overture, centre, radius):
    """Footprints (Web Mercator) that could be tall: mapped so, or large and of unknown height."""
    import pyarrow.parquet as pq, shapely
    t = pq.read_table(os.path.join(overture, "footprints.parquet"), columns=["geometry", "height", "num_floors"])
    g = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    g = shapely.transform(g, lambda q: np.c_[mercator(q[:, 0], q[:, 1])])
    h = np.array([np.nan if v is None else v for v in t["height"].to_pylist()], float)
    nf = np.array([np.nan if v is None else v for v in t["num_floors"].to_pylist()], float)
    h = np.where(np.isfinite(h), h, nf * 3.5)
    scale = 1 / math.cos(math.radians(centre[1]))
    cx, cy = mercator(centre[0], centre[1])
    mid = shapely.get_coordinates(shapely.centroid(g))
    near = np.hypot(mid[:, 0] - cx, mid[:, 1] - cy) < radius * scale
    big = shapely.area(g) / scale ** 2 > 600
    keep = near & ((h >= 0.75 * TALL) | (np.isnan(h) & big))
    return g[keep], h[keep]


def nodes(base, ept, boxes):
    """Keys of the tree nodes that overlap a wanted box, down to a point spacing of about RES."""
    import shapely
    tree = shapely.STRtree(boxes)
    x0, y0, _, x1, _, _ = ept["bounds"]
    deepest = max(0, math.ceil(math.log2((x1 - x0) / (ept["span"] * RES))))
    out, todo = [], ["0-0-0-0"]
    while todo:
        level = json.loads(get(f"{base}/ept-hierarchy/{todo.pop()}.json"))
        keys = np.array([k.split("-") for k in level], int)
        size = (x1 - x0) / 2.0 ** keys[:, 0]
        q = shapely.box(x0 + keys[:, 1] * size, y0 + keys[:, 2] * size, x0 + (keys[:, 1] + 1) * size, y0 + (keys[:, 2] + 1) * size)
        hit = set(tree.query(q, predicate="intersects")[0].tolist())
        for i, (k, count) in enumerate(level.items()):
            if i not in hit or keys[i, 0] > deepest: continue
            if count < 0: todo.append(k)          # its points are listed in its own hierarchy file
            elif count: out.append(k)
    return out


def fetch(overture, centre, radius):
    import laspy, pyarrow as pa, pyarrow.parquet as pq, shapely
    from rasterio import features
    from scipy import ndimage as ndi
    found = collections(*centre)
    if not found: return {"source": None, "why": "no USGS point cloud here"}
    year, name, url = found[0]; base = url.rsplit("/", 1)[0]
    ept = json.loads(get(url))
    if ept.get("srs", {}).get("horizontal") != "3857" or ept.get("dataType") != "laszip":
        return {"source": name, "why": "unexpected point cloud layout"}
    g, mapped = wanted(overture, centre, radius)
    exact = g
    if not len(g): return {"source": name, "why": "no buildings that could be tall"}
    g = shapely.buffer(g, 6.0)
    b = shapely.bounds(g)
    X0, Y0 = b[:, 0].min(), b[:, 1].min()
    W, H = int((b[:, 2].max() - X0) / RES) + 1, int((b[:, 3].max() - Y0) / RES) + 1
    local = shapely.transform(g, lambda q: (q - (X0, Y0)) / RES)
    mask = features.rasterize(((p, 1) for p in local), out_shape=(H, W), fill=0, dtype="uint8").astype(bool)
    top = np.full((H, W), -np.inf, np.float32)
    G = 4        # ground is gathered on a grid this many cells wide
    ground = np.full((H // G + 1, W // G + 1), np.inf, np.float32)
    keys = nodes(base, ept, shapely.box(*b.T))
    # some surveys file the roofs of tall towers as "high noise" (class 18): keep those up to the mapped height
    cap = features.rasterize(((p, float(v)) for v, p in sorted(zip(np.nan_to_num(mapped) * OVER[0] + OVER[1], local), key=lambda t: t[0])),
                             out_shape=(H, W), fill=0, dtype="float32")
    noisy = []
    print(f"{name}: {len(g)} buildings, {len(keys)} tiles to read", flush=True)

    def read(k):
        return laspy.read(io.BytesIO(get(f"{base}/ept-data/{k}.laz")))

    points = 0; t0 = time.time()
    with ThreadPoolExecutor(8) as pool:
        for n in range(0, len(keys), 32):
            for las in pool.map(read, keys[n:n + 32]):
                x = ((np.asarray(las.x) - X0) / RES).astype(int); y = ((np.asarray(las.y) - Y0) / RES).astype(int)
                z = np.asarray(las.z, np.float32); c = np.asarray(las.classification)
                inside = (x >= 0) & (x < W) & (y >= 0) & (y < H)
                hi = np.flatnonzero(inside & (c == 18))
                hi = hi[mask[y[hi], x[hi]]]
                noisy.append((x[hi], y[hi], z[hi]))
                ok = inside & (c != 7) & (c != 18)
                x, y, z, c = x[ok], y[ok], z[ok], c[ok]; points += len(z)
                gr = c == 2
                np.minimum.at(ground, (y[gr] // G, x[gr] // G), z[gr])
                on = mask[y, x]
                np.maximum.at(top, (y[on], x[on]), z[on])
            if n % 320 == 0: print(f"  {n + 32}/{len(keys)} tiles, {points / 1e6:.0f}M points, {time.time() - t0:.0f} s", flush=True)
    seen = np.isfinite(ground)
    if not seen.any(): return {"source": name, "why": "no ground points"}
    ground = ground[tuple(ndi.distance_transform_edt(~seen, return_distances=False, return_indices=True))]
    if noisy:
        x, y, z = (np.concatenate(v) for v in zip(*noisy))
        keep = z - ground[y // G, x // G] <= cap[y, x]
        np.maximum.at(top, (y[keep], x[keep]), z[keep])
    yy, xx = np.nonzero(mask & np.isfinite(top))
    hgt = top[yy, xx] - ground[yy // G, xx // G]
    keep = (hgt > 2) & (hgt < 700)
    mx, my = X0 + (xx[keep] + 0.5) * RES, Y0 + (yy[keep] + 0.5) * RES
    hgt = hgt[keep]
    lon, lat = lonlat(mx, my)
    # buildings the flight reads far below the map were built since: ask a newer state survey about just those
    own = features.rasterize(((p, i + 1) for i, p in enumerate(shapely.transform(exact, lambda q: (q - (X0, Y0)) / RES))),
                             out_shape=(H, W), fill=0, dtype="int32")[yy[keep], xx[keep]]
    roof = roofs(own, hgt, len(exact))
    stale = np.flatnonzero((mapped >= TALL) & ~(roof >= 0.75 * mapped))
    newer = None
    for s in json.load(open(STATES)):
        w, so, e, n = s["bbox"]
        if s["year"] <= year or not len(stale) or not (w <= centre[0] <= e and so <= centre[1] <= n): continue
        try: slon, slat, sh, sown = state_scan(s, exact[stale], os.path.join(overture, "lidar.tmp.laz"))
        except (OSError, ValueError, zipfile.BadZipFile) as err: newer = {"source": s["name"], "why": f"{type(err).__name__}: {err}"}; continue
        better = stale[roofs(sown, sh, len(stale)) > np.nan_to_num(roof[stale])]
        old, new = ~np.isin(own - 1, better), np.isin(sown - 1, np.searchsorted(stale, better))
        lon, lat, hgt = np.r_[lon[old], slon[new]], np.r_[lat[old], slat[new]], np.r_[hgt[old], sh[new]]
        own = np.r_[own[old], stale[sown[new] - 1] + 1]
        newer = {"source": s["name"], "year": s["year"], "asked": int(len(stale)), "improved": int(len(better))}
        break
    pq.write_table(pa.table({"lon": lon, "lat": lat, "h": hgt.astype(np.float32)}), os.path.join(overture, "lidar.parquet"))
    return {"source": name, "year": year, "other_collections": [c[1] for c in found[1:]], "buildings_asked": int(len(g)),
            "tiles": len(keys), "points": int(points), "cells": int(len(hgt)), "newer_survey": newer, "seconds": round(time.time() - t0)}


def roofs(own, h, n):
    """95th percentile height per building (own: building number + 1 per sample), nan where it has under 20 samples."""
    out = np.full(n, np.nan)
    order = np.argsort(own, kind="stable"); ids, start = np.unique(own[order], return_index=True)
    for i, part in zip(ids, np.split(h[order], start[1:])):
        if i and len(part) >= 20: out[i - 1] = np.percentile(part, 95)
    return out


class Remote(io.RawIOBase):
    """A file on a web server, read by byte ranges, so one member of a huge zip can be taken on its own."""
    def __init__(self, url):
        self.url, self.pos = url, 0
        self.size = int(urllib.request.urlopen(urllib.request.Request(url, method="HEAD"), timeout=90).headers["Content-Length"])

    def seekable(self): return True
    def readable(self): return True
    def tell(self): return self.pos

    def seek(self, o, whence=0):
        self.pos = o + (0, self.pos, self.size)[whence]; return self.pos

    def readinto(self, b):
        end = min(self.pos + len(b), self.size)
        if end <= self.pos: return 0
        data = get(urllib.request.Request(self.url, headers={"Range": f"bytes={self.pos}-{end - 1}"}))
        b[:len(data)] = data; self.pos += len(data); return len(data)


def state_tile(job):
    """One tile of a state survey: (lon, lat, metres above ground, building number + 1) over the footprints."""
    import laspy, shapely
    from pyproj import Transformer
    from scipy import ndimage as ndi
    url, member, (mx, nx, my, ny), gs, epsg, z_to_m, tmp = job
    with zipfile.ZipFile(io.BufferedReader(Remote(url), 1 << 20)).open(member) as f, open(tmp, "wb") as o: shutil.copyfileobj(f, o, 1 << 23)
    pt = shapely.STRtree(gs); b = shapely.bounds(gs)
    G = 8.0; ground = np.full((int((my - ny) / G) + 2, int((mx - nx) / G) + 2), np.inf, np.float32); got = []
    with laspy.open(tmp) as r:
        for p in r.chunk_iterator(1_000_000):
            x, y = np.asarray(p.x), np.asarray(p.y); zz = np.asarray(p.z, np.float32); c = np.asarray(p.classification)
            gr = c == 2
            np.minimum.at(ground, (((y[gr] - ny) / G).astype(int), ((x[gr] - nx) / G).astype(int)), zz[gr])
            near = (c != 7) & (c != 18) & (x >= b[:, 0].min()) & (x <= b[:, 2].max()) & (y >= b[:, 1].min()) & (y <= b[:, 3].max())
            x, y, zz = x[near], y[near], zz[near]
            i, j = pt.query(shapely.points(x, y), predicate="within")
            got.append((x[i], y[i], zz[i], j + 1))
    os.remove(tmp)
    none = (np.empty(0), np.empty(0), np.empty(0), np.empty(0, int))
    seen = np.isfinite(ground)
    if not seen.any() or not got: return none
    ground = ground[tuple(ndi.distance_transform_edt(~seen, return_distances=False, return_indices=True))]
    x, y, zz, own = (np.concatenate(v) for v in zip(*got))
    h = (zz - ground[((y - ny) / G).astype(int), ((x - nx) / G).astype(int)]) * z_to_m
    ok = (h > 2) & (h < 700)
    if not ok.any(): return none
    # the highest return of each 2 ft of roof is plenty
    order = np.argsort(-h[ok]); _, first = np.unique(np.c_[(x[ok][order] / 2).astype(np.int64), (y[ok][order] / 2).astype(np.int64)], axis=0, return_index=True)
    keep = order[first]
    lo, la = Transformer.from_crs(epsg, 4326, always_xy=True).transform(x[ok][keep], y[ok][keep])
    return lo, la, h[ok][keep], own[ok][keep]


def state_scan(s, g, tmp):
    """(lon, lat, metres above ground, building number + 1) over footprints g (Web Mercator) from a Texas StratMap
    survey: zips per USGS quarter quad, LAZ tiles inside, in state-plane units."""
    import shapely
    from pyproj import Transformer
    to_state = Transformer.from_crs(3857, s["epsg"], always_xy=True)
    gs = shapely.transform(g, lambda q: np.c_[to_state.transform(q[:, 0], q[:, 1])])
    cen = shapely.get_coordinates(shapely.centroid(g)); clon, clat = lonlat(cen[:, 0], cen[:, 1])
    quads = set()
    for lo, la in zip(clon, clat):
        la0, lo0 = math.floor(la), math.floor(-lo)
        col, row = (lo + lo0 + 1) * 8, (la0 + 1 - la) * 8
        quads.add(f"{la0:02d}{lo0:02d}{int(row) * 8 + int(col) + 1:02d}{1 + int(col % 1 >= .5) + 2 * int(row % 1 >= .5)}")
    b = shapely.bounds(gs)
    jobs = []
    for quad in sorted(quads):
        url = s["zip"].format(quad=quad)
        z = zipfile.ZipFile(io.BufferedReader(Remote(url), 1 << 20))
        for member in z.namelist():
            if not member.endswith(".laz"): continue
            with z.open(member) as f: head = f.read(227)
            mx, nx, my, ny = struct.unpack("<4d", head[179:211])
            if ((b[:, 2] >= nx) & (b[:, 0] <= mx) & (b[:, 3] >= ny) & (b[:, 1] <= my)).any():
                jobs.append((url, member, (mx, nx, my, ny), gs, s["epsg"], s["z_to_m"], f"{tmp}.{len(jobs)}.laz"))
    print(f"  newer survey: {len(jobs)} tiles", flush=True)
    out = [[] for _ in range(4)]
    # spawned, not forked: the LAZ reader's threads are already running here, and a forked worker would hang on them
    with ProcessPoolExecutor(min(4, os.cpu_count() or 1), mp_context=multiprocessing.get_context("spawn")) as pool:
        for job, got in zip(jobs, pool.map(state_tile, jobs)):
            print(f"  newer survey: {job[1]}", flush=True)
            for v, part in zip(out, got): v.append(part)
    if not out[0]: return np.empty(0), np.empty(0), np.empty(0), np.empty(0, int)
    return tuple(np.concatenate(v) for v in out)


def setbacks(m, top, was, rng):
    """A shape for a tall building that no scan or mapped part describes, so it is not a plain extruded outline.
    m: its cells; top: their heights (changed in place); was: the mapped height, which the highest part keeps."""
    from scipy import ndimage as ndi
    depth = ndi.distance_transform_edt(np.pad(m, 1))[1:-1, 1:-1]
    if depth.max() < 3: return False                     # too slim to cut into
    pick, step = rng.random(), max(1, round(float(depth.max()) * rng.uniform(0.2, 0.35)))
    if pick < 0.4:                                       # stepped: each ring in from the wall stands higher
        low = rng.uniform(0.62, 0.85)
        top[m & (depth <= step)] = was * low
        if depth.max() > 2 * step + 1: top[m & (depth > step) & (depth <= 2 * step)] = was * rng.uniform(low + 0.06, 0.94)
    elif pick < 0.7:                                     # one side stops short
        zz, xx = np.nonzero(m); angle = rng.randrange(4) * math.pi / 2
        along = xx * math.cos(angle) + zz * math.sin(angle)
        cut = along > np.quantile(along, rng.uniform(0.5, 0.75))
        top[zz[cut], xx[cut]] = was * rng.uniform(0.6, 0.86)
    else:                                                # a smaller crown on a full shaft
        top[m & (depth <= step)] = was * rng.uniform(0.86, 0.95)
    return True


def apply(overture, F, X0, Z0, idx, h, known):
    """Put the lidar into the bake's height grid, building by building. idx: building index + 1 per plan cell;
    h: heights in metres (changed in place); known[i]: the map's height, nan when it has none. Returns counts.

    A building keeps its map outline when the lidar misses over half of it, or reads far below the map (built or
    finished after the flight). A tower caught more than half built (over 50 m and over half its mapped height) keeps
    the shape seen so far, its upper part stretched to the mapped height. Low buildings keep a mapped height, since trees over a roof read as the roof."""
    import pyarrow.parquet as pq
    from scipy import ndimage as ndi
    path = os.path.join(overture, "lidar.parquet")
    if not os.path.exists(path): return None
    t = pq.read_table(path)
    x, z = F.blk(t["lon"].to_numpy(), t["lat"].to_numpy())
    x = np.floor(x - X0).astype(int); z = np.floor(z - Z0).astype(int)
    H, W = h.shape
    ok = (x >= 0) & (x < W) & (z >= 0) & (z < H)
    lid = np.zeros(h.shape, np.float32)
    np.maximum.at(lid, (z[ok], x[ok]), t["h"].to_numpy()[ok])
    n = {"lidar_shape": 0, "lidar_height": 0, "stretched_unfinished": 0, "kept_newer_than_lidar": 0, "kept_no_lidar": 0, "kept_low": 0, "setbacks_invented": 0}
    tallest, outline = [], []
    for i, sl in enumerate(ndi.find_objects(idx)):
        if sl is None: continue
        m = idx[sl] == i + 1; v = lid[sl][m]; got = v[v > 0]
        if len(got) < 0.5 * len(v):
            n["kept_no_lidar"] += 1; outline.append((i, sl, m)); continue
        roof = float(np.percentile(got, 95)); was = float(known[i])
        if np.isfinite(was) and was >= TALL:
            limit = was * OVER[0] + OVER[1]
            if roof > limit and np.median(got) <= limit:          # stray returns above the roof, not a wrong map
                v = np.where(v <= limit, v, 0); got = v[v > 0]; roof = float(np.percentile(got, 95))
            tallest.append((was, roof, i))
            if was > 450 and TALL <= roof < 0.5 * was:       # no unfinished tower is this tall: a mast, or a wrong tag
                hs = h[sl]; hs[m] = np.where(v > 0, np.minimum(v, np.percentile(got, 99)), np.median(got)); n["lidar_shape"] += 1
                continue
            if roof < 0.75 * was:
                if roof < max(50.0, 0.5 * was): n["kept_newer_than_lidar"] += 1; outline.append((i, sl, m)); continue
                hs = h[sl]; up = np.minimum(v, np.percentile(got, 99))
                hs[m] = np.where(v > 0, np.where(up > 0.6 * roof, np.minimum(up * was / roof, was), up), np.median(got))
                n["stretched_unfinished"] += 1; continue
        elif np.isfinite(was): n["kept_low"] += 1; continue
        if roof >= TALL:
            hs = h[sl]; hs[m] = np.where(v > 0, np.minimum(v, np.percentile(got, 99)), np.median(got)); n["lidar_shape"] += 1
        else:
            h[sl][m] = np.median(got); n["lidar_height"] += 1
    for i, sl, m in outline:                              # seeded by where it stands, so a rebake is the same
        was, hs = float(known[i]), h[sl]
        if not (np.isfinite(was) and was >= SETBACKS) or np.ptp(hs[m]) > 2: continue     # parts already shape it
        cut = setbacks(m, hs, was, random.Random(f"{sl[1].start + X0:.0f},{sl[0].start + Z0:.0f},{was:.0f}"))
        n["setbacks_invented"] += cut
    tallest.sort(reverse=True)
    n["tallest_checked"] = [{"building": int(i), "map_m": round(a), "lidar_m": round(b)} for a, b, i in tallest[:20]]
    n["tall_within_10pct"] = sum(abs(b / a - 1) <= 0.1 for a, b, _ in tallest); n["tall_compared"] = len(tallest)
    return n


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("overture"); ap.add_argument("--city", required=True)
    ap.add_argument("--radius", type=float, help="metres round the centre (default: the city's core_m)")
    a = ap.parse_args()
    C = json.load(open(a.city))
    out = os.path.join(a.overture, "lidar.parquet"); report = os.path.join(a.overture, "lidar.json")
    # the same buildings, area and surveys give the same answer: keep it instead of downloading it all again
    h = hashlib.sha1(json.dumps([C["centre"], a.radius or C["core_m"], RES, TALL]).encode())
    for f in (os.path.join(a.overture, "footprints.parquet"), STATES, os.path.abspath(__file__)): h.update(open(f, "rb").read())
    key = h.hexdigest()
    if os.path.exists(out) and os.path.exists(report) and json.load(open(report)).get("key") == key:
        print("lidar: nothing changed, keeping", out); return
    if os.path.exists(out): os.remove(out)
    try: rep = fetch(a.overture, C["centre"], a.radius or C["core_m"])
    except (OSError, ValueError) as e: rep = {"source": None, "why": f"{type(e).__name__}: {e}"}     # the map's heights still bake
    if rep.get("source") and "why" not in rep and "why" not in (rep.get("newer_survey") or {}): rep["key"] = key      # a failed run is tried again
    json.dump(rep, open(report, "w"), indent=1)
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
