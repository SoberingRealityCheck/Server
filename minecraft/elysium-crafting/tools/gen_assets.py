#!/usr/bin/env python3
"""Draw our crafting stations and write their data files into ../src/main/resources. Needs Pillow."""
import json, math, pathlib, random
from PIL import Image

RES = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources"
NS = "elysium_crafting"
WOOD = [(92, 66, 40), (104, 76, 46), (115, 85, 52), (126, 94, 58)]
STEEL = [(62, 66, 74), (88, 94, 104), (118, 125, 136), (160, 167, 176)]
COPPER = [(122, 62, 42), (168, 88, 58), (200, 112, 76), (232, 150, 108)]
BRASS = [(110, 78, 34), (158, 118, 52), (200, 158, 78), (232, 200, 122)]
PALE = [(142, 112, 74), (164, 132, 90), (182, 150, 104), (198, 168, 122)]
CANVAS = [(168, 152, 122), (204, 190, 160), (218, 206, 178), (232, 222, 198)]
BLUE = [(38, 62, 104), (48, 78, 126), (92, 128, 178), (190, 212, 236)]


def write(path, d):
    p = RES / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(d, indent=2) + "\n")


def planks(rng, wood=WOOD):
    """Four boards with a dark seam under each and a butt joint somewhere along it."""
    im = Image.new("RGBA", (16, 16))
    for board in range(4):
        joint, tone = rng.randrange(3, 13), rng.choice((1, 2))
        for y in range(4):
            for x in range(16):
                c = wood[0] if y == 3 or (x == joint and y < 3) else wood[min(3, max(1, tone + rng.choice((-1, 0, 0, 0, 1))))]
                im.putpixel((x, board * 4 + y), (*c, 255))
    return im


def dots(im, colour, *points):
    for x, y in points: im.putpixel((x, y), (*colour, 255))


def box(im, colour, x0, y0, x1, y1):
    dots(im, colour, *((x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)))


def grained(rng, tones):
    """A plain material: short streaks along x, so any box can take its faces from any part of it."""
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        x = 0
        while x < 16:
            tone, run = rng.choice(tones), rng.randrange(2, 6)
            for i in range(x, min(16, x + run)): im.putpixel((i, y), (*tone, 255))
            x += run
    return im


def top(rng):
    im = planks(rng)
    for x0, y0, x1, y1 in ((0, 0, 15, 0), (0, 15, 15, 15), (0, 0, 0, 15), (15, 0, 15, 15)): box(im, STEEL[2], x0, y0, x1, y1)
    for x in (0, 15):
        for y in (0, 15): dots(im, COPPER[2], (x, y))
    dots(im, COPPER[1], (1, 0), (0, 1), (14, 0), (15, 1), (0, 14), (1, 15), (15, 14), (14, 15))
    return im


def edge(rng):
    """The table top's rim, two pixels high at the top of the picture: steel with a copper corner at each end."""
    im = Image.new("RGBA", (16, 16), (*STEEL[1], 255))
    box(im, STEEL[3], 0, 0, 15, 0); box(im, STEEL[1], 0, 1, 15, 1)
    for x in (0, 1, 14, 15): dots(im, COPPER[2], (x, 0)); dots(im, COPPER[1], (x, 1))
    for x in (4, 8, 11): dots(im, STEEL[0], (x, 1))
    return im


def drawers(rng):
    """Two drawer fronts, 6 wide and 6 high, in the top left corner."""
    im = grained(rng, WOOD[:2])
    for y in (0, 3): box(im, WOOD[0], 0, y, 5, y + 2); box(im, WOOD[3], 0, y, 5, y); box(im, WOOD[2], 0, y + 1, 5, y + 1)
    return im


