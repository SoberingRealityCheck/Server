#!/usr/bin/env python3
"""Makes the tack models, the textures and every data file of Elysium Mounts.

usage: make.py [--preview DIR]     needs numpy and pillow; uses ../../elysium-moments/tools/models.py
With MC_CLIENT_JAR set it also remakes the ostler's clothes, which are the leatherworker's and the farmer's recut.
"""
import io, json, os, sys, zipfile
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "elysium-moments/tools"))
from models import Part, build, coat, mix, render  # noqa: E402

RES = HERE.parent / "src/main/resources"
ART, DATA = RES / "assets/elysium_mounts", RES / "data"
ID = "elysium_mounts"


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


# ---- tack: boxes in the space of the animal's body part, sixteenths of a block, y down, facing -z

HIDE, DARK, WOOL, BAND = (124, 78, 45), (74, 44, 27), (126, 52, 42), (206, 176, 120)
hide = coat(31, lambda f, x, y, z: mix(HIDE, DARK, 0.55 if f == "down" else 0.1), 0.07, 0.1)
strap = coat(32, lambda *a: DARK, 0.08)
flap = coat(33, lambda f, x, y, z: mix(HIDE, (160, 108, 66), 0.6), 0.06)
brass = coat(34, lambda *a: (196, 158, 84), 0.05)
iron = coat(35, lambda *a: (150, 150, 152), 0.06)
roll = coat(36, lambda f, x, y, z: DARK if abs(abs(x) - 3.4) < 0.6 else mix((150, 146, 118), (112, 108, 84), 0.5 if f in ("left", "right") else 0), 0.05)
blanket = coat(37, lambda f, x, y, z: BAND if abs(z + 2.4) < 0.6 or abs(z - 5.4) < 0.6 else WOOL, 0.07)


def elk_saddle():
    boxes = [(-5.6, -6.8, -3.5, 11.2, 5, 10, blanket), (-5.7, -6.6, 0.4, 11.4, 12.4, 1.6, strap),
             (-3.4, -8.1, -2.2, 6.8, 1.6, 7.4, hide), (-1.2, -9.8, -2.6, 2.4, 2, 1.4, hide), (-3.2, -9.5, 4.4, 6.4, 2, 1.4, hide)]
    for s in (-1, 1):
        x = 5.7 if s > 0 else -6.3
        boxes += [(x, -7, 0.2, 0.6, 7.6, 2, strap), (x - 0.3, 0.6, -0.1, 1.2, 2, 2.6, iron)]
    return boxes


def bags(half, top, back):
    """Two pouches either side of the rump and a bedroll across it. half: the animal's half width there."""
    boxes = [(-half - 0.2, top - 0.35, back + 1.6, 2 * half + 0.4, 0.6, 2, strap), (-5.4, top - 3.2, back + 1.2, 10.8, 3, 3, roll)]
    for s in (-1, 1):
        x = half if s > 0 else -half - 2.6
        boxes += [(x, top + 1.2, back, 2.6, 6, 5.4, hide), (x - 0.15, top + 0.9, back - 0.15, 2.9, 2.6, 5.7, flap),
                  ((x + 2.5) if s > 0 else (x - 0.3), top + 3, back + 2.1, 0.45, 1.6, 1.2, brass)]
    return boxes


TACK = {"elk_saddle": elk_saddle(), "elk_bags": bags(5, -6.8, 7.4), "horse_bags": bags(5, -8, -0.4)}

# ---- items

LEATHER = {"o": (58, 32, 20), "s": (104, 64, 38), "l": (176, 117, 71), "m": (143, 90, 53), "d": (107, 65, 39), "g": (214, 176, 96)}
POUCHES = """
................
....oooooooo....
...ollllllsso...
..olsoooooosso..
.olso......osso.
oooooo....oooooo
ollllo....ollllo
ollmmo....ollmmo
olmmdo....olmmdo
osoogo....osoogo
ommmgo....ommmgo
ommmdo....ommmdo
ommmdo....ommmdo
omdddo....omdddo
.oooo......oooo.
................"""
SHOE = """
................
..ooo......ooo..
..olmo....omdo..
..olmo....omdo..
.olmo......omdo.
.olno......ondo.
.olmo......omdo.
.olmo......omdo.
.olno......ondo.
.olmmo....ommdo.
..olmo....omdo..
..olnmoooomndo..
...olmmmmmmdo...
....oommmddo....
......oooo......
................"""
IRON = {"o": (53, 53, 53), "l": (236, 236, 236), "m": (182, 182, 182), "d": (127, 127, 127), "n": (68, 68, 68)}


