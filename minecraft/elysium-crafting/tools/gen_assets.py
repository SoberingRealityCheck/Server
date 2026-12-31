#!/usr/bin/env python3
"""Draw the Engineering Table and write its data files into ../src/main/resources. Needs Pillow."""
import json, math, pathlib, random
from PIL import Image

RES = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources"
NS = "elysium_crafting"
WOOD = [(92, 66, 40), (104, 76, 46), (115, 85, 52), (126, 94, 58)]
STEEL = [(62, 66, 74), (88, 94, 104), (118, 125, 136), (160, 167, 176)]
COPPER = [(122, 62, 42), (168, 88, 58), (200, 112, 76), (232, 150, 108)]
BLUE = [(38, 62, 104), (48, 78, 126), (92, 128, 178), (190, 212, 236)]


def write(path, d):
    p = RES / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, indent=2) + "\n")


def planks(rng):
    """Four boards with a dark seam under each and a butt joint somewhere along it."""
    im = Image.new("RGBA", (16, 16))
    for board in range(4):
        joint, tone = rng.randrange(3, 13), rng.choice((1, 2))
        for y in range(4):
            for x in range(16):
                c = WOOD[0] if y == 3 or (x == joint and y < 3) else WOOD[min(3, max(1, tone + rng.choice((-1, 0, 0, 0, 1))))]
                im.putpixel((x, board * 4 + y), (*c, 255))
    return im


def dots(im, colour, *points):
    for x, y in points: im.putpixel((x, y), (*colour, 255))


def box(im, colour, x0, y0, x1, y1):
    dots(im, colour, *((x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)))


def grained(rng, tones):
    """A plain material: short streaks along x, so any box can take its faces from any part of it."""
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        x = 0
        while x < 16:
            tone, run = rng.choice(tones), rng.randrange(2, 6)
            for i in range(x, min(16, x + run)): im.putpixel((i, y), (*tone, 255))
            x += run
    return im


def top(rng):
    im = planks(rng)
    for x0, y0, x1, y1 in ((0, 0, 15, 0), (0, 15, 15, 15), (0, 0, 0, 15), (15, 0, 15, 15)): box(im, STEEL[2], x0, y0, x1, y1)
    for x in (0, 15):
        for y in (0, 15): dots(im, COPPER[2], (x, y))
    dots(im, COPPER[1], (1, 0), (0, 1), (14, 0), (15, 1), (0, 14), (1, 15), (15, 14), (14, 15))
    return im


def edge(rng):
    """The table top's rim, two pixels high at the top of the picture: steel with a copper corner at each end."""
    im = Image.new("RGBA", (16, 16), (*STEEL[1], 255))
    box(im, STEEL[3], 0, 0, 15, 0); box(im, STEEL[1], 0, 1, 15, 1)
    for x in (0, 1, 14, 15): dots(im, COPPER[2], (x, 0)); dots(im, COPPER[1], (x, 1))
    for x in (4, 8, 11): dots(im, STEEL[0], (x, 1))
    return im


def drawers(rng):
    """Two drawer fronts, 6 wide and 6 high, in the top left corner."""
    im = grained(rng, WOOD[:2])
    for y in (0, 3): box(im, WOOD[0], 0, y, 5, y + 2); box(im, WOOD[3], 0, y, 5, y); box(im, WOOD[2], 0, y + 1, 5, y + 1)
    return im


def blueprint(rng):
    """Twice as fine as the rest: a cogwheel in plan and from the side, with measurements. 20 by 16 is used."""
    im = Image.new("RGBA", (32, 32), (*BLUE[1], 255))
    for i in range(1, 20, 3): box(im, (56, 88, 138), i, 0, i, 15)
    for i in range(1, 16, 3): box(im, (56, 88, 138), 0, i, 19, i)
    cx, cy = 6.5, 7.5
    for x in range(14):
        for y in range(16):
            r = math.hypot(x - cx, y - cy); tooth = math.cos(8 * math.atan2(y - cy, x - cx)) > 0
            if 3.9 <= r < (5.9 if tooth else 4.8): dots(im, BLUE[3], (x, y))
            elif 1 <= r < 2: dots(im, BLUE[2], (x, y))
    box(im, BLUE[3], 15, 2, 17, 2); box(im, BLUE[3], 15, 9, 17, 9); box(im, BLUE[3], 15, 2, 15, 9); box(im, BLUE[3], 17, 2, 17, 9); box(im, BLUE[2], 14, 5, 18, 6)
    dots(im, BLUE[2], (14, 12), (15, 12), (16, 12), (17, 12), (18, 12), (14, 14), (15, 14), (17, 14))
    return im


