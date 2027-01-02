#!/usr/bin/env python3
"""Draw the grey grass textures. The game colours them by region (see GrassModel).

blades_0, 1: green strands. blades_2, 3: dry stalks with seed heads. They fill a whole square, two thirds of it clear.
tuft_0 to 3: the same kinds, drawn inside a wedge that GrassModel cuts out of the square, so less clear picture is drawn.
loose_0, 1: a single blade, for strong wind to carry off.
stems: solid, one blade a column, for the nearest grass (green left, dry right).
thatch: matted grass seen from above.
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
for n, (count, tall, lean, seeds) in enumerate(KINDS):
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

# The wedge: full height at the left edge, SHORT of it at the right, FOOT of the width at the ground. GrassModel has the same two numbers.
SHORT, FOOT = 0.62, 0.80
# strands, share of the wedge's height they reach, how far tips lean, share with a seed head
WEDGES = [(25, (0.50, 1.0), 0.10, 0.0), (22, (0.55, 1.0), 0.14, 0.0), (15, (0.66, 1.0), 0.08, 0.8), (18, (0.50, 1.0), 0.12, 0.45)]
for n, (count, tall, lean, seeds) in enumerate(WEDGES):
    rng = np.random.default_rng(240 + n)
    v = np.zeros((B, B)); a = np.zeros((B, B), bool)
    roof = lambda x: (1 - (1 - SHORT) * x / (B - 1)) * B - 1.5
    # Neighbours differ in brightness and height, so the strands stay apart when many tufts overlap.
    shades = 0.50 + 0.62 * ((np.arange(count) * 0.618 + rng.random()) % 1)
    reach = tall[0] + (tall[1] - tall[0]) * ((np.arange(count) * 0.755 + rng.random()) % 1)
    reach[1:count // 5] = np.maximum(reach[1:count // 5], rng.uniform(0.9, 1.0, count // 5 - 1))  # tufts keep their full height
    for i in rng.permutation(count):
        at = (i + rng.uniform(0.2, 0.8)) / count - 0.5
        x0 = (0.5 + at * FOOT) * (B - 3) + 1; bend = (at * (1 - FOOT) + rng.normal(0, lean / 2)) * B
        curve = rng.uniform(1.4, 2.6); seeded = rng.random() < seeds
        h = int(reach[i] * roof(np.clip(x0 + bend, 0, B - 1)))
        for y in range(h):
            t = y / h
            side = (1 - FOOT) / 2 * (B - y)  # clear at either side of the foot
            x = int(round(x0 + bend * t ** curve))
            if y > roof(x + 1) or not np.ceil(side) <= x <= np.floor(B - 2 - side):
                if y: break
                x = int(np.clip(x, np.ceil(side), np.floor(B - 2 - side)))
            wide = 2 if t < 0.55 or (seeded and t > 0.80 and (y // 2 + i) % 2) else 1
            v[B - 1 - y, x:x + wide] = shades[i] * (0.85 + 0.2 * t); a[B - 1 - y, x:x + wide] = True
    save(f"tuft_{n}", v, a)

# single blades for the wind to carry off
for n, bow in enumerate((2.2, -1.4)):
    v = np.zeros((16, 16)); a = np.zeros((16, 16), bool)
    for y in range(2, 14):
        t = (y - 2) / 11
        x = int(round(7.5 + bow * np.sin(np.pi * t) + (t - 0.5) * 3 * (1 - n)))
        wide = 2 if 0.2 < t < 0.7 else 1
        v[y, x:x + wide] = 0.8 + 0.25 * t; a[y, x:x + wide] = True
    save(f"loose_{n}", v, a)

# four pixels a stem, so smaller copies of the texture don't mix them
rng = np.random.default_rng(45)
up = 0.85 + 0.2 * np.linspace(1, 0, N)[:, None]
save("stems", np.repeat(rng.uniform(0.50, 1.12, N // 4), 4)[None, :] * up, np.ones((N, N), bool))

# short strokes in all directions, wrapping at the edges
rng = np.random.default_rng(60)
v = np.full((N, N), 0.8)
for _ in range(150):
    x, y, d, shade = rng.uniform(0, N), rng.uniform(0, N), rng.uniform(0, np.pi), rng.uniform(0.62, 1.12)
    for s in range(int(rng.integers(3, 8))):
        v[int(y + s * np.sin(d)) % N, int(x + s * np.cos(d)) % N] = shade
save("thatch", v, np.ones((N, N), bool))
