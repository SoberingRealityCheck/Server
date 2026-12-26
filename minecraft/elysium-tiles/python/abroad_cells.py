"""Lakes, rivers and streams outside the US, from OpenStreetMap, for the tile baker.

    python abroad_cells.py cut --out OUT --us OUTLINES [--box WEST SOUTH EAST NORTH]
    python abroad_cells.py packs --out OUT
    python abroad_cells.py sea --out OUT                                  the sea, also around the US
    python abroad_cells.py packs --out OUT --areas sea --name sea
    python abroad_cells.py packs --out OUT --areas washes --name washes    after creek_cells.py: the wide washes of the US

We read OpenStreetMap as Overture Maps publishes it: tables on a public server that can be asked for one rectangle.
The earth is done in squares of 2 degrees. OUTLINES is the outlines file that water_cells.py keeps: water inside a US
watershed is left out here, because the USGS map has it.

cut writes two things per square. OUT/lines/*.pickle are the streams, in the form that creek_cells.py makes from the
USGS map, so its step `packs` finishes both together. OUT/areas/*.pickle are the lakes and wide rivers. The step
`packs` here joins those into OUT/abroad/{zoom}/{px}_{pz}.wpk, laid out as the files of water_cells.py and
water_pack.py, with one more kind: 4 is a shape that could be a lake or a river. The baker looks if its surface slopes.

Data (c) OpenStreetMap contributors, Open Database License.
"""
import argparse
import collections
import concurrent.futures as futures
import gzip
import os
import pickle
import struct
import time

import numpy as np
import shapely

from water_cells import LAKE, RIVER, SEA, cut, encode_rings, project, sample_points, simplify
from water_pack import SIDE

RELEASE = "2026-12-16.0"
SQUARE = 2  # degrees
NORTH_AMERICA = (-172, 7, -50, 84)
UNSURE = 4
AREAS = {"lake": LAKE, "reservoir": LAKE, "pond": LAKE, "river": RIVER, "canal": RIVER, "water": UNSURE}
# zoom: (cell width in blocks, smallest area in square metres, how far simplifying may move the shore)
ZOOMS = {0: (8192, 800, 2), 1: (131072, 40_000, 15)}
LARGE = 100_000  # square metres: lakes above this get sample points all over, smaller ones a single point

table = us = None


def start(outlines):
    """Every worker opens the map and the US border once."""
    global table, us
    import pyarrow.dataset
    import pyarrow.fs
    server = pyarrow.fs.S3FileSystem(anonymous=True, region="us-west-2")
    table = pyarrow.dataset.dataset(
        f"overturemaps-us-west-2/release/{RELEASE}/theme=base/type=water/", filesystem=server, format="parquet")
    if not outlines:
        return  # only the sea can do without
    with open(outlines, "rb") as file:
        us = shapely.STRtree(shapely.from_wkb(list(pickle.load(file).values())))


def in_us(points):
    inside = np.zeros(len(points), bool)
    inside[us.query(points, predicate="intersects")[0]] = True
    return inside


def read(west, south):
    """Everything whose lower left corner is in this square, so nothing is read twice."""
    import pyarrow.compute as pc
    x, y = pc.field("bbox", "xmin"), pc.field("bbox", "ymin")
    here = (x >= west) & (x < west + SQUARE) & (y >= south) & (y < south + SQUARE)
    rows = table.to_table(filter=here & pc.field("subtype").isin(list(AREAS) + ["stream"]),
                          columns=["subtype", "class", "is_intermittent", "geometry"])
    kinds = np.array(rows["subtype"].to_pylist(), dtype=object)
    classes = np.array(rows["class"].to_pylist(), dtype=object)
    seasonal = np.array([bool(value) for value in rows["is_intermittent"].to_pylist()], bool)
    return kinds, classes, seasonal, shapely.from_wkb(rows["geometry"].to_numpy(zero_copy_only=False))


def save(path, *things):
    with open(path + ".tmp", "wb") as file:
        for thing in things:
            pickle.dump(thing, file)
    os.replace(path + ".tmp", path)


