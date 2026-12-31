#!/usr/bin/env python3
"""Draws the rope, the worn carbon glider and the cursor dot. usage: gen_art.py RELIABLE_GLIDERS_JAR

The inventory icons are in ../../tools/item_sprites.py."""
import io
import json
import random
import sys
import zipfile
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_gear"
ITEMS = ASSETS / "textures/item"
rng = random.Random(7)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (255,)


def weave(x, y, base=(52, 56, 62)):
    """A 2x2 twill: the diagonal checker that reads as carbon cloth at 16 pixels."""
    k = 1.35 if ((x + y) // 2) % 2 == 0 else 0.85
    return shade(base, k * rng.uniform(0.92, 1.08))


def save(img, name):
    ITEMS.mkdir(parents=True, exist_ok=True)
    img.save(ITEMS / f"{name}.png")


rope = Image.new("RGBA", (64, 32), (0, 0, 0, 255))
for y in range(32):
    for x in range(64):
        rope.putpixel((x, y), shade((74, 70, 62), 1.2 if (x // 2) % 2 else 0.85))
(ASSETS / "textures/entity").mkdir(parents=True, exist_ok=True)
rope.save(ASSETS / "textures/entity/rope.png")

# the glider: their models and shapes, our cloth and frame
jar = zipfile.ZipFile(sys.argv[1])
for part in ("glider_fabric", "glider_frame"):
    img = Image.open(io.BytesIO(jar.read(f"assets/reliable_gliders/textures/item/{part}.png"))).convert("RGBA")
    out = img.copy()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = img.getpixel((x, y))
            if not a:
                continue
            light = (r + g + b) / 3 / 200
            if part.endswith("frame"):
                c = weave(x, y, (46, 50, 56))
            else:                                   # grey-green ripstop with a few patches; dye still tints it
                grid = 0.8 if x % 4 == 0 or y % 4 == 0 else 1.0
                c = shade((150, 162, 160), light * grid)
                if rng.random() < 0.04:
                    c = shade((90, 196, 200), light)
            out.putpixel((x, y), c[:3] + (a,))
    save(out, f"carbon_{part}")

for name in ("glider_gui", "glider_3d"):
    text = jar.read(f"assets/reliable_gliders/models/item/{name}.json").decode()
    text = text.replace("reliable_gliders:item/glider_", "elysium_gear:item/carbon_glider_")
    path = ASSETS / f"models/item/carbon_{name}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)

# the grappling hook's cursor dot; the game inverts whatever is behind it, like its own crosshair
dot = ASSETS / "textures/gui/sprites/hud/aim_dot.png"
dot.parent.mkdir(parents=True, exist_ok=True)
Image.new("RGBA", (3, 3), (255, 255, 255, 255)).save(dot)
