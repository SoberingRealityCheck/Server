#!/usr/bin/env python3
"""Write ../overrides/mods/elysium_advancements.jar: the Elysium advancement tab.

A Fabric mod with data and no code. It is a jar and not a datapack because world/datapacks
only reaches the server's world; a mod's data also loads in singleplayer.

    python3 elysium-advancements/build.py          write the jar
    python3 elysium-advancements/build.py --list   print the advancements as a table

Edit ADVANCEMENTS below, run this, commit the jar. Python 3 standard library only.
"""
from __future__ import annotations

import json
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "overrides" / "mods" / "elysium_advancements.jar"
BIOMES = HERE.parent / "elysium-atlas" / "src" / "main" / "resources" / "data" / "elysium" / "worldgen" / "biome"
VERSION = "0.1.0"
NS = "elysium"
TAB = "field"  # ids are elysium:field/<key>

# --- things to look at ------------------------------------------------------
# Every entry in a tag is optional, so dropping a mod shrinks the tag and breaks nothing.

BIRDS_AND_FLOCKS = [f"birdsandflocks:{b}" for b in (
    "azure_swift", "cloud_dove", "dune_hoopoe", "dusk_owl", "frost_puffin", "glacier_penguin",
    "grove_finch", "marsh_heron", "river_mallard", "sable_raven", "shore_gull", "verdant_parakeet")]

ENTITY_TAGS = {
    "birds": BIRDS_AND_FLOCKS + [
        "naturalist:bird", "naturalist:duck", "naturalist:ostrich", "naturalist:turkey", "naturalist:vulture",
        "crittersandcompanions:shima_enaga", "ambient_creatures:penguin", "wilderwild:ostrich",
        "wilderwild:penguin", "minecraft:parrot"],
    "herons": ["birdsandflocks:marsh_heron"],
    "ducks": ["birdsandflocks:river_mallard", "naturalist:duck"],
    "gulls": ["birdsandflocks:shore_gull"],
    "bears": ["naturalist:bear", "naturalist:black_bear", "minecraft:polar_bear"],
}

# Region -> RESOLVE ecoregion ids (names: elysium-atlas/variants/db/ecoregions).
REGIONS = {
    "northeast": [328, 338, 339, 347, 393],
    "texas": [332, 363, 384, 390, 391, 401, 437],
    "yellowstone": [367],
    "alps": [689],
    "japan": [666, 670, 671, 682, 683, 698, 699],
}

# --- triggers ---------------------------------------------------------------


def me(**predicate):
    """A condition on the player."""
    return {"condition": "minecraft:entity_properties", "entity": "this",
            "predicate": {f"minecraft:{k}": v for k, v in predicate.items()}}


def crit(trigger, player=None, **conditions):
    if player:
        conditions["player"] = player
    out = {"trigger": f"minecraft:{trigger}"}
    if conditions:
        out["conditions"] = conditions
    return out


def has(items):
    return crit("inventory_changed", items=[{"items": items}])


def spyglass(entity, **extra):
    """Look at an entity through a spyglass, up to 100 blocks away (the game's own limit)."""
    target = {"minecraft:entity_type": entity, **{f"minecraft:{k}": v for k, v in extra.items()}}
    return crit("using_item", item={"items": "minecraft:spyglass"}, player=[
        me(**{"type_specific/player": {"looking_at": target}})])


def glide(blocks):
    """Land at least this far from where the player left the ground, holding a glider."""
    held = {"items": "reliable_gliders:glider"}
    return crit("fall_from_height", distance={"horizontal": {"min": blocks}}, player=[
        {"condition": "minecraft:any_of", "terms": [me(equipment={s: held}) for s in ("mainhand", "offhand", "chest")]}])


def stand(min_y, *more):
    return crit("location", player=[
        me(location={"position": {"y": {"min": min_y}}, "can_see_sky": True}, flags={"is_on_ground": True}), *more])


IN_CITY = me(location={"biomes": "#elysium:ruined_cities"})


def region(name):
    return crit("location", player=[me(location={"biomes": f"#{NS}:region/{name}"})])


# --- the tab ----------------------------------------------------------------
# key, parent, title, description, icon, frame, mods it needs, criteria.
# Criteria are all required. Collection criteria are named by what they record (an entity id, a region),
# so a guidebook can read them from the player's advancement progress.

