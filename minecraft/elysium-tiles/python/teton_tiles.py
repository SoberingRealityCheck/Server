#!/usr/bin/env python3
"""1 block = 1 metre elevation tiles for the Grand Teton experiment, from USGS 1 m lidar (10 m where lidar is missing).

    teton_tiles.py --out DIR [--west 509770 --north 4854411 --nx 44 --ny 39]

1 sample = 1 m, on a UTM 12N grid (EPSG:32612). The lidar is on the same grid, so tiles are copied, never
resampled: two tiles made at different times cannot disagree at their edge.

OUT/meta.json   {crs, e0, n0 (north-west corner of tile 0_0, metres), spacing_m, tile, nx, ny, scale, nodata, ...}
OUT/IX_IY.i16.gz   512 x 512 little-endian int16, metres above sea level (NAVD88) * 4, row 0 north, x east.
Water is whatever the lidar saw: a flat surface.
Needs numpy and rasterio. Source files are downloaded once into --cache.
"""
import argparse, gzip, json, math, os, urllib.error, urllib.request
from concurrent.futures import ThreadPoolExecutor
import numpy as np
import rasterio

SIZE = 512
# Default area: Mount Moran to south of the Cathedral Group, and east past the Snake River. Grand Teton is at
# E 515914, N 4843147.
WEST, NORTH, NX, NY = 509770, 4854411, 44, 39
BASE = "https://prd-tnm.s3.amazonaws.com/StagedProducts/Elevation/"
# Newest survey first; a later one only fills what the earlier ones leave empty.
LIDAR = ["1m/Projects/WY_GrandTetonNP_D22/TIFF/USGS_1M_12_{cell}_WY_GrandTetonNP_D22.tif",
         "1m/Projects/ID_2020TetonCounty_ContributedProcessing_D25/TIFF/USGS_1M_12_{cell}_ID_2020TetonCounty_ContributedProcessing_D25.tif"]

def fetch(rel, cache):
    """Download BASE + rel once. None if the server has no such file."""
    path = os.path.join(cache, os.path.basename(rel))
    if os.path.exists(path):
        return path
    os.makedirs(cache, exist_ok=True)
    try:
        urllib.request.urlretrieve(BASE + rel, path + ".part")
    except urllib.error.HTTPError as e:
        if e.code in (403, 404):
            return None
        raise
    os.replace(path + ".part", path)
    return path

def paste(mosaic, path, west, north):
    """Fill empty cells of a 1 m mosaic (top-left corner at west, north) from one lidar file."""
    with rasterio.open(path) as src:
        assert src.res == (1.0, 1.0), path
        col, row = round(src.bounds.left - west), round(north - src.bounds.top)
        h, w = mosaic.shape
        x0, y0 = max(col, 0), max(row, 0)
        x1, y1 = min(col + src.width, w), min(row + src.height, h)
        if x0 >= x1 or y0 >= y1:
            return
        data = src.read(1, window=((y0 - row, y1 - row), (x0 - col, x1 - col)))
        view = mosaic[y0:y1, x0:x1]
        empty = np.isnan(view) & (data > -1000)
        view[empty] = data[empty]

# Where there is no lidar: the 10 m elevation model, which is on a latitude/longitude grid.
TEN_M = "13/TIFF/current/n44w111/USGS_13_n44w111.tif"      # 43..44 N, 110..111 W

def utm_to_lonlat(e, n):
    """Inverse transverse Mercator, UTM zone 12 on GRS80 (the usual series, good to millimetres here)."""
    a, f, k0 = 6378137.0, 1 / 298.257222101, 0.9996
    e2 = f * (2 - f); ep2 = e2 / (1 - e2); e1 = (1 - math.sqrt(1 - e2)) / (1 + math.sqrt(1 - e2))
    mu = n / k0 / (a * (1 - e2 / 4 - 3 * e2**2 / 64 - 5 * e2**3 / 256))
    p1 = (mu + (3 * e1 / 2 - 27 * e1**3 / 32) * np.sin(2 * mu) + (21 * e1**2 / 16 - 55 * e1**4 / 32) * np.sin(4 * mu)
          + (151 * e1**3 / 96) * np.sin(6 * mu) + (1097 * e1**4 / 512) * np.sin(8 * mu))
    s, c, t = np.sin(p1), np.cos(p1), np.tan(p1)
    N = a / np.sqrt(1 - e2 * s * s); T = t * t; C = ep2 * c * c
    R = a * (1 - e2) / (1 - e2 * s * s) ** 1.5; D = (e - 500000) / (N * k0)
    lat = p1 - (N * t / R) * (D**2 / 2 - (5 + 3 * T + 10 * C - 4 * C**2 - 9 * ep2) * D**4 / 24
                              + (61 + 90 * T + 298 * C + 45 * T**2 - 252 * ep2 - 3 * C**2) * D**6 / 720)
    lon = (D - (1 + 2 * T + C) * D**3 / 6 + (5 - 2 * C + 28 * T - 3 * C**2 + 8 * ep2 + 24 * T**2) * D**5 / 120) / c
    return np.degrees(lon) - 111.0, np.degrees(lat)

