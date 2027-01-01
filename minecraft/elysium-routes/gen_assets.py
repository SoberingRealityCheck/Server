#!/usr/bin/env python3
"""Writes the two tables' models, recipes and words. Every texture is vanilla's own."""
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
legs = [box((x, 0, z), (x + 3, 12, z + 3), "#leg") for x in (1, 12) for z in (1, 12)]
textures = {"wood": WOOD, "leg": LEG, "particle": WOOD}
put(f"assets/{ID}/models/block/war_table.json", {"parent": "minecraft:block/block", "textures": textures, "elements": [top, *legs]})
put(f"assets/{ID}/models/item/war_table.json", {"parent": "minecraft:block/block", "textures": {**textures, "map": "minecraft:block/cartography_table_top"},
    "elements": [box((0, 12, 0), (16, 14, 16), "#wood", up=True), *legs]})
put(f"assets/{ID}/blockstates/war_table.json", {"variants": {"": {"model": f"{ID}:block/war_table"}}})
put(f"assets/{ID}/items/war_table.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/war_table"}})
put(f"data/{ID}/recipe/war_table.json", {"type": "minecraft:crafting_shaped", "category": "misc", "key": {"C": "#minecraft:coals", "A": "elysium_map:atlas", "R": "minecraft:red_dye", "W": "#minecraft:planks"}, "pattern": ["CAR", "WWW", "W W"], "result": {"id": f"{ID}:war_table"}})
put(f"data/{ID}/advancement/recipes/war_table.json", {"parent": "minecraft:recipes/root", "criteria": {
    "has_connector": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "elysium_walkers:connector_block"}]}},
    "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:war_table"}}}, "requirements": [["has_the_recipe", "has_connector"]], "rewards": {"recipes": [f"{ID}:war_table"]}})
put(f"data/{ID}/loot_table/blocks/war_table.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{ID}:war_table"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
# The sky table: the same legs under a plate of weathered copper with a dark pane let into it.
SKY = {"wood": "minecraft:block/weathered_copper", "leg": LEG, "map": "minecraft:block/polished_deepslate", "particle": "minecraft:block/weathered_copper"}
pane = box((2, 13, 2), (14, 14, 14), "#map", down=False)
pane["faces"] = {"up": pane["faces"]["up"]}
plate = box((0, 12, 0), (16, 13, 16), "#wood")
rims = [box((0, 13, 0), (16, 14, 2), "#wood", down=False), box((0, 13, 14), (16, 14, 16), "#wood", down=False), box((0, 13, 2), (2, 14, 14), "#wood", down=False), box((14, 13, 2), (16, 14, 14), "#wood", down=False)]
pane["from"][1], pane["to"][1] = 13, 13.5
put(f"assets/{ID}/models/block/sky_table.json", {"parent": "minecraft:block/block", "textures": SKY, "elements": [plate, pane, *rims, *legs]})
put(f"assets/{ID}/blockstates/sky_table.json", {"variants": {"": {"model": f"{ID}:block/sky_table"}}})
put(f"assets/{ID}/items/sky_table.json", {"model": {"type": "minecraft:model", "model": f"{ID}:block/sky_table"}})
FLYING = [{"condition": "fabric:all_mods_loaded", "values": ["aeronautics"]}]
put(f"data/{ID}/recipe/sky_table.json", {"fabric:load_conditions": FLYING, "type": "minecraft:crafting_shaped", "category": "misc", "key": {"Q": "minecraft:amethyst_shard", "A": "elysium_map:atlas", "C": "minecraft:copper_ingot", "W": "#minecraft:planks"}, "pattern": ["QAC", "WWW", "W W"], "result": {"id": f"{ID}:sky_table"}})
put(f"data/{ID}/advancement/recipes/sky_table.json", {"fabric:load_conditions": FLYING, "parent": "minecraft:recipes/root", "criteria": {
    "has_burner": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "aeronautics:adjustable_burner"}]}},
    "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ID}:sky_table"}}}, "requirements": [["has_the_recipe", "has_burner"]], "rewards": {"recipes": [f"{ID}:sky_table"]}})