ADVANCEMENTS = [
    ("root", None, "Elysium", "Go for a walk.", "minecraft:mossy_cobblestone", "task", [],
     {"tick": crit("tick")}),

    # On the trail
    ("trail/backpack", "root", "Packed for the Trail", "Get a traveler's backpack",
     "travelersbackpack:standard", "task", ["travelersbackpack"],
     {"backpack": crit("inventory_changed", items=[{"items": "#elysium:backpacks"}])}),
    ("trail/under_the_stars", "trail/backpack", "Under the Stars", "Go to sleep with nothing overhead",
     "travelersbackpack:green_sleeping_bag", "task", ["travelersbackpack"],
     {"slept": crit("slept_in_bed", player=[me(location={"can_see_sky": True})])}),
    ("trail/atlas", "root", "Paper Trail", "Make a map atlas",
     "elysium_map:atlas", "task", ["elysium_map"], {"atlas": has("elysium_map:atlas")}),
    ("trail/waystone", "trail/atlas", "Waymarker", "Use a waystone",
     "waystones:mossy_andesite_waystone", "task", ["waystones"],
     {"waystone": crit("any_block_use", location=[{"condition": "minecraft:location_check",
                                                   "predicate": {"block": {"blocks": "#waystones:waystones"}}}])}),
    ("trail/thin_air", "root", "Thin Air", "Stand on a mountain above Y 250",
     "minecraft:snow_block", "task", [],
     {"summit": stand(250, {"condition": "minecraft:inverted", "term": IN_CITY})}),

    # Flight
    ("flight/glider", "root", "Some Assembly Required", "Build a glider",
     "reliable_gliders:glider", "task", ["reliable_gliders"],
     {"built": crit("recipe_crafted", recipe_id="reliable_gliders:glider")}),
    ("flight/first_flight", "flight/glider", "Controlled Fall", "Glide 30 blocks and land",
     "minecraft:leather_boots", "task", ["reliable_gliders"], {"landed": glide(30)}),
    ("flight/long_haul", "flight/first_flight", "Long Haul", "Glide 500 blocks without touching down. An Unstable Core can get you high enough",
     "elysium_thermal:unstable_core", "goal", ["elysium_thermal", "reliable_gliders"], {"landed": glide(500)}),

    ("flight/core", "flight/glider", "Bottled Weather",
     "Machines drop Unstable Cores. Throw one at the ground and open your glider in the rising air",
     "elysium_thermal:unstable_core", "task", ["elysium_thermal", "reliable_gliders"],
     {"core": has("elysium_thermal:unstable_core")}),

    # Ruins
    ("ruins/city", "root", "Steel Outlasts Stone", "Walk into a ruined city",
     "minecraft:iron_bars", "task", [], {"entered": crit("location", player=[IN_CITY])}),
    ("ruins/observation_deck", "ruins/city", "Observation Deck", "Stand in the open on a ruined tower, above Y 200",
     "minecraft:lightning_rod", "goal", [], {"climbed": stand(200, IN_CITY)}),

    # Through the spyglass
    ("watch/spyglass", "root", "A Closer Look", "Get a spyglass",
     "minecraft:spyglass", "task", [], {"spyglass": has("minecraft:spyglass")}),
    ("watch/bird", "watch/spyglass", "Birdwatching", "Watch a bird through a spyglass",
     "minecraft:feather", "task", [], {"bird": spyglass("#elysium:birds")}),
    ("watch/waterside", "watch/bird", "Water's Edge", "Watch a heron, a duck and a gull",
     "minecraft:lily_pad", "task", ["birdsandflocks"],
     {k: spyglass(f"#elysium:{k}s") for k in ("heron", "duck", "gull")}),
    ("watch/owl", "watch/bird", "Night Shift", "Watch an owl",
     "minecraft:clock", "task", ["birdsandflocks"],
     {"birdsandflocks:dusk_owl": spyglass("birdsandflocks:dusk_owl")}),
    ("watch/life_list", "watch/waterside", "Life List",
     "Watch a swift, dove, hoopoe, owl, puffin, penguin, finch, heron, mallard, raven, gull and parakeet",
     "minecraft:writable_book", "challenge", ["birdsandflocks"], {b: spyglass(b) for b in BIRDS_AND_FLOCKS}),
    ("watch/bear", "watch/spyglass", "Keep Your Distance", "Watch a bear from at least 20 blocks away",
     "minecraft:sweet_berries", "task", [],
     {"bear": spyglass("#elysium:bears", distance={"absolute": {"min": 20}})}),
    ("watch/whale", "watch/spyglass", "There She Blows", "Watch a whale",
     "minecraft:nautilus_shell", "task", ["naturalist"], {"naturalist:whale": spyglass("naturalist:whale")}),
    ("watch/safari", "watch/bear", "Safari", "Watch an elephant, giraffe, hippo, lion, rhino and zebra",
     "minecraft:acacia_sapling", "goal", ["naturalist"],
     {f"naturalist:{a}": spyglass(f"naturalist:{a}")
      for a in ("elephant", "giraffe", "hippo", "lion", "rhino", "zebra")}),

    # Regions. The hub comes first so all five places show from the start.
    ("regions/grand_tour", "root", "Grand Tour",
     "Set foot in the Northeast, Texas, Yellowstone, the Alps and Japan",
     "minecraft:filled_map", "challenge", [], {r: region(r) for r in REGIONS}),
    ("regions/northeast", "regions/grand_tour", "Old Colonies", "Set foot in the American Northeast",
     "minecraft:pumpkin", "task", [], {"northeast": region("northeast")}),
    ("regions/texas", "regions/grand_tour", "Bluebonnet Country", "Set foot in Texas",
     "minecraft:cornflower", "task", [], {"texas": region("texas")}),
    ("regions/yellowstone", "regions/grand_tour", "Caldera", "Set foot in Yellowstone country",
     "minecraft:magma_block", "task", [], {"yellowstone": region("yellowstone")}),
    ("regions/alps", "regions/grand_tour", "Alpenglow", "Set foot in the Alps",
     "minecraft:spruce_sapling", "task", [], {"alps": region("alps")}),
    ("regions/japan", "regions/grand_tour", "Island Arc", "Set foot in Japan",
     "minecraft:cherry_sapling", "task", [], {"japan": region("japan")}),
]


