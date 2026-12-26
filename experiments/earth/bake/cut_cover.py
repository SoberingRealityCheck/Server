#!/usr/bin/env python3
"""Real land cover for the 1:1 world, from ESA WorldCover 2021 (10 m, CC BY 4.0, (c) ESA WorldCover project).

usage: cut_cover.py OUT x0 z0 x1 z1 [--levels 2,3,4]     block coordinates of the area (WorldFrame)

Writes {level}/{tx}_{tz}.elc beside the elevation tiles, on the same grid (minecraft/elysium-tiles/FORMAT.md), for levels
2 to 4 (16, 64 and 256 m a pixel): "ELC1", u8 level, u8 0, u16 0, i32 tx, i32 tz, then a zlib stream of two 512 x 512
rasters of u8: tree cover (0..255 = none..all), then the commonest other class (WorldCover's code: 20 shrubs, 30 grass,
40 crops, 50 built, 60 bare, 70 snow and ice, 80 water, 90 marsh, 95 mangrove, 100 moss; 0 unknown).
"""
import argparse, math, pathlib, struct, zlib
from concurrent.futures import ThreadPoolExecutor
import numpy as np
import rasterio
from rasterio.windows import Window
from pyproj import Transformer

FRAME = "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84"
URL = "/vsicurl/https://esa-worldcover.s3.eu-central-1.amazonaws.com/v200/2021/map/ESA_WorldCover_10m_2021_v200_{}{:02d}{}{:03d}_Map.tif"
OTHER = np.array([20, 30, 40, 50, 60, 70, 80, 90, 95, 100], "u1")
SIZE, SUB = 512, 2          # SUB x SUB samples a pixel, read from an overview about as fine


def sheet(lat0, lon0):
    return URL.format("N" if lat0 >= 0 else "S", abs(lat0), "E" if lon0 >= 0 else "W", abs(lon0))


def classes(lon, lat, metres):
    """WorldCover's class at points, 0 where it has no map (open sea)."""
    out = np.zeros(lon.shape, "u1")
    a, b = np.floor(lat / 3).astype(int) * 3, np.floor(lon / 3).astype(int) * 3
    for la, lo in sorted(set(zip(a.ravel().tolist(), b.ravel().tolist()))):
        here = (a == la) & (b == lo)
        step = 1
        while step * 2 * 10 <= metres and step < 64:
            step *= 2
        try:
            with rasterio.open(sheet(la, lo)) as src:
                col = (lon[here] - src.bounds.left) / src.res[0]
                row = (src.bounds.top - lat[here]) / src.res[1]
                c0, r0 = int(col.min()) // step * step, int(row.min()) // step * step
                w = min(src.width - c0, int(col.max()) - c0 + step + 1)
                h = min(src.height - r0, int(row.max()) - r0 + step + 1)
                data = src.read(1, window=Window(c0, r0, w, h), out_shape=(math.ceil(h / step), math.ceil(w / step)))
        except rasterio.errors.RasterioIOError:
            continue
        i = np.clip(((col - c0) * data.shape[1] / w).astype(int), 0, data.shape[1] - 1)
        j = np.clip(((row - r0) * data.shape[0] / h).astype(int), 0, data.shape[0] - 1)
        out[here] = data[j, i]
    return out


def cut(out, level, tx, tz):
    spacing = 4 ** level
    at = (np.arange(SIZE * SUB) + 0.5) / SUB
    x, z = np.meshgrid((tx * SIZE + at) * spacing, (tz * SIZE + at) * spacing)
    lon, lat = Transformer.from_crs(FRAME, "EPSG:4326", always_xy=True).transform(x, -z)
    kind = classes(lon, lat, spacing / SUB).reshape(SIZE, SUB, SIZE, SUB).transpose(0, 2, 1, 3).reshape(SIZE, SIZE, -1)
    trees = np.round((kind == 10).mean(2) * 255).astype("u1")
    counts = (kind[..., None] == OTHER).sum(2)
    other = np.where(counts.max(2) > 0, OTHER[counts.argmax(2)], 0).astype("u1")
    file = out / str(level) / f"{tx}_{tz}.elc"
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_bytes(struct.pack("<4sBBHii", b"ELC1", level, 0, 0, tx, tz) + zlib.compress(trees.tobytes() + other.tobytes(), 7))
    return file.stat().st_size


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("out", type=pathlib.Path)
    ap.add_argument("box", type=int, nargs=4)
    ap.add_argument("--levels", default="2,3,4")
    a = ap.parse_args()
    x0, z0, x1, z1 = a.box
    jobs = []
    for level in map(int, a.levels.split(",")):
        s = SIZE * 4 ** level
        jobs += [(level, x, z) for x in range(x0 // s, x1 // s + 1) for z in range(z0 // s, z1 // s + 1)]
    with ThreadPoolExecutor(6) as pool:
        sizes = list(pool.map(lambda j: cut(a.out, *j), jobs))
    print(f"{len(sizes)} tiles, {sum(sizes) / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
