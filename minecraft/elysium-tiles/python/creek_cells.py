"""Cut the USGS map of streams (NHD) into small binary files for the tile baker. The wide rivers are in water_cells.py;
this is for the streams that the NHD draws as a line, because they are narrower than about 15 m.

    python creek_cells.py lines --out OUT [--codes 17040101,...]    download, one file per watershed, a few hours
    python creek_cells.py packs --out OUT                           work out the widths and write the finished files

The map does not say how wide a stream is. We estimate it from how many kilometres of stream feed it: twice the
streams means about 1.3 times the width. The count goes on across the borders of watersheds.

Streams that are dry for part of the year are kept too, marked as such. In the desert they are washes: sandy beds,
broader than a creek with as many streams above it. The widest have an outline; `lines` saves those in OUT/washes, and
the step `packs` of abroad_cells.py joins them.

File OUT/streams/{px}_{pz}.wpk: 16 x 16 cells of 8192 blocks in one file, packed as in water_pack.py. A cell is gzip,
little endian: 'CRK1', u32 number of lines, then per line:
    u8 width in quarter blocks, u8 1 if dry for part of the year, u16 number of points
    first point i32 x, i32 z, then per point i16 dx, i16 dz, all in quarter blocks. Water runs from first to last.
"""
import argparse
import collections
import concurrent.futures as futures
import functools
import gzip
import itertools
import os
import pickle
import struct
import tempfile
import time
import zipfile
import io

import numpy as np
import pyogrio
import shapely

from water_cells import BUCKET, FOLDER, MARGIN, REGIONS, WebFile, cut as cut_area, encode_rings, list_watersheds, project, simplify
from water_pack import SIDE

CELL = 8192
ALL_YEAR = (46000, 46006)
DRY_AT_TIMES = (46003, 46007)
WASHES = (46003, 46007, 48400)  # outlines of the widest
# How much a kilometre of each kind adds to the streams below it. 55800 is the middle line of a wide river or a lake.
FEEDS = {46000: 1, 46006: 1, 55800: 1, 33400: 1, 46003: 0.25, 46007: 0.05}
WASH = 5  # its kind in a cell of outlines
WIDEST = 15  # metres; wider ones have a drawn outline
ROUNDS = 2  # how many watersheds down the count is carried; by then a stream is wide enough to have an outline


def width(fed_by):
    """Metres of water for a stream fed by this many kilometres of streams."""
    return np.clip(1.25 * fed_by ** 0.4, 1.5, WIDEST)


def wash_width(fed_by):
    """The same for a bed that is dry at times. Its feeders count for only a part (FEEDS), which we undo here."""
    return np.clip(2 * (4 * fed_by) ** 0.45, 1.5, WIDEST)


def cut_washes(path):
    """The outlines of wide washes as {cell: (count, zipped polygons)}, like the areas of abroad_cells.py."""
    cells = collections.defaultdict(list)
    if os.path.exists(path):
        info, _, areas, columns = pyogrio.raw.read(path, force_2d=True)
        kinds = dict(zip([field.lower() for field in info["fields"]], columns))["fcode"].astype(int)
        for area in shapely.transform(shapely.from_wkb(areas[np.isin(kinds, WASHES)]), project):
            area = simplify(shapely.make_valid(area, method="structure"), 1)
            for cell, piece in cut_area(area, CELL, area.bounds) if area.area > 200 else ():
                count, rings = encode_rings(piece)
                if count:
                    cells[0, *cell].append(struct.pack("<BBH", WASH, 0, count) + rings)
    return {cell: (len(pieces), gzip.compress(b"".join(pieces), 1)) for cell, pieces in cells.items()}


