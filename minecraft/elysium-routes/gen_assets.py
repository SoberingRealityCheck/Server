#!/usr/bin/env python3
"""Writes the war table's models, recipe and words. Every texture is vanilla's own."""
import json, pathlib
res = pathlib.Path(__file__).resolve().parent / "src/main/resources"
def put(path, data):
    f = res / path; f.parent.mkdir(parents=True, exist_ok=True); f.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")
ID = "elysium_routes"
WOOD, LEG = "minecraft:block/dark_oak_planks", "minecraft:block/stripped_dark_oak_log"
def box(a, b, tex, up=None, down=True):
    x0, y0, z0 = a; x1, y1, z1 = b
    f = {"north": [16 - x1, 16 - y1, 16 - x0, 16 - y0], "south": [x0, 16 - y1, x1, 16 - y0], "west": [z0, 16 - y1, z1, 16 - y0], "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0], "up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0]}
    return {"from": list(a), "to": list(b), "faces": {k: {"uv": v, "texture": "#map" if k == "up" and up else tex} for k, v in f.items() if down or k != "down"}}
top = box((0, 12, 0), (16, 14, 16), "#wood")
for side in ("north", "south", "east", "west"): top["faces"][side]["cullface"] = side
legs = {"nw": box((1, 0, 1), (4, 12, 4), "#leg"), "ne": box((12, 0, 1), (15, 12, 4), "#leg"), "sw": box((1, 0, 12), (4, 12, 15), "#leg"), "se": box((12, 0, 12), (15, 12, 15), "#leg")}
textures = {"wood": WOOD, "leg": LEG, "particle": WOOD}
put(f"assets/{ID}/models/block/war_table_top.json", {"parent": "minecraft:block/block", "textures": textures, "elements": [top]})
for name, leg in legs.items(): put(f"assets/{ID}/models/block/war_table_leg_{name}.json", {"parent": "minecraft:block/block", "textures": textures, "elements": [leg]})
put(f"assets/{ID}/models/item/war_table.json", {"parent": "minecraft:block/block", "textures": {**textures, "map": "minecraft:block/cartography_table_top"},
    "elements": [box((0, 12, 0), (16, 14, 16), "#wood", up=True), *legs.values()]})
corners = {"nw": ("north", "west"), "ne": ("north", "east"), "sw": ("south", "west"), "se": ("south", "east")}
put(f"assets/{ID}/blockstates/war_table.json", {"multipart": [{"apply": {"model": f"{ID}:block/war_table_top"}}, *({"when": {a: "false", b: "false"}, "apply": {"model": f"{ID}:block/war_table_leg_{n}"}} for n, (a, b) in corners.items())]})
put(f"assets/{ID}/items/war_table.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/war_table"}})
put(f"data/{ID}/recipe/war_table.json", {"type": "minecraft:crafting_shaped", "category": "misc", "key": {"C": "#minecraft:coals", "P": "minecraft:paper", "R": "minecraft:red_dye", "W": "#minecraft:planks"}, "pattern": ["CPR", "WWW", "W W"], "result": {"id": f"{ID}:war_table", "count": 2}})
put(f"data/{ID}/advancement/recipes/war_table.json", {"parent": "minecraft:recipes/root", "criteria": {
    "has_connector": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "elysium_walkers:connector_block"}]}},
    "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:war_table"}}}, "requirements": [["has_the_recipe", "has_connector"]], "rewards": {"recipes": [f"{ID}:war_table"]}})
put(f"data/{ID}/loot_table/blocks/war_table.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{ID}:war_table"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
put(f"data/{ID}/engineering/routes.json", {"mechs": [f"{ID}:"]})
put("data/minecraft/tags/block/mineable/axe.json", {"replace": False, "values": [f"{ID}:war_table"]})
put(f"assets/{ID}/lang/en_us.json", {
    f"block.{ID}.war_table": "War Table",
    f"gui.{ID}.mech": "%s-legged mech", f"gui.{ID}.far_mech": "Distant mech",
    f"gui.{ID}.march": "March", f"gui.{ID}.march.on": "Halt", f"gui.{ID}.patrol": "Patrol: off", f"gui.{ID}.patrol.on": "Patrol: round and round",
    f"gui.{ID}.pace": "Pace: gear %s", f"gui.{ID}.clear": "Rub out the route", f"gui.{ID}.clear.on": "Rub out the route", f"gui.{ID}.next": "Next mech", f"gui.{ID}.next.on": "Next mech",
    f"gui.{ID}.nobody": "No mech is standing within 128 blocks",
    f"gui.{ID}.draw": "%s: click the map to draw its route",
    f"gui.{ID}.state.halted": "%1$s: halted, %4$s to go", f"gui.{ID}.state.walking": "%1$s: on its way to stop %2$s of %3$s, %4$s to go",
    f"gui.{ID}.state.searching": "%1$s: looking for a way to stop %2$s of %3$s", f"gui.{ID}.state.blocked": "%1$s: found no way to stop %2$s of %3$s, will try again",
    f"gui.{ID}.state.arrived": "%1$s: arrived", f"gui.{ID}.state.piloted": "%1$s: its pilot has the controls, %4$s to go",
    f"gui.{ID}.state.parked": "%1$s: parked, raise its hull to go on", f"gui.{ID}.state.waiting": "%1$s: out of sight, %4$s to go"})
