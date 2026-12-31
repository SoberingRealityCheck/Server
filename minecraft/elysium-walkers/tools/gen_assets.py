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
    def save(self, name):
        p = A / f"textures/block/{name}.png"; p.parent.mkdir(parents=True, exist_ok=True); self.im.save(p)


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
    item("connector_block"); item("leg_joint", "leg_joint_combined"); item("pilot_controls")


STEEL_ALLOY, HEPATIZON, COPPER_INGOT = "minecraft:resin_brick", "minecraft:phantom_membrane", "minecraft:copper_ingot"
RECIPES = {
    "connector_block": (["SCS", "RHR", "SCS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT, "R": "minecraft:redstone", "H": HEPATIZON}, 1),
    "leg_joint": (["SCS", " S ", "SCS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 4),
    "pilot_controls": (["LCL", "WRW", "SSS"], {"L": "minecraft:lever", "C": COPPER_INGOT, "W": "#minecraft:wool", "R": "minecraft:redstone", "S": STEEL_ALLOY}, 1),
    "small_foot": (["C", "S"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "medium_foot": ([" C ", "SSS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "large_foot": (["SCS", "SSS"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
    "claw_foot": ([" C ", "S S"], {"S": STEEL_ALLOY, "C": COPPER_INGOT}, 2),
}
NAMES = {"connector_block": "Connector Block", "leg_joint": "Leg Joint", "pilot_controls": "Pilot Controls", "small_foot": "Small Foot", "medium_foot": "Medium Foot", "large_foot": "Large Foot", "claw_foot": "Claw Foot"}


def data():
    for name, (pattern, key, count) in RECIPES.items():
        put(D / f"recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "redstone", "key": key, "pattern": pattern, "result": {"id": f"{ID}:{name}", "count": count}})
        put(D / f"advancement/recipes/{name}.json", {"parent": "minecraft:recipes/root", "criteria": {
            "has_steel": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": STEEL_ALLOY}]}},
            "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:{name}"}}},
            "requirements": [["has_the_recipe", "has_steel"]], "rewards": {"recipes": [f"{ID}:{name}"]}})
        put(D / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{ID}:{name}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    put(ROOT / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": [f"{ID}:{n}" for n in NAMES]})
    put(D / "engineering/walkers.json", {"mechs": [f"{ID}:"]})
    for tag in ("retain_in_sub_level", "destroy_with_sub_level"): put(ROOT / f"data/sable/tags/entity_type/{tag}.json", {"values": [f"{ID}:pilot_seat"]})
    m, k = f"message.{ID}.", f"key.{ID}."
    put(A / "lang/en_us.json", {f"block.{ID}.{n}": t for n, t in NAMES.items()} | {
        f"block.{ID}.leg_joint.combined": "Bends and swivels", f"block.{ID}.leg_joint.hinge": "Hinge: bends only", f"block.{ID}.leg_joint.swivel": "Swivel: turns only",
        f"entity.{ID}.pilot_seat": "Pilot Controls",
        m + "standing": "Standing on %s legs", m + "parked": "Taken apart", m + "on_board": "A walker can't be built aboard something that moves",
        m + "forked": "The limb at %s splits: each part may lead to one more joint", m + "too_big": "Too much is attached, near %s. Only the feet may touch the ground",
        m + "no_legs": "No legs found. A leg needs two joints and a foot", m + "no_room": "Something is in the way at %s", m + "gear": "Gear %s",
        m + "crab_on": "Walking sideways", m + "crab_off": "Turning",
        m + "keys": "%s %s gear   %s %s height   %s lean   %s sideways", f"key.category.{ID}.walkers": "Walkers",
        k + "gear_up": "Next Gear", k + "gear_down": "Previous Gear", k + "crab": "Walk Sideways", k + "raise": "Raise Hull", k + "lower": "Lower Hull", k + "lean": "Lean (hold)"})
    put(ROOT / "fabric.mod.json", {"schemaVersion": 1, "id": ID, "version": "0.1.0", "name": "Elysium Walkers", "description": "Walking machines built from ordinary blocks.",
        "authors": ["Elysium pack"], "license": "MIT", "environment": "*", "entrypoints": {"main": ["dev.elysium.walkers.ElysiumWalkers"], "client": ["dev.elysium.walkers.client.WalkersClient"]},
        "depends": {"fabricloader": ">=0.20.1", "minecraft": "~26.2", "fabric-api": "*", "sable": ">=2.0.0"}})


textures(); models(); data()