def paper(rng):
    """Rolled-up plans: blue outside, pale at the ends."""
    im = grained(rng, [BLUE[0], BLUE[1]]); box(im, BLUE[3], 0, 12, 15, 15); dots(im, BLUE[1], (1, 13)); return im


TEXTURES = {"top": top, "edge": edge, "drawers": drawers, "blueprint": blueprint, "paper": paper,
            "wood": lambda rng: grained(rng, WOOD[1:]), "dark": lambda rng: grained(rng, WOOD[:2]),
            "steel": lambda rng: grained(rng, STEEL[1:3]), "bright": lambda rng: grained(rng, STEEL[2:]), "copper": lambda rng: grained(rng, COPPER[1:3])}


def part(frm, to, texture, turn=None, **faces):
    """One box. Faces take the piece of the texture as big as themselves; faces=(texture, uv) overrides one, None drops it."""
    (x0, y0, z0), (x1, y1, z1) = frm, to
    w, h, d = x1 - x0, y1 - y0, z1 - z0
    size = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
    out = {}
    for n, (face, (u, v)) in enumerate(size.items()):
        if faces.get(face, 0) is None: continue
        name, uv = faces.get(face) or (texture, None)
        at = [(n * 5) % max(1, 17 - math.ceil(u)), (n * 3) % max(1, 17 - math.ceil(v))]
        out[face] = {"uv": uv or [*at, at[0] + u, at[1] + v], "texture": "#" + name}
    e = {"from": list(frm), "to": list(to), "faces": out}
    if turn: e["rotation"] = {"origin": turn[0], "axis": turn[1], "angle": turn[2]}
    return e


def model():
    """A drafting bench seen from its front, which is north."""
    rim = ("edge", [0, 0, 16, 2])
    parts = [part((0, 10, 0), (16, 12, 16), "wood", north=rim, south=rim, east=rim, west=rim, up=("top", [0, 0, 16, 16]))]
    for x in (1, 12):
        for z in (1, 12):
            parts += [part((x, 1, z), (x + 3, 10, z + 3), "dark", up=None), part((x - .5, 0, z - .5), (x + 3.5, 1.5, z + 3.5), "copper")]
    # Under it: drawers on the right as you stand before it (west), a shelf with rolled plans on the left.
    parts += [part((2, 4, 1.5), (8, 10, 14), "dark", up=None, north=("drawers", [0, 0, 6, 6])),
              part((4, 8, 1), (6, 8.6, 1.5), "copper"), part((4, 5, 1), (6, 5.6, 1.5), "copper"),
              part((8, 2.5, 2), (14, 3.5, 14), "wood"), part((4, 2.5, 7), (8, 3.5, 9), "steel")]
    for x, y, z in ((8.5, 3.5, 3), (10.6, 3.5, 4), (12, 3.5, 2.5), (9.6, 5.4, 3.4)):
        end = ("paper", [0, 12, 2, 14])
        parts.append(part((x, y, z), (x + 1.9, y + 1.9, z + 9), "paper", north=end, south=end))
    # The drawing board leans back; everything on it leans with it.
    lean = ((0, 12, 6), "x", -22.5)
    parts += [part((5.5, 12, 6), (15.5, 13, 14), "wood", lean, up=("blueprint", [10, 8, 0, 0])),
              part((5.5, 13, 5.6), (15.5, 13.6, 6.2), "copper", lean),
              part((8.6, 13, 6.2), (9.4, 13.3, 13.6), "bright", lean), part((6, 13, 12.6), (12, 13.3, 13.4), "bright", lean),
              part((6.5, 12, 11.5), (7.5, 14.2, 12.5), "steel"), part((13.5, 12, 11.5), (14.5, 14.2, 12.5), "steel")]
    # A vise on the front corner, its screw sticking out past the edge.
    parts += [part((1, 12, 1), (4, 12.8, 5), "steel"), part((1, 12.8, 1), (4, 15, 2.2), "bright"), part((1, 12.8, 3.4), (4, 15, 5), "steel"),
              part((2.1, 13.3, -1.2), (2.9, 14.1, 3.4), "copper"), part((.8, 13.4, -1), (4.2, 14, -.4), "bright")]
    # A cogwheel lying behind it: three bars make six teeth.
    for i, angle in enumerate((0, 60, 120)):      # a hair apart in height, or their tops would flicker
        parts.append(part((.4, 12, 10), (5, 12.9 + i * .03, 11.6), "copper", ((2.7, 12, 10.8), "y", angle)))
    parts += [part((1.2, 12, 9.3), (4.2, 13.1, 12.3), "copper"), part((2.2, 13, 10.3), (3.2, 14, 11.3), "steel")]
    return {"parent": "minecraft:block/block", "textures": {"particle": f"{NS}:block/engineering_table_wood", **{t: f"{NS}:block/engineering_table_{t}" for t in TEXTURES}}, "elements": parts}