def blueprint(rng):
    """Twice as fine as the rest: a cogwheel in plan and from the side, with measurements. 20 by 16 is used."""
    im = Image.new("RGBA", (32, 32), (*BLUE[1], 255))
    for i in range(1, 20, 3): box(im, (56, 88, 138), i, 0, i, 15)
    for i in range(1, 16, 3): box(im, (56, 88, 138), 0, i, 19, i)
    cx, cy = 6.5, 7.5
    for x in range(14):
        for y in range(16):
            r = math.hypot(x - cx, y - cy); tooth = math.cos(8 * math.atan2(y - cy, x - cx)) > 0
            if 3.9 <= r < (5.9 if tooth else 4.8): dots(im, BLUE[3], (x, y))
            elif 1 <= r < 2: dots(im, BLUE[2], (x, y))
    box(im, BLUE[3], 15, 2, 17, 2); box(im, BLUE[3], 15, 9, 17, 9); box(im, BLUE[3], 15, 2, 15, 9); box(im, BLUE[3], 17, 2, 17, 9); box(im, BLUE[2], 14, 5, 18, 6)
    dots(im, BLUE[2], (14, 12), (15, 12), (16, 12), (17, 12), (18, 12), (14, 14), (15, 14), (17, 14))
    return im


def paper(rng):
    """Rolled-up plans: blue outside, pale at the ends."""
    im = grained(rng, [BLUE[0], BLUE[1]]); box(im, BLUE[3], 0, 12, 15, 15); dots(im, BLUE[1], (1, 13)); return im


def pale_top(rng):
    """A light table top with a brass rim and a ruler inlaid along the front."""
    im = planks(rng, PALE)
    for x0, y0, x1, y1 in ((0, 0, 15, 0), (0, 15, 15, 15), (0, 0, 0, 15), (15, 0, 15, 15)): box(im, BRASS[1], x0, y0, x1, y1)
    for x in range(1, 15, 2): dots(im, BRASS[0], (x, 0))
    return im


def pale_edge(rng):
    im = Image.new("RGBA", (16, 16), (*BRASS[1], 255))
    box(im, BRASS[2], 0, 0, 15, 0); box(im, BRASS[0], 0, 1, 15, 1)
    for x in (1, 7, 8, 14): dots(im, BRASS[3], (x, 0))
    return im


def gauge(rng):
    """An altimeter's face, 8 wide and 8 high in the top left corner."""
    im = Image.new("RGBA", (16, 16), (*BRASS[1], 255))
    for x in range(8):
        for y in range(8):
            r = math.hypot(x - 3.5, y - 3.5); dots(im, CANVAS[3] if r < 3.2 else STEEL[0] if r < 4 else BRASS[2], (x, y))
    dots(im, COPPER[0], (3, 4), (4, 3), (5, 2)); dots(im, STEEL[0], (3, 3), (4, 4))
    return im


def canvas(rng):
    """Sailcloth with a stitched seam."""
    im = grained(rng, CANVAS[1:3])
    for y in (4, 12):
        for x in range(0, 16, 2): dots(im, CANVAS[0], (x, y))
    return im


def plate_top(rng):
    """A scarred steel plate with rivets round it."""
    im = grained(rng, STEEL[1:3])
    for x0, y0, x1, y1 in ((0, 0, 15, 0), (0, 15, 15, 15), (0, 0, 0, 15), (15, 0, 15, 15)): box(im, STEEL[0], x0, y0, x1, y1)
    for x in (1, 5, 10, 14): dots(im, STEEL[3], (x, 1), (x, 14))
    for i in range(4): x, y = rng.randrange(3, 11), rng.randrange(4, 12); dots(im, STEEL[0], (x, y), (x + 1, y + 1), (x + 2, y + 1))
    return im


def hazard(rng):
    """The workshop's rim, 3 high: worn brass and black slanting stripes."""
    im = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            c = BRASS[2] if (x + y) % 6 < 3 else (44, 42, 44)
            dots(im, BRASS[1] if c == BRASS[2] and rng.random() < .25 else c, (x, y))
    return im


def locker(rng):
    """The workshop's front, 14 wide and 8 high: two wide drawers and a grille."""
    im = grained(rng, STEEL[:2])
    for y in (0, 4): box(im, STEEL[0], 0, y, 8, y + 3); box(im, STEEL[1], 1, y + 1, 7, y + 2); box(im, STEEL[2], 0, y, 8, y); box(im, COPPER[2], 3, y + 2, 5, y + 2)
    box(im, STEEL[1], 9, 0, 13, 7)
    for y in (1, 3, 5): box(im, (36, 34, 38), 10, y, 12, y)
    dots(im, COPPER[2], (11, 7))
    return im


