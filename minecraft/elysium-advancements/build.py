#!/usr/bin/env python3
"""Write ../overrides/mods/elysium_advancements.jar: the Elysium advancement tab.

A Fabric mod with data, a few icons and no code. It is a jar and not a datapack because world/datapacks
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

import icons

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "overrides" / "mods" / "elysium_advancements.jar"
BIOMES = HERE.parent / "elysium-atlas" / "src" / "main" / "resources" / "data" / "elysium" / "worldgen" / "biome"
VERSION = "0.7.1"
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

# Regions the current map does not reach (North America only). Their entries stay written below and are left
# out of the jar, and out of the grand tour. Empty this set when the world covers them again.
UNREACHABLE = {"alps", "japan"}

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


def crafted(recipe):
    return crit("recipe_crafted", recipe_id=recipe)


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


# --- grass ------------------------------------------------------------------
# What Matcha makes tinder from, with two sticks. Only a hoe or shears bring them home.
TINDER = ["minecraft:short_grass", "minecraft:fern", "minecraft:bush"]


def turf():
    """The game's own table for grass blocks, plus a handful of grass when dug with a hoe.

    Most of the tall grass in sight is drawn on the grass block by elysium_grass and is no block of its own, so
    this is what a hoe finds when a player swings at it. It never fails, unlike a real plant, which gives wheat seeds
    one time in eight."""
    hoe = {"condition": "minecraft:match_tool", "predicate": {"items": "#minecraft:hoes"}}
    silk = {"condition": "minecraft:match_tool", "predicate": {"predicates": {"minecraft:enchantments": [
        {"enchantments": "minecraft:silk_touch", "levels": {"min": 1}}]}}}

    def item(name, *conditions):
        return {"type": "minecraft:item", "name": name, **({"conditions": list(conditions)} if conditions else {})}

    def first_of(*children, conditions=()):
        return {"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": list(children)}],
                **({"conditions": list(conditions)} if conditions else {})}

    return {"type": "minecraft:block", "random_sequence": "minecraft:blocks/grass_block", "pools": [
        first_of(item("minecraft:grass_block", silk), item("minecraft:dirt", {"condition": "minecraft:survives_explosion"})),
        first_of(item("minecraft:short_grass"), conditions=[hoe])]}


# --- icons ------------------------------------------------------------------
# An icon is an item id, or one of these. Both only change how a sheet of paper is drawn, so a missing
# mod or picture costs the icon and not the advancement.


def looks_like(model):
    """Any item model by id."""
    return {"id": "minecraft:paper", "components": {"minecraft:item_model": model}}


def drawn(name):
    """One of our own pictures, from icons.py."""
    if name not in icons.ICONS:
        raise SystemExit(f"no icon {name} in icons.py")
    return looks_like(f"{NS}:icon/{name}")


CARBON_GLIDER = {"id": "reliable_gliders:glider", "components": {"minecraft:custom_model_data": {"strings": ["carbon"]}}}

# --- the tab ----------------------------------------------------------------
# key, parent, title, description, icon, frame, mods it needs, criteria.
# Criteria are all required. Collection criteria are named by what they record (an entity id, a region),
# so a guidebook can read them from the player's advancement progress.

START = "trail/field_guide"  # the entry every branch grows from

# The game draws one row for every entry that has nothing after it, and shows entries two steps past a finished one.
# So a branch is a chain, easiest first: a new entry goes at the end of (or inside) the chain it fits, not straight on START.
# A chain is only an order of appearance. Any entry can be earned at any time, and earning it shows all those before it.
# MAX_ROWS by MAX_COLUMNS is what fits on a 1080p screen at GUI scale 3 without dragging; the build stops past it.
MAX_ROWS, MAX_COLUMNS = 9, 8

ADVANCEMENTS = [
    ("root", None,
     "Elysium", "", "minecraft:mossy_cobblestone", "task", [],
     {"tick": crit("tick")}),

    # The first two. Everything else hangs off the second, and the game shows entries two steps ahead, so a new
    # player sees only these until the atlas is made.
    ("trail/atlas", "root",
     "Where Am I???", "Craft a map atlas from a book and a compass",
     "elysium_map:atlas", "task", ["elysium_map"], {"atlas": crafted("elysium_map:atlas")}),
    ("trail/field_guide", "trail/atlas",
     "Dedicated Journalist", "Craft the Field Guide from a book and a feather",
     "elysium_guide:guidebook", "task", ["elysium_guide"], {"guide": crafted("elysium_guide:guidebook")}),

    # Off the Atlas and not the Field Guide, so it shows from the start: Matcha's first fire needs it.
    ("trail/touch_grass", "trail/atlas",
     "Touch Grass", "Break tall grass with a hoe, then craft it with two sticks to start a fire",
     "minecraft:tall_grass", "task", [], {"grass": has(TINDER)}),

    # Offering Estus turns the campfire into its own block before the game asks what the ash was used on.
    ("trail/bonfire", "trail/touch_grass",
     "Bonfire Lit",
     "Use Estus Ash on a lit campfire, then touch it with an empty hand to respawn there",
     drawn("bonfire"), "goal", ["elysium_atlas"],
     {"kindled": crit("item_used_on_block", location=[
         {"condition": "minecraft:location_check",
          "predicate": {"block": {"blocks": "elysium_atlas:kindled_campfire"}}},
         {"condition": "minecraft:match_tool", "predicate": {"items": "#elysium_atlas:kindling"}}])}),

    # On the trail
    ("trail/under_the_stars", START,
     "Goodnight, Moon", "Sleep under the open sky",
     "minecraft:green_bed", "task", [],
     {"slept": crit("slept_in_bed", player=[me(location={"can_see_sky": True})])}),

    # Flight
    ("flight/glider", START,
     "Hyah!", "Craft a glider from phantom membranes, leather and sticks",
     "reliable_gliders:glider", "task", ["reliable_gliders"],
     {"built": crafted("reliable_gliders:glider")}),
    ("flight/first_flight", "flight/glider",
     "Airborne", "Glide 30 blocks and land",
     "minecraft:feather", "task", ["reliable_gliders"], {"landed": glide(30)}),
    ("flight/core", "flight/first_flight",
     "Yeet", "Get an Unstable Core from a machine",
     "elysium_thermal:unstable_core", "task", ["elysium_thermal", "reliable_gliders"],
     {"core": has("elysium_thermal:unstable_core")}),
    ("gear/carbon_glider", "flight/core",
     "Patched with Care", "Upgrade your Glider",
     CARBON_GLIDER, "goal", ["elysium_gear", "reliable_gliders"],
     {"glider": crit("inventory_changed", items=[{"items": "reliable_gliders:glider", "predicates": {
         "minecraft:custom_data": {"elysium_carbon": True}}}])}),
    ("flight/long_haul", "gear/carbon_glider",
     "The Long Way Home",
     "Warm air will carry you a very long way",
     "minecraft:wind_charge", "goal", ["reliable_gliders"], {"landed": glide(500)}),

    # Ruins
    ("ruins/city", START,
     "Ozymandias", "Look on my works, ye Mighty, and despair.",
     drawn("tower"), "task", [], {"entered": crit("location", player=[IN_CITY])}),
    ("ruins/warp_station", "ruins/city",
     "Access Control", "A path upwards",
     "minecraft:ender_eye", "goal", [],
     {"console": crit("any_block_use", location=[{"condition": "minecraft:location_check",
                                                   "predicate": {"block": {"blocks": "minecraft:end_portal_frame"}}}])}),
    # Two steps below the city, so it shows only once the city is found (the game reveals two steps ahead).
    ("ruins/observation_deck", "ruins/warp_station",
     "Perch", "Stand on a ruined tower above Y 200",
     drawn("perch"), "goal", [], {"climbed": stand(200, IN_CITY)}),

    # Old world gear. Loaded only once elysium_gear is in the pack.
    ("gear/carbon", "ruins/city",
     "Loose Threads",
     "Get carbon fiber",
     "elysium_gear:carbon_fiber", "task", ["elysium_gear"], {"carbon": has("elysium_gear:carbon_fiber")}),
    ("gear/thinking", "gear/carbon",
     "Hello World", "It's still humming!",
     "elysium_gear:thinking_machine", "task", ["elysium_gear"],
     {"thinking": has("elysium_gear:thinking_machine")}),
    ("gear/hook", "gear/carbon",
     "Of Course I Put A Grappling Hook In This Game", "i had no choice",
     "elysium_gear:grappling_hook", "task", ["elysium_gear"], {"hook": has("elysium_gear:grappling_hook")}),
    ("gear/books", "gear/hook",
     "Antiques", "Get a very Old upgrade...",
     "minecraft:enchanted_book", "task", ["elysium_gear"],
     {"book": crit("inventory_changed", items=[{"items": "minecraft:enchanted_book", "predicates": {
         "minecraft:stored_enchantments": [{"enchantments": [
             "elysium_gear:force_shield", "elysium_gear:longshot", "elysium_gear:emp"]}]}}])}),
    ("gear/pet_drone", "gear/thinking",
     "Reprogrammed", "a new friend?",
     "elysium_sentry:pet_drone", "goal", ["elysium_gear", "elysium_sentry"],
     {"drone": has("elysium_sentry:pet_drone")}),

    # Loaded only once elysium_kitchen is in the pack.
    ("trail/wild_cooking", "trail/under_the_stars",
     "Whatever's Around",
     "Make a meal from what you find nearby",
     looks_like("elysium_kitchen:stew"), "task", ["elysium_kitchen"],
     {"dish": has([f"elysium_kitchen:{d}" for d in ("stew", "skewer", "flatbread", "trail_cake", "preserve", "tea")])}),

    # Through the spyglass
    ("watch/spyglass", START,
     "Argus",
     "Get a spyglass",
     "minecraft:spyglass", "task", [], {"spyglass": has("minecraft:spyglass")}),
    ("watch/bird", "watch/spyglass",
     "Good Morning, Bird",
     "Observe a bird through a spyglass",
     drawn("songbird"), "task", [], {"bird": spyglass("#elysium:birds")}),
    ("watch/waterside", "watch/bird",
     "Puddle Neighbours",
     "Observe a heron, a duck and a gull",
     looks_like("naturalist:duck_spawn_egg"), "task", ["birdsandflocks"],
     {k: spyglass(f"#elysium:{k}s") for k in ("heron", "duck", "gull")}),
    ("watch/owl", "watch/waterside",
     "Who? Who?", "Observe an owl",
     drawn("owl"), "task", ["birdsandflocks"],
     {"birdsandflocks:dusk_owl": spyglass("birdsandflocks:dusk_owl")}),
    ("watch/life_list", "watch/owl",
     "Everyone's Here",
     "Observe a swift, dove, hoopoe, owl, puffin, penguin, finch, heron, mallard, raven, gull and parakeet",
     "minecraft:writable_book", "challenge", ["birdsandflocks"], {b: spyglass(b) for b in BIRDS_AND_FLOCKS}),
    ("watch/bear", "watch/spyglass",
     "Personal Space", "Observe a bear from at least 20 blocks away",
     looks_like("naturalist:bear_spawn_egg"), "task", [],
     {"bear": spyglass("#elysium:bears", distance={"absolute": {"min": 20}})}),
    ("watch/whale", "watch/bear",
     "A Very Big Sigh", "Watch the open sea for a spout",
     looks_like("naturalist:whale_spawn_egg"), "task", ["naturalist"], {"naturalist:whale": spyglass("naturalist:whale")}),
    ("watch/safari", "watch/whale",
     "The Long Grass",
     "Observe an elephant, giraffe, hippo, lion, rhino and zebra",
     looks_like("naturalist:lion_spawn_egg"), "goal", ["naturalist"],
     {f"naturalist:{a}": spyglass(f"naturalist:{a}")
      for a in ("elephant", "giraffe", "hippo", "lion", "rhino", "zebra")}),

    # Regions, nearest to the spawn camp first, and the tour of them all last.
    ("regions/yellowstone", START,
     "Wolf... Quest?", "Up north, the ground still steams",
     "minecraft:wolf_spawn_egg", "task", [], {"yellowstone": region("yellowstone")}),
    ("regions/texas", "regions/yellowstone",
     "Lone Star", "Blue flowers along southern roads",
     drawn("bluebonnet"), "task", [], {"texas": region("texas")}),
    ("regions/northeast", "regions/texas",
     "Old Colonies", "Red leaves and old stone walls, far to the east",
     drawn("maple"), "task", [], {"northeast": region("northeast")}),
    ("regions/grand_tour", "regions/northeast",
     "Postcards",
     "Visit the Northeast, Texas and Yellowstone",
     drawn("postcard"), "challenge", [], {r: region(r) for r in REGIONS if r not in UNREACHABLE}),
    ("trail/thin_air", "regions/grand_tour",
     "Olympian", "The air is thin",
     drawn("summit"), "task", [],
     {"summit": stand(340, {"condition": "minecraft:inverted", "term": IN_CITY})}),
    # The same on the 1:1 Earth, at real heights: the valley floor is near 2000 there and the summit near 4200.
    ("trail/thin_air_earth", "regions/grand_tour",
     "Olympian", "The air is thin",
     drawn("summit"), "task", ["elysium_earth"], {"summit": stand(3650)}),
    ("regions/alps", "regions/grand_tour",
     "Sugared Peaks",
     "Snowy peaks across the eastern ocean",
     "minecraft:spruce_sapling", "task", [], {"alps": region("alps")}),
    ("regions/japan", "regions/grand_tour",
     "Petal Season",
     "Blossoms on islands at the far side of the world",
     "minecraft:cherry_sapling", "task", [], {"japan": region("japan")}),
]


ADVANCEMENTS = [a for a in ADVANCEMENTS if a[0] not in {f"regions/{r}" for r in UNREACHABLE}]


# Secret entries: not drawn on the tab, name and all, until the player has earned them.
HIDDEN = {"trail/thin_air", "trail/thin_air_earth"}

# Entries left out when a mod is there, because it brings its own.
WITHOUT = {"trail/thin_air": "elysium_earth"}


def optional(ids):
    return {"values": [{"id": i, "required": False} for i in ids]}


def files() -> dict[str, dict | bytes]:
    out = {"fabric.mod.json": {
        "schemaVersion": 1, "id": "elysium_advancements", "version": VERSION, "name": "Elysium Advancements",
        "description": "The Elysium advancement tab. No code. On both sides so it also works in singleplayer.",
        "authors": ["Elysium pack"], "license": "MIT", "environment": "*",
        "depends": {"fabricloader": ">=0.19.0", "fabric-api": "*", "minecraft": "~26.2"}}}
    data = f"data/{NS}"
    for name, ids in ENTITY_TAGS.items():
        out[f"{data}/tags/entity_type/{name}.json"] = optional(ids)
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
        if key in WITHOUT:
            adv.setdefault("fabric:load_conditions", []).append({"condition": "fabric:not", "value": {
                "condition": "fabric:all_mods_loaded", "values": [WITHOUT[key]]}})
        if parent:
            adv["parent"] = f"{NS}:{TAB}/{parent}"
        adv["display"] = {"icon": {"id": icon} if isinstance(icon, str) else icon, "title": title, "description": desc, "frame": frame}
        if not parent:
            adv["display"].update(background="minecraft:block/moss_block", show_toast=False, announce_to_chat=False)
        if key in HIDDEN:
            adv["display"]["hidden"] = True
        adv["criteria"] = criteria
        out[f"{data}/advancement/{TAB}/{key}.json"] = adv

    out["data/minecraft/loot_table/blocks/grass_block.json"] = turf()

    assets = f"assets/{NS}"
    for name in icons.ICONS:
        out[f"{assets}/items/icon/{name}.json"] = {
            "model": {"type": "minecraft:model", "model": f"{NS}:item/icon/{name}"}}
        out[f"{assets}/models/item/icon/{name}.json"] = {
            "parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/icon/{name}"}}
        out[f"{assets}/textures/item/icon/{name}.png"] = icons.png(name)
    return out


def size() -> tuple[int, int]:
    """Rows and columns of the tab: entries with nothing after them, and the longest chain."""
    parents = {key: parent for key, parent, *_ in ADVANCEMENTS if key not in WITHOUT}

    def depth(key):
        return 1 + (depth(parents[key]) if parents[key] else 0)

    return len(set(parents) - set(parents.values())), max(map(depth, parents))


def main() -> None:
    if "--list" in sys.argv:
        for key, _, title, desc, _, frame, _, _ in ADVANCEMENTS:
            print(f"| {title} | {desc} | {frame} | `{NS}:{TAB}/{key}` |")
        return
    rows, columns = size()
    if rows > MAX_ROWS or columns > MAX_COLUMNS:
        raise SystemExit(f"the tab would be {rows} rows by {columns} columns, over {MAX_ROWS} by {MAX_COLUMNS}: see START")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as z:
        for name, obj in sorted(files().items()):
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))  # fixed time: same input, same jar
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, obj if isinstance(obj, bytes) else json.dumps(obj, indent=2) + "\n")
    print(f"wrote {OUT} ({OUT.stat().st_size // 1024} KB, {len(ADVANCEMENTS)} advancements, {rows} rows by {columns} columns)")


if __name__ == "__main__":
    main()
