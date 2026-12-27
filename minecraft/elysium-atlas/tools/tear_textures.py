"""Draws the tear of a gate, asleep and open: python3 tools/tear_textures.py

Dried blood to bruise purple, like the stain in the sky over a gate (gate_stain.glsl in Illuminate), with a little of
Estus's gold once it is open. The models flip each block at random, so contrast fades towards the edges, where any two meet.
"""
from pathlib import Path

import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/textures/block"
SIZE, FRAMES = 16, 24


def waves(rng, count, low, high):
    """Smooth noise over a tile and a loop of frames, about -1 to 1."""
    y, x = np.mgrid[0:SIZE, 0:SIZE] / SIZE
    out = np.zeros((FRAMES, SIZE, SIZE))
    for _ in range(count):
        a, k, turns, start = rng.uniform(0, 2 * np.pi), rng.uniform(low, high), rng.choice([-2, -1, 1, 2]), rng.uniform(0, 2 * np.pi)
        t = np.arange(FRAMES)[:, None, None] / FRAMES
        out += np.cos(2 * np.pi * (k * (x * np.cos(a) + y * np.sin(a)) + turns * t) + start)
    return out / np.sqrt(count) / 1.4


def draw(name, dark, bright, purple, alpha, sparks, seed):
    rng = np.random.default_rng(seed)
    edge = np.minimum(np.arange(SIZE), np.arange(SIZE)[::-1]) / 5
    fade = 0.25 + 0.75 * np.clip(np.minimum(edge[:, None], edge[None, :]), 0, 1)
    vein = np.exp(-(waves(rng, 7, 0.6, 1.8) * 3) ** 2)
    light = np.clip(0.34 + fade * (0.16 * waves(rng, 6, 0.4, 1.2) + 0.2 * (vein - 0.35)) + 0.05 * rng.standard_normal((1, SIZE, SIZE)), 0, 1)
    light = light ** 1.6 + 0.3 * fade * vein ** 3
    hue = np.clip(0.4 + 0.35 * fade * waves(rng, 5, 0.4, 1.0), 0, 1)[..., None]
    top = np.array(bright) * (1 - hue) + np.array(purple) * hue
    rgb = np.array(dark) + (top - np.array(dark)) * light[..., None]
    for _ in range(sparks):
        at, x, y = rng.integers(FRAMES), *rng.integers(2, SIZE - 2, 2)
        for n, much in enumerate((0.35, 0.9, 1, 0.6, 0.25)):
            f = (at + n) % FRAMES
            rgb[f, y, x] += (np.array((255, 196, 84)) - rgb[f, y, x]) * much
    rgba = np.dstack([rgb.reshape(-1, SIZE, 3), np.full((FRAMES * SIZE, SIZE), alpha)])
    Image.fromarray(np.clip(rgba, 0, 255).astype(np.uint8), "RGBA").save(OUT / f"{name}.png")


draw("tear", (14, 1, 7), (190, 16, 30), (110, 12, 100), 240, 5, 3)
draw("tear_asleep", (18, 3, 12), (74, 8, 22), (54, 8, 50), 222, 0, 4)