TEXTURES = {"top": top, "edge": edge, "drawers": drawers, "blueprint": blueprint, "paper": paper,
            "wood": lambda rng: grained(rng, WOOD[1:]), "dark": lambda rng: grained(rng, WOOD[:2]),
            "steel": lambda rng: grained(rng, STEEL[1:3]), "bright": lambda rng: grained(rng, STEEL[2:]), "copper": lambda rng: grained(rng, COPPER[1:3]),
            "pale_top": pale_top, "pale_edge": pale_edge, "gauge": gauge, "canvas": canvas, "pale": lambda rng: grained(rng, PALE[1:]),
            "brass": lambda rng: grained(rng, BRASS[1:3]), "plate_top": plate_top, "hazard": hazard, "locker": locker, "iron": lambda rng: grained(rng, STEEL[:2])}


def part(frm, to, texture, turn=None, **faces):
    """One box. Faces take the piece of the texture as big as themselves; faces=(texture, uv) overrides one, None drops it."""
    (x0, y0, z0), (x1, y1, z1) = frm, to
    w, h, d = x1 - x0, y1 - y0, z1 - z0
    size = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}
    out = {}
    for n, (face, (u, v)) in enumerate(size.items()):
        if faces.get(face, 0) is None: continue
        name, uv = faces.get(face) or (texture, None)
        at = [(n * 5) % max(1, 17 - math.ceil(u)), (n * 3) % max(1, 17 - math.ceil(v))]
        out[face] = {"uv": uv or [*at, at[0] + u, at[1] + v], "texture": "#" + name}
    e = {"from": list(frm), "to": list(to), "faces": out}
    if turn: e["rotation"] = {"origin": turn[0], "axis": turn[1], "angle": turn[2]}
    return e


def bench():
    """The Engineering Bench: a drafting bench seen from its front, which is north."""
    rim = ("edge", [0, 0, 16, 2])
    parts = [part((0, 10, 0), (16, 12, 16), "wood", north=rim, south=rim, east=rim, west=rim, up=("top", [0, 0, 16, 16]))]
    for x in (1, 12):
        for z in (1, 12):
            parts += [part((x, 1, z), (x + 3, 10, z + 3), "dark", up=None), part((x - .5, 0, z - .5), (x + 3.5, 1.5, z + 3.5), "copper")]
    # Under it: drawers on the right as you stand before it (west), a shelf with rolled plans on the left.
    parts += [part((2, 4, 1.5), (8, 10, 14), "dark", up=None, north=("drawers", [0, 0, 6, 6])),
              part((4, 8, 1), (6, 8.6, 1.5), "copper"), part((4, 5, 1), (6, 5.6, 1.5), "copper"),
              part((8, 2.5, 2), (14, 3.5, 14), "wood"), part((4, 2.5, 7), (8, 3.5, 9), "steel")]
    for x, y, z in ((8.5, 3.5, 3), (10.6, 3.5, 4), (12, 3.5, 2.5), (9.6, 5.4, 3.4)):
        end = ("paper", [0, 12, 2, 14])
        parts.append(part((x, y, z), (x + 1.9, y + 1.9, z + 9), "paper", north=end, south=end))
    # The drawing board leans back; everything on it leans with it.
    lean = ((0, 12, 6), "x", -22.5)
    parts += [part((5.5, 12, 6), (15.5, 13, 14), "wood", lean, up=("blueprint", [10, 8, 0, 0])),
              part((5.5, 13, 5.6), (15.5, 13.6, 6.2), "copper", lean),
              part((8.6, 13, 6.2), (9.4, 13.3, 13.6), "bright", lean), part((6, 13, 12.6), (12, 13.3, 13.4), "bright", lean),
              part((6.5, 12, 11.5), (7.5, 14.2, 12.5), "steel"), part((13.5, 12, 11.5), (14.5, 14.2, 12.5), "steel")]
    # A vise on the front corner, its screw sticking out past the edge.
    parts += [part((1, 12, 1), (4, 12.8, 5), "steel"), part((1, 12.8, 1), (4, 15, 2.2), "bright"), part((1, 12.8, 3.4), (4, 15, 5), "steel"),
              part((2.1, 13.3, -1.2), (2.9, 14.1, 3.4), "copper"), part((.8, 13.4, -1), (4.2, 14, -.4), "bright")]
    # A cogwheel lying behind it: three bars make six teeth.
    for i, angle in enumerate((0, 60, 120)):      # a hair apart in height, or their tops would flicker
        parts.append(part((.4, 12, 10), (5, 12.9 + i * .03, 11.6), "copper", ((2.7, 12, 10.8), "y", angle)))
    parts += [part((1.2, 12, 9.3), (4.2, 13.1, 12.3), "copper"), part((2.2, 13, 10.3), (3.2, 14, 11.3), "steel")]
    return parts


