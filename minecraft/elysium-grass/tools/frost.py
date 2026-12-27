#!/usr/bin/env python3
"""Snowy textures for plants whose colour is painted into the texture, so that no tint can whiten them.

usage: frost.py   (after a change to those textures)

Snow lies on every twig with air above it, one or two pixels deep, and the rest pales towards the top. A plant listed here
also needs its line in Drift.FROSTED.
"""
import pathlib, random
from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parent / "src/main/resources/assets/elysium_grass/textures/block"
PLANTS = {f"sagebrush_{i}": HERE.parents[1] / f"elysium-flora/src/main/resources/assets/elysium_flora/textures/block/sagebrush_{i}.png" for i in (0, 1)}
SNOW = [(250, 252, 255), (240, 245, 252), (226, 234, 246)]


def frost(plant, seed):
    out, rng = plant.copy(), random.Random(seed)
    solid = lambda x, y: 0 <= y and plant.getpixel((x, y))[3] > 0
    for x in range(plant.width):
        depth = 0
        for y in range(plant.height):
            if not solid(x, y): depth = 0; continue
            depth = rng.choice((1, 1, 2)) if not solid(x, y - 1) and rng.random() < 0.9 else depth - 1
            r, g, b, a = plant.getpixel((x, y))
            if depth > 0: out.putpixel((x, y), (*rng.choice(SNOW), a)); continue
            by = 0.38 * (1 - y / plant.height)
            out.putpixel((x, y), tuple(round(c + (s - c) * by) for c, s in zip((r, g, b), SNOW[1])) + (a,))
    return out


if __name__ == "__main__":
    for name, path in PLANTS.items():
        frost(Image.open(path).convert("RGBA"), name).save(OUT / f"frost_{name}.png")