# What an empty slot shows: outlines, one colour, like those for the saddle and the armor beside them.
SHOE_SLOT = """
................
..####....####..
..#..#....#..#..
..#..#....#..#..
.#..#......#..#.
.#..#......#..#.
.#..#......#..#.
.#..#......#..#.
.#..#......#..#.
.#..##....##..#.
..#..#....#..#..
..#...####...#..
...#........#...
....##....##....
......####......
................"""
BAG_SLOT = """
................
....########....
...#........#...
..#..######..#..
.#..#......#..#.
######....######
#....#....#....#
#....#....#....#
#....#....#....#
######....######
#..#.#....#..#.#
#....#....#....#
#....#....#....#
#....#....#....#
.####......####.
................"""


def outline(name, rows):
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows.strip("\n").split("\n")):
        for x, c in enumerate(row):
            if c == "#": img.putpixel((x, y), (27, 21, 17, 255))
    out = ART / f"textures/gui/sprites/container/slot/{name}.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    img.save(out)


def adamant():
    """The colours of Matcha's own Adamant ingot, dark to light."""
    return {"o": (17, 17, 17), "l": (124, 118, 122), "m": (77, 73, 77), "d": (49, 41, 42), "n": (30, 24, 26)}


def item(name, rows, colours, label):
    rows = rows.strip("\n").split("\n")
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (name, [len(r) for r in rows])
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".": img.putpixel((x, y), colours[c] + (255,))
    (ART / "textures/item").mkdir(parents=True, exist_ok=True)
    img.save(ART / f"textures/item/{name}.png")
    put(ART / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{ID}:item/{name}"}})
    put(ART / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{name}"}})
    LANG[f"item.{ID}.{name}"] = label
    return img


LANG = {
    f"entity.{ID}.elk": "Elk",
    f"key.category.{ID}.riding": "Riding",
    f"key.{ID}.whistle": "Whistle for your mount, or pat it",
    f"{ID}.keys": "%s: faster    %s: slower, hold to stop    %s: pat",
    f"{ID}.bags_full": "Empty them to take them off",
    f"{ID}.trust": "Trust: it answers sooner and frightens less. Ride it, and pat it now and then.",
    f"{ID}.balk": "It will not go over. Let go and press %s again to insist",
    f"{ID}.no_answer": "Nothing answers",
    f"{ID}.cannot_come": "It cannot find a way to you",
    f"death.attack.{ID}.trample": "%1$s was trampled by %2$s",
    f"death.attack.{ID}.trample.player": "%1$s was trampled by %2$s",
}


# ---- prayers: made from a Hell-Bound Book, like Matcha's, and drawn as its blessings are: the same book in other colours

BOOK = """
................
........aaa.....
......aabcda....
....eebcfffda...
..aagghfcbifda..
aabdcjhkfcbffda.
abdffcjhkfcffcla
ambcbfcjhgcdlln.
mmobcbfcgpqlror.
mbsobdcdlqtooral
.ubsobllrgjraluu
..ubsoroojjluu..
...ubsorljeu....
....ubllue......
.....uuu........
................"""
PAGES = {"n": (111, 105, 96), "o": (158, 148, 134), "r": (128, 120, 108), "s": (189, 178, 160)}


def book(cover, band, clasp, emblem=()):
    """cover and band: three colours, dark to light. emblem: {(x, y): colour} on top."""
    (c0, c1, c2), (b0, b1, b2) = cover, band
    out = mix(c0, (0, 0, 0), 0.35)
    k = {**PAGES, "a": c0, "m": out, "u": mix(out, (0, 0, 0), 0.3), "l": c0, "d": mix(c0, c1, 0.6), "b": mix(c0, c1, 0.3), "c": c1, "f": c2, "i": mix(c2, (255, 255, 255), 0.12),
         "e": mix(b0, (0, 0, 0), 0.3), "j": b0, "g": b1, "h": mix(b1, b2, 0.5), "k": b2, "p": mix(clasp, (255, 255, 255), 0.45), "q": clasp, "t": mix(clasp, (0, 0, 0), 0.15)}
    return {n: tuple(int(v) for v in c) for n, c in k.items()}, dict(emblem)


W, F = (244, 244, 238), (206, 212, 220)
PRAYERS = {     # name: figure, who is prayed to, what it may go on, slot, effects, recipe, book
    "long_wind": ("pegasus", "Prayer of Pegasus", "Long Wind", "horseshoes", "feet", ["FCF", "SBS", "F F"],
                  {"F": "minecraft:feather", "C": "minecraft:golden_carrot", "S": "minecraft:sugar"},
                  book(((52, 70, 104), (82, 106, 148), (112, 140, 184)), ((150, 152, 160), (208, 210, 216), (244, 244, 248)), (222, 178, 74),
                       {(11, 1): W, (12, 1): W, (13, 1): F, (10, 2): W, (11, 2): W, (12, 2): F, (13, 2): W, (10, 3): F, (11, 3): W, (12, 3): W, (11, 4): F})),
    "wave_rider": ("poseidon", "Prayer of Poseidon", "Wave Rider", "horseshoes", "feet", ["LNL", "PBP", "L L"],
                   {"L": "minecraft:lily_pad", "N": "minecraft:nautilus_shell", "P": "minecraft:prismarine_crystals"},
                   book(((14, 62, 72), (24, 98, 106), (44, 136, 138)), ((150, 122, 52), (206, 172, 82), (242, 218, 134)), (150, 232, 224),
                        {(10, 1): (242, 218, 134), (12, 1): (242, 218, 134), (14, 1): (242, 218, 134), (10, 2): (206, 172, 82), (11, 3): (206, 172, 82), (12, 2): (242, 218, 134),
                         (12, 3): (206, 172, 82), (13, 3): (206, 172, 82), (14, 2): (206, 172, 82), (12, 4): (150, 122, 52)})),
    "kinship": ("epona", "Prayer of Epona", "Kinship", "saddles", "saddle", ["AHA", "WBW", " H "],
                {"A": "minecraft:apple", "H": "minecraft:hay_block", "W": "minecraft:wheat"},
                book(((86, 58, 28), (128, 90, 44), (164, 122, 64)), ((150, 40, 36), (196, 62, 50), (228, 104, 82)), (238, 200, 96),
                     {(11, 1): (238, 206, 110), (12, 1): (214, 170, 72), (13, 0): (238, 206, 110), (13, 1): (238, 206, 110), (12, 2): (238, 206, 110), (11, 2): (190, 142, 54), (10, 3): (190, 142, 54)})),
    "warhorse": ("bucephalus", "Prayer of Bucephalus", "Warhorse", "saddles", "saddle", ["IGI", "LBL", "I I"],
                 {"I": "minecraft:iron_ingot", "G": "minecraft:gold_ingot", "L": f"#{ID}:bag_leather"},
                 book(((34, 32, 36), (56, 52, 58), (82, 76, 84)), ((104, 18, 18), (152, 30, 28), (196, 54, 44)), (204, 160, 70),
                      {(7, 5): (204, 160, 70), (10, 4): (204, 160, 70), (8, 6): (232, 196, 110)})),
    "shelter": ("chiron", "Prayer of Chiron", "Shelter", "saddles", "saddle", ["HAH", "LBL", "H H"],
                {"A": "minecraft:golden_apple", "H": "minecraft:honeycomb", "L": f"#{ID}:bag_leather"},
                book(((40, 72, 40), (62, 104, 58), (92, 138, 80)), ((170, 160, 132), (214, 204, 174), (242, 236, 212)), (196, 98, 74),
                     {(11, 1): (112, 164, 84), (12, 1): (142, 192, 104), (12, 2): (112, 164, 84), (13, 1): (112, 164, 84), (11, 3): (84, 130, 66)})),
}


def blessing(name, model, count=None):
    out = {"id": "minecraft:enchanted_book", "components": {
        "minecraft:stored_enchantments": {f"{ID}:{name}": 1}, "minecraft:item_name": {"translate": f"item.kleispack.{'ofuda' if model else 'blessing'}"},
        "minecraft:lore": [{"translate": f"item.{ID}.blessing.{PRAYERS[name][0]}", "color": "dark_gray", "italic": False}],
        "minecraft:item_model": model or f"{ID}:blessing_{PRAYERS[name][0]}"}}
    return out


def prayers():
    icons = []
    tag(f"{ID}/tags/item/horseshoes.json", [f"{ID}:iron_horseshoes", f"{ID}:adamant_horseshoes"])
    tag(f"{ID}/tags/item/saddles.json", ["minecraft:saddle"])
    for name, (who, title, label, on, slot, grid, key, (colours, emblem)) in PRAYERS.items():
        icon = item(f"blessing_{who}", BOOK, colours, title)
        for at, c in emblem.items(): icon.putpixel(at, tuple(c) + (255,))
        icon.save(ART / f"textures/item/blessing_{who}.png")
        icons.append(icon)
        del LANG[f"item.{ID}.blessing_{who}"]
        LANG[f"item.{ID}.blessing.{who}"], LANG[f"enchantment.{ID}.{name}"] = title, label
        effects = {}
        if name == "shelter":        # four hundredths a point: two fifths of all harm
            effects = {"minecraft:damage_protection": [{"effect": {"type": "minecraft:add", "value": 10}, "requirements": {"condition": "minecraft:damage_source_properties",
                "predicate": {"tags": [{"expected": False, "id": "minecraft:bypasses_invulnerability"}]}}}]}
        put(DATA / ID / f"enchantment/{name}.json", {"description": {"translate": f"enchantment.{ID}.{name}"}, "supported_items": f"#{ID}:{on}", "weight": 1, "max_level": 1, "anvil_cost": 0,
            "min_cost": {"base": 1, "per_level_above_first": 0}, "max_cost": {"base": 15, "per_level_above_first": 0}, "slots": [slot], "effects": effects})
        put(DATA / ID / f"recipe/blessing/{name}.json", {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": grid,
            "key": {**key, "B": "minecraft:enchanted_book"}, "result": blessing(name, None)})
    # Taught as Matcha teaches its own: by making the first Hell-Bound Book.
    put(DATA / ID / "advancement/recipe_unlocks/prayers.json", {"parent": "minecraft:recipes/root", "criteria": {"made_hell_bound_book": {"trigger": "minecraft:recipe_crafted",
        "conditions": {"recipe_id": "matcha:blessing/hell_bound_book"}}}, "rewards": {"recipes": [f"{ID}:blessing/{n}" for n in PRAYERS]}})
    return icons


# ---- the ostler: a villager at a hay bale. Emeralds are Matcha's Obols, and poisonous potatoes its Crystal Hearts.

def ostler():
    obol = lambda n: {"id": "minecraft:emerald", "count": n}
    good = lambda name, n=1: {"id": name if ":" in name else f"{ID}:{name}", "count": n}
    heart = lambda n: {"id": "minecraft:poisonous_potato", "count": n, "components": {"minecraft:item_model": "matcha:heart_container",
        "minecraft:item_name": {"translate": "item.kleispack.crystal_heart"}, "minecraft:rarity": "rare", "minecraft:enchantment_glint_override": True}}
    # An obol must never buy more of a thing than the ostler, or anyone, pays an obol for: ../tools/trade_check.py looks for that. A Hero of
    # the Village sells at up to 55% off, so six bales can become three.
    trades = [
        [("buys_hay", good("minecraft:hay_block", 6), None, obol(1), 16, 5), ("hay", obol(1), None, good("minecraft:hay_block", 3), 999, 10), ("lead", obol(1), None, good("minecraft:lead", 2), 999, 10)],
        [("saddle", obol(3), None, good("minecraft:saddle"), 999, 30), ("saddlebags", obol(2), None, good("saddlebags"), 999, 30)],
        [("golden_carrot", obol(2), None, good("minecraft:golden_carrot", 3), 999, 30), ("iron_horseshoes", obol(4), None, good("iron_horseshoes"), 999, 30)],
        [(n, obol(8), heart(1), blessing(n, "matcha:ofuda"), 999, 60) for n in ("kinship", "long_wind")],
        [(n, obol(12), heart(1), blessing(n, "matcha:ofuda"), 999, 60) for n in ("wave_rider", "warhorse", "shelter")]]
    for level, offers in enumerate(trades, 1):
        for name, wants, more, gives, uses, xp in offers:
            put(DATA / ID / f"villager_trade/ostler/{level}/{name}.json", {"wants": wants, **({"additional_wants": more} if more else {}), "gives": gives, "given_item_modifiers": [],
                "max_uses": uses, "reputation_discount": 0, "xp": xp})
        tag(f"{ID}/tags/villager_trade/ostler/level_{level}.json", [f"{ID}:ostler/{level}/{o[0]}" for o in offers])
        put(DATA / ID / f"trade_set/ostler/level_{level}.json", {"amount": float(len(offers)), "random_sequence": f"{ID}:trade_set/ostler/level_{level}", "trades": f"#{ID}:ostler/level_{level}"})
    tag("minecraft/tags/point_of_interest_type/acquirable_job_site.json", [f"{ID}:ostler"])
    tag(f"{ID}/tags/entity_type/scares.json", ["minecraft:wolf"], [f"naturalist:{a}" for a in ("bear", "black_bear", "snake", "lion", "tiger", "alligator", "komodo_dragon")])
    LANG[f"entity.{ID}.villager.ostler"] = "Ostler"


def clothes():
    """The leatherworker's apron under the farmer's straw hat, in greens and browns of its own."""
    jar = os.environ.get("MC_CLIENT_JAR")
    if not jar: return
    with zipfile.ZipFile(jar) as z:
        for kind in ("villager", "zombie_villager"):
            at = f"assets/minecraft/textures/entity/{kind}/profession/"
            apron, straw = (Image.open(io.BytesIO(z.read(f"{at}{n}.png"))).convert("RGBA") for n in ("leatherworker", "farmer"))
            out = apron.copy()
            for img, tint, box in ((apron, (0.82, 0.92, 0.62), (0, 0, 64, 64)), (straw, (0.62, 0.55, 0.5), None)):
                for x in range(64):
                    for y in range(64):
                        r, g, b, a = img.getpixel((x, y))
                        hat = x >= 32 and y < 20 or x >= 30 and y >= 47
                        if a and (box or hat): out.putpixel((x, y), tuple(min(255, int(v * t)) for v, t in zip((r, g, b), tint)) + (a,))
            to = ART / f"textures/entity/{kind}/profession/ostler.png"
            to.parent.mkdir(parents=True, exist_ok=True)
            out.save(to)
            to.with_suffix(".png.mcmeta").write_bytes(z.read(f"{at}farmer.png.mcmeta"))


def shaped(name, pattern, key):
    put(DATA / ID / f"recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "equipment", "key": key, "pattern": pattern, "result": {"id": f"{ID}:{name}"}})


def pace_mark():
    """A horseshoe seven wide, pale so that the game can tint it, with its own dark edge."""
    rows = ["eWeeeWe", "WWe.eWW", "WWe.eWW", "WWe.eWW", "WWWeWWW", "eWWWWWe", ".eeeee."]
    img = Image.new("RGBA", (7, 7))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".": img.putpixel((x, y), (255, 255, 255, 255) if c == "W" else (40, 34, 30, 200))
    to = ART / "textures/gui/sprites/hud/pace.png"
    to.parent.mkdir(parents=True, exist_ok=True)
    img.save(to)
    # Trust: hearts with a pale edge, so that they show on a dark horse as well as on a light menu.
    rows = [".ee...ee.", "eppeeeppe", "epwpppppe", "epppppppe", ".epppppe.", "..epppe..", "...epe...", "....e...."]
    for name, fill in (("trust", {"e": (92, 24, 30, 255), "p": (226, 66, 74, 255), "w": (255, 190, 186, 255)}),
                       ("trust_empty", {"e": (196, 176, 160, 230), "p": (48, 34, 34, 190), "w": (48, 34, 34, 190)})):
        img = Image.new("RGBA", (9, 8))
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                if c != ".": img.putpixel((x, y), fill[c])
        img.save(to.with_name(name + ".png"))


def tag(path, values, optional=()):
    put(DATA / path, {"values": list(values) + [{"id": o, "required": False} for o in optional]})


def data():
    # Matcha has two leathers: rabbit hide (its Tattered Leather, the early one) and leather.
    tag(f"{ID}/tags/item/bag_leather.json", ["minecraft:leather", "minecraft:rabbit_hide"])
    shaped("saddlebags", ["LSL", "L L", "LLL"], {"L": f"#{ID}:bag_leather", "S": "minecraft:string"})
    shaped("iron_horseshoes", ["# #", "# #", " # "], {"#": "minecraft:iron_ingot"})
    put(DATA / ID / "recipe/adamant_horseshoes.json", {"type": "minecraft:crafting_shapeless", "category": "equipment",
        "ingredients": [f"{ID}:iron_horseshoes", "minecraft:netherite_ingot"], "result": {"id": f"{ID}:adamant_horseshoes"}})
    tag(f"{ID}/tags/item/elk_food.json", ["minecraft:hay_block", "minecraft:wheat", "minecraft:apple", "minecraft:carrot", "minecraft:sweet_berries"])
    tag(f"{ID}/tags/block/road.json", ["minecraft:dirt_path"], [f"elysium_atlas:{a}_asphalt" for a in ("dark", "worn", "bleached")])
    for t in ("can_equip_saddle", "can_float_while_ridden", "dismounts_underwater"): tag(f"minecraft/tags/entity_type/{t}.json", [f"{ID}:elk"])
    put(DATA / ID / "damage_type/trample.json", {"message_id": f"{ID}.trample", "exhaustion": 0.1, "scaling": "never"})
    tag("minecraft/tags/damage_type/no_knockback.json", [f"{ID}:trample"])       # Company pushes them itself
    count = lambda lo, hi: [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}},
                            {"function": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting", "count": {"type": "minecraft:uniform", "min": 0, "max": 1}}]
    put(DATA / ID / "loot_table/entities/elk.json", {"type": "minecraft:entity", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:leather", "functions": count(1, 3)}]},
        {"rolls": 1, "entries": [{"type": "minecraft:loot_table", "value": "naturalist:entities/deer"}]}]})


if __name__ == "__main__":
    out = Path(sys.argv[sys.argv.index("--preview") + 1]) if "--preview" in sys.argv else None
    if out: out.mkdir(parents=True, exist_ok=True)
    for name, boxes in TACK.items():
        root = Part("root", parts=[Part("body", boxes=boxes)])
        shape, sheet, spots = build(name, root, 64)
        put(ART / f"geo/{name}.json", shape)
        (ART / "textures/entity").mkdir(parents=True, exist_ok=True)
        Image.fromarray(sheet).save(ART / f"textures/entity/{name}.png")
        if out: render(root, sheet, spots, 0.75, 0.4, 14).save(out / f"{name}.png")
    outline("horseshoes", SHOE_SLOT); outline("saddlebags", BAG_SLOT)
    icons = [item("saddlebags", POUCHES, LEATHER, "Saddlebags"), item("iron_horseshoes", SHOE, IRON, "Iron Horseshoes"),
             item("adamant_horseshoes", SHOE, adamant(), "Adamant Horseshoes")]
    pace_mark()
    data()
    icons += prayers()
    ostler()
    clothes()
    put(ART / "lang/en_us.json", LANG)
    if out:
        board = Image.new("RGBA", (18 * len(icons) + 2, 20), (139, 139, 139, 255))
        for i, icon in enumerate(icons): board.alpha_composite(icon, (2 + i * 18, 2))
        board.resize((board.width * 12, board.height * 12), Image.NEAREST).save(out / "items.png")
    print("wrote", ART, "and", DATA)