def aviation():
    """The Aviation Station: a light trestle table with a propeller on a test stand, an altimeter and rolled sailcloth."""
    rim = ("pale_edge", [0, 0, 16, 2])
    parts = [part((0, 8, 0), (16, 10, 16), "pale", north=rim, south=rim, east=rim, west=rim, up=("pale_top", [0, 0, 16, 16]))]
    # Two trestles braced crosswise, and a stretcher between them that carries a wing's ribs.
    for x in (1, 13):
        for z in (1, 13): parts += [part((x, 1, z), (x + 2, 8, z + 2), "pale", up=None), part((x - .3, 0, z - .3), (x + 2.3, 1.2, z + 2.3), "brass")]
        parts += [part((x + .6 + i * .3, 4, 1), (x + 1.1 + i * .3, 5.2, 15), "wood", ((x, 4.6, 8), "x", a)) for i, a in enumerate((-22.5, 22.5))]
        parts += [part((x + .3, 3.8, 7.2), (x + 1.7, 5.4, 8.8), "brass")]
    parts += [part((3, 4, 7.5), (13, 5, 8.5), "wood")]
    for x in (4.2, 6.6, 9, 11.4): parts += [part((x, 2.6, 4), (x + .6, 6, 12), "pale")]
    parts += [part((3.8, 6, 5), (12.4, 6.3, 11.5), "canvas")]
    # The stand at the back: a brass arm with a gearbox, and a wooden propeller turned to the front.
    y, x = 15, 8
    parts += [part((6, 10, 10), (10, 11, 14), "brass"), part((7, 11, 11.2), (9, 16.2, 13), "steel"), part((6.4, 13.4, 9.8), (9.6, 16.6, 12), "copper"),
              part((7.2, 14.2, 7.6), (8.8, 15.8, 9.8), "brass")]
    for i, angle in enumerate((45, -45)):
        back = 8.5 + i * .02
        turn = ((x, y, back), "z", angle)
        parts += [part((x - 6.8, y - .6, back), (x + 6.8, y + .6, back + .7), "wood", turn)]
        parts += [part((x - 6.8, y - 1.1, back - .1 + i * .01), (x - 2.6, y + 1.1, back + .5), "pale", turn), part((x + 2.6, y - 1.1, back - .1 + i * .01), (x + 6.8, y + 1.1, back + .5), "pale", turn),
                  part((x - 7.2, y - 1.1, back - .2), (x - 6.5, y + 1.1, back + .8), "copper", turn), part((x + 6.5, y - 1.1, back - .2), (x + 7.2, y + 1.1, back + .8), "copper", turn)]
    # On the table: sailcloth on a roller, its end hanging over the front edge, and the altimeter.
    parts += [part((7, 10, 2.5), (14.5, 12.4, 4.9), "canvas"), part((6.2, 10.8, 3.3), (15.3, 11.6, 4.1), "wood"),
              part((7.5, 10.05, .2), (14, 10.25, 3), "canvas"), part((7.5, 6.5, -.25), (14, 10.25, 0), "canvas", None),
              part((1.6, 10, 2.2), (5.6, 14, 4), "brass", ((3.6, 10, 3), "x", 22.5), north=("gauge", [0, 0, 8, 8])), part((2.4, 10, 4), (4.8, 11, 6), "steel")]
    return parts