put(f"data/{ID}/loot_table/blocks/sky_table.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{ID}:sky_table"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
put(f"data/{ID}/engineering/routes.json", {"mechs": [f"{ID}:war_table"], "airships": [f"{ID}:sky_table"]})
put("data/minecraft/tags/block/mineable/axe.json", {"replace": False, "values": [f"{ID}:war_table", f"{ID}:sky_table"]})
put(f"assets/{ID}/lang/en_us.json", {
    f"block.{ID}.war_table": "War Table",
    f"gui.{ID}.mech": "%s-legged mech", f"gui.{ID}.far_mech": "Distant mech",
    f"gui.{ID}.march": "March", f"gui.{ID}.march.on": "Halt", f"gui.{ID}.patrol": "Patrol: off", f"gui.{ID}.patrol.on": "Patrol: round and round",
    f"gui.{ID}.pace": "Pace: gear %s", f"gui.{ID}.clear": "Rub out the route (Ctrl+Z brings it back)", f"gui.{ID}.clear.on": "Rub out the route (Ctrl+Z brings it back)", f"gui.{ID}.next": "Next mech", f"gui.{ID}.next.on": "Next mech",
    f"gui.{ID}.nobody": "No mech is standing within 128 blocks",
    f"gui.{ID}.draw": "%s: click the map to draw its route",
    f"gui.{ID}.state.halted": "%1$s: halted, %4$s to go", f"gui.{ID}.state.walking": "%1$s: on its way to stop %2$s of %3$s, %4$s to go",
    f"gui.{ID}.state.searching": "%1$s: looking for a way to stop %2$s of %3$s", f"gui.{ID}.state.blocked": "%1$s: found no way to stop %2$s of %3$s, will try again",
    f"gui.{ID}.state.arrived": "%1$s: arrived", f"gui.{ID}.state.piloted": "%1$s: its pilot has the controls, %4$s to go",
    f"gui.{ID}.state.parked": "%1$s: parked, raise its hull to go on", f"gui.{ID}.state.waiting": "%1$s: out of sight, %4$s to go",
    f"block.{ID}.sky_table": "Sky Table", f"gui.{ID}.ship": "Airship",
    f"gui.{ID}.sky.march": "Set off", f"gui.{ID}.sky.march.on": "Hold where it is", f"gui.{ID}.sky.patrol": "Patrol: off", f"gui.{ID}.sky.patrol.on": "Patrol: round and round",
    f"gui.{ID}.sky.pace": "Pace: %s of 5", f"gui.{ID}.sky.clear": "Clear the route (Ctrl+Z brings it back)", f"gui.{ID}.sky.clear.on": "Clear the route (Ctrl+Z brings it back)", f"gui.{ID}.sky.next": "Next airship", f"gui.{ID}.sky.next.on": "Next airship",
    f"gui.{ID}.sky.nobody": "No airship with a lever or a wheel within 128 blocks", f"gui.{ID}.sky.draw": "%s: click where it should go", f"gui.{ID}.sky.over": "%s over the land",
    f"gui.{ID}.state.learning": "%1$s: trying out its levers, to learn what they do", f"gui.{ID}.state.climbing": "%1$s: climbing, then on to stop %2$s of %3$s",
    f"gui.{ID}.sky.land": "At the last stop: hover", f"gui.{ID}.sky.land.on": "At the last stop: land",
    f"gui.{ID}.sky.view": "Relief view", f"gui.{ID}.sky.view.on": "Map view", f"gui.{ID}.sky.lift": "Drag up or down to set its height, right-click to take it out", f"gui.{ID}.sky.move": "Drag to move it, right-click to take it out",
    f"gui.{ID}.elsewhere": "The map of another dimension: no route can be drawn here",
    f"gui.{ID}.sky.stop": "Drag to move it, turn the wheel to lift it, right-click to take it out",
    f"gui.{ID}.state.sky.blocked": "%1$s: gets no further. No power, too heavy, or caught on something?", f"gui.{ID}.state.sky.arrived": "%1$s: hovering at its last stop",
    f"gui.{ID}.state.landing": "%1$s: coming down at its last stop", f"gui.{ID}.state.landed": "%1$s: landed", f"gui.{ID}.state.no_ground": "%1$s: no flat, dry ground below, so it hovers at its last stop",
    f"gui.{ID}.state.drifting": "%1$s: can't stop, something aboard keeps pushing it, so it circles",
    f"gui.{ID}.state.no_helm": "%1$s: no lever or wheel aboard both pushes and turns it",
    f"gui.{ID}.state.lost": "%1$s: not where it was last seen. Taken apart? Clear its route to forget it", f"gui.{ID}.stop": "Drag to move it, right-click to take it out"})
