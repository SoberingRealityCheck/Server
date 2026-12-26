#!/usr/bin/env python3
"""Write the city loot tables (src/main/resources/data/elysium_atlas/loot_table/).

Edit the lists or the odds here and run it; the JSON it writes is checked in. PRIZE_ODDS and CURIO_ROLLS are the two
knobs between "curiosities and story" and "useful gear".

Nothing here may skip Matcha's progression: no gems, alloys, divine fragments, Matcha discs, diamonds or ender eyes.
"""
import json
import os

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "src/main/resources/data/elysium_atlas/loot_table")
CURIO_ROLLS = 1          # curiosities in an ordinary stash; hidden (high or deep) ones get one more
PRIZE_ODDS = 1.0         # a prize stash always holds its headline item
# Old-world materials are drawn from item tags, declared empty here. The mod that makes the items adds them to the tags
# (data/elysium_atlas/tags/item/<name>.json, "replace": false), so neither mod needs the other to load.
COMMON_ODDS = 0.5        # an ordinary stash holds some of old_world_common
TEMPLATE_ODDS = 0.7      # a prize stash holds one of old_world_template: about one per city
MATERIAL_TAGS = ("old_world_common", "old_world_rare", "old_world_template")


def item(name, weight=10, lo=1, hi=None, functions=()):
    e = {"type": "minecraft:item", "name": name if ":" in name else "minecraft:" + name, "weight": weight}
    f = list(functions)
    if hi:
        f.append({"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}})
    if f:
        e["functions"] = f
    return e


def ref(table, weight=10):
    return {"type": "minecraft:loot_table", "value": table, "weight": weight}


def from_tag(name, odds=1.0, lo=1, hi=None):
    """A pool holding one of a tag's items with the given odds; empty while the tag is."""
    e = {"type": "minecraft:tag", "name": "elysium_atlas:" + name, "expand": True, "weight": 100}
    if hi:
        e["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}]
    rest = [{"type": "minecraft:empty", "weight": round(100 * (1 / odds - 1))}] if odds < 1 else []
    return pool([e] + rest)


def pool(entries, lo=1, hi=None):
    return {"rolls": {"type": "minecraft:uniform", "min": lo, "max": hi} if hi else lo, "entries": entries}


def components(c):
    return {"function": "minecraft:set_components", "components": c}


def note(title, author, *pages, weight=2):
    return item("written_book", weight, functions=[components({"minecraft:written_book_content": {
        "title": title, "author": author, "pages": list(pages)}})])


def painting(variant, weight=2):
    return item("painting", weight, functions=[components({"minecraft:painting/variant": "minecraft:" + variant})])


# scraps of story; portals were exits (dimension lore)
NOTES = [
    note("Water line", "a tenant", "Marked the stairwell again. Third step this year. Downstairs have moved up with us, and the piano stays where it is."),
    note("Last shift", "night desk", "Nobody relieved me. I locked the front, left the key in the usual place and walked to the gate with the others."),
    note("To whoever", "M.", "We could not carry it all. Take what you need. Leave the music if you can stand to."),
    note("Gate queue", "number 4411", "Day six in line. They say the far side has trees. They say a lot of things. The frame hums all night."),
    note("Roof garden", "the top floor", "Beans did well. Tomatoes did not. The birds took the rest and I find I do not mind."),
    note("Inventory", "stores", "Counted twice. The numbers are right. There is just nobody left to hand them to."),
    note("For June", "Dad", "If you came back: the good tin is where we always hid your birthday things."),
    note("Notice", "building committee", "The lifts will not be repaired. Please stop asking. Please look in on the sixth floor."),
]

DISCS = [item("music_disc_" + d, 2) for d in
         ("13", "cat", "blocks", "chirp", "far", "mall", "mellohi", "stal", "strad", "ward", "wait", "otherside")]
PAINTINGS = [painting(v) for v in ("kebab", "alban", "aztec", "wanderer", "graham", "sea", "sunset", "courbet", "match", "bust", "stage")]
SHERDS = [item(s + "_pottery_sherd", 2) for s in
          ("angler", "archer", "arms_up", "brewer", "explorer", "friend", "heart", "howl", "mourner", "plenty", "shelter", "snort")]
KEEPSAKES = [item("clock", 4), item("compass", 4), item("spyglass", 4), item("goat_horn", 3), item("map", 4, 1, 3),
             item("flower_banner_pattern", 1), item("globe_banner_pattern", 1), item("flower_pot", 4, 1, 2), item("name_tag", 2)]
CURIOS = DISCS + PAINTINGS + SHERDS + KEEPSAKES + NOTES

FOOD = ["canned_apples", "pickled_carrots", "pickled_potatoes", "pickled_mushrooms", "pickled_tomatoes",
        "sweet_berry_jam", "pumpkin_jam", "mead", "honey_ginger_tea", "molasses", "cheese"]
PRESERVES = [ref("matcha:food/matcha/" + f, 3) for f in FOOD]

# what each kind of building leaves behind: (everyday things, rolls, preserves at most)
USES = {
    "home": ([item("string", 8, 1, 4), item("leather", 5, 1, 3), item("candle", 8, 1, 3), item("book", 8, 1, 3),
              item("bone", 4, 1, 3), item("glass_bottle", 6, 1, 3), item("apple", 3, 1, 3), item("white_wool", 5, 2, 6)], (2, 4), 2),
    "shop": ([item("glass_bottle", 8, 2, 6), item("paper", 8, 3, 9), item("torch", 6, 4, 12), item("candle", 6, 2, 5),
              item("white_dye", 3, 2, 6), item("red_dye", 3, 2, 6), item("blue_dye", 3, 2, 6), item("string", 6, 2, 6),
              item("bowl", 4, 1, 4)], (3, 5), 3),
    "office": ([item("paper", 14, 4, 12), item("book", 10, 1, 4), item("ink_sac", 6, 1, 4), item("feather", 6, 1, 4),
                item("copper_ingot", 6, 2, 6), item("redstone", 3, 1, 4), item("writable_book", 4), item("glass_pane", 3, 2, 8)], (2, 4), 1),
    "medical": ([item("glass_bottle", 8, 2, 5), item("string", 8, 2, 6), item("paper", 6, 2, 6), item("honey_bottle", 6, 1, 3),
                 item("glow_berries", 4, 2, 5), item("brown_mushroom", 4, 1, 4), item("red_mushroom", 3, 1, 3), item("shears", 2)], (3, 4), 2),
    "civic": ([item("book", 12, 2, 6), item("paper", 8, 3, 9), item("candle", 8, 2, 6), item("bell", 1), item("bread", 3, 1, 3),
               item("white_banner", 3), item("lantern", 3, 1, 2)], (2, 4), 1),
    "industrial": ([item("copper_ingot", 10, 3, 9), item("iron_nugget", 10, 3, 9), item("coal", 8, 2, 8), item("redstone", 5, 2, 6),
                    item("iron_chain", 4, 2, 6), item("brick", 5, 4, 12), item("flint", 5, 1, 4), item("minecart", 1),
                    item("rail", 3, 4, 12)], (3, 5), 1),
    "station": ([item("torch", 10, 4, 12), item("rail", 8, 4, 16), item("coal", 8, 2, 6), item("iron_nugget", 6, 2, 8),
                 item("paper", 5, 1, 5), item("lantern", 4, 1, 2), item("minecart", 2)], (2, 4), 2),
}
PRIZES = [item("dried_ghast", 3), item("sniffer_egg", 2), item("oxidized_copper_golem_statue", 3), item("saddle", 2),
          item("recovery_compass", 2), item("music_disc_pigstep", 1), item("music_disc_relic", 2), item("music_disc_5", 1)]


def write(path, kind, pools):
    path = os.path.join(OUT, path + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump({"type": "minecraft:" + kind, "pools": pools}, f, indent=1)
        f.write("\n")


def main():
    tags = os.path.join(OUT, "..", "tags", "item")
    os.makedirs(tags, exist_ok=True)
    for name in MATERIAL_TAGS:
        with open(os.path.join(tags, name + ".json"), "w") as f:
            f.write('{"values": []}\n')
    common = [from_tag("old_world_common", COMMON_ODDS, 1, 3)]
    rare = [from_tag("old_world_rare"), from_tag("old_world_template", TEMPLATE_ODDS)]
    for use, (things, rolls, food) in USES.items():
        for suffix, extra in (("", 0), ("_hidden", 1)):
            write("chests/city/" + use + suffix, "chest",
                  [pool(things, rolls[0] + extra, rolls[1] + extra), pool(CURIOS, CURIO_ROLLS + extra), pool(PRESERVES, 0, food)] + common)
    headline = PRIZES + ([{"type": "minecraft:empty", "weight": round(sum(p["weight"] for p in PRIZES) * (1 / PRIZE_ODDS - 1))}]
                         if PRIZE_ODDS < 1 else [])
    write("chests/city/prize", "chest", [pool(headline), pool(CURIOS, 2, 3), pool(PRESERVES, 1, 2)] + rare)
    write("archaeology/city_rubble", "archaeology",
          [pool(SHERDS + [item("brick", 10), item("iron_nugget", 8), item("string", 6), item("bone", 6), item("clock", 1)])])


if __name__ == "__main__":
    main()