def mech():
    """The Mech Workshop: a steel bench on a tool locker, with a mechanical arm holding a claw over a loose foot."""
    rim = ("hazard", [0, 0, 16, 3])
    parts = [part((0, 9, 0), (16, 12, 16), "steel", north=rim, south=rim, east=rim, west=rim, up=("plate_top", [0, 0, 16, 16])),
             part((1, 1, 1.5), (15, 9, 15), "iron", up=None, north=("locker", [0, 0, 14, 8]))]
    for x in (.5, 12.5):
        for z in (.5, 12.5): parts.append(part((x, 0, z), (x + 3, 1.5, z + 3), "copper"))
    # The arm stands at the back on the left: a turntable, a thigh leaning back, a forearm reaching over the bench.
    parts += [part((8.5, 12, 8), (14.5, 13.2, 14), "copper"), part((9.5, 13.2, 9), (13.5, 14.6, 13), "iron"),
              part((10, 14, 10), (13, 20.5, 12), "steel", ((11.5, 14, 11), "x", 22.5)), part((10.9, 14.4, 9.4), (12.1, 19.5, 10), "bright", ((11.5, 14, 11), "x", 22.5)),
              part((9.6, 18.4, 11.8), (13.4, 21.4, 14.8), "brass"),
              part((10.4, 19, 4.2), (12.6, 21, 13), "steel", ((11.5, 20, 13), "x", -12.5)), part((10.9, 21, 6), (12.1, 21.6, 12), "copper", ((11.5, 20, 13), "x", -12.5))]
    parts += [part((9.9, 16.4, 2.6), (13.1, 18.6, 5), "brass"),
              part((9.9, 13.6, 3), (10.7, 16.6, 4.6), "bright", ((10.3, 16.6, 3.8), "z", -14)), part((12.3, 13.6, 3), (13.1, 16.6, 4.6), "bright", ((12.7, 16.6, 3.8), "z", 14))]
    # A mech's foot waiting for its leg: a broad sole, toes, an ankle and a piston.
    parts += [part((1.5, 12, 6.5), (6.5, 13, 13.5), "iron"), part((1.5, 12, 4.6), (2.9, 12.9, 6.5), "copper"), part((3.3, 12, 4.2), (4.7, 12.9, 6.5), "copper"), part((5.1, 12, 4.6), (6.5, 12.9, 6.5), "copper"),
              part((2.5, 13, 8.5), (5.5, 14.6, 12.5), "brass"), part((3.3, 14.6, 9.8), (4.7, 17.2, 11.2), "bright"), part((2.9, 16.4, 9.4), (5.1, 17.6, 11.6), "copper")]
    # A wrench lies in front.
    parts += [part((5.4, 12, 2.2), (9, 12.4, 3), "bright", ((7, 12, 2.6), "y", 22.5)), part((4.4, 12, 1.7), (5.6, 12.5, 3.5), "steel", ((7, 12, 2.6), "y", 22.5))]
    return parts


def model(parts, main):
    used = {f["texture"][1:] for p in parts for f in p["faces"].values()}
    return {"parent": "minecraft:block/block", "textures": {"particle": f"{NS}:block/station_{main}", **{t: f"{NS}:block/station_{t}" for t in TEXTURES if t in used}}, "elements": parts}


# Block id: name, title above its grid, model, the texture its crumbs are made of.
STATIONS = {"engineering_table": ("Engineering Bench", ("engineering", "Engineering"), bench, "wood"),
            "aviation_station": ("Aviation Station", ("aviation", "Aviation"), aviation, "pale"),
            "mech_workshop": ("Mech Workshop", ("mechs", "Mechs"), mech, "steel")}


def shaped(name, key, pattern, first):
    """A station's recipe, and when the book first shows it: with `first` in hand."""
    key = {c: item for c, item in key.items() if c in "".join(pattern)}      # the game refuses a key it has no use for
    write(f"data/{NS}/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "misc", "key": key, "pattern": pattern, "result": {"id": f"{NS}:{name}"}})
    write(f"data/{NS}/advancement/recipes/{name}.json", {"parent": "minecraft:recipes/root",
        "criteria": {"has_first": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": first}]}},
                     "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{NS}:{name}"}}},
        "requirements": [["has_first", "has_the_recipe"]], "rewards": {"recipes": [f"{NS}:{name}"]}})


