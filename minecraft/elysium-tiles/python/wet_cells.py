"""Ponds that dry out, playas and marsh, for the tile baker.

    python wet_cells.py us --out OUT --us OUTLINES          from the USGS map, for the US
    python wet_cells.py abroad --out OUT --us OUTLINES      from OpenStreetMap, for the rest
    python wet_cells.py satellite --out OUT --us OUTLINES   from 37 years of satellite pictures, everywhere
    python abroad_cells.py packs --out OUT --areas wet --name wet      join the three
    python wet_cells.py share --out OUT --data DATA         how much small pond the maps miss; DATA has the finished packs

OUTLINES is the file that water_cells.py keeps. All steps can be stopped and started again.
The cells are laid out as in water_cells.py, with these kinds:
    1  a pond or playa that is full only at times. Its sample points lie on the shore: the ground there is its level when full.
    2  marsh or wet ground
    3  ground in the US that the satellites saw under water at times. It only matters inside a marsh: there it floods.

The satellites see pixels of 30 m, so outside the US the smallest ponds are missing. Their number follows a rule: in country
full of ponds, every step down to a tenth of the size has about the same total area. `share` measures the ponds of 0.2 to
2 ha, takes off what is mapped of 0.02 to 0.2 ha, and calls the rest missing. OUT/wet/share.bin, gzip:
    'WSH1', i32 first cx, i32 first cz, u32 columns, u32 rows, then a u8 per cell of 8192 blocks: missing share in 1/400

Data: USGS NHD (public domain). (c) OpenStreetMap contributors, ODbL. EC JRC/Google Global Surface Water 1984-2021.
"""
import argparse
import collections
import concurrent.futures as futures
import gzip
import os
import pathlib
import pickle
import struct
import time

import numpy as np
import shapely
import shapely.geometry

import abroad_cells
from abroad_cells import SQUARE, ZOOMS, save
from water_cells import REGIONS, cut, encode_rings, list_watersheds, project, read_layers, simplify

POND, MARSH, FLOODED = 1, 2, 3
US_KINDS = {39001: POND, 39005: POND, 39006: POND, 43614: POND, 36100: POND, 46600: MARSH, 46601: MARSH, 46602: MARSH}
SMALLEST = {0: 200, 1: 40_000}  # square metres, per zoom
SHORE_POINTS = 16

SATELLITE = "https://storage.googleapis.com/global-surface-water/downloads2021/occurrence/occurrence_{}_{}v1_4_2021.tif"
PIXEL = 1 / 4000  # degrees
BLOCK, AROUND = 10_000, 2_000  # pixels: a square of 2.5 degrees, and how far a pond may stick out of it
SEEN, ALWAYS = 5, 80  # per cent of the pictures that show water: counts as pond, counts as a lake

outlines = None


def start(path):
    global outlines
    abroad_cells.start(path)
    with open(path, "rb") as file:
        outlines = pickle.load(file)


def cells_from(shapes, kinds):
    """Cut shapes (in blocks) into cells, in the form that abroad_cells.make_packs joins."""
    cells = collections.defaultdict(list)
    sizes = shapely.area(shapes)
    for shape, kind, size in zip(shapes, kinds, sizes):
        shore = shore_points(shape) if kind == POND else np.empty((0, 2), "<i4")
        for zoom, (width, _, tolerance) in ZOOMS.items():
            if size < SMALLEST[zoom]:
                continue
            simple = simplify(shape, tolerance)
            for cell, piece in cut(simple, width, simple.bounds):
                count, rings = encode_rings(piece)
                if count:
                    head = struct.pack("<BBH", kind, len(shore), count)
                    cells[zoom, *cell].append(head + shore.tobytes() + rings)
    return {cell: (len(pieces), gzip.compress(b"".join(pieces), 1)) for cell, pieces in cells.items()}


def shore_points(shape):
    """Points at even steps along the outer shore, as quarter blocks."""
    largest = max(shapely.get_parts(shape), key=lambda part: part.area)
    ring = shapely.get_exterior_ring(largest)
    steps = (np.arange(SHORE_POINTS) + 0.5) / SHORE_POINTS
    return np.rint(shapely.get_coordinates(shapely.line_interpolate_point(ring, steps, normalized=True)) * 4).astype("<i4")


def us(code, out):
    """A shape that crosses a border is in both watersheds. The one that holds its middle keeps it."""
    path = f"{out}/wet/us_{code}.pickle"
    if os.path.exists(path):
        return
    home = shapely.from_wkb(outlines[code])
    shapely.prepare(home)
    shapes, kinds = [], []
    for polygons, column in read_layers(code, ["NHDWaterbody"]):
        kind = np.array([US_KINDS.get(int(fcode), 0) for fcode in column["fcode"]])
        keep = (kind > 0) & (shapely.area(polygons) >= SMALLEST[0])
        keep[keep] = shapely.contains(home, shapely.point_on_surface(polygons[keep]))
        shapes.extend(polygons[keep])
        kinds.extend(kind[keep].tolist())
    save(path, cells_from(np.array(shapes, dtype=object), kinds))


