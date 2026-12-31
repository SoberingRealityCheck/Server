#!/usr/bin/env python3
"""Write the mod's textures, models, blockstates, recipes, loot tables and tags into ../src/main/resources. Needs Pillow.

Change them here, not there. Casings, the shaft and the metals' colours come from Create (as our Matcha recolor has them), by name.
"""
import json
import pathlib
import random

from PIL import Image

RES = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS, DATA = RES / "assets/elysium_radio", RES / "data"

C = {k: tuple(int(v[i:i + 2], 16) for i in (0, 2, 4)) + (255,) for k, v in dict(
    # copper, dark to light
    a="5e2f2b", b="8a4634", c="b5624a", d="d9795a", e="f0a07c",
    # steel
    f="2b2a2e", g="45444a", h="66656c", i="8d8c93", j="b9b8bd", k="dedde0",
    # stained wood
    l="2e1c11", m="4a2e1a", n="664223", o="82572f",
    # tube: cold glass, then alight
    p="6d665c", q="978d7c", r="c0b69f", s="c98a2e", t="f2c45c", u="fff1b8",
    # button, dial, needle, porcelain
    v="7c1f1c", w="b83a2c", x="e6dcc0", y="b7a988", z="d8d6cc", Z="f4f3ee", Y="a19f96",
).items()}
CLEAR = (0, 0, 0, 0)


def paint(rows, size=None):
    w, h = size or (max(map(len, rows)), len(rows))
    im = Image.new("RGBA", (w, h), CLEAR)
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key not in " .":
                im.putpixel((x, y), C[key])
    return im


def texture(name, im):
    path = ASSETS / f"textures/{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)


def write(path, what):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(what, indent=2) + "\n")


# Walkie-talkie: the picture in the inventory -------------------------------------------------

ICON = [
    "...........xk...",
    "...........jh...",
    "...........ig...",
    "....fff....ig...",
    "...fRQQf...ig...",
    "...fRQPf...ig...",
    "..aaQQPaaaaiga..",
    "..aeddddddddca..",
    "..anoonnnnnnmav.",
    "..an1xxxxxx2mawv",
    "..anoonnnnnnmav.",
    "..anjiijiijgma..",
    "..anhffhffhfma..",
    "..anjiijiijgma..",
    "..acccccccccba..",
    "...aaaaaaaaaa...",
]
for name, tube in {"": "rqp", "_glowing": "uts"}.items():
    texture("item/walkie_talkie" + name, paint(["".join(
        {"R": tube[0], "Q": tube[1], "P": tube[2], "1": "y", "2": "y"}.get(k, k) for k in row) for row in ICON]))

# Walkie-talkie: the thing in the hand --------------------------------------------------------