def read_lines(code, out):
    """Download one watershed. Keep every line's ends, length and shape, and whether it has water all year."""
    path = f"{out}/lines/{code}.pickle"
    if os.path.exists(path):
        return
    archive = zipfile.ZipFile(io.BufferedReader(WebFile(f"{BUCKET}{FOLDER}NHD_H_{code}_HU8_Shape.zip"), 1 << 18))
    with tempfile.TemporaryDirectory() as folder:
        for member in archive.namelist():
            name = os.path.basename(member)
            if name.startswith("NHDFlowline.") or name.startswith(("NHDFlowline_", "NHDArea.")):  # large ones come in pieces
                with open(os.path.join(folder, name), "wb") as file:
                    file.write(archive.read(member))
        washes = cut_washes(os.path.join(folder, "NHDArea.shp"))
        starts, ends, feeds, shapes, owner, dry = [], [], [], [], [], []
        for name in sorted(os.listdir(folder)):
            if not name.endswith(".shp") or name == "NHDArea.shp":
                continue
            info, _, lines, columns = pyogrio.raw.read(os.path.join(folder, name), force_2d=True)
            columns = dict(zip([field.lower() for field in info["fields"]], columns))
            for line, kind, km in zip(shapely.from_wkb(lines), columns["fcode"], columns["lengthkm"]):
                if line is None or int(kind) not in FEEDS:
                    continue
                points = shapely.get_coordinates(line)
                # Ends that meet have the same coordinates; rounded to a tenth of a metre they make a good name.
                name_of = lambda p: (round(p[0] * 1e6), round(p[1] * 1e6))
                if int(kind) in ALL_YEAR + DRY_AT_TIMES:
                    shape = shapely.simplify(shapely.linestrings(project(points)), 0.7)
                    owner.append(len(starts))
                    dry.append(int(kind) in DRY_AT_TIMES)
                    shapes.append(shapely.to_wkb(shape))
                starts.append(name_of(points[0]))
                ends.append(name_of(points[-1]))
                feeds.append(float(km) * FEEDS[int(kind)])
    with open(path + ".tmp", "wb") as file:
        pickle.dump((starts, ends, np.array(feeds)), file)
        pickle.dump((owner, shapes, dry), file)
    with open(f"{out}/washes/{code}.pickle", "wb") as file:
        pickle.dump(washes, file)
    os.replace(path + ".tmp", path)


def count_feeds(starts, ends, feeds, arriving):
    """For each line, the streams above it (kilometres, itself included), and what leaves at each point.

    Go down the streams in order: a line's turn comes when all lines that end at its start are done. Where a stream
    splits, each branch gets its share.
    """
    leaving = collections.defaultdict(list)
    waiting = collections.Counter(ends)
    for line, start in enumerate(starts):
        leaving[start].append(line)
    total = collections.defaultdict(float)
    for point in set(starts):
        total[point] = arriving.get(point, 0.0)
    fed = feeds.copy()
    ready = [point for point in leaving if waiting[point] == 0]
    while ready:
        point = ready.pop()
        for line in leaving.get(point, ()):
            fed[line] = feeds[line] + total[point] / len(leaving[point])
            end = ends[line]
            total[end] += fed[line]
            waiting[end] -= 1
            if waiting[end] == 0:
                ready.append(end)
    return fed, {point: total[point] for point in set(ends) - set(leaving)}


