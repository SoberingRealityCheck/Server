#!/usr/bin/env python3
"""Recolours the three Estus items into Estus gold: a resource pack that lies over Matcha's.

usage: estus_items.py MATCHA_RESOURCES.zip CLIENT.jar

Raw Estus (blaze powder) and Stabilized Estus (blaze rod) are Matcha's drawings; Estus Ash (glowstone dust) is vanilla's.
"""
import io, json, pathlib, sys, zipfile
from PIL import Image

PACK = pathlib.Path(__file__).resolve().parents[2] / "client-overrides/global_packs/required_resources/elysium-estus"
# dark to light: estus.glsl's deep amber, gold and core
RAMP = [(0.0, (46, 26, 0)), (0.35, (158, 108, 0)), (0.6, (236, 184, 0)), (0.8, (255, 224, 44)), (1.0, (255, 252, 214))]

def colour(level):
    for (a, low), (b, high) in zip(RAMP, RAMP[1:]):
        if level <= b:
            return tuple(round(x + (y - x) * (level - a) / (b - a)) for x, y in zip(low, high))
    return RAMP[-1][1]

def recolour(image):
    out = image.convert("RGBA")
    out.putdata([(*colour((0.3 * r + 0.59 * g + 0.11 * b) / 255), a) for r, g, b, a in out.getdata()])
    return out

matcha, client = zipfile.ZipFile(sys.argv[1]), zipfile.ZipFile(sys.argv[2])
target = PACK / "assets/minecraft/textures/item"
target.mkdir(parents=True, exist_ok=True)
for name, source in (("blaze_powder", matcha), ("glowstone_dust", client), ("blaze_rod", matcha)):
    recolour(Image.open(io.BytesIO(source.read(f"assets/minecraft/textures/item/{name}.png")))).save(target / f"{name}.png")
formats = json.loads(matcha.read("pack.mcmeta"))["pack"]
formats["description"] = "Estus in its own gold"
(PACK / "pack.mcmeta").write_text(json.dumps({"pack": formats}, indent=1) + "\n")

# The way-home bone's models; minecraft/tools/item_sprites.py paints it.
ASSETS = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_atlas"
for name in ("charred_bone", "burnt_bone"):
    (ASSETS / f"items/{name}.json").write_text(json.dumps({"model": {"type": "minecraft:model", "model": f"elysium_atlas:item/{name}"}}) + "\n")
    (ASSETS / f"models/item/{name}.json").write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": f"elysium_atlas:item/{name}"}}) + "\n")
