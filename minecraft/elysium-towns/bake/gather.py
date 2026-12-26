"""Step 1: every building and street of North America from Overture Maps, sorted into 32,768 m cells of our map frame.

    python3 gather.py --out RAW [--box X0 Z0 X1 Z1] [--jobs 4]

Reads Overture's newest release from its public S3 bucket (about 50 GB pass through, nothing is kept but what is needed)
and appends to RAW/{kind}/{cx}_{cz}.{job}: pickles of numpy arrays in half metres. pack.py makes the game's files from them.
Row groups already done are listed in RAW/done.{job}, so a run that stopped can be started again.

Data: Overture Maps Foundation, OpenStreetMap contributors (ODbL), Microsoft, Google, Esri community maps.
"""
import argparse, collections, itertools, json, multiprocessing, os, pickle, time, zlib
from concurrent.futures import ThreadPoolExecutor
import numpy as np
import pyarrow.fs as pfs, pyarrow.parquet as pq
import pyproj, shapely

FRAME = "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84"     # elysium-tiles/FORMAT.md; z = -northing
BOX = (-6_200_000, -6_200_000, 5_000_000, 4_200_000)
CELL = 32768
BUCKET = "overturemaps-us-west-2/release"
KINDS = {"building": "buildings", "building_part": "buildings", "segment": "transportation", "infrastructure": "base"}
COLUMNS = {
    "building": ["id", "geometry", "height", "num_floors", "min_height", "is_underground", "subtype", "class", "facade_color",
                 "facade_material", "roof_material", "roof_shape", "roof_color", "has_parts"],
    "building_part": ["geometry", "height", "num_floors", "min_height", "is_underground", "roof_shape", "roof_height",
                      "roof_color", "facade_color", "facade_material", "building_id"],
    "segment": ["geometry", "subtype", "class", "road_flags", "rail_flags"],
    "infrastructure": ["geometry", "class"]}
# Order matters: pack.py and the game use the number.
STREETS = ["motorway", "trunk", "primary", "secondary", "tertiary", "unclassified", "residential", "living_street", "pedestrian",
           "standard_gauge", "light_rail", "tram", "subway"]
POINTS = ["subway_station", "water_tower", "communication_tower", "silo", "chimney", "pier"]
MATERIAL = [None, "brick", "stone", "concrete", "plaster", "metal", "glass", "wood"]
ROOF = [None, "flat", "gabled", "hipped", "gambrel", "mansard", "pyramidal", "skillion", "saltbox", "half_hipped", "dome", "onion", "round", "spherical"]
USE = [None, "residential", "commercial", "industrial", "civic", "religious", "education", "medical", "outbuilding", "transportation",
       "agricultural", "entertainment", "service", "military"]


def s3():
    return pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)


def catalogue(out):
    """Row groups that touch the box, by kind."""
    path = os.path.join(out, "groups.json")
    if os.path.exists(path): return json.load(open(path))
    fs = s3()
    release = sorted(os.path.basename(f.path) for f in fs.get_file_info(pfs.FileSelector(BUCKET)))[-1]
    groups = {}
    for kind, theme in KINDS.items():
        def one(info):
            with fs.open_input_file(info.path) as h: meta = pq.ParquetFile(h).metadata
            at = {meta.schema.column(i).path: i for i in range(meta.num_columns)}
            rows = []
            for g in range(meta.num_row_groups):
                r = meta.row_group(g); s = lambda k: r.column(at["bbox." + k]).statistics
                rows.append([info.path, g, s("xmin").min, s("ymin").min, s("xmax").max, s("ymax").max])
            return rows
        files = [f for f in fs.get_file_info(pfs.FileSelector(f"{BUCKET}/{release}/theme={theme}/type={kind}")) if f.size > 1000]
        with ThreadPoolExecutor(24) as pool: rows = [x for r in pool.map(one, files) for x in r]
        groups[kind] = [x for x in rows if x[2] < -50 and x[4] > -180 and x[5] > 6 and x[3] < 73]
        print(kind, len(groups[kind]), "row groups", flush=True)
    json.dump({"release": release, "groups": groups}, open(path, "w"))
    return {"release": release, "groups": groups}


_to = None
def project(lonlat):
    global _to
    _to = _to or pyproj.Transformer.from_crs("EPSG:4326", FRAME, always_xy=True)
    x, y = _to.transform(lonlat[:, 0], lonlat[:, 1])
    return np.column_stack([x, -np.asarray(y)])


def codes(column, table):
    lut = {v: i for i, v in enumerate(table)}
    return np.array([lut.get(v, 0) for v in column.to_pylist()], np.uint8)


def number(column, missing=np.nan):
    return np.nan_to_num(column.to_numpy(zero_copy_only=False).astype(np.float32), nan=missing)


def colour(column):
    def one(v):
        try: return int(v.lstrip("#")[:6], 16) if v else -1
        except ValueError: return -1
    return np.array([one(v) for v in column.to_pylist()], np.int32)