def cut(line, wide, dry):
    """Yield (cell, bytes of the piece of line in it), each cell with its margin."""
    x0, z0, x1, z1 = line.bounds
    for cx in range(int((x0 - MARGIN) // CELL), int((x1 + MARGIN) // CELL) + 1):
        for cz in range(int((z0 - MARGIN) // CELL), int((z1 + MARGIN) // CELL) + 1):
            box = (cx * CELL - MARGIN, cz * CELL - MARGIN, (cx + 1) * CELL + MARGIN, (cz + 1) * CELL + MARGIN)
            inside = x0 >= box[0] and z0 >= box[1] and x1 <= box[2] and z1 <= box[3]
            for piece in [line] if inside else shapely.get_parts(shapely.clip_by_rect(line, *box)):
                points = np.rint(shapely.get_coordinates(shapely.segmentize(piece, 4000)) * 4).astype("<i4")
                points = points[np.r_[True, (points[1:] != points[:-1]).any(axis=1)]]
                if len(points) >= 2:
                    head = struct.pack("<BBH", round(wide * 4), dry, len(points))
                    yield (cx, cz), head + points[0].tobytes() + np.diff(points, axis=0).astype("<i2").tobytes()


def cut_watershed(path, table):
    with open(path, "rb") as file:
        network, (owner, shapes, dry) = pickle.load(file), pickle.load(file)
    fed, _ = count_feeds(*network, arrivals(table))
    cells = collections.defaultdict(list)
    for line, shape, is_dry in zip(owner, shapely.from_wkb(shapes), dry):
        wide = wash_width(fed[line]) if is_dry else width(fed[line])
        for cell, data in cut(shape, wide, is_dry):
            cells[cell].append(data)
    return {cell: (len(lines), gzip.compress(b"".join(lines), 1)) for cell, lines in cells.items()}


def outflow(path, table):
    with open(path, "rb") as file:
        network = pickle.load(file)
    leaving = count_feeds(*network, arrivals(table))[1]
    return {point: km for point, km in leaving.items() if km > 3}  # less would not change a width


@functools.lru_cache(1)
def arrivals(table):
    """What leaves all watersheds, by point. Each round writes a new file, and each worker reads it once."""
    with open(table, "rb") as file:
        return pickle.load(file)


def make_packs(out, workers):
    paths = sorted(f"{out}/lines/{name}" for name in os.listdir(f"{out}/lines") if name.endswith(".pickle"))

    def save(number, arriving):
        with open(f"{out}/arriving_{number}.pickle", "wb") as file:
            pickle.dump(arriving, file)
        return itertools.repeat(file.name)

    with futures.ProcessPoolExecutor(workers) as pool:
        table = save(0, {})
        for number in range(1, ROUNDS + 1):
            everywhere = collections.defaultdict(float)
            for leaving in pool.map(outflow, paths, table, chunksize=8):
                for point, km in leaving.items():
                    everywhere[point] += km
            table = save(number, dict(everywhere))
        packs = collections.defaultdict(lambda: collections.defaultdict(list))
        for cells in pool.map(cut_watershed, paths, table, chunksize=4):
            for (cx, cz), lines in cells.items():
                packs[cx // SIDE, cz // SIDE][cx, cz].append(lines)
    os.makedirs(f"{out}/streams", exist_ok=True)
    total = 0
    for (px, pz), cells in packs.items():
        head, body, start = b"", b"", 8 + 16 * len(cells)
        for (cx, cz), lines in sorted(cells.items()):
            data = b"CRK1" + struct.pack("<I", sum(count for count, _ in lines))
            data = gzip.compress(data + b"".join(gzip.decompress(piece) for _, piece in lines), 6, mtime=0)
            head += struct.pack("<iiII", cx, cz, start + len(body), len(data))
            body += data
        with open(f"{out}/streams/{px}_{pz}.wpk", "wb") as file:
            file.write(b"WPK1" + struct.pack("<I", len(cells)) + head + body)
        total += start + len(body)
    print(f"{len(paths)} watersheds, {len(packs)} packs, {total / 1e6:.0f} MB")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=["lines", "packs"])
    parser.add_argument("--out", required=True)
    parser.add_argument("--codes", help="only these watersheds, with commas")
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    if args.step == "packs":
        return make_packs(args.out, args.workers)
    for folder in ("lines", "washes"):
        os.makedirs(f"{args.out}/{folder}", exist_ok=True)
    codes = args.codes.split(",") if args.codes else sorted(
        (code for code in list_watersheds() if code[:2] in REGIONS), key=lambda code: (REGIONS.index(code[:2]), code))
    begin, failed = time.time(), []
    with futures.ProcessPoolExecutor(args.workers) as pool:
        jobs = {pool.submit(read_lines, code, args.out): code for code in codes}
        for number, job in enumerate(futures.as_completed(jobs), 1):
            if job.exception():
                failed.append(jobs[job])
                print(jobs[job], repr(job.exception()), flush=True)
            if number % 20 == 0:
                print(f"{time.time() - begin:.0f} s: {number}/{len(codes)}", flush=True)
    print("done, failed:", " ".join(failed) or "none")


if __name__ == "__main__":
    main()
