"""Turn the USGS map of lakes, rivers and coast (NHD) into small binary files for the tile baker.

    python water_cells.py --out OUT                       the lower 48, Alaska and Hawaii, west first
    python water_cells.py --out OUT --box X Z SIZE        only a square of SIZE blocks centred on block X Z

The NHD comes as one zip per watershed ("HU8", an 8-digit code). The script works in three steps:

1. outlines  Read the border of every watershed, to know which watersheds each map cell needs. Done once and kept.
2. parts     For each watershed: read its water polygons, project them to blocks, simplify, cut them into cells.
3. cells     When all watersheds around a cell are cut, join their pieces into the finished file.

You can stop it at any time and start it again: a cell file that exists is finished and is skipped.
A cell with no water is a file with 0 polygons. A missing file means there is no data (abroad, or open ocean).

File OUT/water/{zoom}/{cx}_{cz}.wcl, gzip, little endian. Zoom 0 cells are 8192 blocks wide, zoom 1 131072.
    'WCL1', u32 polygon count, then per polygon:
        u8 kind (1 lake, 2 river, 3 sea), u8 number of sample points, u16 number of rings
        sample points: i32 x, i32 z                in quarter blocks, points well inside the whole lake
        per ring: u32 number of points, then i32 x, i32 z     (the last point is not the first one repeated)
Fill a polygon by the even-odd rule over all its rings.
"""
import argparse
import collections
import concurrent.futures as futures
import gzip
import io
import os
import pickle
import re
import struct
import tempfile
import time
import urllib.parse
import urllib.request
import zipfile

import numpy as np
import pyogrio
import pyproj
import shapely

BUCKET = "https://prd-tnm.s3.amazonaws.com/"
FOLDER = "StagedProducts/Hydrography/NHD/HU8/Shape/"
# First two digits of the watershed code, west first. 21 (Puerto Rico) and 22 (Pacific islands) are off the map.
REGIONS = "14 17 16 13 10 11 15 18 12 09 07 08 06 05 04 03 02 01 20 19".split()

LAKE, RIVER, SEA = 1, 2, 3
# NHD type codes that are open water all year. Everything not listed is left out: intermittent water, ice, swamp,
# playa, salt evaporators, sewage and mine ponds, swimming pools, washes, dams, land that is only sometimes flooded.
KINDS = {
    39000: LAKE, 39004: LAKE, 39009: LAKE, 39010: LAKE, 39011: LAKE, 39012: LAKE,       # perennial lakes
    43600: LAKE, 43613: LAKE, 43615: LAKE, 43617: LAKE, 43618: LAKE, 43619: LAKE, 43621: LAKE,  # reservoirs
    43601: LAKE, 43603: LAKE, 43609: LAKE,                                   # fish, ornamental and cooling ponds
    46000: RIVER, 46006: RIVER, 43100: RIVER, 39800: RIVER,                  # rivers, rapids, locks
    33600: RIVER, 33601: RIVER,                                              # canals, aqueducts
    44500: SEA, 49300: SEA, 31200: SEA,                                      # sea, estuaries, bays
}

# zoom: (cell width in blocks, smallest polygon in square metres, how far simplifying may move the shore)
ZOOMS = {0: (8192, 200, 0.5), 1: (131072, 10_000, 10)}
MARGIN = 64  # each cell also holds this many blocks of its neighbours
HUGE = 1e8  # square metres: polygons above this (Great Lakes, sea) have a million points and need some shortcuts


# ---------------------------------------------------------------- reading the zips

class WebFile(io.RawIOBase):
    """A file on a web server that can be read in pieces, so we fetch 5 MB of a 200 MB zip instead of all of it."""

    def __init__(self, url):
        self.url, self.position = url, 0
        self.size = int(fetch(url, method="HEAD")[1]["Content-Length"])

    def seekable(self):
        return True

    def readable(self):
        return True

    def tell(self):
        return self.position

    def seek(self, offset, whence=0):
        self.position = offset + (0, self.position, self.size)[whence]
        return self.position

    def readinto(self, buffer):
        end = min(self.position + len(buffer), self.size)
        if end <= self.position:
            return 0
        data = fetch(self.url, headers={"Range": f"bytes={self.position}-{end - 1}"})[0]
        buffer[:len(data)] = data
        self.position += len(data)
        return len(data)


