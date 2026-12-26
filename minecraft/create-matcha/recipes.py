#!/usr/bin/env python3
"""Rewrite Create's recipes so they use Matcha's metals.

    recipes.py OUT_DIR MATCHA_DATA CREATE_DATA [AERONAUTICS_DATA ...]

Reads every recipe of Create and Create Aeronautics and writes a datapack
holding only what changes. Matcha's alloys are vanilla items under new names,
so the names are kept in one table here.

Rules, explained in README.md: Steel for the basic tier,
Hepatizon where Create used brass, Electrum in electron tubes, Shakudo and a
found thinking machine in the precision mechanism, Adamant in the wand of
symmetry, silver for zinc. Nothing costs more digging than it did in Create.
"""
import copy
import json
import shutil
import sys
from pathlib import Path

STEEL = "minecraft:resin_brick"
HEPATIZON = "minecraft:phantom_membrane"
SHAKUDO = "minecraft:shulker_shell"
ELECTRUM = "minecraft:heart_of_the_sea"
ADAMANT = "minecraft:netherite_ingot"
RAW_SILVER = "minecraft:prismarine_shard"
SILVER = "minecraft:prismarine_crystals"
FRAGMENT = "minecraft:turtle_scute"
ESTUS_ASH = "minecraft:glowstone_dust"
MACHINE_STEEL = "create:andesite_alloy"
HEPATIZON_SHEET = "create:brass_sheet"
THINKING_MACHINE = "elysium_gear:thinking_machine"
GEAR_MOD = "elysium_gear"

# Any common stone will do: at true scale a region may have no andesite.
STONES = ["minecraft:andesite", "minecraft:cobblestone", "minecraft:cobbled_deepslate", "minecraft:diorite",
          "minecraft:granite", "minecraft:tuff", "minecraft:blackstone"]

# Swapped wherever they are an ingredient.
INGREDIENTS = {
    "#c:ingots/brass": HEPATIZON_SHEET,
    "create:brass_ingot": HEPATIZON_SHEET,
    "#c:nuggets/brass": "minecraft:copper_nugget",
    "create:brass_nugget": "minecraft:copper_nugget",
    "#c:ingots/zinc": SILVER,
    "create:zinc_ingot": SILVER,
    "#c:nuggets/zinc": "#c:nuggets/iron",
}
RESULTS = {
    "create:brass_ingot": HEPATIZON_SHEET,
    "create:brass_nugget": "minecraft:copper_nugget",
    "create:zinc_nugget": "minecraft:iron_nugget",
    "minecraft:emerald": "create:crushed_raw_silver",  # Matcha's emerald is money, and its emerald ore holds silver
}
GONE_ITEMS = ["create:zinc_ingot", "create:zinc_nugget", "create:raw_zinc", "create:crushed_raw_zinc", "create:zinc_block",
              "create:raw_zinc_block", "create:zinc_ore", "create:deepslate_zinc_ore", "create:brass_ingot", "create:brass_nugget"]
GONE = [  # recipes with no sense left in them
    "crafting/materials/andesite_alloy_from_zinc", "mixing/andesite_alloy_from_zinc", "mixing/brass_ingot",
    "crafting/materials/brass_ingot_from_compacting", "crafting/materials/brass_nugget_from_decompacting",
    "crafting/appliances/chain_from_zinc", "crafting/kinetics/encased_chain_drive_from_zinc",
    "crafting/materials/zinc_nugget_from_decompacting", "crafting/materials/zinc_block_from_compacting",
    "crafting/materials/zinc_ingot_from_compacting", "crafting/materials/zinc_ingot_from_decompacting",
    "crafting/materials/raw_zinc", "crafting/materials/raw_zinc_block",
    "smelting/zinc_ingot_from_ore", "smelting/zinc_ingot_from_crushed", "smelting/zinc_ingot_from_raw_ore",
    "blasting/zinc_ingot_from_ore", "blasting/zinc_ingot_from_crushed", "blasting/zinc_ingot_from_raw_ore",
    "splashing/crushed_raw_zinc", "crushing/raw_zinc", "crushing/raw_zinc_block", "crushing/zinc_ore", "crushing/deepslate_zinc_ore",
    "haunting/lapis_recycling",      # turned lapis into silver
    "crushing/prismarine_crystals",  # turned Silver Bullion into quartz
]


def shaped(pattern, key, item, count=1):
    return {"type": "minecraft:crafting_shaped", "category": "misc", "key": key, "pattern": pattern, "result": {"count": count, "id": item}}


def mixing(parts, results, heat="heated"):
    r = {"type": "create:mixing", "ingredients": [i for i, n in parts for _ in range(n)], "results": results}
    return {**r, "heat_requirement": heat} if heat else r


def cooking(kind, src, dst, time):
    return {"type": f"minecraft:{kind}", "cookingtime": time, "experience": 0.1, "ingredient": src, "result": {"count": 1, "id": dst}}


def deploy(item):
    return {"type": "create:deploying", "target": "$ingredient", "ingredient": item, "results": ["$result"]}


