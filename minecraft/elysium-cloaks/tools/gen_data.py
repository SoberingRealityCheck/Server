#!/usr/bin/env python3
"""Writes the mod's recipes, tags, item models, names and the back slot's empty picture. Icons are in ../tools/item_sprites.py."""
import json
from pathlib import Path

from PIL import Image

RES = Path(__file__).resolve().parents[1] / "src/main/resources"
ID = "elysium_cloaks"
# colour of undyed cloth: keep in step with Cut.java
# "learn": holding this shows the recipe in the book. "mod": left out without that mod.
PIECES = {
    "cape": dict(undyed=0xB9A98C, name="Wind Cape", lore="Sprint faster, jump higher and land softer",
                 rows=["CFC", "WWW", "C C"], learn="C"),
    "cloak": dict(undyed=0x6E5440, name="Stealth Cloak", lore="Creatures notice you later, later still when sneaking",
                  rows=["LBL", "WBW", "W W"], learn="B", mod="elysium_gear"),
    "serape": dict(undyed=0xB98A46, name="Hearth Serape", lore="Keeps out the cold, and mends you beside a campfire",
                   rows=["WWW", "AEA", "WWW"], learn="A"),
}
# Matcha gives some items another name: blaze rods are Stabilized Estus and glowstone dust is Estus Ash
KEYS = {"W": "#minecraft:wool", "L": f"#{ID}:cloak_leather", "C": "minecraft:wind_charge", "F": "minecraft:feather",
        "B": "elysium_gear:carbon_fiber", "E": "minecraft:blaze_rod", "A": "minecraft:glowstone_dust"}
SLOT = """
................
.....bbbbbb.....
....bb....bb....
...bbb....bbb...
...bbbb..bbbb...
..bbbbbbbbbbbb..
..bbbbbbbbbbbb..
..bbbbbbbbbbbb..
..bbbbbbbbbbbb..
..bbbbbbbbbbbb..
.bbbbbbbbbbbbbb.
.bbbbbbbbbbbbbb.
.bbb.bbbbbb.bbb.
.bb..bbb.bb..bb.
.....b....b.....
................
"""

# the hood button: an arrow the way the hood will go
HOOD = {"raise": [".....", "..o..", ".ooo.", ".....", "....."], "lower": [".....", ".....", ".ooo.", "..o..", "....."]}


def write(path, data):
    path = RES / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def tag(space, name, values):
    write(f"data/{space}/tags/item/{name}.json", {"values": values})


def main():
    ours = [f"{ID}:{p}" for p in PIECES]
    lang = {}
    for p, d in PIECES.items():
        item = f"{ID}:{p}"
        lang[f"item.{ID}.{p}"] = d["name"]
        lang[f"item.{ID}.{p}.lore"] = d["lore"]
        write(f"assets/{ID}/items/{p}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{p}",
              "tints": [{"type": "minecraft:dye", "default": d["undyed"] - (1 << 24)}]}})
        write(f"assets/{ID}/models/item/{p}.json", {"parent": "minecraft:item/generated",
              "textures": {"layer0": f"{ID}:item/{p}", "layer1": f"{ID}:item/{p}_overlay"}})
        used = sorted(set("".join(d["rows"])) - {" "})
        only = {"fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [d["mod"]]}]} if "mod" in d else {}
        write(f"data/{ID}/recipe/{p}.json", only | {"type": "minecraft:crafting_shaped", "category": "equipment",
              "key": {k: KEYS[k] for k in used}, "pattern": d["rows"], "result": {"id": item}})
        write(f"data/{ID}/recipe/{p}_dyed.json", {"type": "minecraft:crafting_dye", "dye": "#minecraft:dyes",
              "group": f"{p}_dyed", "result": {"id": item}, "target": item})
        for recipe, has in ((p, KEYS[d["learn"]]), (f"{p}_dyed", item)):
            write(f"data/{ID}/advancement/recipes/{recipe}.json", (only if recipe == p else {}) | {
                "parent": "minecraft:recipes/root",
                "criteria": {
                    "has_it": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": has}]}},
                    "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:{recipe}"}}},
                "requirements": [["has_the_recipe", "has_it"]],
                "rewards": {"recipes": [f"{ID}:{recipe}"]}})
    lang[f"gui.{ID}.hood_lower"] = "Lower hood"
    lang[f"gui.{ID}.hood_raise"] = "Raise hood"
    write(f"assets/{ID}/lang/en_us.json", lang)
    tag(ID, "back", ours + ["minecraft:elytra", {"id": "reliable_gliders:glider", "required": False}])
    tag(ID, "cloak_leather", ["minecraft:leather", "minecraft:rabbit_hide"])
    tag("minecraft", "cauldron_can_remove_dye", ours)
    tag("minecraft", "freeze_immune_wearables", [f"{ID}:serape"])

    icon = Image.new("RGBA", (16, 16))
    for y, row in enumerate(SLOT.split()):
        for x, dot in enumerate(row):
            if dot == "b":
                icon.putpixel((x, y), (0x55, 0x55, 0x55, 255))
    out = RES / f"assets/{ID}/textures/gui/sprites/container/slot/back.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    icon.save(out)

    for name, art in HOOD.items():
        for lit in (False, True):
            b = Image.new("RGBA", (7, 7), (0, 0, 0, 255))
            for y in range(1, 6):
                for x in range(1, 6):
                    edge = 0xFFFFFF if lit else 0xC6C6C6 if x == 1 or y == 1 else 0x555555 if x == 5 or y == 5 else 0x8B8B8B
                    if lit and x > 1 and y > 1:
                        edge = 0x5A6AA0 if x == 5 or y == 5 else 0x7E8EC4
                    c = 0xFFFFFF if art[y - 1][x - 1] == "o" else edge
                    b.putpixel((x, y), (c >> 16, c >> 8 & 255, c & 255, 255))
            b.save(RES / f"assets/{ID}/textures/gui/sprites/hood_{name}{'_lit' if lit else ''}.png")


if __name__ == "__main__":
    main()
