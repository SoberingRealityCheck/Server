#!/usr/bin/env python3
"""Writes the mod's recipes, tags, item models, names and the back slot's empty picture. Icons are in ../tools/item_sprites.py."""
import json
from pathlib import Path

from PIL import Image

RES = Path(__file__).resolve().parents[1] / "src/main/resources"
ID = "elysium_cloaks"
# colour of undyed cloth: keep in step with Cut.java
PIECES = {
    "cape": dict(undyed=0xB9A98C, name="Traveler's Cape", lore="Faster with the wind at your back", rows=[" S ", "WWW", "W W"]),
    "cloak": dict(undyed=0x6E5440, name="Mended Cloak", lore="Creatures notice you later, later still when sneaking", rows=["LSL", "WWW", "WWW"]),
    "serape": dict(undyed=0xB98A46, name="Serape", lore="Keeps out the cold, and mends you beside a campfire", rows=["WWW", "S S", "WWW"]),
}
KEYS = {"W": "#minecraft:wool", "S": "minecraft:string", "L": f"#{ID}:cloak_leather"}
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
        write(f"data/{ID}/recipe/{p}.json", {"type": "minecraft:crafting_shaped", "category": "equipment",
              "key": {k: KEYS[k] for k in used}, "pattern": d["rows"], "result": {"id": item}})
        write(f"data/{ID}/recipe/{p}_dyed.json", {"type": "minecraft:crafting_dye", "dye": "#minecraft:dyes",
              "group": f"{p}_dyed", "result": {"id": item}, "target": item})
        for recipe, has in ((p, "#minecraft:wool"), (f"{p}_dyed", item)):
            write(f"data/{ID}/advancement/recipes/{recipe}.json", {
                "parent": "minecraft:recipes/root",
                "criteria": {
                    "has_it": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": has}]}},
                    "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:{recipe}"}}},
                "requirements": [["has_the_recipe", "has_it"]],
                "rewards": {"recipes": [f"{ID}:{recipe}"]}})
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


if __name__ == "__main__":
    main()