NEW = {
    # Basic tier. One Steel is one iron ingot and a little coal. Create asked 0.22 iron for one of these, so one Steel gives 5.
    "create:crafting/materials/andesite_alloy":
        {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": [STEEL, STONES, STONES, STONES], "result": {"count": 5, "id": MACHINE_STEEL}},
    "create:mixing/andesite_alloy": mixing([(STEEL, 1), (STONES, 2)], [{"count": 6, "id": MACHINE_STEEL}], heat=None),
    "create:pressing/iron_ingot": {"type": "create:pressing", "ingredient": STEEL, "results": [{"count": 2, "id": "create:iron_sheet"}]},
    # Second tier. A Hepatizon Alloy holds nine ingots.
    "create:pressing/brass_ingot": {"type": "create:pressing", "ingredient": HEPATIZON, "results": [{"count": 12, "id": HEPATIZON_SHEET}]},
    # Silver and gold make the everyday tube. One Electrum makes them by the half stack.
    "create:crafting/materials/electron_tube":
        shaped(["G", "S", "N"], {"G": "#c:glass_blocks", "S": SILVER, "N": "create:iron_sheet"}, "create:electron_tube", 3),
    "create:crafting/materials/electron_tube_from_electrum":
        shaped(["GGG", "GEG", "NNN"], {"G": "#c:glass_blocks", "E": ELECTRUM, "N": "create:iron_sheet"}, "create:electron_tube", 32),
    # The found part. One thinking machine and one Shakudo make eight, and never fail.
    "create:sequenced_assembly/precision_mechanism": {
        "fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [GEAR_MOD]}],
        "type": "create:sequenced_assembly", "ingredient": THINKING_MACHINE,
        "transitional_item": {"id": "create:incomplete_precision_mechanism"},
        "result": {"count": 8, "id": "create:precision_mechanism"}, "loops": 1,
        "sequence": [deploy(SHAKUDO), deploy("create:cogwheel"), deploy("create:large_cogwheel"), deploy("create:electron_tube"),
                     {"type": "create:pressing", "ingredient": "$ingredient", "results": ["$result"]}]},
    # Matcha's alloys in the mixer, with a chance of a second one: a reason to build the machine.
    "elysium:mixing/steel": mixing([("minecraft:iron_ingot", 4), ("minecraft:coal", 2)], [{"count": 4, "id": STEEL}]),
    "elysium:mixing/hepatizon": mixing([("minecraft:copper_ingot", 7), (SILVER, 1), ("minecraft:gold_ingot", 1)],
                                       [{"id": HEPATIZON}, {"chance": 0.5, "id": HEPATIZON}]),
    "elysium:mixing/shakudo": mixing([("minecraft:copper_block", 4), ("minecraft:gold_block", 2)],
                                     [{"id": SHAKUDO}, {"chance": 0.5, "id": SHAKUDO}]),
    "elysium:mixing/electrum": mixing([("minecraft:gold_ingot", 4), (SILVER, 4), (FRAGMENT, 1)],
                                      [{"id": ELECTRUM}, {"chance": 0.5, "id": ELECTRUM}]),
    # Silver through the crushing line, like the other ores.
    "elysium:crushing/raw_silver": {"type": "create:crushing", "ingredient": RAW_SILVER, "processing_time": 400,
                                    "results": [{"id": "create:crushed_raw_silver"}, {"chance": 0.75, "id": "create:experience_nugget"}]},
    "elysium:smelting/silver_from_crushed": cooking("smelting", "create:crushed_raw_silver", SILVER, 200),
    "elysium:blasting/silver_from_crushed": cooking("blasting", "create:crushed_raw_silver", SILVER, 100),
    "elysium:splashing/crushed_raw_silver": {"type": "create:splashing", "ingredient": "create:crushed_raw_silver",
                                             "results": [{"id": SILVER}, {"chance": 0.5, "id": "minecraft:lapis_lazuli"}]},
    # Raw Estus heals and vanishes when picked up, so a crushed Stabilized Estus gives back its ash.
    "create:crushing/blaze_rod": {"type": "create:crushing", "ingredient": "minecraft:blaze_rod", "processing_time": 100,
                                  "results": [{"count": 5, "id": ESTUS_ASH}]},
}


def swap_in(value):
    if isinstance(value, str):
        return INGREDIENTS.get(value, value)
    if isinstance(value, list):
        return [swap_in(v) for v in value]
    if isinstance(value, dict):
        return {k: swap_in(v) for k, v in value.items()}
    return value


def swap_out(value):
    if isinstance(value, list):
        out = []
        for v in map(swap_out, value):
            if v not in out:
                out.append(v)
        return out
    if isinstance(value, dict):
        value = {k: swap_out(v) for k, v in value.items()}
        if value.get("id") in RESULTS:
            value["id"] = RESULTS[value["id"]]
        return value
    return value


def convert(name, recipe, foods):
    new = {}
    for k, v in recipe.items():
        if k in ("type", "category", "group", "transitional_item", "fabric:load_conditions"):
            new[k] = v
        elif k in ("result", "results", "junks", "fluid_results"):
            new[k] = swap_out(v)
        else:
            new[k] = swap_in(v)
    # Special cases, by recipe.
    short = name.split(":", 1)[1]
    if short.startswith("copycat_"):
        new["ingredient"] = STEEL
        new["result"]["count"] = 8
    if short == "crafting/kinetics/rose_quartz_lamp":
        new["result"]["count"] = 4
    if short.startswith("crushing/asurine"):
        new["results"] = [{"chance": 0.15, "id": "create:crushed_raw_silver"}]
    if short == "mechanical_crafting/wand_of_symmetry":
        new["key"]["B"] = ADAMANT
    if short == "mixing/levitite_blend":
        new["ingredients"] = [i for i in new["ingredients"] if i != "create:zinc_nugget"] + [SILVER]
    # Vanilla food made by Create must be the food Matcha made of it.
    result = new.get("result")
    if isinstance(result, dict) and result.get("id") in foods:
        result["components"] = foods[result["id"]]
    return new


def matcha_foods(data):
    """Plain vanilla foods that Matcha gives its own components."""
    foods = {}
    for f in sorted((data / "matcha" / "recipe" / "food").rglob("*.json")):
        r = json.loads(f.read_text(encoding="utf-8-sig")).get("result", {})
        if isinstance(r, dict) and r.get("components") and r["id"].split(":")[-1] == f.stem:
            foods[r["id"]] = r["components"]
    return foods


def main():
    out, matcha, *sources = map(Path, sys.argv[1:])
    if out.exists():
        shutil.rmtree(out)
    foods = matcha_foods(matcha)

    def write(kind, name, value):
        ns, path = name.split(":")
        p = out / "data" / ns / kind / f"{path}.json"
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(value, indent=2) + "\n")

    seen, changed, fallback = set(), [], None
    for data in sources:
        for f in sorted(data.glob("*/recipe/**/*.json")):
            rel = f.relative_to(data)
            name = f"{rel.parts[0]}:{Path(*rel.parts[2:]).with_suffix('').as_posix()}"
            seen.add(name)
            recipe = json.loads(f.read_text())
            if name == "create:sequenced_assembly/precision_mechanism":
                fallback = copy.deepcopy(recipe)
            if name in NEW or (name.startswith("create:") and name[7:] in GONE):
                continue
            new = convert(name, recipe, foods)
            if new != recipe and not name.startswith("create:"):
                # A sequenced recipe naming an item that isn't there stops the server from starting.
                new = {"fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [name.split(":")[0]]}], **new}
            if new != recipe:
                write("recipe", name, new)
                changed.append(name)
    missing = [g for g in GONE if "create:" + g not in seen] + [n for n in NEW if n.startswith("create:") and n not in seen and "electrum" not in n]
    if missing:
        raise SystemExit(f"Create no longer has: {missing}")
    for name, recipe in NEW.items():
        write("recipe", name, recipe)
    # Without our gear mod there is no found part, so Create's own recipe stands.
    fallback["fabric:load_conditions"] = [{"condition": "fabric:not", "value": {"condition": "fabric:all_mods_loaded", "values": [GEAR_MOD]}}]
    write("recipe", "elysium:sequenced_assembly/precision_mechanism_without_gear", fallback)

    # No zinc in the ground. The feature stays, so biomes that name it still load.
    zinc = json.loads((sources[0] / "create/worldgen/placed_feature/zinc_ore.json").read_text())
    zinc["placement"] = [{"type": "minecraft:count", "count": 0}]
    write("worldgen/placed_feature", "create:zinc_ore", zinc)

    write("tags/item", "c:ingots/brass", {"replace": True, "values": [HEPATIZON]})
    brass = json.loads((sources[0] / "create/advancement/brass.json").read_text().replace("create:brass_ingot", HEPATIZON_SHEET))
    write("advancement", "create:brass", brass)
    write("tags/item", "create:track_nuggets", {"replace": True, "values": ["#c:nuggets/iron"]})
    write("tags/item", "c:hidden_from_recipe_viewers", {"values": GONE_ITEMS})
    meta = {"pack": {"description": "Create, made of Matcha's metals", "min_format": [107, 1], "max_format": [107, 1]},
            "filter": {"block": [{"namespace": "create", "path": p} for g in GONE
                                 for p in (f"recipe/{g}\\.json", f"advancement/recipes/[a-z_]+/{g}\\.json")]}}
    (out / "pack.mcmeta").write_text(json.dumps(meta, indent=2) + "\n")
    print(f"{len(seen)} recipes read, {len(changed)} converted, {len(NEW)} written by hand, {len(GONE)} removed")

    # Nothing may still ask for or give a metal that is gone.
    left = [f"{f.relative_to(out)}" for f in (out / "data").rglob("recipe/**/*.json")
            if any(f'"{g}"' in f.read_text() for g in GONE_ITEMS) and "without_gear" not in f.name]
    if left:
        raise SystemExit("still uses a removed metal: " + ", ".join(left))


if __name__ == "__main__":
    main()