def main():
    folder = RES / f"assets/{NS}/textures/block"; folder.mkdir(parents=True, exist_ok=True)
    for old in folder.glob("*.png"): old.unlink()
    for name, draw in TEXTURES.items(): draw(random.Random(name)).save(folder / f"station_{name}.png")
    lang = {"itemGroup.elysium_crafting": "Elysium Crafting"}
    for block, (name, (key, title), build, crumbs) in STATIONS.items():
        lang |= {f"block.{NS}.{block}": name, f"container.{NS}.{key}": title}
        write(f"assets/{NS}/models/block/{block}.json", model(build(), crumbs))
        write(f"assets/{NS}/blockstates/{block}.json", {"variants": {
            f"facing={way}": {"model": f"{NS}:block/{block}", **({"y": y} if y else {})} for way, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
        write(f"assets/{NS}/items/{block}.json", {"model": {"type": "minecraft:model", "model": f"{NS}:block/{block}"}})
        write(f"data/{NS}/loot_table/blocks/{block}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
            {"type": "minecraft:item", "name": f"{NS}:{block}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    write(f"assets/{NS}/lang/en_us.json", lang)
    write("data/minecraft/tags/block/mineable/axe.json", {"values": [f"{NS}:{b}" for b in STATIONS if b != "mech_workshop"]})
    write("data/minecraft/tags/block/mineable/pickaxe.json", {"values": [f"{NS}:mech_workshop"]})
    # Resin bricks are Matcha's Steel, the metal every first Create machine is made of here.
    steel, copper = "minecraft:resin_brick", "minecraft:copper_ingot"
    base = {"S": steel, "C": copper, "P": "#minecraft:planks", "T": "minecraft:crafting_table"}
    shaped("engineering_table", base, ["SCS", "PTP"], steel)
    # The other two are made at the bench, and the book shows them once there is one.
    shaped("aviation_station", {**base, "W": "#minecraft:wool"}, ["WWW", "SCS", "PTP"], f"{NS}:engineering_table")
    shaped("mech_workshop", {**base, "O": "minecraft:piston"}, ["SOS", "CTC", "S S"], f"{NS}:engineering_table")
    # Which recipes go on which page, by the start of their id; the longest one that fits decides (see Engineering.java).
    write(f"data/{NS}/engineering/create.json", {
        "machines": ["create:crafting/kinetics/", "create:white_sail", "create:crafting/schematics/", "create:crafting/curiosities/", "create:crafting/appliances/",
                     f"{NS}:aviation_station", f"{NS}:mech_workshop",
                     "simulated:"],
        "logistics": ["create:crafting/logistics/", "create:crafting/kinetics/filter", "create:crafting/kinetics/package_filter", "create:crafting/kinetics/attribute_filter",
                      "create:crafting/appliances/filter_clear", "create:crafting/appliances/package_filter_clear", "create:crafting/appliances/attribute_filter_clear"],
        "building": ["create:", "create:crafting/copper/", "create:crafting/palettes/"],
        "parts": ["create:crafting/materials/"],
        # Technical things of our own mods that fit no other page: the old world's gear and the pet drone. The radios' own jar lists theirs.
        "gadgets": ["elysium_gear:", "elysium_sentry:"],
        # What only flying needs. Parts any moving machine shares (assembler, bearings, ropes, handles) stay at the bench.
        "airships": ["aeronautics:"],
        "flight": ["simulated:" + n for n in ("steering_wheel", "throttle_lever", "altitude_sensor", "gimbal_sensor", "velocity_sensor", "navigation_table", "white_symmetric_sail")],
        "vehicles": ["offroad:"],
        # Food and plain vanilla things that Create only adds another way to make, and the glider's template, which stays with the glider.
        "crafting": ["create:crafting/appliances/" + n for n in ("book", "dough", "item_frame", "name_tag", "slime_ball")]
                    + ["create:crafting/curiosities/cake", "create:crafting/curiosities/minecart_coupling",
                       "elysium_gear:glider_upgrade_template_copy"]})


main()
