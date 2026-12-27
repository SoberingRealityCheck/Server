#!/usr/bin/env python3
"""Draws the sleeping bag and writes its models, recipes and other data. usage: gen_bag.py"""
import json
import math
import random
from pathlib import Path

from PIL import Image

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
BAG = "elysium_camp:sleeping_bag"
rng = random.Random(11)


def write(path, value):
    p = RES / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(value, indent=2) + "\n")


def draw(path, pixel):
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            c = pixel(x, y)
            if c:
                img.putpixel((x, y), tuple(max(0, min(255, round(v))) for v in c) + (255,))
    p = RES / "assets/elysium_camp/textures" / path
    p.parent.mkdir(parents=True, exist_ok=True)
    img.save(p)


# ---- textures: the leather is grey, and takes the dye; the dry grass and straps keep their own colours
def grey(v):
    v = v * rng.uniform(0.96, 1.04)
    return v, v, v


def quilt(x, y):
    """Padded leather, sewn across every four pixels, worn paler in patches."""
    v = (240, 232, 218, 186)[y % 4]
    if y % 4 == 3 and x % 4 == 1 + (y // 4) % 2 * 2:
        v = 212                                             # a stitch
    worn = 1 + 0.05 * math.sin(x * 0.9 + y * 0.35) * math.cos(y * 0.7 - x * 0.2)
    return grey(v * worn * (0.92 if x in (1, 14) else 1))


STRAW = ((214, 184, 104), (196, 162, 84), (170, 136, 66), (226, 202, 130), (150, 122, 62))


def straw(x, y):
    """Dry grass lying mostly one way, each blade a few pixels long."""
    c = STRAW[(y * 7 + (x + y * 5) // rng.choice((4, 5)) * 3) % 5]
    v = 0.86 if y % 5 == 4 else 1
    return tuple(k * v * rng.uniform(0.95, 1.05) for k in c)


def pillow(x, y):
    v = 1.08 if y < 5 else 0.95 if y < 11 else 0.8
    return tuple(c * v * rng.uniform(0.96, 1.04) for c in ((92, 62, 40) if x in (3, 12) else (164, 124, 84)))


draw("block/sleeping_bag_quilt.png", quilt)
draw("block/sleeping_bag_straw.png", straw)
draw("block/sleeping_bag_pillow.png", pillow)


# The item: the bag rolled up on its side, two straps round it and the grass lining showing in the coil at its end.
def rolled(x, y):
    """(what, brightness) of the roll at a pixel: 'leather', 'strap', 'straw', 'edge' or None."""
    cx, cy = 11.0, 8.0
    r = math.hypot((x - cx) / 0.62, y - cy)
    if r <= 5.6:                                            # the near end, a coil
        if r > 4.6:
            return "leather", 0.72
        return ("leather", 0.6) if 1.7 < r <= 2.9 else ("straw", 1.08 if y < cy else 0.88)
    if 1 <= x < cx and abs(y - cy) <= 5.4 and not (x == 1 and abs(y - cy) > 4):
        light = 1.0 - 0.42 * ((y - cy + 5) / 10) - (0.12 if y == 3 else 0)
        return ("strap" if x in (3, 7) else "leather"), light
    return None


def outlined(x, y):
    """The dark line one pixel inside the shape's edge, on its lower side."""
    return rolled(x, y) and (y == 15 or not rolled(x, y + 1))


draw("item/sleeping_bag.png", lambda x, y: (lambda p: p and p[0] == "leather" and grey(250 * p[1] * (0.62 if outlined(x, y) else 1)))(rolled(x, y)))
draw("item/sleeping_bag_overlay.png", lambda x, y: (lambda p: p and p[0] != "leather" and tuple(
    v * p[1] * (0.62 if outlined(x, y) else 1) for v in ((196, 176, 120) if p[0] == "strap" and y == 7 else (84, 56, 36) if p[0] == "strap" else STRAW[(x * 3 + y) % 4])))(rolled(x, y)))


# ---- models, head to the north
def box(frm, to, texture, tint, skip=(), top=None):
    """A box with each face cut from the texture at the face's own size, so nothing is stretched."""
    (x0, y0, z0), (x1, y1, z1) = frm, to
    w, h, d = x1 - x0, y1 - y0, z1 - z0
    clip = lambda a, n: [max(0, min(16 - n, a)), max(0, min(16 - n, a)) + n]
    w, d = min(w, 16), min(d, 16)
    (xa, xb), (za, zb) = clip(x0, w), clip(z0, d)
    uv = {"up": [xa, za, xb, zb], "down": [xa, za, xb, zb],
          "north": [xa, 0, xb, h], "south": [xa, 0, xb, h], "west": [za, 0, zb, h], "east": [za, 0, zb, h]}
    faces = {}
    for face, area in uv.items():
        if face in skip:
            continue
        t, tinted = (top if face == "up" and top else (texture, tint))
        faces[face] = {"uv": area, "texture": f"#{t}", **({"tintindex": 0} if tinted else {})}
    return {"from": list(frm), "to": list(to), "faces": faces}


def model(name, *elements):
    write(f"assets/elysium_camp/models/block/{name}.json", {
        "parent": "minecraft:block/block",
        "textures": {"particle": "elysium_camp:block/sleeping_bag_quilt", "quilt": "elysium_camp:block/sleeping_bag_quilt",
                     "straw": "elysium_camp:block/sleeping_bag_straw", "pillow": "elysium_camp:block/sleeping_bag_pillow"},
        "elements": list(elements)})


LINING = ("straw", False)
bed = [box((1, 0, 1), (15, 1, 16), "quilt", True, ("south",), LINING), box((3, 1, 2), (13, 3, 7), "pillow", False, ("down",))]
# Empty: flat, the upper side turned back at the neck.
model("sleeping_bag_head", *bed,
      box((1, 1, 9), (15, 3, 16), "quilt", True, ("down", "south")),
      box((0.75, 1.25, 8.75), (15.25, 3.5, 12), "straw", False, ("down",)))
model("sleeping_bag_foot",
      box((1, 0, 0), (15, 3, 15), "quilt", True, ("north",)),
      box((2, 0, 15), (14, 2, 16), "quilt", True, ("north",)))
# Slept in: drawn up over a body lying in it (which is 5 pixels up, and nearly 15 wide at the arms).
model("sleeping_bag_head_occupied", *bed,
      box((0, 0, 10.5), (16, 7.75, 16), "quilt", True, ("south",)),
      box((-0.25, 0.5, 10), (16.25, 8.25, 12.5), "straw", False, ("down",)))
model("sleeping_bag_foot_occupied",
      box((0, 0, 0), (16, 7.75, 16), "quilt", True, ("north", "south")),
      box((0, 0, 16), (16, 7.25, 17), "quilt", True, ("north",)))
turn = {"north": 0, "east": 90, "south": 180, "west": 270}
write("assets/elysium_camp/blockstates/sleeping_bag.json", {"variants": {
    f"facing={f},occupied={str(o).lower()},part={p}": {"model": f"elysium_camp:block/sleeping_bag_{p}" + ("_occupied" if o else ""), **({"y": y} if y else {})}
    for f, y in turn.items() for o in (False, True) for p in ("foot", "head")}})
write("assets/elysium_camp/models/item/sleeping_bag.json", {"parent": "minecraft:item/generated", "textures": {
    "layer0": "elysium_camp:item/sleeping_bag", "layer1": "elysium_camp:item/sleeping_bag_overlay"}})
write("assets/elysium_camp/items/sleeping_bag.json", {"model": {"type": "minecraft:model", "model": "elysium_camp:item/sleeping_bag",
      "tints": [{"type": "minecraft:dye", "default": -6265536}]}})
write("assets/elysium_camp/lang/en_us.json", {"block.elysium_camp.sleeping_bag": "Sleeping Bag",
      "block.elysium_camp.sleeping_bag.no_sleep": "Sleep won't come here"})

# ---- recipes: a leather shell over a bed of dry grass; any mix of dyes colours it, and a cauldron washes it out
write("data/elysium_camp/tags/item/bedding.json", {"values": ["minecraft:short_dry_grass", "minecraft:tall_dry_grass"]})
# Matcha has two leathers: Tattered (rabbit hide; rabbits, sheep, zombies) and Sturdy (cows, horses). Either will do.
write("data/elysium_camp/tags/item/bag_leather.json", {"values": ["minecraft:leather", "minecraft:rabbit_hide"]})
write("data/elysium_camp/recipe/sleeping_bag.json", {"type": "minecraft:crafting_shaped", "category": "misc",
      "key": {"L": "#elysium_camp:bag_leather", "G": "#elysium_camp:bedding"}, "pattern": ["LLL", "GGG"], "result": {"id": BAG}})
write("data/elysium_camp/recipe/sleeping_bag_dyed.json", {"type": "minecraft:crafting_dye", "dye": "#minecraft:dyes",
      "group": "sleeping_bag_dyed", "result": {"id": BAG}, "target": BAG})
write("data/minecraft/tags/item/cauldron_can_remove_dye.json", {"values": [BAG]})


def unlock(recipe, *items):
    write(f"data/elysium_camp/advancement/recipes/{recipe}.json", {
        "parent": "minecraft:recipes/root",
        "criteria": {f"has_{i}": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": item}]}} for i, item in enumerate(items)},
        "requirements": [[f"has_{i}" for i in range(len(items))]],
        "rewards": {"recipes": [f"elysium_camp:{recipe}"]}})


unlock("sleeping_bag", "#elysium_camp:bag_leather", "#elysium_camp:bedding")
unlock("sleeping_bag_dyed", BAG)
write("data/elysium_camp/loot_table/blocks/sleeping_bag.json", {"type": "minecraft:block", "pools": [{
    "rolls": 1, "conditions": [{"condition": "minecraft:survives_explosion"}],
    "entries": [{"type": "minecraft:item", "name": BAG,
                 "conditions": [{"condition": "minecraft:block_state_property", "block": BAG, "properties": {"part": "head"}}],
                 "functions": [{"function": "minecraft:copy_components", "source": "block_entity",
                                "include": ["minecraft:dyed_color", "minecraft:custom_name"]}]}]}],
    "random_sequence": "elysium_camp:blocks/sleeping_bag"})