def abroad(west, south, out):
    path = f"{out}/wet/osm_{west}_{south}.pickle"
    if os.path.exists(path):
        return
    import pyarrow.compute as pc
    x, y = pc.field("bbox", "xmin"), pc.field("bbox", "ymin")
    here = (x >= west) & (x < west + SQUARE) & (y >= south) & (y < south + SQUARE)
    ponds = here & pc.field("is_intermittent") & pc.field("subtype").isin(list(abroad_cells.AREAS))
    shapes, kinds = [], []
    for table, wanted, kind in ((abroad_cells.table, ponds, POND),
                                (abroad_cells.land, here & (pc.field("subtype") == "wetland"), MARSH)):
        found = shapely.from_wkb(table.to_table(filter=wanted, columns=["geometry"])["geometry"].to_numpy(zero_copy_only=False))
        found = shapely.transform(found[np.isin(shapely.get_type_id(found), [3, 6])], project)
        broken = ~shapely.is_valid(found)
        found[broken] = shapely.make_valid(found[broken], method="structure")
        found = found[shapely.area(found) >= SMALLEST[0]]
        found = found[~abroad_cells.in_us(shapely.point_on_surface(found))]
        shapes.extend(found)
        kinds.extend([kind] * len(found))
    save(path, cells_from(np.array(shapes, dtype=object), kinds))


