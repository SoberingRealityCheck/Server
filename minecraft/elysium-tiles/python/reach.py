"""Where could a higher sea get in? For every cell of 64 x 64 blocks the lowest sea, in whole metres up to 70, that has a
way in from today's sea over ground it covers. `src/rise.rs` joins this with the exact height of each pixel.

usage:
    python reach.py pick --out OUT                     lists the level 3 tiles with low land or a shore: OUT/tiles.txt
    elysium-tiles list OUT/tiles.txt --out OUT/tiles --threads 40        makes them (about 35 min)
    python reach.py flood --out OUT                    floods them: OUT/rise/0/{px}_{pz}.wpk, for the data folder

This is the classic "priority flood". Cells wait in buckets, one for each metre. Take a cell from the lowest bucket: the
sea reaches it at that level, r. A dry neighbour of height h is then reached at max(r, h): either the sea is over it as soon
as it arrives, or it has to rise further. The first answer a cell gets is its lowest, because buckets go in order.

A square is 8192 blocks, 128 x 128 cells, one byte each, row by row from the north-west; 255 = not by 70 m. Squares go
gzipped into packs like those of water_pack.py. Where there is no square, the tile is open ocean or high.
Needs numpy, scipy, numba, pillow and pyproj, and 8 GB of memory for North America.
"""
import argparse
import collections
import gzip
import io
import os
import pathlib
import struct
import urllib.request
import zlib
from concurrent.futures import ThreadPoolExecutor

import numba
import numpy as np
import scipy.ndimage

NEVER, HIGHEST = 255, 70
REACHED = 128  # added to a cell once the sea has got there
SIZE = 512  # pixels of a tile
TILE = 32768  # blocks of a level 3 tile
BOX = range(-190, 153), range(-190, 129)  # tiles of the North America box
WORLD, ZOOM = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium", 7


# Pick -----------------------------------------------------------------------------------------------------------------

def picture(key):
    """One rough picture of the worldwide heights."""
    for attempt in range(5):
        try:
            data = urllib.request.urlopen(f"{WORLD}/{ZOOM}/{key[0]}/{key[1]}.png", timeout=30).read()
            break
        except OSError:
            if attempt == 4:
                raise
    from PIL import Image
    rgb = np.asarray(Image.open(io.BytesIO(data)).convert("RGB")).astype(np.float32)
    return key, rgb[..., 0] * 256 + rgb[..., 1] + rgb[..., 2] / 256 - 32768


