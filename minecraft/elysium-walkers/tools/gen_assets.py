#!/usr/bin/env python3
"""Draws the walker parts' textures and writes their models, recipes, loot and names. Needs Pillow. Run from anywhere."""
import json
import pathlib
from PIL import Image

ID = "elysium_walkers"
ROOT = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources"
A, D = ROOT / f"assets/{ID}", ROOT / f"data/{ID}"

# Matcha's dark warm steel, its black bronze (Hepatizon), copper, leather, and the light of a woken machine. Dark to light.
STEEL = ["#2b2928", "#3b3836", "#4d4946", "#625d58", "#7a746d", "#958e85"]
BRONZE = ["#241a20", "#35252d", "#49333c", "#61444b", "#7d5a5b", "#a07a70"]
COPPER = ["#5a2f22", "#7c412d", "#a35a3b", "#c4764d", "#dd9769", "#efb88c"]
HIDE = ["#2f2019", "#432e22", "#5a3f2d", "#73533a", "#8a6748", "#a07d5a"]
VIOLET = ["#3b2754", "#54398a", "#7a5bb5", "#a37fe0", "#cfa8f5"]
GLOW = ["#0d4a4d", "#16777a", "#2aa8a4", "#63d6c8", "#b0f2e2"]


def rgb(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


class Tile:
    def __init__(self): self.im = Image.new("RGBA", (16, 16))
    def dot(self, x, y, c):
        if 0 <= x < 16 and 0 <= y < 16: self.im.putpixel((x, y), rgb(c))
    def fill(self, x0, y0, x1, y1, c):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): self.dot(x, y, c)
    def plate(self, x0, y0, x1, y1, m, base=3):
        """A raised plate lit from the top left, with a worn streak."""
        self.fill(x0, y0, x1, y1, m[base])
        for x in range(x0, x1 + 1): self.dot(x, y0, m[base + 1]); self.dot(x, y1, m[base - 1])
        for y in range(y0, y1 + 1): self.dot(x0, y, m[base + 1]); self.dot(x1, y, m[base - 1])
        self.dot(x0, y0, m[min(5, base + 2)]); self.dot(x1, y1, m[base - 2]); self.dot(x1, y0, m[base]); self.dot(x0, y1, m[base])
        w = x1 - x0
        for k in range(2, max(3, w - 3)):
            if (k * 7 + x0 + y0) % 5 < 3: self.dot(x0 + k, y0 + 2 + (k % 2 if y1 - y0 > 4 else 0), m[base - 1] if k % 3 else m[base + 1])
    def rivet(self, x, y, m): self.dot(x, y, m[5]); self.dot(x + 1, y, m[2]); self.dot(x, y + 1, m[2]); self.dot(x + 1, y + 1, m[1])
    def ring(self, cx, cy, r, m, base=3):
        for y in range(16):
            for x in range(16):
                d = ((x - cx) ** 2 + (y - cy) ** 2) ** .5
                if d <= r: self.dot(x, y, m[max(0, min(5, base + (1 if x + y < cx + cy - 2 else -1 if x + y > cx + cy + 2 else 0)))])
    def save(self, name, kind="block"):
        p = A / f"textures/{kind}/{name}.png"; p.parent.mkdir(parents=True, exist_ok=True); self.im.save(p)


