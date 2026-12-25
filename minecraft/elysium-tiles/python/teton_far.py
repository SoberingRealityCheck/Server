#!/usr/bin/env python3
"""Coarse far-view elevation around the Grand Teton experiment: 16 m tiles averaged from USGS 1/3 arc-second (10 m).

    teton_far.py --out DIR [--cache DIR]

Same file format as teton_tiles.py, with spacing_m 16: 16 x 16 tiles of 512 samples, 131 km square, centred on
Grand Teton. The corner is a whole number of 512 m from the near grid's, so one far sample covers exactly 16 x 16
near samples and one far tile exactly 16 x 16 near tiles. Heights are rounded to whole metres (the scale is still
0.25) so that the set compresses to a manageable size.
Needs numpy and rasterio. Source files are downloaded once into --cache.
"""
import argparse, gzip, json, os
from concurrent.futures import ThreadPoolExecutor
import numpy as np
import rasterio
from rasterio.transform import from_origin
from rasterio.warp import Resampling, reproject

from teton_tiles import NORTH, SIZE, WEST, encode, fetch, utm_to_lonlat

SPACING, N = 16, 16                                   # metres per sample, tiles per side
E0 = WEST - 116 * 512                                 # 450378
N0 = NORTH + 106 * 512                                # 4908683
SOURCE = "13/TIFF/current/{c}/USGS_13_{c}.tif"        # named by north and west edge, whole degrees

def build(a):
    side = N * SIZE
    # Which one-degree file each sample belongs to. Files overlap their neighbours by about 60 m, so the 16 m
    # footprint of a sample lies wholly inside the file that holds its centre.
    e = E0 + (np.arange(side) + 0.5) * SPACING
    north_edge = np.empty((side, side), np.int8)
    west_edge = np.empty((side, side), np.int16)
    for row in range(side):
        lon, lat = utm_to_lonlat(e, np.full(side, N0 - (row + 0.5) * SPACING))
        north_edge[row] = np.floor(lat) + 1
        west_edge[row] = -np.floor(lon)
    cells = sorted({(int(n), int(w)) for n, w in
                    np.unique(np.stack([north_edge.ravel(), west_edge.ravel()], 1), axis=0)})
    mosaic = np.full((side, side), np.nan, np.float32)
    used = []
    for n, w in cells:
        name = f"n{n:02d}w{w:03d}"
        path = fetch(SOURCE.format(c=name), a.cache)
        assert path, f"no source file for {name}"
        part = np.full((side, side), np.nan, np.float32)
        with rasterio.open(path) as src:
            reproject(rasterio.band(src, 1), part, dst_transform=from_origin(E0, N0, SPACING, SPACING),
                      dst_crs="EPSG:32612", dst_nodata=np.nan, resampling=Resampling.average,
                      num_threads=os.cpu_count(), warp_mem_limit=1024)
        mine = (north_edge == n) & (west_edge == w)
        mosaic[mine] = part[mine]
        used.append(os.path.basename(path))
        print(name, int(mine.sum()), flush=True)
    assert not np.isnan(mosaic).any() and mosaic.min() > 0, "holes in the source"
    mosaic = np.floor(mosaic + 0.5)
    os.makedirs(a.out, exist_ok=True)
    def write(t):
        ix, iy = t
        part = mosaic[iy * SIZE:(iy + 1) * SIZE, ix * SIZE:(ix + 1) * SIZE]
        with open(os.path.join(a.out, f"{ix}_{iy}.i16.gz"), "wb") as f:
            f.write(gzip.compress(encode(part).tobytes(), 9, mtime=0))
    with ThreadPoolExecutor(4) as ex:
        list(ex.map(write, [(ix, iy) for iy in range(N) for ix in range(N)]))
    meta = {"crs": "EPSG:32612", "e0": E0, "n0": N0, "spacing_m": SPACING, "tile": SIZE, "nx": N, "ny": N,
            "scale": 0.25, "nodata": -32768, "min_m": float(mosaic.min()), "max_m": float(mosaic.max()),
            "sources": used}
    json.dump(meta, open(os.path.join(a.out, "meta.json"), "w"), indent=1)
    print(json.dumps(meta))

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--cache", default="dem-cache")
    build(ap.parse_args())

if __name__ == "__main__":
    main()
