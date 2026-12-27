#!/usr/bin/env python3
"""The bonfire's looks: vanilla's campfire flame and embers in the gold of Estus, the flame taller, and the ember sprite.

usage: gold_flame.py minecraft-26.2-client.jar
"""
import io, json, pathlib, sys, zipfile
from PIL import Image

ASSETS = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/textures"
# Colour by brightness: deep amber at the edge of the flame, Estus gold, then nearly white at its heart. No red.
RAMP = [(0.0, (108, 82, 0)), (0.35, (182, 142, 0)), (0.6, (238, 198, 0)), (0.8, (255, 224, 36)), (1.0, (255, 244, 150))]
# The flame stands this many times as tall as vanilla's, so that a bonfire is known from far off whatever the light.
TALL = 1.45


def gold(t):
    for (a, low), (b, high) in zip(RAMP, RAMP[1:]):
        if t <= b:
            u = (t - a) / (b - a)
            return tuple(round(p + (q - p) * u) for p, q in zip(low, high))
    return RAMP[-1][1]


def recolour(picture, only_fire):
    """only_fire: leave the dull browns and greys of the logs alone and turn just what glows."""
    out = picture.convert("RGBA")
    pixels = out.load()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = pixels[x, y]
            if not a or only_fire and not (r > 140 and r - b > 70):
                continue
            light = (0.3 * r + 0.55 * g + 0.15 * b) / 255
            pixels[x, y] = (*gold(min(1.0, max(0.0, (light - 0.25) / 0.65))), a)
    return out


with zipfile.ZipFile(sys.argv[1]) as jar:
    for name, only_fire in (("campfire_fire", False), ("campfire_log_lit", True)):
        source = f"assets/minecraft/textures/block/{name}.png"
        recolour(Image.open(io.BytesIO(jar.read(source))), only_fire).save(ASSETS / f"block/kindled_{name}.png")
        (ASSETS / f"block/kindled_{name}.png.mcmeta").write_bytes(jar.read(source + ".mcmeta"))
    # Vanilla's campfire with the two sheets of flame drawn taller.
    model = json.loads(jar.read("assets/minecraft/models/block/template_campfire.json"))
    for part in model["elements"]:
        if any(face["texture"] == "#fire" for face in part["faces"].values()):
            part["to"][1] = round(part["from"][1] + (part["to"][1] - part["from"][1]) * TALL, 1)
    model["textures"] = {"particle": "minecraft:block/campfire_log", "log": "minecraft:block/campfire_log",
                         "fire": "elysium_atlas:block/kindled_campfire_fire", "lit_log": "elysium_atlas:block/kindled_campfire_log_lit"}
    (ASSETS.parent / "models/block/kindled_campfire.json").write_text(json.dumps(model, indent=1) + "\n")

# A small soft diamond; the particle colours it.
ember = Image.new("RGBA", (8, 8))
for y in range(8):
    for x in range(8):
        d = abs(x - 3.5) + abs(y - 3.5)
        if d <= 4:
            ember.putpixel((x, y), (255, 255, 255, 255 if d <= 2 else 140))
ember.save(ASSETS / "particle/ember.png")