def pick(out):
    """Rough heights are enough to tell high land and deep sea, which need no tile, from the rest."""
    import pyproj
    frame = "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84"
    to_lonlat = pyproj.Transformer.from_crs(frame, "+proj=longlat +ellps=WGS84", always_xy=True)
    grid, across = (np.arange(48) + 0.5) / 48, 256 << ZOOM

    def pixels(tx, tz):
        x, z = np.meshgrid((tx + grid) * TILE, (tz + grid) * TILE)
        lon, lat = to_lonlat.transform(x, -z)
        s = np.sin(np.radians(lat))
        col = (lon + 180) / 360 * across % across
        row = (0.5 - np.log((1 + s) / (1 - s)) / (4 * np.pi)) * across
        return col.astype(int).ravel(), np.clip(row, 0, across - 1).astype(int).ravel()

    places = {(tx, tz): pixels(tx, tz) for tz in BOX[1] for tx in BOX[0]}
    wanted = {key for col, row in places.values() for key in zip((col // 256).tolist(), (row // 256).tolist())}
    with ThreadPoolExecutor(48) as pool:
        pictures = dict(pool.map(picture, wanted))
    low, sea = [], []
    for tile, (col, row) in places.items():
        heights = np.array([pictures[c // 256, r // 256][r % 256, c % 256] for c, r in zip(col.tolist(), row.tolist())])
        if heights.max() < -3:
            sea.append(tile)
        elif heights.min() < 90:
            low.append(tile)
    # Deep, but few together, is a basin like the Salton Sea's or a pit in a bay, not ocean: those need a look too.
    grid = np.zeros((len(BOX[1]), len(BOX[0])), bool)
    for tx, tz in sea:
        grid[tz - BOX[1][0], tx - BOX[0][0]] = True
    parts, _ = scipy.ndimage.label(grid)
    wide = np.bincount(parts.ravel())[parts] >= 200
    low += [(tx, tz) for tx, tz in sea if not wide[tz - BOX[1][0], tx - BOX[0][0]]]
    sea = [(tx, tz) for tx, tz in sea if wide[tz - BOX[1][0], tx - BOX[0][0]]]
    np.savetxt(f"{out}/tiles.txt", [(3, *tile) for tile in low], fmt="%d")
    np.savetxt(f"{out}/sea.txt", sea, fmt="%d")
    print(f"{len(low)} tiles to make, {len(sea)} all sea")


# Flood ----------------------------------------------------------------------------------------------------------------

def lowest_cover(path):
    """The lowest whole-metre sea that covers each pixel of a tile: 0 for today's sea, 255 above 70 m."""
    data = path.read_bytes()
    flags, (scale, offset) = data[5], struct.unpack("<ff", data[16:24])
    raw = np.frombuffer(zlib.decompress(data[24:]), np.uint8)

    def raster(n):
        part = raw[512 + n * 2 * SIZE * SIZE:][:2 * SIZE * SIZE].astype(np.uint16)
        change = (part[:SIZE * SIZE] | part[SIZE * SIZE:] << 8).reshape(SIZE, SIZE)
        change[:, 0] = np.cumsum(change[:, 0], dtype=np.uint16)
        return np.cumsum(change, axis=1, dtype=np.uint16).astype(np.int16)

    surface, sea = raster(0) * scale + offset, np.zeros((SIZE, SIZE), bool)
    if flags & 1:
        water = raster(1)
        surface = np.where(water == -32768, surface, water * scale + offset)
        sea = water == round(-offset / scale)
    cover = np.where(surface < HIGHEST, np.clip(np.floor(surface) + 1, 1, HIGHEST), NEVER)
    return np.where(sea, 0, cover).astype(np.uint8)


@numba.njit(cache=True)
def flood(cells, slots):
    """`cells` is [slot, row, col]: what covers a cell, turned here into REACHED + the sea that gets there, in place because
    the map fills most of the memory. `slots` maps a tile to its slot: -1 = no tile, -2 = all sea."""
    buckets = [[np.int64(0)] for _ in range(HIGHEST + 1)]
    for b in buckets:
        b.pop()
    rows, cols = slots.shape

    def visit(tz, tx, row, col, level):
        """The sea has got to `level` next to this cell."""
        if row < 0: tz, row = tz - 1, SIZE - 1
        elif row == SIZE: tz, row = tz + 1, 0
        if col < 0: tx, col = tx - 1, SIZE - 1
        elif col == SIZE: tx, col = tx + 1, 0
        if tz < 0 or tx < 0 or tz >= rows or tx >= cols: return -1, 0
        slot = slots[tz, tx]
        if slot < 0 or cells[slot, row, col] >= REACHED: return -1, 0  # NEVER is in there too
        r = max(level, cells[slot, row, col])
        cells[slot, row, col] = REACHED + r
        return ((tz * cols + tx) * SIZE + row) * SIZE + col, r

    steps = ((0, 1), (1, 0), (0, -1), (-1, 0))
    for tz in range(rows):
        for tx in range(cols):
            slot = slots[tz, tx]
            # Only the open ocean is a start: water at 0 m inland, such as a canal in a desert basin, is not the sea.
            if slot == -2:
                for k in range(SIZE):
                    for row, col in ((-1, k), (SIZE, k), (k, -1), (k, SIZE)):
                        at, r = visit(tz, tx, row, col, 0)
                        if at >= 0: buckets[r].append(at)
    for level in range(HIGHEST + 1):
        while buckets[level]:
            at = buckets[level].pop()
            col, at = at % SIZE, at // SIZE
            row, at = at % SIZE, at // SIZE
            for dr, dc in steps:
                next_at, r = visit(at // cols, at % cols, row + dr, col + dc, level)
                if next_at >= 0: buckets[r].append(next_at)


def write_packs(reach, places, out):
    """Squares of 128 x 128 cells, 16 x 16 squares to a pack."""
    packs = collections.defaultdict(list)
    for slot, (tx, tz) in enumerate(places):
        for k in range(16):
            row, col = k // 4 * 128, k % 4 * 128
            square = reach[slot, row:row + 128, col:col + 128]
            cx, cz = tx * 4 + k % 4, tz * 4 + k // 4
            packs[cx // 16, cz // 16].append((cx, cz, gzip.compress(square.tobytes(), 6, mtime=0)))
    os.makedirs(f"{out}/rise/0", exist_ok=True)
    for (px, pz), squares in packs.items():
        head, body, start = b"", b"", 8 + 16 * len(squares)
        for cx, cz, data in sorted(squares):
            head += struct.pack("<iiII", cx, cz, start + len(body), len(data))
            body += data
        pathlib.Path(f"{out}/rise/0/{px}_{pz}.wpk").write_bytes(b"WPK1" + struct.pack("<I", len(squares)) + head + body)
    print(f"{len(packs)} packs")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=["pick", "flood"])
    parser.add_argument("--out", required=True)
    args = parser.parse_args()
    out = args.out
    if args.step == "pick":
        os.makedirs(out, exist_ok=True)
        return pick(out)
    files = sorted(pathlib.Path(f"{out}/tiles/3").glob("*.elt"))
    places = [tuple(map(int, f.stem.split("_"))) for f in files]
    west, north = BOX[0][0], BOX[1][0]
    slots = np.full((len(BOX[1]), len(BOX[0])), -1, np.int32)
    for tx, tz in np.loadtxt(f"{out}/sea.txt", int, ndmin=2):
        slots[tz - north, tx - west] = -2
    cover = np.empty((len(files), SIZE, SIZE), np.uint8)
    for slot, (tx, tz) in enumerate(places):
        slots[tz - north, tx - west] = slot
    with ThreadPoolExecutor(4) as pool:
        for slot, tile in enumerate(pool.map(lowest_cover, files)):
            cover[slot] = tile
    flood(cover, slots)
    for square in cover:
        got_there = (square >= REACHED) & (square != NEVER)
        square[:] = np.where(got_there, square - REACHED, NEVER)
    reach = cover
    for level in (1, 5, 12, 30, HIGHEST):
        cells = sum(np.count_nonzero((square > 0) & (square <= level)) for square in reach)
        print(f"a sea {level} m higher takes {cells * 64 * 64 / 1e6:,.0f} km2 of land")
    write_packs(reach, places, out)


if __name__ == "__main__":
    main()
