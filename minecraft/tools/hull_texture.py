#!/usr/bin/env python3
"""Write the grey hull-plate end stone textures into local-mods/elysium-hull. Needs Pillow.

    python3 tools/hull_texture.py

Four 16x16 variants, picked per block by a weighted blockstate. The seam sits on the top and
left edge of every plate, so models are never rotated.
"""
import json
import random
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / "local-mods" / "elysium-hull" / "assets" / "minecraft"
BASE, SEAM, LIT, DARK = 132, 92, 152, 112
TINT = (-1, 0, 3)                                            # a slightly cool grey


def plate(kind: str) -> Image.Image:
    rng = random.Random(kind)
    g = [[BASE + rng.choice((-4, -2, 0, 0, 2, 4)) for _ in range(16)] for _ in range(16)]
    for i in range(16):
        g[0][i] = g[i][0] = SEAM + rng.choice((-3, 0, 3))
    for i in range(1, 16):
        g[1][i] = g[i][1] = LIT                              # edge catching the light
        g[15][i] = g[i][15] = DARK
    if kind == "riveted":
        for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
            g[y][x], g[y + 1][x + 1], g[y][x + 1], g[y + 1][x] = LIT + 14, SEAM, BASE, BASE
    elif kind == "stained":                                  # rain streaks running down from the seam
        for x in (4, 5, 9, 12):
            for y in range(2, rng.randint(7, 14)):
                g[y][x] -= 14 - y // 2
    elif kind == "cracked":
        x = 10
        for y in range(2, 15):
            x = min(13, max(3, x + rng.choice((-1, -1, 0, 1))))
            g[y][x], g[y][x + 1] = SEAM - 10, LIT - 4
    img = Image.new("RGB", (16, 16))
    img.putdata([tuple(v + t for t in TINT) for row in g for v in row])
    return img


VARIANTS = {"plain": ("end_stone", 6), "riveted": ("end_stone_riveted", 2),
            "stained": ("end_stone_stained", 2), "cracked": ("end_stone_cracked", 1)}


def dump(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def main() -> None:
    (ASSETS / "textures" / "block").mkdir(parents=True, exist_ok=True)
    for kind, (name, _) in VARIANTS.items():
        plate(kind).save(ASSETS / "textures" / "block" / f"{name}.png")
        if name != "end_stone":                              # vanilla already has the end_stone model
            dump(ASSETS / "models" / "block" / f"{name}.json",
                 {"parent": "minecraft:block/cube_all", "textures": {"all": f"minecraft:block/{name}"}})
    dump(ASSETS / "blockstates" / "end_stone.json",
         {"variants": {"": [{"model": f"minecraft:block/{n}", "weight": w} for n, w in VARIANTS.values()]}})


if __name__ == "__main__":
    main()
