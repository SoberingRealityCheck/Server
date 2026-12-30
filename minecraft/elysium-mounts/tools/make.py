#!/usr/bin/env python3
"""Makes the tack models, the textures and every data file of Elysium Mounts.

usage: make.py [--preview DIR]     needs numpy and pillow; uses ../../elysium-moments/tools/models.py
"""
import json, os, sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "elysium-moments/tools"))
from models import Part, build, coat, mix, render  # noqa: E402

RES = HERE.parent / "src/main/resources"
ART, DATA = RES / "assets/elysium_mounts", RES / "data"
ID = "elysium_mounts"


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


# ---- tack: boxes in the space of the animal's body part, sixteenths of a block, y down, facing -z

HIDE, DARK, WOOL, BAND = (124, 78, 45), (74, 44, 27), (126, 52, 42), (206, 176, 120)
hide = coat(31, lambda f, x, y, z: mix(HIDE, DARK, 0.55 if f == "down" else 0.1), 0.07, 0.1)
strap = coat(32, lambda *a: DARK, 0.08)
flap = coat(33, lambda f, x, y, z: mix(HIDE, (160, 108, 66), 0.6), 0.06)
brass = coat(34, lambda *a: (196, 158, 84), 0.05)
iron = coat(35, lambda *a: (150, 150, 152), 0.06)
roll = coat(36, lambda f, x, y, z: DARK if abs(abs(x) - 3.4) < 0.6 else mix((150, 146, 118), (112, 108, 84), 0.5 if f in ("left", "right") else 0), 0.05)
blanket = coat(37, lambda f, x, y, z: BAND if abs(z + 2.4) < 0.6 or abs(z - 5.4) < 0.6 else WOOL, 0.07)


def elk_saddle():
    boxes = [(-5.6, -6.8, -3.5, 11.2, 5, 10, blanket), (-5.7, -6.6, 0.4, 11.4, 12.4, 1.6, strap),
             (-3.4, -8.1, -2.2, 6.8, 1.6, 7.4, hide), (-1.2, -9.8, -2.6, 2.4, 2, 1.4, hide), (-3.2, -9.5, 4.4, 6.4, 2, 1.4, hide)]
    for s in (-1, 1):
        x = 5.7 if s > 0 else -6.3
        boxes += [(x, -7, 0.2, 0.6, 7.6, 2, strap), (x - 0.3, 0.6, -0.1, 1.2, 2, 2.6, iron)]
    return boxes


def bags(half, top, back):
    """Two pouches either side of the rump and a bedroll across it. half: the animal's half width there."""
    boxes = [(-half - 0.2, top - 0.35, back + 1.6, 2 * half + 0.4, 0.6, 2, strap), (-5.4, top - 3.2, back + 1.2, 10.8, 3, 3, roll)]
    for s in (-1, 1):
        x = half if s > 0 else -half - 2.6
        boxes += [(x, top + 1.2, back, 2.6, 6, 5.4, hide), (x - 0.15, top + 0.9, back - 0.15, 2.9, 2.6, 5.7, flap),
                  ((x + 2.5) if s > 0 else (x - 0.3), top + 3, back + 2.1, 0.45, 1.6, 1.2, brass)]
    return boxes


TACK = {"elk_saddle": elk_saddle(), "elk_bags": bags(5, -6.8, 7.4), "horse_bags": bags(5, -8, -0.4)}

# ---- items

LEATHER = {"o": (58, 32, 20), "s": (104, 64, 38), "l": (176, 117, 71), "m": (143, 90, 53), "d": (107, 65, 39), "g": (214, 176, 96)}
POUCHES = """
................
....oooooooo....
...ollllllsso...
..olsoooooosso..
.olso......osso.
oooooo....oooooo
ollllo....ollllo
ollmmo....ollmmo
olmmdo....olmmdo
osoogo....osoogo
ommmgo....ommmgo
ommmdo....ommmdo
ommmdo....ommmdo
omdddo....omdddo
.oooo......oooo.
................"""
SHOE = """
................
..ooo......ooo..
..olmo....omdo..
..olmo....omdo..
.olmo......omdo.
.olno......ondo.
.olmo......omdo.
.olmo......omdo.
.olno......ondo.
.olmmo....ommdo.
..olmo....omdo..
..olnmoooomndo..
...olmmmmmmdo...
....oommmddo....
......oooo......
................"""
IRON = {"o": (53, 53, 53), "l": (236, 236, 236), "m": (182, 182, 182), "d": (127, 127, 127), "n": (68, 68, 68)}


def adamant():
    """The colours of Matcha's own Adamant ingot, dark to light."""
    return {"o": (17, 17, 17), "l": (124, 118, 122), "m": (77, 73, 77), "d": (49, 41, 42), "n": (30, 24, 26)}