def fill_from_10m(mosaic, west, north, cache):
    with rasterio.open(fetch(TEN_M, cache)) as src:
        grid = src.read(1)
        t = src.transform
    rows, cols = np.nonzero(np.isnan(mosaic))
    for k in range(0, rows.size, 4_000_000):          # in pieces, to bound memory
        r, c = rows[k:k + 4_000_000], cols[k:k + 4_000_000]
        lon, lat = utm_to_lonlat(west + c + 0.5, north - r - 0.5)
        x = (lon - t.c) / t.a - 0.5; y = (lat - t.f) / t.e - 0.5
        x0 = np.floor(x).astype(int); y0 = np.floor(y).astype(int); wx = x - x0; wy = y - y0
        v = (grid[y0, x0] * (1 - wx) * (1 - wy) + grid[y0, x0 + 1] * wx * (1 - wy)
             + grid[y0 + 1, x0] * (1 - wx) * wy + grid[y0 + 1, x0 + 1] * wx * wy)
        mosaic[r, c] = v

def encode(metres):
    return np.floor(metres * 4 + 0.5).astype("<i2")

def build(a):
    west, north = a.west, a.north
    w, h = a.nx * SIZE, a.ny * SIZE
    east, south = west + w, north - h
    # USGS 1 m files are 10 km squares named by west edge and north edge.
    cells = [f"x{x}y{y}" for x in range(west // 10000, (east - 1) // 10000 + 1)
             for y in range(south // 10000 + 1, -(-north // 10000) + 1)]
    mosaic = np.full((h, w), np.nan, np.float32)
    used = []
    for layer in LIDAR:
        with ThreadPoolExecutor(6) as ex:
            paths = list(ex.map(lambda c: fetch(layer.format(cell=c), a.cache), cells))
        for p in filter(None, paths):
            if np.isnan(mosaic).any():
                paste(mosaic, p, west, north); used.append(os.path.basename(p))
    no_lidar = float(np.isnan(mosaic).mean())
    if no_lidar:
        fill_from_10m(mosaic, west, north, a.cache); used.append(os.path.basename(TEN_M))
    assert not np.isnan(mosaic).any()
    os.makedirs(a.out, exist_ok=True)
    def write(t):
        ix, iy = t
        part = mosaic[iy * SIZE:(iy + 1) * SIZE, ix * SIZE:(ix + 1) * SIZE]
        with open(os.path.join(a.out, f"{ix}_{iy}.i16.gz"), "wb") as f:
            f.write(gzip.compress(encode(part).tobytes(), 6, mtime=0))
    with ThreadPoolExecutor(4) as ex:
        list(ex.map(write, [(ix, iy) for iy in range(a.ny) for ix in range(a.nx)]))
    meta = {"crs": "EPSG:32612", "e0": west, "n0": north, "spacing_m": 1, "tile": SIZE, "nx": a.nx, "ny": a.ny,
            "scale": 0.25, "nodata": -32768, "min_m": float(mosaic.min()), "max_m": float(mosaic.max()),
            "filled_from_10m": no_lidar, "sources": used}
    json.dump(meta, open(os.path.join(a.out, "meta.json"), "w"), indent=1)
    print(json.dumps(meta))

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--cache", default="dem-cache")
    ap.add_argument("--west", type=int, default=WEST)
    ap.add_argument("--north", type=int, default=NORTH)
    ap.add_argument("--nx", type=int, default=NX)
    ap.add_argument("--ny", type=int, default=NY)
    build(ap.parse_args())

if __name__ == "__main__":
    main()
