#!/usr/bin/env python3
"""Writes {ix}_{iy}.water.gz beside elevation tiles from USGS NHD outlines.

usage: lakes.py NHD_DIR TILE_DIR [TILE_DIR ...]
NHD_DIR holds one folder per watershed, each with Shape/NHDWaterbody*.shp and NHDArea*.shp
(https://prd-tnm.s3.amazonaws.com/StagedProducts/Hydrography/NHD/HU8/Shape/). Needs pyshp, pyproj, numpy, pillow.

The mask only says where water is; its level is the elevation tile itself, because USGS elevation is
flattened over water. A lake pixel counts only if its height is close to the lake's median, so an
outline that strays up the bank (or was mapped at a higher stage) does not put water on a hillside.
"""
import gzip, json, pathlib, sys
import numpy as np
import shapefile
from PIL import Image, ImageDraw
from pyproj import Transformer

LAKE_TYPES, RIVER_TYPES = {390, 436}, {460}  # lake/pond, reservoir; stream/river
TO_UTM = Transformer.from_crs(4269, 32612, always_xy=True)


def read(nhd):
    """(kind, name, [(ring as Nx2 UTM array, is_hole)]) for every lake and river polygon, once each."""
    seen, out = set(), []
    for layer, kind, types in (("NHDWaterbody", "lake", LAKE_TYPES), ("NHDArea", "river", RIVER_TYPES)):
        for path in sorted(pathlib.Path(nhd).glob(f"*/Shape/{layer}*.shp")):
            for item in shapefile.Reader(str(path)).iterShapeRecords():
                record = {k.lower(): v for k, v in item.record.as_dict().items()}
                ident = record["permanent_"]
                if record["ftype"] not in types or ident in seen:
                    continue
                seen.add(ident)
                rings = []
                starts = list(item.shape.parts) + [len(item.shape.points)]
                for a, b in zip(starts, starts[1:]):
                    lonlat = np.array(item.shape.points[a:b])[:, :2]
                    x, y = (lonlat - lonlat[0]).T
                    hole = np.dot(x[:-1], y[1:]) - np.dot(x[1:], y[:-1]) > 0  # outer rings run clockwise
                    rings.append((np.column_stack(TO_UTM.transform(lonlat[:, 0], lonlat[:, 1])), bool(hole)))
                out.append((kind, record.get("gnis_name") or "", rings))
    return out


def rasterize(tiles_dir, shapes):
    tiles_dir = pathlib.Path(tiles_dir)
    meta = json.loads((tiles_dir / "meta.json").read_text())
    s, n = meta["spacing_m"], meta["tile"]
    pixels = lambda v, count: v if v >= n else v * n  # nx/ny may count tiles
    width, height = pixels(meta["nx"], 1), pixels(meta["ny"], 1)
    cols, rows = (width + n - 1) // n, (height + n - 1) // n

    elevation = np.full((rows * n, cols * n), np.nan, np.float32)
    for iy in range(rows):
        for ix in range(cols):
            path = tiles_dir / f"{ix}_{iy}.i16.gz"
            if path.exists():
                raw = np.frombuffer(gzip.decompress(path.read_bytes()), "<i2").reshape(n, n)
                block = np.where(raw == meta["nodata"], np.nan, raw * meta["scale"])
                elevation[iy * n:(iy + 1) * n, ix * n:(ix + 1) * n] = block

    mask = np.zeros(elevation.shape, bool)
    tolerance = 1.5 if s <= 2 else 3.0
    found = []
    for kind, name, rings in shapes:
        px = [(np.column_stack(((r[:, 0] - meta["e0"]) / s, (meta["n0"] - r[:, 1]) / s)) - 0.5, hole)
              for r, hole in rings]
        all_points = np.vstack([r for r, _ in px])
        x0, y0 = np.maximum(np.floor(all_points.min(0)).astype(int), 0)
        x1, y1 = np.minimum(np.ceil(all_points.max(0)).astype(int) + 1, [width, height])
        if x0 >= x1 or y0 >= y1:
            continue
        canvas = Image.new("1", (int(x1 - x0), int(y1 - y0)), 0)
        draw = ImageDraw.Draw(canvas)
        for ring, hole in sorted(px, key=lambda ring: ring[1]):  # holes last
            draw.polygon([(float(x - x0), float(y - y0)) for x, y in ring], fill=0 if hole else 1)
        inside = np.array(canvas, bool)
        heights = elevation[y0:y1, x0:x1]
        inside &= ~np.isnan(heights)
        if not inside.any():
            continue
        if kind == "lake":
            level = float(np.median(heights[inside]))
            inside &= np.abs(heights - level) <= tolerance
            if name:
                found.append((int(inside.sum()) * s * s / 1e6, name, level))
        mask[y0:y1, x0:x1] |= inside

    written = 0
    for iy in range(rows):
        for ix in range(cols):
            block = mask[iy * n:(iy + 1) * n, ix * n:(ix + 1) * n]
            if block.any():
                (tiles_dir / f"{ix}_{iy}.water.gz").write_bytes(gzip.compress(block.astype(np.uint8).tobytes(), mtime=0))
                written += 1
    print(f"{tiles_dir}: {mask.sum() * s * s / 1e6:.1f} km2 of water in {written} tiles")
    for area, name, level in sorted(found, reverse=True)[:14]:
        print(f"  {name:28s} {level:7.1f} m  {area:7.2f} km2")


if __name__ == "__main__":
    shapes = read(sys.argv[1])
    for folder in sys.argv[2:]:
        rasterize(folder, shapes)