def textures():
    t = Tile(); t.fill(0, 0, 15, 15, STEEL[1]); t.plate(0, 0, 15, 15, STEEL); t.plate(2, 2, 13, 13, STEEL, 2)
    for x, y in ((3, 3), (11, 3), (3, 11), (11, 11)): t.rivet(x, y, STEEL)
    t.save("frame")
    t = Tile(); t.plate(0, 0, 15, 15, STEEL); t.plate(2, 2, 13, 13, BRONZE); t.ring(7.5, 7.5, 4.6, COPPER, 2); t.ring(7.5, 7.5, 3.2, STEEL, 1)
    for y in range(6, 10):
        for x in range(6, 10): t.dot(x, y, GLOW[3 if x + y < 15 else 2])
    t.dot(6, 6, GLOW[4]); t.dot(7, 6, GLOW[4]); t.dot(6, 7, GLOW[4]); t.dot(9, 9, GLOW[1])
    t.save("connector_front")
    t = Tile(); t.plate(0, 0, 15, 15, STEEL); t.plate(2, 2, 13, 13, BRONZE); t.plate(5, 5, 10, 10, COPPER); t.fill(6, 6, 9, 9, STEEL[0]); t.fill(7, 7, 8, 8, COPPER[1])
    t.save("connector_side")
    t = Tile(); t.plate(0, 0, 15, 15, STEEL); t.plate(3, 3, 12, 12, BRONZE)
    for i in range(3): t.fill(7 - i, 5 + i, 8 + i, 5 + i, COPPER[4 - i])       # an arrow towards the front
    t.fill(7, 8, 8, 11, COPPER[2])
    t.save("connector_top")
    for name, mark in (("combined", GLOW), ("hinge", COPPER), ("swivel", BRONZE)):
        t = Tile(); t.fill(0, 0, 15, 15, STEEL[1]); t.plate(0, 0, 15, 3, STEEL); t.plate(0, 12, 15, 15, STEEL)
        t.ring(7.5, 7.5, 5.2, STEEL, 2); t.ring(7.5, 7.5, 3.8, STEEL, 4)
        m = list(mark) + [mark[-1]]
        if name != "swivel": t.fill(7, 5, 8, 10, m[3])
        if name != "hinge": t.fill(5, 7, 10, 8, m[4 if name == "swivel" else 2])
        t.save(f"joint_{name}")
    t = Tile(); t.plate(0, 0, 15, 15, STEEL); t.ring(7.5, 7.5, 5.5, STEEL, 1); t.ring(7.5, 7.5, 3.5, STEEL, 4); t.save("joint_end")
    t = Tile(); t.plate(0, 0, 15, 15, STEEL, 2); t.plate(0, 0, 15, 5, STEEL)
    for x in (1, 6, 11): t.plate(x, 8, x + 3, 15, BRONZE)
    t.save("foot")
    t = Tile(); t.fill(0, 0, 15, 15, HIDE[2]); t.plate(0, 0, 15, 15, HIDE)
    for x, y in ((4, 4), (11, 4), (4, 11), (11, 11)): t.dot(x, y, HIDE[0]); t.dot(x, y - 1, HIDE[5])
    t.save("seat")
    t = Tile(); t.plate(0, 0, 15, 15, BRONZE); t.fill(2, 2, 13, 7, STEEL[0])
    for i, x in enumerate((3, 6, 9, 12)): t.fill(x, 3, x, 6 - i % 3, GLOW[3 if i % 2 else 2])
    for x in (3, 7, 11): t.rivet(x, 10, COPPER)
    t.save("panel")
    t = Tile()
    for y in range(16):                                                       # a light weave, tinted by the dye
        for x in range(16): t.dot(x, y, ["#d8d4cc", "#f2efe8", "#c4bfb5", "#e6e2d9"][(x + y) % 4])
    t.save("cord", "entity")
    t = Tile()
    for i, (x, y) in enumerate(((4, 3), (5, 2), (6, 2), (7, 2), (8, 2), (9, 3), (10, 4), (11, 5), (11, 6), (11, 7), (10, 8), (9, 9), (8, 9), (7, 9), (6, 9), (5, 8), (4, 7), (4, 6), (4, 5), (4, 4))):
        t.dot(x, y, HIDE[4 if i < 8 else 2]); t.dot(x, y + 1, HIDE[3 if i < 8 else 1])
    for i, (x, y) in enumerate(((10, 9), (11, 10), (11, 11), (12, 12), (13, 13))): t.dot(x, y, HIDE[4 - i % 2]); t.dot(x - 1, y, HIDE[2])
    t.dot(13, 14, COPPER[4]); t.dot(12, 13, COPPER[3]); t.dot(4, 3, COPPER[4]); t.dot(3, 3, COPPER[3])
    t.save("cord", "item")
    t = Tile()                                                                # two prongs of amethyst on a bronze handle, held at a slant
    for i in range(6):
        t.dot(6 + i, 7 - i, VIOLET[4 if i > 3 else 3]); t.dot(7 + i, 7 - i, VIOLET[1])
        t.dot(8 + i, 9 - i, VIOLET[4 if i > 3 else 3]); t.dot(9 + i, 9 - i, VIOLET[1])
    t.dot(6, 8, VIOLET[2]); t.dot(7, 9, VIOLET[2]); t.dot(6, 9, VIOLET[3]); t.dot(7, 8, VIOLET[4])
    for i in range(4): t.dot(5 - i, 10 + i, COPPER[4 - i % 2]); t.dot(6 - i, 10 + i, COPPER[1])
    t.save("tuning_fork", "item")
    t = Tile(); t.fill(3, 4, 12, 14, STEEL[0]); t.plate(3, 4, 11, 13, STEEL, 3)    # a hand-held box with two sticks, a lit window and an aerial
    t.fill(5, 6, 9, 7, GLOW[1]); t.dot(5, 6, GLOW[3]); t.dot(6, 6, GLOW[2]); t.dot(9, 7, GLOW[0])
    for x in (5, 9): t.dot(x, 10, COPPER[4]); t.dot(x, 11, COPPER[2])
    t.dot(7, 11, STEEL[1]); t.dot(7, 10, STEEL[5])
    for y in range(1, 4): t.dot(11, y, STEEL[4 if y < 3 else 2])
    t.dot(11, 0, GLOW[3])
    t.save("remote_controller", "item")
    t = Tile()                                                                # two arms on a pivot, like a pair of dividers
    for i in range(9): t.dot(6 - i // 2, 4 + i, STEEL[4]); t.dot(7 - i // 2, 4 + i, STEEL[2]); t.dot(9 + i // 2, 4 + i, STEEL[3]); t.dot(10 + i // 2, 4 + i, STEEL[1])
    t.fill(6, 1, 9, 4, COPPER[2]); t.dot(6, 1, COPPER[4]); t.dot(7, 1, COPPER[4]); t.dot(6, 2, COPPER[4]); t.dot(9, 4, COPPER[1]); t.dot(8, 4, COPPER[1]); t.dot(7, 2, COPPER[5])
    t.fill(5, 9, 10, 9, BRONZE[4]); t.fill(5, 10, 10, 10, BRONZE[1])
    t.dot(2, 13, STEEL[5]); t.dot(13, 13, STEEL[3])
    t.save("limb_positioner", "item")


def box(a, b, tex, **faces):
    f = {}
    for d in ("north", "south", "east", "west", "up", "down"):
        t = faces.get(d, tex)
        if t is None: continue
        f[d] = {"texture": "#" + t}
        i = {"north": (2, 0), "south": (2, 16), "west": (0, 0), "east": (0, 16), "up": (1, 16), "down": (1, 0)}[d]
        if (a if i[1] == 0 else b)[i[0]] == i[1]: f[d]["cullface"] = d
    return {"from": a, "to": b, "faces": f}


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True); path.write_text(json.dumps(data, indent=2) + "\n")


