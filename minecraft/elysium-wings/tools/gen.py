#!/usr/bin/env python3
"""Writes the wings' recipe, tags, names, item model, worn texture and sound. Edit here and re-run. Needs Pillow, numpy and ffmpeg.

The inventory icon is drawn by ../../tools/item_sprites.py with our others.
"""
import json
import subprocess
from pathlib import Path

import numpy as np
from PIL import Image

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
WINGS = "elysium_wings:hover_elytra"


def write(path, data):
    p = RES / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(data, indent=2) + "\n")


# two pairs of wings are two elytra
write("data/elysium_wings/recipe/hover_elytra.json", {
    "type": "minecraft:crafting_shaped", "category": "equipment",
    "key": {"E": "minecraft:elytra", "M": "elysium_gear:thinking_machine", "C": "elysium_gear:carbon_fiber"},
    "pattern": ["CCC", "EME", "C C"],
    "result": {"id": WINGS},
})
write("data/elysium_wings/advancement/recipes/hover_elytra.json", {
    "parent": "minecraft:recipes/root",
    "criteria": {
        "has": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "minecraft:elytra"}]}},
        "known": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": WINGS}},
    },
    "requirements": [["has", "known"]],
    "rewards": {"recipes": [WINGS]},
})
write("data/elysium_cloaks/tags/item/back.json", {"replace": False, "values": [WINGS]})
write("assets/elysium_wings/lang/en_us.json", {
    "item.elysium_wings.hover_elytra": "Dragonfly Elytra",
    "item.elysium_wings.hover_elytra.lore1": "Double-tap jump to hover. Jump to rise,",
    "item.elysium_wings.hover_elytra.lore2": "sneak to sink, sprint for speed.",
    "item.elysium_wings.hover_elytra.lore3": "Double-tap again to fold into a glide.",
    "subtitles.elysium_wings.hum": "Wings hum",
})
write("assets/elysium_wings/items/hover_elytra.json", {"model": {"type": "minecraft:model", "model": "elysium_wings:item/hover_elytra"}})
write("assets/elysium_wings/models/item/hover_elytra.json",
      {"parent": "minecraft:item/generated", "textures": {"layer0": "elysium_wings:item/hover_elytra"}})
write("assets/elysium_wings/sounds.json", {"hum": {"subtitle": "subtitles.elysium_wings.hum", "sounds": [
    {"name": "elysium_wings:hum", "attenuation_distance": 24}]}})

# The worn sheet, a dot a pixel. Wings lie with the spar on top and the root on the left; the shades are the game's own elytra's.
SHADES = {"a": "3a444f", "b": "46515d", "c": "586675", "d": "677889", "e": "77889a", "f": "8a9aaa"}
FRONT = """
bbbbccccccddddddeeee
bacccbddddbeeeebfffe
aabbbbcccccccddddeee
.acccbddddbeeeebffff
..aacbddddbeeeebfff.
...aabcdddbeeeebff..
.....aabcccddddde...
........aabbccc.....
"""
HIND = """
bbbbccccccddddeee
bacccbdddbeeebffe
aabbbcccccdddddee
aacccbdddbeeebff.
.aaccbdddbeeebf..
...aabccdbdddd...
.....aabbbccc....
"""
CARBON = ["131418", "272a30", "3d424b", "5b616c"]
CYAN = {"1": "2f8fa0", "2": "7fe3ea", "3": "d9fbff"}


def rgba(code):
    return tuple(bytes.fromhex(code)) + (255,)


def paint(img, text, at, colours):
    rows = text.split()
    assert len({len(r) for r in rows}) == 1, [len(r) for r in rows]
    for y, row in enumerate(rows):
        for x, dot in enumerate(row):
            if dot != ".":
                img.putpixel((at[0] + x, at[1] + y), rgba(colours[dot]))


skin, lit = (Image.new("RGBA", (64, 32)) for _ in range(2))
paint(skin, FRONT, (0, 0), SHADES)
paint(skin, HIND, (0, 9), SHADES)
for (x0, y0, x1, y1) in ((0, 20, 40, 22), (0, 23, 40, 32), (44, 0, 56, 9)):       # spars, arms, the mount: a twill
    for y in range(y0, y1):
        for x in range(x0, x1):
            skin.putpixel((x, y), rgba(CARBON[1 + ((x + y) % 4 == 0) + ((x + y) % 8 == 0)]))
paint(skin, "0330\n3..3\n3..3\n0330\n0110\n0110\n0000", (52, 2), dict(zip("0123", CARBON)))
for img in (skin, lit):
    paint(img, ".22.\n2..2\n2..2\n.22.", (52, 2), CYAN)          # the thinking machine's ring
    paint(img, "12", (15, 1), CYAN)                                # the spot every dragonfly has near its wingtips
    paint(img, "12", (12, 10), CYAN)
tex = RES / "assets/elysium_wings/textures/entity"
tex.mkdir(parents=True, exist_ok=True)
skin.save(tex / "hover_elytra.png")
lit.save(tex / "hover_elytra_lit.png")

# The sound: a soft beat of air over a low hum, four seconds that loop without a seam. Every part repeats a whole number of
# times in the loop; each beat differs a little in strength and length.
SR, SEC, BEATS = 44100, 4, 44
rng = np.random.default_rng(4)
n = SR * SEC
t = np.arange(n) / SR
spectrum = np.fft.rfft(rng.standard_normal(n))
f = np.fft.rfftfreq(n, 1 / SR)
air = np.fft.irfft(spectrum * np.exp(-((np.log2(np.maximum(f, 1) / 420)) ** 2) / 1.1), n)
air /= np.abs(air).max()
beat = np.zeros(n)
for i in range(BEATS):
    at, wide = (i + 0.5 + rng.uniform(-0.08, 0.08)) / BEATS * SEC, rng.uniform(0.016, 0.024)
    gap = (t - at + SEC / 2) % SEC - SEC / 2
    beat += rng.uniform(0.7, 1) * np.exp(-((gap / wide) ** 2))
hum = sum(a * np.sin(2 * np.pi * round(hz * SEC) / SEC * t + p) for hz, a, p in ((66, 1, 0), (132.5, 0.45, 1), (199, 0.16, 2), (265.25, 0.07, 3)))
x = air * (0.25 + beat) * 0.9 + hum * 0.16 * (0.6 + 0.4 * beat)
x *= 0.7 / np.abs(x).max()
out = RES / "assets/elysium_wings/sounds/hum.ogg"
out.parent.mkdir(parents=True, exist_ok=True)
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "4", str(out)],
               input=x.astype("<f4").tobytes(), check=True)
