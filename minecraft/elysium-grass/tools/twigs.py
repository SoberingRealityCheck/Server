#!/usr/bin/env python3
"""Draw the grey twig textures for leafless crowns (see Twigs). Each is one fan of branches, from the middle of the bottom edge up."""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_grass/textures/block"
N = 32


def branch(v, a, rng, x, y, way, length, wide):
    """One twig from (x, y), heading `way` radians off straight up, which bends, narrows and forks."""
    step = 0
    fork = rng.uniform(0.25, 0.5) * length
    while step < length:
        for w in range(wide):
            px, py = int(round(x)) + w, int(round(N - 1 - y))
            if 0 <= px < N and 0 <= py < N:
                v[py, px] = rng.uniform(0.75, 1.0) * (0.8 + 0.3 * y / N)
                a[py, px] = True
        x += np.sin(way)
        y += np.cos(way)
        way += rng.normal(0, 0.10) - 0.02 * way
        step += 1
        if step > fork and length - step > 3:
            side = rng.choice([-1, 1])
            branch(v, a, rng, x, y, way + side * rng.uniform(0.45, 0.95), (length - step) * rng.uniform(0.6, 0.95), 1)
            fork = step + rng.uniform(0.24, 0.42) * length
        if step > 0.22 * length:
            wide = 1


for n in range(4):
    rng = np.random.default_rng(320 + n)
    v = np.zeros((N, N)); a = np.zeros((N, N), bool)
    for start, lean in ((0.5, 0.0), (0.42, -0.55), (0.58, 0.55)):
        branch(v, a, rng, start * N, 0, lean + rng.normal(0, 0.15), rng.uniform(0.85, 1.05) * N, 2 if lean == 0 else 1)
    v = np.clip(v / v[a].mean() * 214, 0, 255)
    v[~a] = 214  # colour under the clear pixels, for clean smaller copies of the texture
    Image.fromarray(np.dstack([v, v, v, a * 255]).round().astype(np.uint8), "RGBA").save(OUT / f"twigs_{n}.png")
    print(f"twigs_{n}", "cover", round(float(a.mean()), 2))
