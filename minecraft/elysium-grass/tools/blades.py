#!/usr/bin/env python3
"""Draw the grey grass textures. The game colours them by region (see GrassModel).

blades_0, 1: green strands. blades_2, 3: dry stalks with seed heads.
blades_4 to 7: the same with twice the strands, for fewer cards where grass is thick. The clear part of a card costs
the graphics chip as much as the drawn part, and here less of it is clear.
stems: solid, one blade a column, for the nearest grass (green left, dry right).
hanging: turf that hangs over an edge. thatch: matted grass seen from above.
Each one's solid pixels average 214, which GrassModel.GROUND relies on.
"""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_grass/textures/block"
N = 32


def save(name, v, a):
    for _ in range(4):  # clipping pulls the average down, so settle it
        v = np.clip(v / v[a].mean() * 214, 0, 255)
    v[~a] = 214  # colour under the clear pixels, for clean smaller copies of the texture
    px = np.dstack([v, v, v, a * 255]).round().astype(np.uint8)
    OUT.mkdir(parents=True, exist_ok=True)
    Image.fromarray(px, "RGBA").save(OUT / f"{name}.png")
    print(name, "mean", round(float(v[a].mean()), 1), "cover", round(float(a.mean()), 2))


# strands, height range (share of the picture), how far tips lean, share with a seed head
KINDS = [(30, (0.40, 0.95), 0.24, 0.0), (24, (0.50, 1.0), 0.34, 0.0), (15, (0.62, 1.0), 0.20, 0.8), (19, (0.45, 1.0), 0.32, 0.45)]
B = 64  # blades are drawn finer, so a strand near the camera is thin
for n, (count, tall, lean, seeds) in enumerate(KINDS + [(2 * k[0], *k[1:]) for k in KINDS]):
    rng = np.random.default_rng(140 + n)
    v = np.zeros((B, B)); a = np.zeros((B, B), bool)
    for x0 in rng.permutation(np.linspace(3, B - 4, count) + rng.uniform(-1.5, 1.5, count)):
        h = int(rng.uniform(*tall) * B); bend = rng.normal(0, lean / 2) * B; shade = rng.uniform(0.50, 1.12)
        curve = rng.uniform(1.4, 2.6); seeded = rng.random() < seeds
        for y in range(h):
            t = y / h
            x = int(round(x0 + bend * t ** curve))
            if not 0 <= x < B - 1:
                break
            # two pixels wide for the lower part, one at the tip
            wide = 2 if t < 0.55 or (seeded and t > 0.80 and (y // 2 + int(x0)) % 2) else 1
            v[B - 1 - y, x:x + wide] = shade * (0.85 + 0.2 * t); a[B - 1 - y, x:x + wide] = True
    save(f"blades_{n}", v, a)

# four pixels a stem, so smaller copies of the texture don't mix them
rng = np.random.default_rng(45)
up = 0.85 + 0.2 * np.linspace(1, 0, N)[:, None]
save("stems", np.repeat(rng.uniform(0.50, 1.12, N // 4), 4)[None, :] * up, np.ones((N, N), bool))

# turf at the bottom of the picture (the block's edge), blade tips of uneven length above it
rng = np.random.default_rng(50)
v = np.zeros((N, N)); a = np.zeros((N, N), bool)
for x in range(N):
    length = int(rng.integers(18, 33)); shade = rng.uniform(0.72, 1.12)
    for y in range(length):
        v[N - 1 - y, x] = shade * rng.uniform(0.92, 1.06); a[N - 1 - y, x] = True
save("hanging", v, a)

# short strokes in all directions, wrapping at the edges
rng = np.random.default_rng(60)
v = np.full((N, N), 0.8)
for _ in range(150):
    x, y, d, shade = rng.uniform(0, N), rng.uniform(0, N), rng.uniform(0, np.pi), rng.uniform(0.62, 1.12)
    for s in range(int(rng.integers(3, 8))):
        v[int(y + s * np.sin(d)) % N, int(x + s * np.cos(d)) % N] = shade
save("thatch", v, np.ones((N, N), bool))