def main():
    folder = RES / f"assets/{NS}/textures/block"; folder.mkdir(parents=True, exist_ok=True)
    for old in folder.glob("engineering_table_*.png"): old.unlink()
    for name, draw in TEXTURES.items(): draw(random.Random(name)).save(folder / f"engineering_table_{name}.png")
    write(f"assets/{NS}/models/block/engineering_table.json", model())
    write(f"assets/{NS}/blockstates/engineering_table.json", {"variants": {
        f"facing={way}": {"model": f"{NS}:block/engineering_table", **({"y": y} if y else {})} for way, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    write(f"assets/{NS}/items/engineering_table.json", {"model": {"type": "minecraft:model", "model": f"{NS}:block/engineering_table"}})
    write(f"assets/{NS}/lang/en_us.json", {
        f"block.{NS}.engineering_table": "Engineering Table", f"container.{NS}.engineering": "Engineering",
        "itemGroup.elysium_crafting": "Elysium Crafting"})
    write(f"data/{NS}/loot_table/blocks/engineering_table.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": f"{NS}:engineering_table"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    write("data/minecraft/tags/block/mineable/axe.json", {"values": [f"{NS}:engineering_table"]})
    # Resin bricks are Matcha's Steel, the metal every first Create machine is made of here.
    write(f"data/{NS}/recipe/engineering_table.json", {"type": "minecraft:crafting_shaped", "category": "misc",
        "key": {"S": "minecraft:resin_brick", "C": "minecraft:copper_ingot", "P": "#minecraft:planks", "T": "minecraft:crafting_table"},
        "pattern": ["SCS", "PTP"], "result": {"id": f"{NS}:engineering_table"}})
    write(f"data/{NS}/advancement/recipes/engineering_table.json", {"parent": "minecraft:recipes/root",
        "criteria": {"has_steel": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "minecraft:resin_brick"}]}},
                     "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{NS}:engineering_table"}}},
        "requirements": [["has_steel", "has_the_recipe"]], "rewards": {"recipes": [f"{NS}:engineering_table"]}})
    # Which recipes come here, by the start of their id; the longest one that fits decides (see Engineering.java).
    write(f"data/{NS}/engineering/create.json", {
        "machines": ["create:crafting/kinetics/", "create:white_sail", "create:crafting/schematics/", "create:crafting/curiosities/",
                     "create:crafting/appliances/", "simulated:", "offroad:"],
        "logistics": ["create:crafting/logistics/", "create:crafting/kinetics/filter", "create:crafting/kinetics/package_filter", "create:crafting/kinetics/attribute_filter",
                      "create:crafting/appliances/filter_clear", "create:crafting/appliances/package_filter_clear", "create:crafting/appliances/attribute_filter_clear"],
        "building": ["create:", "create:crafting/copper/", "create:crafting/palettes/"],
        "airships": ["aeronautics:"],
        "parts": ["create:crafting/materials/"],
        # Food and plain vanilla things that Create only adds another way to make.
        "crafting": ["create:crafting/appliances/" + n for n in ("book", "dough", "item_frame", "name_tag", "slime_ball")]
                    + ["create:crafting/curiosities/cake", "create:crafting/curiosities/minecart_coupling"]})


main()