def split(cells, arrays, points, counts):
    """Rows by cell: yields (cx, cz, {name: rows}, points, counts)."""
    if not len(cells): return
    order = np.lexsort((cells[:, 0], cells[:, 1])); cells = cells[order]
    ends = np.concatenate([[0], np.cumsum(counts)])
    cut = np.flatnonzero(np.any(cells[1:] != cells[:-1], axis=1)) + 1
    for a, b in zip([0, *cut], [*cut, len(cells)]):
        rows = order[a:b]
        at = np.concatenate([np.arange(ends[r], ends[r + 1]) for r in rows]) if len(rows) else np.zeros(0, int)
        yield int(cells[a, 0]), int(cells[a, 1]), {k: v[rows] for k, v in arrays.items()}, points[at], counts[rows]


def rings(geometry):
    """Outer rings in half metres, thinned; the largest part of a multipolygon."""
    many = shapely.get_type_id(geometry) == 6
    for i in np.flatnonzero(many):
        parts = shapely.get_parts(geometry[i]); geometry[i] = parts[np.argmax(shapely.area(parts))]
    good = shapely.get_type_id(geometry) == 3
    outer = shapely.get_exterior_ring(geometry[good])
    xy, of = shapely.get_coordinates(outer, return_index=True)
    xz = project(xy)
    line = shapely.linearrings(xz, indices=of)
    line = shapely.simplify(line, 0.35, preserve_topology=True)
    points, of = shapely.get_coordinates(line, return_index=True)
    # without the closing point
    last = np.r_[of[1:] != of[:-1], True]
    return good, np.round(points[~last] * 2).astype(np.int32), np.bincount(of[~last], minlength=len(line)), shapely.area(shapely.polygons(line))


def middles(points, counts):
    ends = np.cumsum(counts); start = ends - counts
    keep = np.maximum(counts, 1)
    return np.column_stack([np.add.reduceat(points[:, k].astype(np.int64), start) / keep for k in (0, 1)])


def buildings(t, kind):
    geometry = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    good, points, counts, area = rings(geometry)
    t = t.filter(good)
    a = {"height": number(t["height"]), "floors": number(t["num_floors"]), "low": number(t["min_height"], 0),
         "material": codes(t["facade_material"], MATERIAL), "roof": codes(t["roof_shape"], ROOF),
         "wall_colour": colour(t["facade_color"]), "roof_colour": colour(t["roof_color"]), "area": area.astype(np.float32)}
    name = "id" if kind == "building" else "building_id"
    a["id"] = np.array([zlib.crc32(v.encode()) if v else 0 for v in t[name].to_pylist()], np.uint32)
    if kind == "building":
        a["use"] = codes(t["subtype"], USE)
        a["cls"] = np.array([v or "" for v in t["class"].to_pylist()], "S16")
        a["parts"] = np.array([bool(v) for v in t["has_parts"].to_pylist()])
    under = np.array([bool(v) for v in t["is_underground"].to_pylist()])
    ok = ~under & (counts >= 3) & (area > 6)
    return finish(a, points, counts, ok, lambda p, c: middles(p, c))


def finish(a, points, counts, ok, where):
    keep = np.repeat(ok, counts)
    points, counts, a = points[keep], counts[ok], {k: v[ok] for k, v in a.items()}
    if not len(counts): return
    at = where(points, counts) / 2
    inside = (at[:, 0] >= BOX[0]) & (at[:, 0] < BOX[2]) & (at[:, 1] >= BOX[1]) & (at[:, 1] < BOX[3])
    if not inside.all():
        points, counts, a, at = points[np.repeat(inside, counts)], counts[inside], {k: v[inside] for k, v in a.items()}, at[inside]
    yield from split(np.floor(at / CELL).astype(np.int32), a, points, counts)


def flagged(flags, name):
    """The stretches (from, to) of a segment that carry a flag."""
    out = []
    for f in flags or ():
        if name in (f["values"] or ()): out.append(tuple(f["between"]) if f["between"] else (0.0, 1.0))
    return out


def streets(t):
    import pyarrow.compute as pc, pyarrow as pa
    t = t.filter(pc.is_in(t["class"], pa.array(STREETS)))
    if not len(t): return
    line = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    cls = codes(t["class"], STREETS)
    pieces, kind, flag = [], [], []
    for i, (road, rail) in enumerate(zip(t["road_flags"].to_pylist(), t["rail_flags"].to_pylist())):
        both = [(a, b, 1) for a, b in flagged((road or []) + (rail or []), "is_bridge")] + [(a, b, 2) for a, b in flagged((road or []) + (rail or []), "is_tunnel")]
        if not both: pieces.append(line[i]); kind.append(cls[i]); flag.append(0); continue
        cuts = sorted({0.0, 1.0, *[c for a, b, _ in both for c in (a, b)]})
        for a, b in zip(cuts, cuts[1:]):
            m = (a + b) / 2; f = max((q for u, v, q in both if u <= m <= v), default=0)
            pieces.append(shapely.ops.substring(line[i], a, b, normalized=True)); kind.append(cls[i]); flag.append(f)
    pieces = np.array(pieces, object); ok = shapely.get_type_id(pieces) == 1
    pieces, kind, flag = pieces[ok], np.array(kind, np.uint8)[ok], np.array(flag, np.uint8)[ok]
    xy, of = shapely.get_coordinates(pieces, return_index=True)
    made = shapely.simplify(shapely.linestrings(project(xy), indices=of), 0.5)
    # Long lines are cut at 1 km, so that each piece lies near its cell; bridges stay whole.
    long = (shapely.length(made) > 1000) & (flag == 0)
    cutup = [(shapely.ops.substring(made[i], s, min(s + 1000, made[i].length)), kind[i], 0) for i in np.flatnonzero(long) for s in np.arange(0, made[i].length, 1000)]
    made = np.concatenate([made[~long], np.array([c[0] for c in cutup], object)]) if cutup else made
    if cutup:
        kind = np.concatenate([kind[~long], np.array([c[1] for c in cutup], np.uint8)]); flag = np.concatenate([flag[~long], np.zeros(len(cutup), np.uint8)])
    ok = shapely.get_type_id(made) == 1; made, kind, flag = made[ok], kind[ok], flag[ok]
    p, of = shapely.get_coordinates(made, return_index=True)
    counts = np.bincount(of, minlength=len(made))
    yield from finish({"cls": kind, "flag": flag}, np.round(p * 2).astype(np.int32), counts, counts >= 2, middles)