def fetch(url, method="GET", headers={}):
    """Return (content, response headers), trying again for a few minutes if the network fails."""
    request = urllib.request.Request(url, method=method, headers={"User-Agent": "water-cells/1.0", **headers})
    for attempt in range(8):
        try:
            with urllib.request.urlopen(request, timeout=120) as reply:
                return reply.read(), reply.headers
        except Exception as error:
            if attempt == 7 or getattr(error, "code", 0) == 404:
                raise
            time.sleep(2 ** attempt)


def list_watersheds():
    """All HU8 codes on the server."""
    codes, token = [], ""
    while True:
        page = fetch(f"{BUCKET}?list-type=2&prefix={FOLDER}{token}")[0].decode()
        codes += re.findall(r"NHD_H_(\d{8})_HU8_Shape\.zip<", page)
        more = re.search("<NextContinuationToken>([^<]*)<", page)
        if not more:
            return codes
        token = "&continuation-token=" + urllib.parse.quote(more[1], safe="")


to_blocks = pyproj.Transformer.from_pipeline(
    "+proj=pipeline +step +proj=unitconvert +xy_in=deg +xy_out=rad "
    "+step +proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84")


def project(lonlat):
    """Longitude and latitude to block x and z (see FORMAT.md)."""
    x, north = to_blocks.transform(lonlat[:, 0], lonlat[:, 1])
    return np.column_stack([x, -north])


def read_layers(code, layers):
    """Yield (polygons in blocks, their columns) for each of these layers of a watershed."""
    archive = zipfile.ZipFile(io.BufferedReader(WebFile(f"{BUCKET}{FOLDER}NHD_H_{code}_HU8_Shape.zip"), 1 << 18))
    with tempfile.TemporaryDirectory() as folder:
        for member in archive.namelist():
            name = os.path.basename(member)
            if name.split(".")[0] in layers:
                with open(os.path.join(folder, name), "wb") as file:
                    file.write(archive.read(member))
        for layer in layers:
            path = os.path.join(folder, layer + ".shp")
            if os.path.exists(path):
                info, _, polygons, columns = pyogrio.raw.read(path, force_2d=True)
                polygons = shapely.transform(shapely.from_wkb(polygons), project)
                broken = shapely.area(polygons) < HUGE
                broken[broken] = ~shapely.is_valid(polygons[broken])
                polygons[broken] = shapely.make_valid(polygons[broken], method="structure")
                yield polygons, dict(zip([name.lower() for name in info["fields"]], columns))


def read_outline(code):
    """The border of a watershed, to about 20 m."""
    polygons, _ = next(read_layers(code, ["WBDHU8"]))
    return shapely.to_wkb(shapely.simplify(shapely.union_all(polygons), 20))


# ---------------------------------------------------------------- one watershed

def make_part(code, bounds, path):
    """Cut the water of one watershed into cells and save it. Return the lake pieces that belong together.

    The NHD gives a polygon that crosses a border whole to both watersheds, so the lake pieces are whole lakes and
    of a huge polygon we only need to cut the part near this watershed (its bounds are x0, z0, x1, z1).
    """
    records = []  # (id, kind, name, is it a natural lake, polygon)
    for polygons, column in read_layers(code, ["NHDWaterbody", "NHDArea"]):
        for i, polygon in enumerate(polygons):
            kind = KINDS.get(int(column["fcode"][i]))
            if kind == SEA and code.startswith("04"):
                kind = LAKE  # bays of the Great Lakes
            if kind and polygon is not None and polygon.area >= ZOOMS[0][1]:
                natural = column["fcode"][i] // 100 == 390
                records.append((column["permanent_"][i], kind, column["gnis_id"][i], natural, polygon))

    points = {id: sample_points(polygon) for id, kind, _, _, polygon in records if kind == LAKE}
    links = find_links([record for record in records if record[1] == LAKE])
    linked = {id: points[id] for link in links for id in link}

    cells = collections.defaultdict(list)
    for zoom, (width, smallest, tolerance) in ZOOMS.items():
        for id, kind, _, _, polygon in records:
            if polygon.area >= smallest:
                polygon = simplify(polygon, tolerance)
                near = bounds if polygon.area > HUGE else polygon.bounds
                for cell, piece in cut(polygon, width, near):
                    count, rings = encode_rings(piece)
                    if count:
                        cells[zoom, *cell].append((id, kind, count, rings))

    with open(path + ".tmp", "wb") as file:
        pickle.dump((links, linked), file)
        pickle.dump((points, dict(cells)), file)
    os.replace(path + ".tmp", path)
    return links, linked