SHEET = 32
sheet = Image.new("RGBA", (SHEET, SHEET), CLEAR)
PARTS = {  # name: where on the sheet, and its picture
    "front": (0, 0, ["nononnno", "onnnnnnn", "nnnnnnmn", "nnnnnnnm", "onnnnnnm", "nnnnnmnm", "nmnnnnnm", "nnnnnnmm", "nnmnnnnm", "mnnnnmmm", "nnnnmnmm", "mmnmmmml"]),
    "back": (8, 0, ["nnonnnnm", "niinniim", "nhgnnhgm", "nnnnnnnm", "nnnnnnmm", "onnnmnnm", "nnnnnnnm", "nnmnnnmm", "niinniim", "nhgnnhgm", "nnnnmnmm", "mmmmmmml"]),
    "side": (16, 0, ["onnm", "nnmm", "nnnm", "nnmm", "onnm", "nmnm", "nnnm", "nnmm", "nnnm", "nmmm", "nnnm", "mmml"]),
    "cap": (0, 13, ["eddddddddc", "bbccbccbba"]),
    "captop": (0, 16, ["edddddddddc", "dccccccccccb"[:11], "dcccccccccb", "dcccccccccb", "cbbbbbbbbba"]),
    "horn": (12, 13, ["bddddc", "djgjgb", "dgfgfb", "djgjgb", "dgfgfb", "cbbbba"]),
    "rod": (28, 0, ["k", "j", "i", "h", "j", "i", "h", "g", "i", "h", "g"]),
    "tip": (29, 0, ["kj", "ih"]),
    "button": (29, 3, ["ww", "wv", "vv"]),
    "cold": (20, 13, ["rqq", "rqp", "qpp", "hgf"]),
    "alight": (24, 13, ["utt", "uut", "tts", "hgf"]),
}
for n in range(5):
    dial = [list("yxxxxxy"), list("xyxyxyx"), list("yxxxxxy")]
    for y in range(3):
        dial[y][1 + n if y < 2 else 3] = "v" if y < 2 else "f"
    PARTS[f"dial{n}"] = (8 * (n % 4), 22 + 4 * (n // 4), ["".join(r) for r in dial])
for x, y, rows in PARTS.values():
    sheet.paste(paint(rows), (x, y))
texture("item/walkie_talkie_model", sheet)


def uv(part, w=None, h=None, dx=0, dy=0):
    x, y, rows = PARTS[part]
    w, h = w or len(rows[0]), h or len(rows)
    return [round(v * 16 / SHEET, 4) for v in (x + dx, y + dy, x + dx + w, y + dy + h)]


def box(at, to, glow=0, **faces):
    e = {"from": at, "to": to, "faces": {side: {"uv": f if isinstance(f, list) else uv(f), "texture": "#all"} for side, f in faces.items()}}
    if glow:
        e["light_emission"] = glow
    return e


def around(part, **more):
    return dict({side: part for side in ("north", "south", "east", "west")}, **more)


def walkie(needle, alight):
    tube = "alight" if alight else "cold"
    return [
        box([4, 1, 6], [12, 13, 10], north="front", south="back", east="side", west="side"),
        box([3.5, 12, 5.5], [12.5, 14, 10.5], **around("cap", up="captop", down="captop")),
        box([3.5, 0, 5.5], [12.5, 2, 10.5], **around("cap", up="captop", down="captop")),
        box([5, 2.5, 5.25], [11, 7.5, 6], **around("horn")),
        box([4.5, 8.5, 5.5], [11.5, 11.5, 6], north=f"dial{needle}", up=uv("cap", 7, 1), down=uv("cap", 7, 1, 0, 1), east=uv("cap", 1, 2), west=uv("cap", 1, 2)),
        box([8.5, 14, 6.5], [11.5, 18, 9.5], 13 if alight else 0, **around(tube, up=uv(tube, 3, 3))),
        box([5, 14, 7.5], [6, 25, 8.5], **around("rod")),
        box([4.5, 25, 7], [6.5, 27, 9], **around("tip", up="tip", down="tip")),
        box([3, 7, 7], [4, 10, 9], **around("button", up=uv("button", 2, 1), down=uv("button", 2, 1))),
    ]


HANDS = {
    "thirdperson_righthand": {"rotation": [0, 180, 0], "translation": [0, 2.5, 0.5], "scale": [0.55, 0.55, 0.55]},
    "thirdperson_lefthand": {"rotation": [0, 180, 0], "translation": [0, 2.5, 0.5], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [0, 160, 0], "translation": [-1.5, 2.2, -2], "scale": [0.42, 0.42, 0.42]},
    "firstperson_lefthand": {"rotation": [0, 200, 0], "translation": [-1.5, 2.2, -2], "scale": [0.42, 0.42, 0.42]},
    "head": {"translation": [0, 8, 0]},
    "fixed": {"rotation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
}


def model(name, what):
    write(ASSETS / f"models/{name}.json", what)


for alight in (False, True):
    suffix = "_glowing" if alight else ""
    model("item/walkie_talkie" + suffix, {"parent": "minecraft:item/generated", "textures": {"layer0": f"elysium_radio:item/walkie_talkie{suffix}"}})
    for n in range(5):
        model(f"item/walkie_talkie/hand{n}{suffix}", {"textures": {"all": "elysium_radio:item/walkie_talkie_model", "particle": "elysium_radio:item/walkie_talkie_model"},
                                                     "gui_light": "front", "elements": walkie(n, alight), "display": HANDS})


def is_model(name):
    return {"type": "minecraft:model", "model": f"elysium_radio:item/{name}"}


def glowing(off, on):
    return {"type": "minecraft:condition", "property": "elysium_radio:glowing", "on_true": on, "on_false": off}


def needle(suffix):
    return {"type": "minecraft:range_dispatch", "property": "elysium_radio:needle", "fallback": is_model("walkie_talkie/hand0" + suffix),
            "entries": [{"threshold": n, "model": is_model(f"walkie_talkie/hand{n}{suffix}")} for n in range(1, 5)]}


write(ASSETS / "items/walkie_talkie.json", {"model": {
    "type": "minecraft:select", "property": "minecraft:display_context",
    "cases": [{"when": ["gui", "ground"], "model": glowing(is_model("walkie_talkie"), is_model("walkie_talkie_glowing"))}],
    "fallback": glowing(needle(""), needle("_glowing"))}})

# Mast ------------------------------------------------------------------------------------------


def mast(steel, stains, seed):
    """Two crossed braces to a segment, between corner posts, with a rung where segments meet."""
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16), CLEAR)
    dark, mid, light = (C[k] for k in steel)
    for y in range(16):
        for x, k in ((3, light), (4, mid), (11, mid), (12, dark)):
            im.putpixel((x, y), k)
    for half in (0, 8):
        for n in range(6):
            y = half + 1 + n
            im.putpixel((5 + n, y), light if n % 3 else mid)
            im.putpixel((10 - n, y), mid if n % 3 else dark)
        for x in range(5, 11):
            im.putpixel((x, half), light if half == 0 else mid)
            im.putpixel((x, half + 7), dark)
    for x in (3, 4, 11, 12):
        im.putpixel((x, 0), light)
        im.putpixel((x, 15), dark)
    for x, y in ((4, 3), (4, 12), (11, 3), (11, 12)):
        im.putpixel((x, y), dark)
    for y in range(16):
        for x in range(16):
            if stains and im.getpixel((x, y))[3] and r.random() < 0.5:
                im.putpixel((x, y), C[r.choice(stains)])
    return im


texture("block/antenna_mast", mast("ghj", "", 1))
texture("block/rusted_antenna_mast", mast("lbh", "abbncmg", 7))


def cube(at, to, tex, uvs=None, sides="north south east west up down", glow=0, shade=True):
    e = {"from": at, "to": to, "faces": {s: ({"uv": uvs[s] if isinstance(uvs, dict) else uvs, "texture": tex} if uvs else {"texture": tex}) for s in sides.split()}}
    if glow:
        e["light_emission"] = glow
    if not shade:
        e["shade"] = False
    return e


posts = [cube([x, 0, z], [x + 2, 16, z + 2], "#mast", {**dict.fromkeys(("north", "south", "east", "west"), [3, 0, 5, 16]), "up": [3, 0, 5, 2], "down": [3, 0, 5, 2]})
         for x in (3, 11) for z in (3, 11)]
webs = [cube([5, 0, z], [11, 16, z], "#mast", [5, 0, 11, 16], "north south") for z in (4, 12)] + \
       [cube([x, 0, 5], [x, 16, 11], "#mast", [5, 0, 11, 16], "east west") for x in (4, 12)]
ball = [3, 0, 5, 2]
head = [
    cube([3, 0, 3], [13, 2, 13], "#mast", {**dict.fromkeys(("north", "south", "east", "west"), [3, 0, 13, 2]), "up": [3, 3, 5, 5], "down": [3, 3, 5, 5]}),
    cube([6, 2, 6], [10, 4, 10], "#pot", [2, 2, 6, 4]), cube([6.5, 4, 6.5], [9.5, 6, 9.5], "#pot", [2, 6, 5, 8]),
    cube([7.5, 6, 7.5], [8.5, 23, 8.5], "#wire", [6, 0, 7, 16]),
    cube([1, 13, 7.5], [15, 14, 8.5], "#wire", [0, 6, 14, 7]), cube([7.5, 13, 1], [8.5, 14, 15], "#wire", [0, 6, 14, 7]),
    cube([3, 18, 7.5], [13, 19, 8.5], "#wire", [0, 6, 10, 7]), cube([7.5, 18, 3], [8.5, 19, 13], "#wire", [0, 6, 10, 7]),
] + [cube([x - 1, 12.5, z - 1], [x + 1, 14.5, z + 1], "#wire", ball) for x, z in ((1, 8), (15, 8), (8, 1), (8, 15))]
pot = Image.new("RGBA", (16, 16), C["z"])
for y in range(16):
    for x in range(16):
        pot.putpixel((x, y), C["Z" if y % 4 == 0 else "z" if y % 4 < 3 else "Y"])
texture("block/porcelain", pot)
texture("block/burnt_porcelain", pot.point(lambda v: v))
for kind, wire in (("antenna_mast", "minecraft:block/copper_block"), ("rusted_antenna_mast", "minecraft:block/weathered_copper")):
    tex = {"mast": f"elysium_radio:block/{kind}", "particle": f"elysium_radio:block/{kind}", "pot": "elysium_radio:block/porcelain", "wire": wire}
    model(f"block/{kind}", {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": tex, "elements": posts + webs})
    model(f"block/{kind}_tip", {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": tex, "elements": head})
    write(ASSETS / f"blockstates/{kind}.json", {"variants": {"tip=false": {"model": f"elysium_radio:block/{kind}"}, "tip=true": {"model": f"elysium_radio:block/{kind}_tip"}}})
    write(ASSETS / f"items/{kind}.json", {"model": {"type": "minecraft:model", "model": f"elysium_radio:block/{kind}"}})

# Transmitter -----------------------------------------------------------------------------------

FRONT = [
    "................",
    "................",
    "................",
    "................",
    "..iiiiiiiiiiii..",
    "..ilmllmlmlllg..",
    "..illlllllllmg..",
    "..imlllllllllg..",
    "..illlmllllllg..",
    "..iccccccccccg..",
    "..iokkkkoonoog..",
    "..ikxxxxkooeog..",
    "..ikx1xxknobog..",
    "..ikxx1xkooeog..",
    "..iokkkkonnbng..",
    "..gggggggggggf..",
]
for name, hand in {"transmitter_front": 0, "transmitter_front_lit": 1}.items():
    rows = [list(r) for r in FRONT]
    for y in (12, 13):
        for x in range(16):
            if rows[y][x] == "1":
                rows[y][x] = "x"
    for x, y in (((5, 11), (6, 12), (6, 13)) if hand else ((4, 13), (5, 13), (6, 13))):
        rows[y][x] = "v"
    texture(f"block/{name}", paint(rows, (16, 16)))
coil = Image.new("RGBA", (16, 16), CLEAR)
for y in range(16):
    for x in range(16):
        coil.putpixel((x, y), C["bdec"[x % 4]] if y % 8 else C["a"])
texture("block/coil", coil)
GLASS = {"cold": "rqqp", "alight": "utts", "burnt": "hgff"}
for name, shades in GLASS.items():
    rows = ["hgggggggggggggff"] * 2 + [shades * 4] * 14
    im = paint(rows)
    if name == "alight":
        for n in range(4):
            for y in (6, 7, 8, 9):
                im.putpixel((4 * n + 1, y), C["Z"])
    texture(f"block/tube_{name}", im)

CASE, HOLE = "create:block/andesite_casing", "create:block/gearbox"
for state, glass in {"": "cold", "_lit": "alight", "_burnt": "burnt"}.items():
    glow = 14 if state == "_lit" else 0
    side = dict.fromkeys(("east", "west"), [0, 4, 14, 16])
    model("block/transmitter" + state, {"parent": "minecraft:block/block", "textures": {
        "particle": CASE, "case": CASE, "hole": HOLE, "front": "elysium_radio:block/transmitter_front" + ("_lit" if glow else ""), "coil": "elysium_radio:block/coil",
        "tube": f"elysium_radio:block/tube_{glass}", "steel": "create:block/andesite_block", "pot": "elysium_radio:block/porcelain"}, "elements": [
        cube([2, 0, 2], [14, 12, 16], "#case", {**side, "up": [2, 2, 14, 16], "down": [2, 0, 14, 14]}, "east west up down"),
        cube([2, 0, 2], [14, 12, 2], "#front", [2, 4, 14, 16], "north"),
        cube([2, 0, 16], [14, 12, 16], "#hole", [2, 2, 14, 14], "south"),
        # A shelf for the tubes, a hood over them
        cube([2, 6, 0], [14, 7, 2], "#steel", [2, 0, 14, 1]),
        cube([1, 12, 0], [15, 14, 16], "#steel", {**dict.fromkeys(("north", "south", "east", "west"), [1, 0, 15, 2]), "up": [1, 0, 15, 16], "down": [1, 0, 15, 16]}),
        *[cube([x, 7, 0.5], [x + 2, 11, 2], "#tube", {**dict.fromkeys(("north", "east", "west"), [0, 2, 4, 14]), "up": [0, 6, 4, 8]}, "north east west up", glow) for x in (3.5, 7, 10.5)],
        # Coils on both flanks
        *[cube([x, 1, 4], [x + 2, 11, 14], "#coil", {**dict.fromkeys(("east", "west"), [0, 0, 16, 16]), **dict.fromkeys(("north", "south", "up", "down"), [0, 0, 4, 16])}) for x in (0, 14)],
        cube([4, 14, 4], [12, 15, 12], "#pot", [0, 0, 8, 1]), cube([5, 15, 5], [11, 16, 11], "#pot", [0, 1, 6, 2]),
    ]})
turn = {"north": 0, "east": 90, "south": 180, "west": 270}
write(ASSETS / "blockstates/transmitter.json", {"variants": {
    f"facing={f},lit={str(lit).lower()},tubes={str(whole).lower()}": {"model": "elysium_radio:block/transmitter" + ("_burnt" if not whole else "_lit" if lit else ""), **({"y": y} if y else {})}
    for f, y in turn.items() for lit in (False, True) for whole in (False, True)}})
write(ASSETS / "items/transmitter.json", {"model": {"type": "minecraft:model", "model": "elysium_radio:block/transmitter"}})
(ASSETS / "textures/block/burnt_porcelain.png").unlink()

# Words -----------------------------------------------------------------------------------------

write(ASSETS / "lang/en_us.json", {
    "item.elysium_radio.walkie_talkie": "Walkie-Talkie",
    "item.elysium_radio.walkie_talkie.channel": "Channel %s",
    "item.elysium_radio.walkie_talkie.off": "Switched off",
    "item.elysium_radio.walkie_talkie.is_off": "It is switched off. Sneak and use it to turn the dial.",
    "item.elysium_radio.walkie_talkie.nobody": "nobody in reach",
    "item.elysium_radio.walkie_talkie.one": "one listening",
    "item.elysium_radio.walkie_talkie.many": "%s listening",
    "block.elysium_radio.antenna_mast": "Antenna Mast",
    "block.elysium_radio.rusted_antenna_mast": "Rusted Antenna Mast",
    "block.elysium_radio.transmitter": "Radio Transmitter",
    "block.elysium_radio.transmitter.tubes": "Its tubes have burnt out",
    "block.elysium_radio.transmitter.mast": "No mast stands on it",
    "block.elysium_radio.transmitter.short": "The mast is too short to carry",
    "block.elysium_radio.transmitter.still": "Nothing turns its shaft",
    "block.elysium_radio.transmitter.stressed": "The shaft is too weak to drive it",
    "block.elysium_radio.transmitter.on": "On the air: reaches %s km from %s m above the land",
    "voicechat.elysium_radio.category": "Walkie-Talkies",
})

# Recipes, loot, tags ---------------------------------------------------------------------------


def recipe(name, rows, key, count=1):
    write(DATA / f"elysium_radio/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "misc", "key": key, "pattern": rows,
                                                       "result": {"id": f"elysium_radio:{name}", "count": count}})


TUBE, STEEL, COPPER = "create:electron_tube", "create:iron_sheet", "create:copper_sheet"
recipe("walkie_talkie", ["R T", "CAC", "CSC"], {"R": "minecraft:lightning_rod", "T": TUBE, "C": COPPER, "A": "minecraft:amethyst_shard", "S": STEEL}, 2)
recipe("antenna_mast", ["S S", "SHS", "S S"], {"S": STEEL, "H": "create:shaft"}, 8)
recipe("transmitter", ["TTT", "CKC", " H "], {"T": TUBE, "C": COPPER, "K": "create:andesite_casing", "H": "create:shaft"})



def teach(name, *items):
    """Vanilla's recipe book learns a recipe with the first of its parts in hand."""
    write(DATA / f"elysium_radio/advancement/recipes/{name}.json", {
        "parent": "minecraft:recipes/root",
        "criteria": {f"has_{i.split(':')[1]}": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": i}]}} for i in items},
        "requirements": [[f"has_{i.split(':')[1]}" for i in items]],
        "rewards": {"recipes": [f"elysium_radio:{name}"]}})


teach("walkie_talkie", TUBE, "elysium_radio:rusted_antenna_mast")
teach("antenna_mast", TUBE, "elysium_radio:transmitter", "elysium_radio:rusted_antenna_mast")
teach("transmitter", TUBE, "elysium_radio:walkie_talkie", "elysium_radio:rusted_antenna_mast")

BLOCKS = ["antenna_mast", "rusted_antenna_mast", "transmitter"]
for b in BLOCKS:
    write(DATA / f"elysium_radio/loot_table/blocks/{b}.json", {"type": "minecraft:block", "random_sequence": f"elysium_radio:blocks/{b}", "pools": [
        {"rolls": 1, "conditions": [{"condition": "minecraft:survives_explosion"}], "entries": [{"type": "minecraft:item", "name": f"elysium_radio:{b}"}]}]})


def some(name, low, high, weight):
    return {"type": "minecraft:item", "name": name, "weight": weight, "functions": [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": low, "max": high}}]}


# What the last crew left at the foot of an old tower: enough to see what the place was for.
write(DATA / "elysium_radio/loot_table/chests/tower.json", {"type": "minecraft:chest", "random_sequence": "elysium_radio:chests/tower", "pools": [
    {"rolls": 1, "entries": [some("elysium_radio:walkie_talkie", 1, 1, 1)]},
    {"rolls": {"type": "minecraft:uniform", "min": 1, "max": 2}, "entries": [some("elysium_radio:rusted_antenna_mast", 2, 6, 3), some(TUBE, 1, 3, 3), some("create:shaft", 2, 5, 2), some("create:cogwheel", 1, 3, 1)]},
    {"rolls": {"type": "minecraft:uniform", "min": 1, "max": 3}, "entries": [some("minecraft:paper", 1, 4, 2), some("minecraft:string", 1, 4, 2), some("minecraft:iron_chain", 1, 4, 2), some(COPPER, 1, 3, 2)]},
]})


def tag(path, *values):
    write(DATA / path, {"values": list(values)})


# Made at the Engineering Table, where the pack has one.
write(DATA / "elysium_radio/engineering/radio.json", {"machines": ["elysium_radio:"]})

masts = [f"elysium_radio:{b}" for b in BLOCKS[:2]]
tag("elysium_radio/tags/item/transmitter_tubes.json", {"id": TUBE, "required": False})
tag("minecraft/tags/block/climbable.json", *masts)
tag("minecraft/tags/block/mineable/pickaxe.json", *[f"elysium_radio:{b}" for b in BLOCKS])
tag("create/tags/block/wrench_pickup.json", *masts)
