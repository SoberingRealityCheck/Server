#!/usr/bin/env python3
"""Draws the item textures and the carbon glider's look. usage: gen_art.py RELIABLE_GLIDERS_JAR"""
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


def outline(img, color=(20, 20, 24, 255)):
    src = img.copy()
    for y in range(16):
        for x in range(16):
            if src.getpixel((x, y))[3]:
                continue
            near = ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1))
            if any(0 <= a < 16 and 0 <= b < 16 and src.getpixel((a, b))[3] for a, b in near):
                img.putpixel((x, y), color)
    return img


def paint(rows, colors):
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == "w":
                img.putpixel((x, y), weave(x, y))
            elif ch in colors:
                img.putpixel((x, y), shade(colors[ch], rng.uniform(0.93, 1.07)))
    return outline(img)


COLORS = {"g": (88, 92, 98), "l": (172, 176, 180), "d": (40, 42, 48), "c": (80, 220, 225),
          "o": (170, 105, 55), "b": (110, 82, 56), "y": (214, 174, 72)}

save(paint([
    "................", "................", "..........ww....", ".........wwww...", "........wwwwww..",
    ".......wwwwww...", "......wwwwww....", ".....wwwwww.....", "....wwwwww......", "...wwwwww.......",
    "..lwwwww........", "..llwww.........", "...llw..........", "....l...........", "................",
    "................"], COLORS), "carbon_fiber")
save(paint([
    "................", "....o.o.o.o.....", "...dddddddddd...", "..odggggggggdo..", "...dgddddddgd...",
    "..odgdccccdgdo..", "...dgdclccdgd...", "..odgdccccdgdo..", "...dgdccccdgd...", "..odgddddddgdo..",
    "...dggggggggd...", "..odddddddddddo.", "....o.o.o.o.....", "................", "................",
    "................"], COLORS), "thinking_machine")
save(paint([
    "................", "...bbbbbbbbbb...", "..bllllllllllb..", "..blddlllllllb..", "..bllllwwllllb..",
    "..blllwwwwlllb..", "..bllwwwwwwllb..", "..blwwlwwlwwlb..", "..bllllwwllllb..", "..bllllwwllllb..",
    "..bllllllllllb..", "..bllllllldddb..", "..bllllllllllb..", "...bbbbbbbbbb...", "................",
    "................"], COLORS), "glider_upgrade_template")
save(paint([
    "................", ".........llll.L.", "........l...LL..", ".......l....LL..", "...........gL.l.",
    "..........gg..l.", ".........gg...l.", "........ww...l..", ".......ww.......", "....bbww........",
    "...byybb........", "...bybb.........", "..bbb.b.........", "..bbb...........", ".bbb............",
    "................"], {**COLORS, "L": (214, 218, 222)}), "grappling_hook")

# the pet drone's icon lives with the drone, in elysium-sentry: two rotors, a hull and one lens
drone = paint([
    "................", "................", ".llllll.llllll..", "...g.......g....", "...g.......g....",
    "...ggLLLLLgg....", "....LllllllL....", "....lldddlll....", "....ldccldll....", "....ldcddlgl....",
    ".....ldddlg.....", "......gggg......", ".....g....g.....", "....g......g....", "................",
    "................"], {**COLORS, "L": (206, 204, 192), "l": (170, 170, 162)})
drone.save(ASSETS.parents[5] / "elysium-sentry/src/main/resources/assets/elysium_sentry/textures/item/pet_drone.png")

rope = Image.new("RGBA", (64, 32), (0, 0, 0, 255))
for y in range(32):
    for x in range(64):
        rope.putpixel((x, y), shade((74, 70, 62), 1.2 if (x // 2) % 2 else 0.85))
(ASSETS / "textures/entity").mkdir(parents=True, exist_ok=True)
rope.save(ASSETS / "textures/entity/rope.png")

# the glider: their models and shapes, our cloth and frame
jar = zipfile.ZipFile(sys.argv[1])
for part in ("glider_fabric", "glider_frame", "glider_icon_fabric", "glider_icon_frame"):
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
