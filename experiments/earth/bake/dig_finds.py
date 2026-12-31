#!/usr/bin/env python3
"""Write the loot tables of buried houses (gen/Dig.java) to src/main/resources/data/elysium_earth/loot_table/archaeology.

A table is what one brushable block may hold, as item: weight. What a house's rooms hold follows from how it ended, so
that its finds agree with each other. "!" marks a thing found worn; "#" an item tag.
"""
import json, pathlib, shutil

POTS = {"burnt": "shelter danger burn mourner", "left": "shelter friend explorer heartbreak", "stayed": "sheaf plenty heart skull"}
FINDS = {
    # Fire took it in the middle of a day: tools lie where they were used.
    "burnt/hearth": {"charcoal": 5, "bowl": 3, "brick": 3, "candle": 1, "iron_nugget": 2},
    "burnt/store": {"charcoal": 5, "glass_bottle": 2, "clay_ball": 2, "wheat": 2, "emerald": 1},
    "burnt/work": {"stone_axe!": 3, "shears!": 3, "charcoal": 3, "flint": 2, "iron_nugget": 3},
    "burnt/sleep": {"charcoal": 4, "leather_boots!": 2, "string": 2, "flower_pot": 2, "name_tag": 1},
    # They packed and went: little is left but what was dropped or forgotten.
    "left/hearth": {"flint_and_steel!": 2, "bowl": 3, "book": 1, "candle": 2},
    "left/store": {"lead": 4, "string": 3, "stick": 3, "wheat_seeds": 2},
    "left/work": {"map": 3, "paper": 3, "compass": 1, "ink_sac": 2, "feather": 2},
    "left/sleep": {"name_tag": 2, "item_frame": 2, "leather_boots!": 2, "goat_horn": 1},
    # They stayed to the last of them.
    "stayed/hearth": {"candle": 4, "bowl": 3, "honeycomb": 2, "glass_bottle": 2},
    "stayed/store": {"wheat_seeds": 4, "beetroot_seeds": 3, "melon_seeds": 2, "pumpkin_seeds": 2, "clay_ball": 2},
    "stayed/work": {"string": 3, "shears!": 3, "brush!": 1, "leather": 2, "stone_hoe!": 3},
    "stayed/sleep": {"book": 2, "candle": 2, "name_tag": 1, "white_wool": 2},
    "grave": {"bone": 4, "gold_nugget": 3, "emerald": 2, "poppy": 3, "name_tag": 1},
    # Parts of the old world stay lucky finds: stashes and buried computers are where they come from.
    "old_world": {"glass_pane": 5, "iron_nugget": 5, "quartz": 3, "redstone": 3, "clock": 1, "#elysium_atlas:old_world_common": 1},
}


def entry(name, weight):
    if name.startswith("#"):
        return {"type": "minecraft:tag", "name": name[1:], "expand": True, "weight": weight}
    made = {"type": "minecraft:item", "name": "minecraft:" + name.rstrip("!"), "weight": weight}
    if name.endswith("!"):
        made["functions"] = [{"function": "minecraft:set_damage", "damage": {"type": "minecraft:uniform", "min": 0.1, "max": 0.5}}]
    return made


out = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/data/elysium_earth/loot_table/archaeology"
shutil.rmtree(out, ignore_errors=True)
tables = dict(FINDS)
for pot in POTS.values():
    for sherd in pot.split():
        tables["sherd/" + sherd] = {sherd + "_pottery_sherd": 1}
for name, finds in tables.items():
    path = out / (name + ".json")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"type": "minecraft:archaeology", "pools": [{"rolls": 1, "entries": [entry(*f) for f in finds.items()]}]}, indent=1) + "\n")
print(f"{len(tables)} tables")