def simplify(shape, tolerance):
    """Drop points, moving the shore by at most the tolerance, and islands smaller than tolerance x tolerance.

    Each ring is done on its own. GEOS can also do the whole polygon, but needs hours for a lake with 20,000 islands.
    """
    polygons = []
    for polygon in shapely.get_parts(shape):
        if polygon.geom_type == "Polygon":
            rings = shapely.simplify(shapely.get_rings(polygon), tolerance)
            large = shapely.area(shapely.polygons(rings)) > tolerance ** 2
            polygons.append(shapely.polygons(rings[0], rings[1:][large[1:]]))
    return polygons[0] if len(polygons) == 1 else shapely.multipolygons(polygons)


def sample_points(lake):
    """Up to 9 points spread over a lake and well away from its shore, as quarter blocks."""
    blur = min(max(lake.area ** 0.5 / 1000, 0.5), 50)
    lake = simplify(lake, blur)
    for shore in (60, 15, 5, 1):  # metres from the shore: the most that leaves something of the lake
        inside = lake.buffer(-shore - blur, quad_segs=2)
        if not inside.is_empty:
            break
    else:
        inside = lake
    parts = sorted(shapely.get_parts(inside), key=lambda part: -part.area)[:9]
    x0, z0, x1, z1 = inside.bounds
    x, z = np.meshgrid(np.linspace(x0, x1, 22)[1:-1], np.linspace(z0, z1, 22)[1:-1])
    shapely.prepare(inside)
    grid = np.column_stack([x.ravel(), z.ravel()])[shapely.contains_xy(inside, x.ravel(), z.ravel())]
    choices = np.vstack([shapely.get_coordinates([part.representative_point() for part in parts]), grid])

    chosen = [0]  # start in the largest part, then keep adding the point farthest from all chosen ones
    distance = np.hypot(*(choices - choices[0]).T)
    while len(chosen) < 9 and distance.max() > 10:
        chosen.append(int(distance.argmax()))
        distance = np.minimum(distance, np.hypot(*(choices - choices[chosen[-1]]).T))
    return np.rint(choices[chosen] * 4).astype("<i4")


def find_links(lakes):
    """NHD sometimes stores one lake as several polygons side by side. Return the pairs of ids that belong together."""
    lakes = sorted(lakes, key=lambda lake: shapely.get_num_coordinates(lake[4]))
    polygons = np.array([lake[4] for lake in lakes], dtype=object)
    small, large = shapely.STRtree(polygons).query(polygons)  # pairs whose bounding boxes touch
    small, large = small[small < large], large[small < large]
    shapely.prepare(polygons[np.unique(large)])
    touching = shapely.intersects(polygons[large], polygons[small])

    links = []
    for i, j in zip(small[touching], large[touching]):
        (id1, _, name1, natural1, shape1), (id2, _, name2, natural2, shape2) = lakes[i], lakes[j]
        same = name1 == name2 if name1 and name2 else natural1 and natural2
        if same and id1 != id2:
            x0, z0, x1, z1 = shape1.bounds
            nearby = shapely.clip_by_rect(shape2, x0 - 9, z0 - 9, x1 + 9, z1 + 9)
            if shapely.intersection(shape1, nearby).length > 1:
                links.append((id1, id2))
    return links


