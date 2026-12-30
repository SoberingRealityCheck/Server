#!/usr/bin/env python3
"""Draw the Engineering Table and write its data files into ../src/main/resources. Needs Pillow."""
import json, pathlib, random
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


def bound(im):
    """A steel top edge and copper brackets, on every side."""
    box(im, STEEL[2], 0, 0, 15, 0); box(im, STEEL[1], 0, 1, 15, 1); box(im, STEEL[0], 0, 2, 15, 2)
    for x, inner in ((0, 1), (15, 14)):
        box(im, COPPER[1], x, 3, x, 15); dots(im, COPPER[3], (x, 5), (x, 13))
        dots(im, COPPER[2], (inner, 3), (inner, 15)); dots(im, COPPER[0], (inner, 4), (inner, 14))


def top(rng):
    im = planks(rng)
    box(im, STEEL[1], 0, 0, 15, 0); box(im, STEEL[1], 0, 0, 0, 15); box(im, STEEL[0], 0, 15, 15, 15); box(im, STEEL[0], 15, 0, 15, 15)
    for x in (0, 15):
        for y in (0, 15): dots(im, COPPER[2], (x, y))
    dots(im, COPPER[1], (1, 0), (0, 1), (14, 0), (15, 1), (0, 14), (1, 15), (15, 14), (14, 15))
    # A blueprint of a cogwheel, a corner curling up, with a steel rule beside it.
    box(im, BLUE[1], 2, 2, 11, 11); box(im, BLUE[0], 2, 12, 11, 12)
    for i in (4, 9): box(im, (56, 88, 138), i, 2, i, 11); box(im, (56, 88, 138), 2, i, 11, i)
    dots(im, BLUE[3], (6, 4), (7, 4), (5, 5), (8, 5), (4, 6), (9, 6), (4, 7), (9, 7), (5, 8), (8, 8), (6, 9), (7, 9))
    dots(im, BLUE[2], (6, 3), (7, 3), (3, 6), (3, 7), (10, 6), (10, 7), (6, 10), (7, 10), (4, 4), (9, 4), (4, 9), (9, 9), (6, 6), (7, 7))
    dots(im, BLUE[3], (11, 2), (10, 2), (11, 3))
    box(im, STEEL[3], 13, 3, 13, 12); dots(im, STEEL[1], *((13, y) for y in range(4, 13, 2)))
    dots(im, COPPER[3], (3, 13), (4, 13), (5, 13), (6, 13)); dots(im, STEEL[3], (7, 13))
    return im


def front(rng):
    im = planks(rng); bound(im)
    for y in (5, 10):      # two drawers
        box(im, WOOD[0], 3, y, 12, y + 3); box(im, WOOD[3], 4, y, 11, y + 2); box(im, WOOD[2], 4, y + 1, 11, y + 2)
        dots(im, COPPER[3], (7, y + 1)); dots(im, COPPER[1], (8, y + 1))
    return im


def side(rng):
    im = planks(rng); bound(im)
    # A wrench and a pair of dividers on nails.
    dots(im, STEEL[3], (3, 5), (5, 5), (3, 6), (5, 6), (4, 7)); dots(im, STEEL[2], (4, 8), (4, 9), (4, 10)); dots(im, COPPER[2], (4, 11), (4, 12)); dots(im, STEEL[0], (5, 8), (5, 9), (5, 10))
    dots(im, COPPER[3], (10, 5)); dots(im, STEEL[3], (10, 6), (9, 7), (11, 7), (9, 8), (11, 8), (8, 9), (12, 9), (8, 10), (12, 10), (8, 11), (12, 11)); dots(im, STEEL[1], (10, 9), (9, 10), (11, 10))
    return im


def main():
    folder = RES / f"assets/{NS}/textures/block"; folder.mkdir(parents=True, exist_ok=True)
    for name, draw in (("top", top), ("front", front), ("side", side)):
        draw(random.Random(name)).save(folder / f"engineering_table_{name}.png")
    face = lambda n: f"{NS}:block/engineering_table_{n}"
    write(f"assets/{NS}/models/block/engineering_table.json", {"parent": "minecraft:block/cube", "textures": {
        "particle": face("front"), "up": face("top"), "down": "minecraft:block/spruce_planks",
        "north": face("front"), "south": face("front"), "east": face("side"), "west": face("side")}})
    write(f"assets/{NS}/blockstates/engineering_table.json", {"variants": {"": {"model": f"{NS}:block/engineering_table"}}})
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