def model(name, textures, elements):
    put(A / f"models/block/{name}.json", {"parent": "minecraft:block/block", "textures": {k: f"{ID}:block/{v}" for k, v in textures.items()} | {"particle": f"{ID}:block/frame"}, "elements": elements})


def item(name, of=None): put(A / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:block/{of or name}"}})


TURNS = {"north": 0, "east": 90, "south": 180, "west": 270}


def models():
    model("connector_block", {"f": "connector_front", "s": "connector_side", "t": "connector_top", "b": "frame"},
          [box([0, 0, 0], [16, 16, 16], "s", north="f", up="t", down="b")])
    put(A / "blockstates/connector_block.json", {"variants": {f"facing={d}": {"model": f"{ID}:block/connector_block", "y": y} for d, y in TURNS.items()}})
    for m in ("combined", "hinge", "swivel"):
        model(f"leg_joint_{m}", {"s": f"joint_{m}", "e": "joint_end", "f": "frame"},
              [box([3, 0, 3], [13, 3, 13], "f"), box([3, 13, 3], [13, 16, 13], "f"), box([2, 3, 2], [14, 13, 14], "s", up="e", down="e")])
    put(A / "blockstates/leg_joint.json", {"variants": {f"mode={m}": {"model": f"{ID}:block/leg_joint_{m}"} for m in ("combined", "hinge", "swivel")}})
    feet = {"small": [([3, 0, 3], [13, 4, 13]), ([5, 4, 5], [11, 16, 11])],
            "medium": [([1, 0, 1], [15, 5, 15]), ([4, 5, 4], [12, 16, 12])],
            "large": [([0, 0, 0], [16, 7, 16]), ([3, 7, 3], [13, 16, 13])],
            "claw": [([5, 3, 5], [11, 16, 11]), ([4, 0, 4], [12, 5, 12]), ([1, 0, 1], [5, 3, 5]), ([11, 0, 1], [15, 3, 5]), ([1, 0, 11], [5, 3, 15]), ([11, 0, 11], [15, 3, 15])]}
    for s, boxes in feet.items():
        model(f"{s}_foot", {"f": "foot", "p": "frame"}, [box(a, b, "f" if a[1] == 0 else "p", up="p", down="p") for a, b in boxes])
        put(A / f"blockstates/{s}_foot.json", {"variants": {"": {"model": f"{ID}:block/{s}_foot"}}})
        item(f"{s}_foot")
    lever = lambda x: [box([x, 13, 2], [x + 1, 18, 3], "b"), box([x - .5, 17, 1.5], [x + 1.5, 19, 3.5], "c")]
    model("pilot_controls", {"s": "seat", "p": "panel", "b": "frame", "c": "joint_combined"},
          [box([1, 0, 1], [15, 4, 15], "b"), box([2, 4, 4], [14, 7, 15], "s"), box([1, 4, 1], [15, 14, 4], "b", south="p", up="p"), *lever(3), *lever(12)])
    put(A / "blockstates/pilot_controls.json", {"variants": {f"facing={d}": {"model": f"{ID}:block/pilot_controls", "y": y} for d, y in TURNS.items()}})
    model("wire_mount", {"p": "frame", "c": "connector_side"}, [box([5, 0, 5], [11, 2, 11], "p"), box([6, 2, 6], [10, 5, 10], "p"), box([5, 5, 5], [11, 8, 11], "c")])
    for name, lit in (("amethyst_link", "amethyst_block"), ("amethyst_link_on", "budding_amethyst")):
        model(name, {"p": "frame", "s": "connector_side"}, [box([4, 0, 4], [12, 2, 12], "p"), box([6, 2, 6], [10, 8, 10], "a"), box([4, 2, 5], [6, 5, 7], "a"), box([10, 2, 9], [12, 6, 11], "a")])
        path = A / f"models/block/{name}.json"
        m = json.loads(path.read_text()); m["textures"]["a"] = f"minecraft:block/{lit}"; put(path, m)
    lie = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180}, "west": {"x": 90, "y": 270}, "east": {"x": 90, "y": 90}}
    for name in ("wire_mount", "amethyst_link"):
        put(A / f"blockstates/{name}.json", {"variants": {f"facing={d},powered={str(on).lower()}": {"model": f"{ID}:block/{name}{'_on' if on and name == 'amethyst_link' else ''}"} | r for d, r in lie.items() for on in (False, True)}})
        item(name)
    for name in ("cord", "tuning_fork", "remote_controller", "limb_positioner"):
        put(A / f"models/item/{name}.json", {"parent": "minecraft:item/handheld" if name == "tuning_fork" else "minecraft:item/generated", "textures": {"layer0": f"{ID}:item/{name}"}})
        put(A / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{name}"}})
    item("connector_block"); item("leg_joint", "leg_joint_combined"); item("pilot_controls")


STEEL_ALLOY, COPPER_INGOT = "minecraft:resin_brick", "minecraft:copper_ingot"
RECIPES = {
    "connector_block": (["SCS", "RBR", "SCS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT, "R": "minecraft:redstone", "B": "minecraft:copper_block"}, 1),
    "leg_joint": (["SCS", " S ", "SCS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 4),
    "pilot_controls": (["LCL", "WRW", "SSS"], {"L": "minecraft:lever", "C": COPPER_INGOT, "W": "#minecraft:wool", "R": "minecraft:redstone", "S": STEEL_ALLOY}, 1),
    "small_foot": (["C", "S"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "medium_foot": ([" C ", "SSS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "large_foot": (["SCS", "SSS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "claw_foot": ([" C ", "S S"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "wire_mount": (["C", "R", "S"], {"S": STEEL_ALLOY, "C": COPPER_INGOT, "R": "minecraft:redstone"}, 4),
    "cord": (["TRT"], {"T": "minecraft:string", "R": "minecraft:redstone"}, 4),
    "amethyst_link": (["A", "R", "S"], {"S": STEEL_ALLOY, "A": "minecraft:amethyst_shard", "R": "minecraft:redstone"}, 2),
    "tuning_fork": (["A A", " A ", " C "], {"C": COPPER_INGOT, "A": "minecraft:amethyst_shard"}, 1),
    "remote_controller": (["A", "R", "S"], {"A": "minecraft:amethyst_shard", "R": "minecraft:lever", "S": STEEL_ALLOY}, 1),
    "limb_positioner": ([" C ", "S S", "S S"], {"C": COPPER_INGOT, "S": STEEL_ALLOY}, 1),
}
NAMES = {"connector_block": "Connector Block", "leg_joint": "Leg Joint", "pilot_controls": "Pilot Controls", "small_foot": "Small Foot", "medium_foot": "Medium Foot", "large_foot": "Large Foot", "claw_foot": "Claw Foot", "wire_mount": "Wire Mount", "amethyst_link": "Amethyst Link"}
ITEMS = {"cord": "Cord", "tuning_fork": "Amethyst Tuning Fork", "remote_controller": "Remote Controller", "limb_positioner": "Limb Positioner"}


def data():
    for name, (pattern, key, count) in RECIPES.items():
        put(D / f"recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "redstone", "key": key, "pattern": pattern, "result": {"id": f"{ID}:{name}", "count": count}})
        put(D / f"advancement/recipes/{name}.json", {"parent": "minecraft:recipes/root", "criteria": {
            "has_steel": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": STEEL_ALLOY}]}},
            "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:{name}"}}},
            "requirements": [["has_the_recipe", "has_steel"]], "rewards": {"recipes": [f"{ID}:{name}"]}})
        if name not in ITEMS: put(D / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{ID}:{name}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    put(ROOT / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": [f"{ID}:{n}" for n in NAMES]})
    put(D / "engineering/walkers.json", {"mechs": [f"{ID}:"]})
    for tag in ("retain_in_sub_level", "destroy_with_sub_level"): put(ROOT / f"data/sable/tags/entity_type/{tag}.json", {"values": [f"{ID}:pilot_seat"]})
    k = f"key.{ID}."
    # The Ponder pages' texts are not written here: see test/words.py.
    told = {n: t for n, t in json.loads((A / "lang/en_us.json").read_text()).items() if ".ponder." in n}
    put(A / "lang/en_us.json", {f"block.{ID}.{n}": t for n, t in NAMES.items()} | {f"item.{ID}.{n}": t for n, t in ITEMS.items()} | {
        f"entity.{ID}.pilot_seat": "Pilot Controls",
        **{k + f"limb_{i}": f"Move Limb {i} (hold)" for i in range(1, 5)}, f"key.category.{ID}.walkers": "Walkers",
        k + "gear_up": "Next Gear", k + "gear_down": "Previous Gear", k + "crab": "Walk Sideways", k + "raise": "Raise Hull", k + "lower": "Lower Hull", k + "lean": "Lean (hold)"} | told)
    put(ROOT / "fabric.mod.json", {"schemaVersion": 1, "id": ID, "version": "0.1.0", "name": "Elysium Walkers", "description": "Walking machines built from ordinary blocks.",
        "authors": ["Elysium pack"], "license": "MIT", "environment": "*", "entrypoints": {"main": ["dev.elysium.walkers.ElysiumWalkers"], "client": ["dev.elysium.walkers.client.WalkersClient"]},
        "mixins": [f"{ID}.mixins.json"], "depends": {"fabricloader": ">=0.20.1", "minecraft": "~26.2", "fabric-api": "*", "sable": ">=2.0.0"}})


# The pictures in the line over the hotbar. b brass, c copper, w bright, g glow, . dim
SIGNS = {
    "c": ["............", "...w....w...", "..ww....ww..", ".wwwbbbbwww.", "..ww....ww..", "...w....w...", "...cc..cc...", "...cc..cc...", "............"],
    "t": ["............", "...bbbbb....", "..b.....b...", ".b.......b..", ".b.....wwwww", ".b......www.", "..b......w..", "...bbb......", "............"],
    "h": [".....w......", "....www.....", "...wwwww....", "............", "..bbbbbbbb..", "............", "...wwwww....", "....www.....", ".....w......"],
    "l": ["......bbbb..", "....bbbbbb..", "...bbbbbb...", "...bbbb.....", "....c..c....", "...c...c....", "...c....c...", "..cc....cc..", "............"],
    "g": ["...bb.......", "..bbbb......", "...bbcc.....", "......ccc...", "........bb..", ".......cc...", "......cc....", ".....cc.....", "....wwww...."],
    "w": ["....bbbb....", "..bb.cc.bb..", "..b..cc..b..", ".b...cc...b.", ".bccccccccb.", ".b...cc...b.", "..b..cc..b..", "..bb.cc.bb..", "....bbbb...."],
    "x": ["..g......r.r", ".g..g.....r.", ".g.g.g...r.r", ".g.g.g......", "....b.......", "....b.......", "...bbb......", "...bbb......", "............"],
    "b": ["bbb.........", "bbb.........", "bbbww.......", "...wwccccc..", ".......ww...", ".......ww...", ".......c....", ".......c....", ".....wwwww.."],
}


def signs():
    """A font of pictures, twelve by nine dots each."""
    ink = {"d": STEEL[3], "b": "#c9a08c", "c": COPPER[4], "w": "#f2e6d0", "g": GLOW[3], "r": "#d8553f"}
    sheet = Image.new("RGBA", (16 * 13, 9))
    def draw(n, rows):
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                if c in ink: sheet.putpixel((n * 13 + x, y), rgb(ink[c]))
    # Five rising bars, lit up to the gear.
    for gear in range(1, 6):
        rows = [["."] * 12 for _ in range(9)]
        for i in range(5):
            for y in range(7 - i, 9):
                for x in (i * 2, i * 2 + 1): rows[y][x] = "d" if i >= gear else "w" if x % 2 == 0 else "c"
        draw(gear - 1, rows)
    for n, rows in enumerate(SIGNS.values()): draw(5 + n, rows)
    path = A / "textures/font/signs.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(path)
    chars = "12345" + "".join(SIGNS)
    put(A / "font/signs.json", {"providers": [{"type": "bitmap", "file": f"{ID}:font/signs.png", "height": 9, "ascent": 8, "chars": [chars.ljust(16, "\0")]}]})


textures(); models(); data(); signs()