def cut_square(west, south, out):
    name = f"{west}_{south}.pickle"
    if os.path.exists(f"{out}/areas/{name}"):
        return
    kinds, classes, seasonal, shapes = read(west, south)
    types = shapely.get_type_id(shapes)
    is_line = (types == 1) & np.isin(classes, ["stream", "river"])
    make_lines(shapes[is_line], seasonal[is_line], f"{out}/lines/osm_{name}")
    is_area = np.isin(types, [3, 6]) & np.isin(kinds, list(AREAS)) & (classes != "wastewater") & ~seasonal
    save(f"{out}/areas/{name}", make_areas(shapes[is_area], kinds[is_area]))


def make_areas(shapes, kinds):
    shapes = shapely.transform(shapes, project)
    keep = shapely.area(shapes) >= ZOOMS[0][1]
    shapes, kinds = shapes[keep], kinds[keep]
    broken = ~shapely.is_valid(shapes)
    shapes[broken] = shapely.make_valid(shapes[broken], method="structure")
    centres = shapely.point_on_surface(shapes)
    keep = ~in_us(shapely.transform(centres, lambda p: p)) & ~shapely.is_empty(centres)
    shapes, kinds, centres = shapes[keep], kinds[keep], shapely.get_coordinates(centres[keep])
    sizes = shapely.area(shapes)
    cells = collections.defaultdict(list)
    single = np.rint(centres * 4).astype("<i4")
    # A long thin shape may be a river, and only several points can tell.
    thin = (shapely.length(shapes) ** 2 > 60 * sizes) & (kinds == "water")
    several = (thin | (sizes > LARGE)) & ~np.isin(kinds, ["river", "canal"])
    points = [sample_points(shapes[i]) if several[i] else single[i:i + 1] for i in range(len(shapes))]
    for zoom, (width, smallest, tolerance) in ZOOMS.items():
        for i in np.flatnonzero(sizes >= smallest):
            shape = simplify(shapes[i], tolerance)
            kind = AREAS[kinds[i]]
            for cell, piece in cut(shape, width, shape.bounds):
                count, rings = encode_rings(piece)
                if count:
                    samples = points[i] if kind != RIVER else points[i][:0]
                    cells[zoom, *cell].append(struct.pack("<BBH", kind, len(samples), count) + samples.tobytes() + rings)
    return {cell: (len(pieces), gzip.compress(b"".join(pieces), 1)) for cell, pieces in cells.items()}


def cut_sea(west, south, out):
    """The sea comes as pieces of about 1 x 1 degree that overlap a little. Take those that begin in this square."""
    import pyarrow.compute as pc
    path = f"{out}/sea/{west}_{south}.pickle"
    if os.path.exists(path):
        return
    x, y = pc.field("bbox", "xmin"), pc.field("bbox", "ymin")
    here = (x >= west) & (x < west + SQUARE) & (y >= south) & (y < south + SQUARE)
    rows = table.to_table(filter=here & (pc.field("subtype") == "ocean"), columns=["geometry"])
    shapes = shapely.transform(shapely.from_wkb(rows["geometry"].to_numpy(zero_copy_only=False)), project)
    cells = collections.defaultdict(list)
    for zoom, (width, _, tolerance) in ZOOMS.items():
        for shape in shapes:
            shape = shapely.make_valid(simplify(shape, tolerance), method="structure")
            for cell, piece in cut(shape, width, shape.bounds):
                count, rings = encode_rings(piece)
                if count:
                    cells[zoom, *cell].append(struct.pack("<BBH", SEA, 0, count) + rings)
    save(path, {cell: (len(pieces), gzip.compress(b"".join(pieces), 1)) for cell, pieces in cells.items()})


