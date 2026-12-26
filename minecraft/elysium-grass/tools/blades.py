#!/usr/bin/env python3
"""Draw the grey grass textures: three of blades and one that hangs over edges (16x16, tinted in game by the region's grass colour).

The average grey of the solid pixels is forced to 214, which GrassModel.GROUND relies on.
"""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_grass/textures/block"
# blades, height range, bend range, how often a blade carries a seed head
KINDS = [(9, (7, 15), (-2.0, 2.0), 0.0), (6, (9, 16), (-2.5, 2.5), 0.8), (7, (6, 15), (-5.0, 5.0), 0.1)]


def save(name, v, a):
    v = np.clip(v / v[a].mean() * 214, 0, 255)
    v[~a] = 214  # colour under the clear pixels, for clean smaller copies of the texture
    px = np.dstack([v, v, v, a * 255]).round().astype(np.uint8)
    OUT.mkdir(parents=True, exist_ok=True)
    Image.fromarray(px, "RGBA").save(OUT / f"{name}.png")
    print(name, "mean", round(float(v[a].mean()), 1), "cover", round(float(a.mean()), 2))


for n, (count, tall, bend, seeds) in enumerate(KINDS):
    rng = np.random.default_rng(40 + n)
    v = np.zeros((16, 16)); a = np.zeros((16, 16), bool)
    roots = np.linspace(1, 14, count) + rng.uniform(-0.8, 0.8, count)
    if n == 2:  # a bunch: roots close together, tips spread
        roots = 7.5 + (roots - 7.5) * 0.45
    for x0 in rng.permutation(roots):
        h = int(rng.integers(*tall)); b = rng.uniform(*bend); shade = rng.uniform(0.84, 1.08)
        for y in range(h):
            x = int(round(x0 + b * (y / 15) ** 1.7))
            if 0 <= x < 16:
                v[15 - y, x] = shade * (0.94 + 0.08 * y / h); a[15 - y, x] = True
        if rng.random() < seeds:
            for y in range(h - 3, h):
                x = int(round(x0 + b * (y / 15) ** 1.7)) + int(rng.integers(0, 2))
                if 0 <= x < 16:
                    v[15 - y, x] = 1.12; a[15 - y, x] = True
    save(f"blades_{n}", v, a)

# hanging: turf at the bottom of the picture (the block's edge), blade tips of uneven length above it
rng = np.random.default_rng(50)
v = np.zeros((16, 16)); a = np.zeros((16, 16), bool)
for x in range(16):
    length = int(rng.integers(9, 17)); shade = rng.uniform(0.90, 1.08)
    for y in range(length):
        v[15 - y, x] = shade * rng.uniform(0.92, 1.06); a[15 - y, x] = True
save("hanging", v, a)
