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
    "cape": dict(undyed=0xB9A98C, name="Wind Cape", power="Tailwind",
                 rows=["CFC", "WWW", "C C"], learn="C"),
    "cloak": dict(undyed=0x6E5440, name="Stealth Cloak", power="Umbra",
                  rows=["LBL", "WBW", "W W"], learn="B", mod="elysium_gear"),
    "serape": dict(undyed=0xB98A46, name="Hearth Serape", power="Emberheart",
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
# undyed first, then one for each dye, as in Pattern.java
WEAVES = ["undyed", "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue",
          "brown", "green", "red", "black"]
HOOD = {"raise": ["..o..", ".o.o.", "o...o"], "lower": ["o...o", ".o.o.", "..o.."]}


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
        # names what it does, as Matcha's built-in enchantments: no cost, and in no tag, so no table, trader or chest has it
        power = d["power"].lower()
        lang[f"enchantment.{ID}.{power}"] = d["power"]
        nothing = {"base": 0, "per_level_above_first": 0}
        write(f"data/{ID}/enchantment/{power}.json", {"description": {"translate": f"enchantment.{ID}.{power}"}, "supported_items": item,
              "weight": 1, "max_level": 1, "min_cost": nothing, "max_cost": nothing, "anvil_cost": 0, "slots": ["body"]})
        looks = [p, f"{p}_down"] if p == "cloak" else [p]
        models = []
        for look in looks:
            cases = []
            for weave in WEAVES:
                write(f"assets/{ID}/models/item/{look}_{weave}.json", {"parent": "minecraft:item/generated",
                      "textures": {"layer0": f"{ID}:item/{look}", "layer1": f"{ID}:item/{look}_{weave}"}})
                cases.append({"when": weave, "model": {"type": "minecraft:model", "model": f"{ID}:item/{look}_{weave}",
                              "tints": [{"type": f"{ID}:cloth"}]}})
            models.append({"type": "minecraft:select", "property": f"{ID}:weave", "cases": cases[1:], "fallback": cases[0]["model"]})
        write(f"assets/{ID}/items/{p}.json", {"model": models[0] if len(models) == 1 else {
              "type": "minecraft:condition", "property": "minecraft:has_component", "component": f"{ID}:hood_down",
              "on_true": models[1], "on_false": models[0]}})
        used = sorted(set("".join(d["rows"])) - {" "})
        only = {"fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [d["mod"]]}]} if "mod" in d else {}
        write(f"data/{ID}/recipe/{p}.json", only | {"type": "minecraft:crafting_shaped", "category": "equipment",
              "key": {k: KEYS[k] for k in used}, "pattern": d["rows"],
              "result": {"id": item, "components": {"minecraft:enchantments": {f"{ID}:{power}": 1}}}})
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
    # the glider mod has a recipe to dye it but none to wash it
    tag("minecraft", "cauldron_can_remove_dye", ours + [{"id": "reliable_gliders:glider", "required": False}])
    tag("minecraft", "freeze_immune_wearables", [f"{ID}:serape"])

    # only its outline, like the shield's beside it, and see-through black, so that it suits light and dark inventories
    icon = Image.new("RGBA", (16, 16))
    rows = SLOT.split()
    for y, row in enumerate(rows):
        for x, dot in enumerate(row):
            if dot == "b" and any(rows[y + j][x + i] != "b" for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                icon.putpixel((x, y), (0, 0, 0, 140))
    out = RES / f"assets/{ID}/textures/gui/sprites/container/slot/back.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    icon.save(out)

    for name, art in HOOD.items():
        for lit in (False, True):
            # a thin arrow and its faint shadow, so that it reads on light and dark cloth
            b = Image.new("RGBA", (8, 8))
            for down, colour in ((1, (0, 0, 0, 200 if lit else 120)), (0, (255, 255, 255, 255 if lit else 165))):
                for y, row in enumerate(art):
                    for x, dot in enumerate(row):
                        if dot == "o":
                            b.putpixel((x + 3, y + down), colour)
            b.save(RES / f"assets/{ID}/textures/gui/sprites/hood_{name}{'_lit' if lit else ''}.png")


if __name__ == "__main__":
    main()