def make_lines(shapes, seasonal, path):
    """The same file that creek_cells.read_lines writes. Here a stream may join another one halfway: split that one."""
    starts, ends, feeds, owner, kept, dry = [], [], [], [], [], []
    keep = ~in_us(shapely.transform(shapely.line_interpolate_point(shapes, 0.5, normalized=True), project))
    shapes, seasonal = shapes[keep], seasonal[keep]
    points, line = shapely.get_coordinates(shapes, return_index=True)
    names = np.rint(points * 1e6).astype("<i8")
    keys = names[:, 0] * 1_000_000_000 + names[:, 1]
    first = np.r_[True, line[1:] != line[:-1]] if len(line) else np.zeros(0, bool)
    last = np.r_[first[1:], True] if len(line) else first
    splits = first | last | np.isin(keys, keys[first | last])
    blocks = project(points) if len(points) else points
    at = np.flatnonzero(splits)
    for a, b in zip(at[:-1], at[1:]):
        if line[a] != line[b] or b == a:
            continue
        shape = shapely.linestrings(blocks[a:b + 1])
        starts.append(tuple(names[a].tolist()))
        ends.append(tuple(names[b].tolist()))
        feeds.append(shape.length / 1000 * (0.25 if seasonal[line[a]] else 1))
        owner.append(len(starts) - 1)
        kept.append(shapely.to_wkb(shapely.simplify(shape, 0.7)))
        dry.append(bool(seasonal[line[a]]))
    save(path, (starts, ends, np.array(feeds)), (owner, kept, dry))


def make_packs(out, areas, name):
    found = collections.defaultdict(list)
    for part in sorted(os.listdir(f"{out}/{areas}")):
        if part.endswith(".pickle"):
            with open(f"{out}/{areas}/{part}", "rb") as file:
                for cell, piece in pickle.load(file).items():
                    found[cell].append(piece)
    packs = collections.defaultdict(list)
    for zoom, cx, cz in found:
        packs[zoom, cx // SIDE, cz // SIDE].append((cx, cz))
    total = 0
    for (zoom, px, pz), cells in packs.items():
        head, body, begin = b"", b"", 8 + 16 * len(cells)
        for cx, cz in sorted(cells):
            pieces = found[zoom, cx, cz]
            data = b"WCL1" + struct.pack("<I", sum(count for count, _ in pieces))
            data = gzip.compress(data + b"".join(gzip.decompress(piece) for _, piece in pieces), 6, mtime=0)
            head += struct.pack("<iiII", cx, cz, begin + len(body), len(data))
            body += data
        os.makedirs(f"{out}/{name}/{zoom}", exist_ok=True)
        with open(f"{out}/{name}/{zoom}/{px}_{pz}.wpk", "wb") as file:
            file.write(b"WPK1" + struct.pack("<I", len(cells)) + head + body)
        total += begin + len(body)
    print(f"{len(found)} cells, {len(packs)} packs, {total / 1e6:.0f} MB")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=["cut", "sea", "packs"])
    parser.add_argument("--out", required=True)
    parser.add_argument("--us")
    parser.add_argument("--areas", default="areas")
    parser.add_argument("--name", default="abroad")
    parser.add_argument("--box", type=int, nargs=4, default=NORTH_AMERICA, metavar=("WEST", "SOUTH", "EAST", "NORTH"))
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    if args.step == "packs":
        return make_packs(args.out, args.areas, args.name)
    for folder in ("lines", "areas", "sea"):
        os.makedirs(f"{args.out}/{folder}", exist_ok=True)
    west, south, east, north = args.box
    squares = [(x, y) for y in range(south - south % 2, north, SQUARE) for x in range(west - west % 2, east, SQUARE)]
    begin, failed = time.time(), []
    with futures.ProcessPoolExecutor(args.workers, initializer=start, initargs=(args.us,)) as pool:
        work = cut_sea if args.step == "sea" else cut_square
        jobs = {pool.submit(work, *square, args.out): square for square in squares}
        for number, job in enumerate(futures.as_completed(jobs), 1):
            if job.exception():
                failed.append(jobs[job])
                print(jobs[job], repr(job.exception()), flush=True)
            if number % 20 == 0:
                print(f"{time.time() - begin:.0f} s: {number}/{len(squares)}", flush=True)
    print("done, failed:", failed or "none")


if __name__ == "__main__":
    main()