def cut(polygon, width, near):
    """Yield (cell, piece of the polygon) for every cell it touches, each with its margin.

    Only cells around the rectangle near (x0, z0, x1, z1) are made. They are always complete: the same cell cut by
    another watershed holds the same piece, so it does not matter which one is used.

    Halving the area again and again is much faster than cutting every cell out of the whole polygon.
    """
    low = np.maximum(polygon.bounds[:2], near[:2])
    high = np.minimum(polygon.bounds[2:], near[2:])
    cx0, cz0 = (int(value) for value in (low - MARGIN) // width - 1)
    cx1, cz1 = (int(value) for value in (high + MARGIN) // width + 1)
    if cx1 < cx0 or cz1 < cz0:
        return
    todo = [(polygon, cx0, cz0, cx1, cz1)]
    while todo:
        shape, cx0, cz0, cx1, cz1 = todo.pop()
        box = (cx0 * width - MARGIN, cz0 * width - MARGIN, (cx1 + 1) * width + MARGIN, (cz1 + 1) * width + MARGIN)
        x0, z0, x1, z1 = shape.bounds
        if x0 < box[0] or z0 < box[1] or x1 > box[2] or z1 > box[3]:
            shape = shapely.clip_by_rect(shape, *box)
        if shape.is_empty:
            continue
        if cx0 == cx1 and cz0 == cz1:
            yield (cx0, cz0), shape
        elif cx1 - cx0 >= cz1 - cz0:
            middle = (cx0 + cx1) // 2
            todo += [(shape, cx0, cz0, middle, cz1), (shape, middle + 1, cz0, cx1, cz1)]
        else:
            middle = (cz0 + cz1) // 2
            todo += [(shape, cx0, cz0, cx1, middle), (shape, cx0, middle + 1, cx1, cz1)]


def encode_rings(shape):
    """Return (number of rings, their bytes) of a polygon or a group of polygons."""
    out = []
    polygons = [part for part in shapely.get_parts(shape) if part.geom_type == "Polygon"]
    for ring in shapely.get_rings(polygons):
        points = np.rint(shapely.get_coordinates(ring) * 4).astype("<i4")
        points = points[1:][(points[1:] != points[:-1]).any(axis=1)]  # drop repeats and the closing point
        if len(points) >= 3:
            out.append(struct.pack("<I", len(points)) + points.tobytes())
    return len(out), b"".join(out)


# ---------------------------------------------------------------- finished cells

def write_cells(cells, parts, groups, out):
    """Join the pieces from several parts and write these cells. A polygon that is in two parts is used once."""
    found = {cell: {} for cell in cells}
    points = {}
    for path in parts:
        with open(path, "rb") as file:
            pickle.load(file)
            part_points, part_cells = pickle.load(file)
        for cell in cells:
            for id, *piece in part_cells.get(cell, []):
                found[cell].setdefault(id, piece)
                if id in part_points:
                    points.setdefault(id, part_points[id])
    points.update(groups)
    for cell, pieces in found.items():
        data = [b"WCL1", struct.pack("<I", len(pieces))]
        for id, (kind, count, rings) in sorted(pieces.items()):
            samples = points[id] if kind == LAKE else np.empty((0, 2), "<i4")
            data += [struct.pack("<BBH", kind, len(samples), count), samples.tobytes(), rings]
        path = cell_path(out, cell)
        with open(path + ".tmp", "wb") as file:
            file.write(gzip.compress(b"".join(data), 6, mtime=0))
        os.replace(path + ".tmp", path)
    return len(cells)


def cell_path(out, cell):
    zoom, cx, cz = cell
    return f"{out}/water/{zoom}/{cx}_{cz}.wcl"


class LakeGroups:
    """Which polygons are pieces of one lake, and the sample points that all pieces of that lake share."""

    def __init__(self):
        self.group = {}  # polygon id -> set of the ids in its lake
        self.points = {}
        self.ids = {}  # watershed code -> ids of its polygons that are pieces of a lake

    def add(self, code, links, points):
        self.ids[code] = set(points)
        for id, value in points.items():
            self.points.setdefault(id, value)
        for a, b in links:
            merged = self.group.get(a, {a}) | self.group.get(b, {b})
            for id in merged:
                self.group[id] = merged

    def shared_points(self, codes):
        """For each lake piece in these watersheds: the points of all its lake, one from each piece in turn, up to 9."""
        result = {}
        for id in set().union(*(self.ids[code] for code in codes)):
            lists = [self.points[piece] for piece in sorted(self.group[id])]
            turns = [points[i] for i in range(9) for points in lists if i < len(points)]
            result[id] = np.array(turns[:9], "<i4")
        return result


# ---------------------------------------------------------------- the whole run

def load_outlines(codes, path):
    """Borders of these watersheds. They are kept in a file, because reading all of them takes a while."""
    outlines = pickle.load(open(path, "rb")) if os.path.exists(path) else {}
    missing = [code for code in codes if code not in outlines]
    with futures.ThreadPoolExecutor(20) as threads:  # threads, because this is nearly all waiting for the network
        for number, (code, outline) in enumerate(zip(missing, threads.map(read_outline, missing)), 1):
            outlines[code] = outline
            if number % 100 == 0 or number == len(missing):
                print(f"outlines {number}/{len(missing)}", flush=True)
                with open(path + ".tmp", "wb") as file:
                    pickle.dump(outlines, file)
                os.replace(path + ".tmp", path)
    return {code: shapely.from_wkb(outlines[code]) for code in codes}


def cells_of(outline, zoom):
    """Return (cells that the outline touches, cells that it touches when each cell is grown by its margin)."""
    width = ZOOMS[zoom][0]
    x0, z0, x1, z1 = np.floor(np.array(outline.bounds) / width).astype(int)
    cx, cz = [axis.ravel() for axis in np.meshgrid(np.arange(x0 - 1, x1 + 2), np.arange(z0 - 1, z1 + 2))]
    shapely.prepare(outline)

    def touched(grow):
        boxes = shapely.box(cx * width - grow, cz * width - grow, (cx + 1) * width + grow, (cz + 1) * width + grow)
        hit = shapely.intersects(outline, boxes)
        return {(zoom, int(x), int(z)) for x, z in zip(cx[hit], cz[hit])}

    return touched(0), touched(MARGIN + 40)  # 40: the outlines are not exact


def plan(outlines, box):
    """Return {cell: watersheds it needs}: those that touch it, and the ones around those in case a lake goes on."""
    near, wanted = collections.defaultdict(set), set()
    for code, outline in outlines.items():
        for zoom in ZOOMS:
            touched, grown = cells_of(outline, zoom)
            wanted |= touched
            for cell in grown:
                near[cell].add(code)
    around = collections.defaultdict(set)
    for (zoom, _, _), codes in near.items():
        if zoom == 0:
            for code in codes:
                around[code] |= codes
    if box:
        x, z, size = box
        wanted = {(zoom, cx, cz) for zoom, cx, cz in wanted
                  if abs((cx + 0.5) * ZOOMS[zoom][0] - x) < (size + ZOOMS[zoom][0]) / 2
                  and abs((cz + 0.5) * ZOOMS[zoom][0] - z) < (size + ZOOMS[zoom][0]) / 2}
    return {cell: set().union(*(around[code] for code in near[cell])) for cell in wanted}


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", required=True)
    parser.add_argument("--box", nargs=3, type=float, metavar=("X", "Z", "SIZE"))
    parser.add_argument("--workers", type=int, default=3)
    args = parser.parse_args()
    for folder in ("water/0", "water/1", "parts"):
        os.makedirs(f"{args.out}/{folder}", exist_ok=True)

    def part_path(code):
        return f"{args.out}/parts/{code}.pickle"

    codes = [code for code in list_watersheds() if code[:2] in REGIONS]
    outlines = load_outlines(codes, f"{args.out}/outlines.pickle")
    with futures.ProcessPoolExecutor(args.workers) as pool:
        needs = {cell: codes for cell, codes in plan(outlines, args.box).items()
                 if not os.path.exists(cell_path(args.out, cell))}
        users = collections.Counter(code for codes in needs.values() for code in codes)  # cells still waiting for it
        order = sorted(users, key=lambda code: (REGIONS.index(code[:2]), code))
        print(f"{len(needs)} cells to write from {len(order)} watersheds", flush=True)

        waiting = {cell: set(codes) for cell, codes in needs.items()}
        waiters = collections.defaultdict(set)
        for cell, codes in needs.items():
            for code in codes:
                waiters[code].add(cell)

        groups, jobs, failed, written, cut_count, start = LakeGroups(), {}, [], 0, 0, time.time()
        todo = iter(order)
        while True:
            while len(jobs) < args.workers * 2 and (code := next(todo, None)):
                if os.path.exists(part_path(code)):
                    job = pool.submit(read_links, part_path(code))
                else:
                    job = pool.submit(make_part, code, outlines[code].bounds, part_path(code))
                jobs[job] = code
            if not jobs:
                break
            job = next(iter(futures.wait(jobs, return_when=futures.FIRST_COMPLETED).done))
            task = jobs.pop(job)
            if job.exception():
                failed.append(task)
                print(f"FAILED {task}: {job.exception()!r}", flush=True)
            elif isinstance(task, str):  # a watershed is cut: write the cells that waited only for this one
                cut_count += 1
                groups.add(task, *job.result())
                for cell in waiters[task]:
                    waiting[cell].discard(task)
                ready = sorted(cell for cell in waiters[task] if not waiting[cell])
                print(f"{time.time() - start:.0f} s: cut {task} ({cut_count}/{len(order)}), "
                      f"{written} cells written, {len(ready)} more ready", flush=True)
                if ready:
                    sources = sorted(set().union(*(needs[cell] for cell in ready)))
                    shared = groups.shared_points(sources)
                    jobs[pool.submit(write_cells, ready, [part_path(c) for c in sources], shared, args.out)] = ready
            else:  # cells are written: delete the parts that nothing needs any more
                written += job.result()
                for cell in task:
                    for code in needs[cell]:
                        users[code] -= 1
                        if not users[code]:
                            os.remove(part_path(code))
    print(f"done in {time.time() - start:.0f} s: {written} cells written, failed: {failed or 'none'}", flush=True)
    if failed:
        raise SystemExit("Some work failed. Run the same command again to do what is missing.")


def read_links(path):
    """The lake pieces that belong together, from a part that an earlier run made."""
    with open(path, "rb") as file:
        return pickle.load(file)


if __name__ == "__main__":
    main()