def optional(ids):
    return {"values": [{"id": i, "required": False} for i in ids]}


def files() -> dict[str, dict]:
    out = {"fabric.mod.json": {
        "schemaVersion": 1, "id": "elysium_advancements", "version": VERSION, "name": "Elysium Advancements",
        "description": "The Elysium advancement tab. Data only. On both sides so it also works in singleplayer.",
        "authors": ["Elysium pack"], "license": "MIT", "environment": "*",
        "depends": {"fabricloader": ">=0.19.0", "fabric-api": "*", "minecraft": "~26.2"}}}
    data = f"data/{NS}"
    for name, ids in ENTITY_TAGS.items():
        out[f"{data}/tags/entity_type/{name}.json"] = optional(ids)
    out[f"{data}/tags/item/backpacks.json"] = optional(
        ["travelersbackpack:standard", "#travelersbackpack:custom_travelers_backpack"])
    out[f"{data}/tags/worldgen/biome/ruined_cities.json"] = optional(
        ["elysium_atlas:ruined_city", "elysium_atlas:drowned_city"])
    for name, ecos in REGIONS.items():
        ids = []
        for e in ecos:
            found = sorted(p.stem for p in (BIOMES / "eco" / str(e)).glob("*.json"))
            if not found:
                raise SystemExit(f"region {name}: no biomes for ecoregion {e} in {BIOMES}")
            ids += [f"elysium:eco/{e}/{b}" for b in found]
        out[f"{data}/tags/worldgen/biome/region/{name}.json"] = optional(ids)

    needs: dict[str, list[str]] = {}
    for key, parent, title, desc, icon, frame, mods, criteria in ADVANCEMENTS:
        # An advancement also needs what its ancestors need, or it would lose its parent.
        needs[key] = sorted(set(mods) | set(needs[parent] if parent else []))
        adv: dict = {}
        if needs[key]:
            adv["fabric:load_conditions"] = [{"condition": "fabric:all_mods_loaded", "values": needs[key]}]
        if parent:
            adv["parent"] = f"{NS}:{TAB}/{parent}"
        adv["display"] = {"icon": {"id": icon}, "title": title, "description": desc, "frame": frame}
        if not parent:
            adv["display"].update(background="minecraft:block/moss_block", show_toast=False, announce_to_chat=False)
        adv["criteria"] = criteria
        out[f"{data}/advancement/{TAB}/{key}.json"] = adv
    return out


def main() -> None:
    if "--list" in sys.argv:
        for key, _, title, desc, _, frame, _, _ in ADVANCEMENTS:
            print(f"| {title} | {desc} | {frame} | `{NS}:{TAB}/{key}` |")
        return
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as z:
        for name, obj in sorted(files().items()):
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))  # fixed time: same input, same jar
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, json.dumps(obj, indent=2) + "\n")
    print(f"wrote {OUT} ({OUT.stat().st_size // 1024} KB, {len(ADVANCEMENTS)} advancements)")


if __name__ == "__main__":
    main()
