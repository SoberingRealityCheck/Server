#!/usr/bin/env python3
"""The bonfire's looks: vanilla's campfire with its flame taller, and the ember sprite.

usage: gold_flame.py minecraft-26.2-client.jar
"""
import io, json, pathlib, sys, zipfile
from PIL import Image

ASSETS = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/textures"
# The flame stands this many times as tall as vanilla's. Its colours are vanilla's own: Illuminate mixes the Estus glow
# into the flames, and the logs stay wood.
TALL = 1.45


with zipfile.ZipFile(sys.argv[1]) as jar:
    # Vanilla's campfire with the two sheets of flame drawn taller.
    model = json.loads(jar.read("assets/minecraft/models/block/template_campfire.json"))
    for part in model["elements"]:
        if any(face["texture"] == "#fire" for face in part["faces"].values()):
            part["to"][1] = round(part["from"][1] + (part["to"][1] - part["from"][1]) * TALL, 1)
    model["textures"] = {"particle": "minecraft:block/campfire_log", "log": "minecraft:block/campfire_log",
                         "fire": "minecraft:block/campfire_fire", "lit_log": "minecraft:block/campfire_log_lit"}
    (ASSETS.parent / "models/block/kindled_campfire.json").write_text(json.dumps(model, indent=1) + "\n")

# A small soft diamond; the particle colours it.
ember = Image.new("RGBA", (8, 8))
for y in range(8):
    for x in range(8):
        d = abs(x - 3.5) + abs(y - 3.5)
        if d <= 4:
            ember.putpixel((x, y), (255, 255, 255, 255 if d <= 2 else 140))
ember.save(ASSETS / "particle/ember.png")
