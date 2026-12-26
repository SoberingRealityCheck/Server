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

# The way-home bone, from vanilla's: charred black with gold still in the cracks, and the same burnt out.
ASSETS = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_atlas"
bone = Image.open(io.BytesIO(client.read("assets/minecraft/textures/item/bone.png"))).convert("RGBA")
for name, embers in (("charred_bone", True), ("burnt_bone", False)):
    out = bone.copy()
    for x in range(out.width):
        for y in range(out.height):
            r, g, b, a = out.getpixel((x, y))
            level = (0.3 * r + 0.59 * g + 0.11 * b) / 255
            glow = embers and a and level > 0.45 and (x * 7 + y * 13) % 5 == 0
            out.putpixel((x, y), (*(colour(0.85) if glow else (round(66 * level), round(58 * level), round(54 * level))), a))
    out.save(ASSETS / f"textures/item/{name}.png")
    (ASSETS / f"items/{name}.json").write_text(json.dumps({"model": {"type": "minecraft:model", "model": f"elysium_atlas:item/{name}"}}) + "\n")
    (ASSETS / f"models/item/{name}.json").write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": f"elysium_atlas:item/{name}"}}) + "\n")