def read_pictures(column, row, width, height):
    """Per cent of the pictures that show water. Columns count from 180 W and rows from 80 N."""
    import rasterio
    from rasterio.windows import Window
    out = np.zeros((height, width), np.uint8)
    sheet = 40_000
    for sy in range(max(row, 0) // sheet, (row + height - 1) // sheet + 1):
        for sx in range(max(column, 0) // sheet, (column + width - 1) // sheet + 1):
            name = SATELLITE.format(f"{180 - sx * 10}W", f"{80 - sy * 10}N")
            x0, x1 = max(column, sx * sheet), min(column + width, (sx + 1) * sheet)
            y0, y1 = max(row, sy * sheet), min(row + height, (sy + 1) * sheet)
            for attempt in range(6):
                try:
                    with rasterio.open(name) as file:
                        part = file.read(1, window=Window(x0 - sx * sheet, y0 - sy * sheet, x1 - x0, y1 - y0))
                    break
                except rasterio.errors.RasterioIOError as error:
                    if "404" in str(error):
                        part = 0
                        break
                    if attempt == 5:
                        raise
                    time.sleep(2 ** attempt)
            out[y0 - row:y1 - row, x0 - column:x1 - column] = part
    out[out > 100] = 0
    return out


def satellite(column, row, out):
    """Ponds are patches of pixels that are wet at times, unless much of the patch is always wet: that is a lake's edge."""
    from rasterio.features import shapes as trace
    from rasterio.transform import Affine
    from scipy import ndimage
    path = f"{out}/wet/sat_{column}_{row}.pickle"
    if os.path.exists(path):
        return
    c0, r0, size = column - AROUND, row - AROUND, BLOCK + 2 * AROUND
    share = read_pictures(c0, r0, size, size)
    labels, count = ndimage.label(share >= SEEN, output=np.int32)
    if not count:
        return save(path, {})
    pixels = np.bincount(labels.ravel(), minlength=count + 1)
    always = np.bincount(labels[share >= ALWAYS], minlength=count + 1)
    del share
    # A patch belongs to the square that has its first pixel, so it is not made twice.
    first = np.full(count + 1, -1, np.int64)
    flat = labels.ravel()
    at = np.flatnonzero(flat)[::-1]
    first[flat[at]] = at
    fr, fc = first // size - AROUND, first % size - AROUND
    keep = (pixels >= 3) & (always < 0.2 * pixels) & (fr >= 0) & (fr < BLOCK) & (fc >= 0) & (fc < BLOCK)
    keep[0] = False
    labels[~keep[labels]] = 0
    place = Affine(PIXEL, 0, -180 + c0 * PIXEL, 0, -PIXEL, 80 - r0 * PIXEL)
    found = [shapely.geometry.shape(shape) for shape, _ in trace(labels, mask=labels > 0, transform=place)]
    if not found:
        return save(path, {})
    found = shapely.transform(np.array(found, dtype=object), project)
    kinds = np.where(abroad_cells.in_us(shapely.point_on_surface(found)), FLOODED, POND)
    keep = (kinds == POND) | (shapely.area(found) >= 10_000)  # small patches say nothing about a marsh
    found = np.array([soften(shape) for shape in found[keep]], dtype=object)
    save(path, cells_from(found, kinds[keep].tolist()))


def soften(shape):
    """Turn the steps of square pixels into a shore: join the middles of the edges, then drop the points in line."""
    def ring(line):
        points = shapely.get_coordinates(line)[:-1]
        corners = shapely.get_coordinates(shapely.segmentize(shapely.linearrings(points), 32))[:-1]
        return (corners + np.roll(corners, -1, axis=0)) / 2
    rings = [ring(line) for line in shapely.get_rings(shape)]
    holes = [shapely.linearrings(points) for points in rings[1:] if len(points) > 4]
    soft = shapely.simplify(shapely.polygons(shapely.linearrings(rings[0]), holes or None), 2)
    return soft if soft.is_valid else shapely.make_valid(soft, method="structure")


def share_of_missing(out, data):
    """Compare two sizes of pond in every cell. See the top of this file."""
    larger, smaller = collections.Counter(), collections.Counter()
    for folder in ("water/0", "abroad/0", "wet/0"):
        for pack in sorted((pathlib.Path(data if folder != "wet/0" else out) / folder).glob("*.wpk")):
            for cell, kind, x, z, size in small_shapes(pack.read_bytes()):
                if folder == "wet/0" and kind != POND or folder != "wet/0" and kind in (2, 3):
                    continue
                (larger if size >= 2000 else smaller)[cell] += size
    cells = np.array(list(larger))
    low, high = cells.min(axis=0) - 2, cells.max(axis=0) + 3
    grid = np.zeros((high - low)[::-1])
    for (cx, cz), size in larger.items():
        grid[cz - low[1], cx - low[0]] = max(size - smaller[cx, cz], 0) / 8192 ** 2
    from scipy import ndimage
    grid = ndimage.uniform_filter(grid, 3)
    stored = np.clip(np.rint(grid * 400), 0, 252).astype(np.uint8)
    with open(f"{out}/wet/share.bin", "wb") as file:
        file.write(gzip.compress(b"WSH1" + struct.pack("<iiII", *low.tolist(), *(high - low).tolist()) + stored.tobytes(), 9))
    print("cells with missing ponds:", int((stored > 0).sum()), "largest share:", grid.max())


def small_shapes(pack):
    """Every shape of 0.02 to 2 ha whose first point is in its own cell: cell, kind, place, size."""
    for k in range(struct.unpack_from("<I", pack, 4)[0]):
        cx, cz, begin, length = struct.unpack_from("<iiII", pack, 8 + 16 * k)
        cell = gzip.decompress(pack[begin:begin + length])
        at = 8
        for _ in range(struct.unpack_from("<I", cell, 4)[0]):
            kind, samples, rings = struct.unpack_from("<BBH", cell, at)
            at += 4 + 8 * samples
            for r in range(rings):
                n = struct.unpack_from("<I", cell, at)[0]
                if r == 0 and n < 400:
                    p = np.frombuffer(cell, "<i4", 2 * n, at + 4).reshape(-1, 2) / 4
                    q = p - p[0]
                    size = abs(np.dot(q[:, 0], np.roll(q[:, 1], 1)) - np.dot(q[:, 1], np.roll(q[:, 0], 1))) / 2
                    if 200 <= size < 20_000 and (p[0] // 8192 == (cx, cz)).all():
                        yield (cx, cz), kind, *p[0], size
                at += 4 + 8 * n


def begin_worker(path):
    import pyarrow.dataset
    import pyarrow.fs
    start(path)
    server = pyarrow.fs.S3FileSystem(anonymous=True, region="us-west-2")
    abroad_cells.land = pyarrow.dataset.dataset(
        f"overturemaps-us-west-2/release/{abroad_cells.RELEASE}/theme=base/type=land/", filesystem=server, format="parquet")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=["us", "abroad", "satellite", "share"])
    parser.add_argument("--out", required=True)
    parser.add_argument("--us")
    parser.add_argument("--data")
    parser.add_argument("--only", nargs="*", help="us: these watersheds")
    parser.add_argument("--box", type=float, nargs=4, default=(-172, 14, -50, 80), metavar=("WEST", "SOUTH", "EAST", "NORTH"))
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    if args.step == "share":
        return share_of_missing(args.out, args.data)
    os.makedirs(f"{args.out}/wet", exist_ok=True)
    west, south, east, north = args.box
    if args.step == "us":
        work = us
        todo = [(code,) for code in args.only or list_watersheds() if code[:2] in REGIONS]
    elif args.step == "abroad":
        work = abroad
        todo = [(x, y) for y in range(int(south), int(north), SQUARE) for x in range(int(west), int(east), SQUARE)]
    else:
        work = satellite
        todo = [(x, y) for y in range(int((80 - north) / PIXEL), int((80 - south) / PIXEL), BLOCK)
                for x in range(int((west + 180) / PIXEL), int((east + 180) / PIXEL), BLOCK)]
    begin, failed = time.time(), []
    with futures.ProcessPoolExecutor(args.workers, initializer=begin_worker, initargs=(args.us,)) as pool:
        jobs = {pool.submit(work, *task, args.out): task for task in todo}
        for number, job in enumerate(futures.as_completed(jobs), 1):
            if job.exception():
                failed.append(jobs[job])
                print(jobs[job], repr(job.exception()), flush=True)
            if number % 20 == 0:
                print(f"{time.time() - begin:.0f} s: {number}/{len(todo)}", flush=True)
    print("done, failed:", failed or "none")


if __name__ == "__main__":
    main()
