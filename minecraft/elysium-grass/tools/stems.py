#!/usr/bin/env python3
"""What stands where a two-block flower is out of bloom: a leafy bush or bare twigs for woody ones, a green stem with leaves
or a dry stalk with seed heads for soft ones. Two of each, an upper and a lower half.

usage: stems.py [SHEET.png]   (SHEET: all of them side by side, to look at)
"""
import math, pathlib, random, sys
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_grass/textures/block"
BARK = [(92, 76, 62), (110, 92, 74), (76, 62, 52)]
LEAF = [(62, 98, 44), (76, 116, 52), (92, 134, 62), (50, 80, 38)]
GREEN = [(84, 122, 54), (100, 140, 62), (70, 104, 46)]
STRAW = [(158, 132, 84), (178, 152, 100), (136, 110, 70)]
SEED = [(88, 62, 40), (106, 78, 50), (72, 50, 34)]
W, H = 16, 32
BUSHES = (0, 6)  # seeds whose limbs neither clump nor leave gaps


def draw(kind, seed):
    rng, im = random.Random(f"{kind}{seed}"), Image.new("RGBA", (W, H))
    def dot(x, y, colours):
        x, y = round(x), round(y)
        if 0 <= x < W and 0 <= y < H: im.putpixel((x, y), (*rng.choice(colours), 255))
    def limb(x, y, way, length, colours, split):
        """Grows upwards from a point and returns the points along it. {split}: chance a pixel to send out a side limb."""
        path = []
        for _ in range(round(length)):
            dot(x, y, colours); path.append((x, y))
            if split and len(path) > 3 and rng.random() < split:
                path += limb(x, y, way + rng.choice((-1, 1)) * rng.uniform(0.5, 1.0), length * rng.uniform(0.25, 0.45), colours, split / 2)
            way += rng.uniform(-0.12, 0.12) - 0.04 * way
            x, y = x + math.sin(way), y - math.cos(way)
        return path
    woody = kind in ("leafy", "twigs")
    if woody:
        rng = random.Random(f"bush{BUSHES[seed]}")  # the same bush with and without its leaves
        path = [p for k in range(rng.randint(4, 5)) for p in limb(7.5 + rng.uniform(-2, 2), H - 1, (k - 2) * 0.17 + rng.uniform(-0.06, 0.06), rng.uniform(21, 29), BARK, 0.12)]
        if kind == "leafy":
            for x, y in path:
                if y < H - 4 and rng.random() < 0.75:
                    for _ in range(rng.randint(2, 4)): dot(x + rng.uniform(-1.6, 1.6), y + rng.uniform(-1.4, 1.4), LEAF)
        return im
    rng = random.Random(f"stem{seed}")
    colours = GREEN if kind == "stem" else STRAW
    for k in range(rng.randint(3, 4)):
        path = limb(8 + rng.uniform(-3, 3), H - 1, rng.uniform(-0.2, 0.2), rng.uniform(19, 27), colours, 0)
        for x, y in path[3:]:
            if rng.random() < (0.30 if kind == "stem" else 0.12):
                side, long = rng.choice((-1, 1)), rng.randint(2, 4)
                for i in range(1, long + 1): dot(x + side * i, y - (i * 0.6 if kind == "stem" else -i * 0.5), colours)
        x, y = path[-1]
        for dx, dy in ((0, 0), (0, -1), (-1, 0), (1, 0), (0, 1)): dot(x + dx, y + dy, SEED if kind == "stalk" else LEAF)
    return im


if __name__ == "__main__":
    kinds = ("leafy", "twigs", "stem", "stalk")
    sheet = Image.new("RGB", (len(kinds) * 2 * 132, 260), (130, 165, 215))
    for k, kind in enumerate(kinds):
        for seed in (0, 1):
            im = draw(kind, seed)
            im.crop((0, 0, W, W)).save(OUT / f"tall_{kind}_{seed}_top.png")
            im.crop((0, W, W, H)).save(OUT / f"tall_{kind}_{seed}_bottom.png")
            big = im.resize((128, 256), Image.NEAREST)
            sheet.paste(big, ((k * 2 + seed) * 132, 2), big)
    if len(sys.argv) > 1: sheet.save(sys.argv[1])
