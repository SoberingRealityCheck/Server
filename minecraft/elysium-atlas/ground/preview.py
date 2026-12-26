"""Draws the ground rules of one ecoregion on real elevation, without the game.

    python3 ground/preview.py ECOREGION LAT LON OUT.jpg [SEED]

Elevation comes from the public Terrarium tiles (zoom 13, about 15 m a pixel in the lower 48), so slopes come out
gentler than on the 1 m tiles the game uses. There is no water in it, so `wet` and `playa` never show. Tree cover is
the ecoregion's own times the rule. Needs numpy, Pillow, PyYAML and a JDK with Gson on CLASSPATH.
"""
import io
import math
import os
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

import numpy as np
import yaml
from PIL import Image

HERE = Path(__file__).resolve().parent
ZOOM = 13
TILES = 3
URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{}/{}/{}.png"
# soil, wet, open, playa, alpine, scree, rock, snow
COLOURS = np.array([(140, 132, 84), (90, 140, 80), (190, 178, 104), (226, 214, 186), (150, 142, 116),
                    (158, 150, 142), (196, 192, 186), (250, 252, 255)], float)
FOREST = np.array((44, 70, 44), float)


def elevation(lat, lon):
    n = 2 ** ZOOM
    tx = int((lon + 180) / 360 * n)
    ty = int((1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n)
    out = np.zeros((TILES * 256, TILES * 256), np.float32)
    for j in range(TILES):
        for i in range(TILES):
            url = URL.format(ZOOM, tx + i - TILES // 2, ty + j - TILES // 2)
            with urllib.request.urlopen(url, timeout=60) as r:
                p = np.asarray(Image.open(io.BytesIO(r.read())).convert("RGB")).astype(np.float32)
            out[j * 256:(j + 1) * 256, i * 256:(i + 1) * 256] = p[..., 0] * 256 + p[..., 1] + p[..., 2] / 256 - 32768
    return out, 40075016.7 / n / 256 * math.cos(math.radians(lat))


def tree_cover(eco):
    for f in (HERE.parent / "variants/db/ecoregions").glob("*.yaml"):
        regions = yaml.safe_load(f.read_text())
        regions = regions.get("ecoregions", regions)
        region = regions.get(int(eco)) or regions.get(eco)
        if region:
            return region["tree_cover"]
    raise SystemExit(f"no ecoregion {eco} in variants/db/ecoregions")


def main():
    eco, lat, lon, out = sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), sys.argv[4]
    seed = sys.argv[5] if len(sys.argv) > 5 else "33"
    ground, cell = elevation(lat, lon)
    south, east = np.gradient(ground, cell)
    slope = np.degrees(np.arctan(np.hypot(south, east)))
    facing = np.degrees(np.arctan2(-east, south)) % 360  # downhill, clockwise from north
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        with open(t / "in", "wb") as f:
            np.array([ground.shape[1], ground.shape[0]], ">i4").tofile(f)
            np.array([cell, lat], ">f8").tofile(f)
            np.stack([ground, slope, facing], -1).astype(">f4").tofile(f)
        source = HERE.parent / "src/main/java/dev/elysium/atlas/GroundRules.java"
        subprocess.run(["javac", "-d", t, source, HERE / "tools/GroundPreview.java"], check=True)
        path = f"{t}{os.pathsep}{os.environ['CLASSPATH']}"
        subprocess.run(["java", "-cp", path, "GroundPreview", HERE / f"{eco}.json", seed, t / "in", t / "out"], check=True)
        cells = np.fromfile(t / "out", np.uint8).reshape(*ground.shape, 3)
    kind = cells[..., 0]
    names = ["soil", "wet", "open", "playa", "alpine", "scree", "rock", "snow"]
    shares = np.bincount(kind.ravel(), minlength=8) / kind.size
    print(eco, f"{ground.min():.0f}..{ground.max():.0f} m,", ", ".join(f"{n} {s:.0%}" for n, s in zip(names, shares) if s > 0.005))
    trees = np.minimum(1, cells[..., 1:2] / 100 * tree_cover(eco)) * 0.9
    colour = COLOURS[kind] * (1 - trees) + FOREST * trees
    shade = np.clip(0.75 + 0.6 * (east + south) / np.sqrt(1 + east ** 2 + south ** 2), 0.35, 1.25)
    Image.fromarray(np.clip(colour * shade[..., None], 0, 255).astype(np.uint8)).save(out, quality=88)


if __name__ == "__main__":
    main()