def things(t):
    import pyarrow.compute as pc, pyarrow as pa
    t = t.filter(pc.is_in(t["class"], pa.array(POINTS)))
    if not len(t): return
    g = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    cls = codes(t["class"], POINTS); area = np.isin(shapely.get_type_id(g), (3, 6))
    shape = np.array([shapely.get_exterior_ring(shapely.get_parts(q)[0]) if c == POINTS.index("pier") and a else q if shapely.get_type_id(q) == 1 else shapely.centroid(q)
                      for q, c, a in zip(g, cls, area)], object)
    p, of = shapely.get_coordinates(shape, return_index=True)
    counts = np.bincount(of, minlength=len(shape))
    yield from finish({"cls": cls, "area": area}, np.round(project(p) * 2).astype(np.int32), counts, counts > 0, middles)


def fetch(task):
    kind, (path, group, *_) = task
    for attempt in range(6):
        try: return task, pq.ParquetFile(s3().open_input_file(path)).read_row_group(group, columns=COLUMNS[kind])
        except OSError:
            if attempt == 5: raise
            time.sleep(2 ** attempt)


def work(args):
    job, jobs, out, tasks = args
    import shapely.ops  # noqa: F401
    log = os.path.join(out, f"done.{job}")
    done = {l.strip() for j in range(64) if os.path.exists(f"{out}/done.{j}") for l in open(f"{out}/done.{j}")}
    mine = [t for i, t in enumerate(tasks) if i % jobs == job and f"{t[1][0]}#{t[1][1]}" not in done]
    held, size, finished, begin = collections.defaultdict(list), 0, [], time.time()

    def flush():
        nonlocal size
        for (kind, cx, cz), rows in held.items():
            with open(f"{out}/{kind}/{cx}_{cz}.{job}", "ab") as f:
                b = zlib.compress(pickle.dumps(rows, 5), 1); f.write(len(b).to_bytes(4, "little") + b)
        with open(log, "a") as f: f.writelines(n + "\n" for n in finished)
        held.clear(); finished.clear(); size = 0
    ahead = iter(mine); n = 0
    with ThreadPoolExecutor(6) as pool:
        waiting = collections.deque(pool.submit(fetch, t) for t in itertools.islice(ahead, 8))
        while waiting:
            (kind, spec), table = waiting.popleft().result()
            for t in itertools.islice(ahead, 1): waiting.append(pool.submit(fetch, t))
            make = streets(table) if kind == "segment" else things(table) if kind == "infrastructure" else buildings(table, kind)
            for cx, cz, rows, p, c in make or ():
                held[kind, cx, cz].append((rows, p, c)); size += p.nbytes
            finished.append(f"{spec[0]}#{spec[1]}"); n += 1
            if size > 3e8: flush()
            if n % 100 == 0 and job == 0: print(f"{kind}: {n} of {len(mine)} in {time.time() - begin:.0f} s", flush=True)
    flush()
    return n


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", required=True); ap.add_argument("--jobs", type=int, default=4)
    ap.add_argument("--lonlat", nargs=4, type=float, metavar=("W", "S", "E", "N"), help="only row groups that touch this box")
    ap.add_argument("--kinds", nargs="*", default=list(KINDS))
    a = ap.parse_args()
    for k in KINDS: os.makedirs(os.path.join(a.out, k), exist_ok=True)
    cat = catalogue(a.out)
    tasks = [(k, g) for k in a.kinds for g in cat["groups"][k]
             if not a.lonlat or (g[2] < a.lonlat[2] and g[4] > a.lonlat[0] and g[3] < a.lonlat[3] and g[5] > a.lonlat[1])]
    print(len(tasks), "row groups", flush=True)
    with multiprocessing.get_context("spawn").Pool(a.jobs) as pool:
        print(sum(pool.imap_unordered(work, [(j, a.jobs, a.out, tasks) for j in range(a.jobs)])), "done")


if __name__ == "__main__":
    main()