def item(name, rows, colours, label):
    rows = rows.strip("\n").split("\n")
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (name, [len(r) for r in rows])
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".": img.putpixel((x, y), colours[c] + (255,))
    (ART / "textures/item").mkdir(parents=True, exist_ok=True)
    img.save(ART / f"textures/item/{name}.png")
    put(ART / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{ID}:item/{name}"}})
    put(ART / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{name}"}})
    LANG[f"item.{ID}.{name}"] = label
    return img


LANG = {
    f"entity.{ID}.elk": "Elk",
    f"key.category.{ID}.riding": "Riding",
    f"key.{ID}.reins": "Loosen or take the reins",
    f"key.{ID}.whistle": "Whistle for your mount",
    f"{ID}.keys": "%s: gallop    %s: let it find its own way",
    f"{ID}.reins_loose": "Reins loose",
    f"{ID}.reins_taken": "Reins taken up",
    f"{ID}.reins_stopped": "It will not go on by itself",
    f"{ID}.no_answer": "Nothing answers",
    f"{ID}.cannot_come": "It cannot find a way to you",
    f"death.attack.{ID}.trample": "%1$s was trampled by %2$s",
    f"death.attack.{ID}.trample.player": "%1$s was trampled by %2$s",
}


def shaped(name, pattern, key):
    put(DATA / ID / f"recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "equipment", "key": key, "pattern": pattern, "result": {"id": f"{ID}:{name}"}})


def tag(path, values, optional=()):
    put(DATA / path, {"values": list(values) + [{"id": o, "required": False} for o in optional]})


def data():
    # Matcha has two leathers: rabbit hide (its Tattered Leather, the early one) and leather.
    tag(f"{ID}/tags/item/bag_leather.json", ["minecraft:leather", "minecraft:rabbit_hide"])
    shaped("saddlebags", ["LSL", "L L", "LLL"], {"L": f"#{ID}:bag_leather", "S": "minecraft:string"})
    shaped("iron_horseshoes", ["# #", "# #", " # "], {"#": "minecraft:iron_ingot"})
    put(DATA / ID / "recipe/adamant_horseshoes.json", {"type": "minecraft:crafting_shapeless", "category": "equipment",
        "ingredients": [f"{ID}:iron_horseshoes", "minecraft:netherite_ingot"], "result": {"id": f"{ID}:adamant_horseshoes"}})
    tag(f"{ID}/tags/item/elk_food.json", ["minecraft:hay_block", "minecraft:wheat", "minecraft:apple", "minecraft:carrot", "minecraft:sweet_berries"])
    tag(f"{ID}/tags/block/road.json", ["minecraft:dirt_path"], [f"elysium_atlas:{a}_asphalt" for a in ("dark", "worn", "bleached")])
    for t in ("can_equip_saddle", "can_float_while_ridden", "dismounts_underwater"): tag(f"minecraft/tags/entity_type/{t}.json", [f"{ID}:elk"])
    put(DATA / ID / "damage_type/trample.json", {"message_id": f"{ID}.trample", "exhaustion": 0.1, "scaling": "never"})
    tag("minecraft/tags/damage_type/no_knockback.json", [f"{ID}:trample"])       # Company pushes them itself
    count = lambda lo, hi: [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}},
                            {"function": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting", "count": {"type": "minecraft:uniform", "min": 0, "max": 1}}]
    put(DATA / ID / "loot_table/entities/elk.json", {"type": "minecraft:entity", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:leather", "functions": count(1, 3)}]},
        {"rolls": 1, "entries": [{"type": "minecraft:loot_table", "value": "naturalist:entities/deer"}]}]})


if __name__ == "__main__":
    out = Path(sys.argv[sys.argv.index("--preview") + 1]) if "--preview" in sys.argv else None
    if out: out.mkdir(parents=True, exist_ok=True)
    for name, boxes in TACK.items():
        root = Part("root", parts=[Part("body", boxes=boxes)])
        shape, sheet, spots = build(name, root, 64)
        put(ART / f"geo/{name}.json", shape)
        (ART / "textures/entity").mkdir(parents=True, exist_ok=True)
        Image.fromarray(sheet).save(ART / f"textures/entity/{name}.png")
        if out: render(root, sheet, spots, 0.75, 0.4, 14).save(out / f"{name}.png")
    icons = [item("saddlebags", POUCHES, LEATHER, "Saddlebags"), item("iron_horseshoes", SHOE, IRON, "Iron Horseshoes"),
             item("adamant_horseshoes", SHOE, adamant(), "Adamant Horseshoes")]
    data()
    put(ART / "lang/en_us.json", LANG)
    if out:
        board = Image.new("RGBA", (16 * 3 + 8, 20), (139, 139, 139, 255))
        for i, icon in enumerate(icons): board.alpha_composite(icon, (2 + i * 18, 2))
        board.resize((board.width * 12, board.height * 12), Image.NEAREST).save(out / "items.png")
    print("wrote", ART, "and", DATA)
