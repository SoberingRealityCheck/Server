"""Textures of our own woods, drawn from the real tree and one building tradition each (../README.md, "Our own woods").

    python3 tools/wood_art.py WOOD SHEET.png     # a contact sheet to look at
gen_assets.py writes the same pictures into the mod. A picture is a list of rows of colors ("rrggbb" or None for clear).
"""
import random

SIZE = 16


def blank(w=SIZE, h=SIZE, c=None):
    return [[c] * w for _ in range(h)]


def stamp(img, rows, x, y, key, wrap=True):
    """Draw text rows on a picture at x, y; "." leaves what is there."""
    h, w = len(img), len(img[0])
    for j, row in enumerate(rows):
        for i, ch in enumerate(row):
            if ch in ". ": continue
            a, b = x + i, y + j
            if wrap: a, b = a % w, b % h
            elif not (0 <= a < w and 0 <= b < h): continue
            img[b][a] = key[ch]
    return img


# --- aspen: quaking aspen, and the houses of northern New Mexico ------------------------------------------------------
# Drawn like vanilla's woods: few close tones, soft clusters, one simple shape a block. The tradition is in the shapes and colors
# (peeled poles, herringbone ceilings, sun-faded blue doors, a coyote fence), not in fine detail.
BARK = {"h": "e6e4d3", "a": "d9d7c2", "b": "cbcab2", "c": "b7b79c", "d": "8b8a74", "m": "5f5b4e", "k": "3d3a33"}
WOOD = {"h": "dcd0b8", "a": "cfc1a6", "b": "bfb094", "c": "a8987c", "d": "8f7f65"}
BLUE = {"h": "86b9c2", "a": "6fa7b4", "b": "5f97a7", "c": "4f8596", "d": "3f7082"}

EYE = [".dmmd..", "dmkkkmd", ".dmkmd.", "..cdc.."]
SCAR = [".dmmd", "dmkmc"]
NICK = ["dmd", ".c."]


def runs(key, seed, tones, long, across=True):
    """Vanilla's way with bark and boards: short runs of close tones, one after the other, each line on its own."""
    r = random.Random(seed); img = blank()
    for line in range(16):
        at, last = r.randrange(16), None; end = at + 16
        while at < end:
            c = r.choice([t for t in tones if t != last]); last = c
            for _ in range(min(r.randint(*long), end - at)):
                if across: img[line][at % 16] = key[c]
                else: img[at % 16][line] = key[c]
                at += 1
    return img


def aspen_bark(seed, marks):
    img = runs(BARK, seed, "haaabbc", (2, 5))
    for rows, x, y in marks: stamp(img, rows, x, y, BARK)
    return img


def square_rings(key, bark=None, seed=8, tones="cabahb"):
    """The end of a log as vanilla draws it: square rings and a rim of bark one pixel wide."""
    r = random.Random(seed); img = blank()
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)); c = tones[int(d) % len(tones)] if d < 6 else "a" if d < 7 else "c"
            img[y][x] = key[c]
            if r.random() < .12 and d < 7: img[y][x] = key["b"]
            if d > 7 and bark: img[y][x] = bark[r.choice("abcd")]
    return img


def boards(key, joints, seed=2):
    """Four boards, each lit along its top and shaded along its foot; a joint in every one, set apart like vanilla's."""
    r = random.Random(seed); img = blank()
    for p in range(4):
        for k, (main, other) in enumerate(("ha", "ab", "ba", "dc")):
            x = 0
            while x < 16:
                c = main if r.random() < .72 else other
                for _ in range(r.randint(2, 4)):
                    if x < 16: img[p * 4 + k][x] = key[c]; x += 1
        for k, c in enumerate("bcc"): img[p * 4 + k][joints[p]] = key[c]
    return img


def aspen_latillas():
    """Peeled poles laid slantwise between beams, in a herringbone."""
    img = blank()
    for y in range(16):
        for x in range(16):
            u = x if x < 8 else 15 - x
            img[y][x] = WOOD["habc"[(y + u) % 4]]
    return img


def aspen_poles():
    """The coyote fence: unpeeled poles two pixels wide, each lit on one side."""
    r = random.Random(6); img = blank()
    for y in range(16):
        for x in range(16): img[y][x] = BARK[("hhaa" if x % 2 == 0 else "cccd")[r.randrange(4)]]
    for _ in range(4): img[r.randrange(2, 14)][r.randrange(8) * 2] = BARK["m"]
    return img


def painted(h):
    """A blue board frame two pixels wide, lit from the top left."""
    img = blank(16, h, BLUE["a"])
    for y in range(h): img[y][0], img[y][15], img[y][14] = BLUE["h"], BLUE["d"], BLUE["b"]
    for x in range(16): img[0][x], img[h - 1][x] = BLUE["h"], BLUE["d"]
    return img


def bars(img, x, y, w, h):
    """An open light with four plain bars."""
    for i in range(w):
        img[y - 1][x + i] = BLUE["c"]
        for j in range(h): img[y + j][x + i] = BLUE["b"] if i % 3 == 1 else None
        img[y + h][x + i] = BLUE["h"]


def field(img, x, y, w, h):
    """A sunk panel."""
    for j in range(h):
        for i in range(w): img[y + j][x + i] = BLUE["d" if j == 0 or i == 0 else "h" if j == h - 1 or i == w - 1 else "b"]


def aspen_door():
    img = painted(32); bars(img, 2, 3, 12, 9)
    for y, h in ((15, 6), (23, 6)): field(img, 2, y, 5, h); field(img, 9, y, 5, h)
    stamp(img, ["a", "d"], 14, 17, WOOD)                # a wooden latch
    return img


def mirrored(corner, key):
    """A trapdoor from its top left quarter. Trapdoors hinge on any side and stand in pairs, so the picture, light and all, must be
    the same mirrored either way and turned a quarter."""
    assert all(corner[y][x] == corner[x][y] for y in range(8) for x in range(8))
    half = [row + row[::-1] for row in corner]
    return [[key.get(c) for c in row] for row in half + half[::-1]]


SHUTTER = ["cccccccc", "chaaaaaa", "caddddda", "cadbbbba", "cadbhhhh", "cadbh..a", "cadbh..a", "caaahaaa"]


LEAF_GREY = {"h": "e2e2e2", "a": "b8b8b8", "b": "9c9c9c", "c": "808080", "d": "686868"}


SAPLING = ["................", "......gG........", ".....gGgg.gG....", "....dgggdgggG...", "...gGgsddsggg...", "...ggggsgsddg...", "....ddgsgsgG....", "..gG..dswdgggg..",
           ".dgggsgswssgggd.", "..dgggdswgddgd..", "....dd.sw.dd....", ".......sw.......", ".......kw.......", ".......sw.......", ".......sw.......", "......ssk......."]
LEAF = {"g": "7da847", "G": "a0c65e", "d": "5f8638", "s": "b9b79a", "w": "d9d7c2", "k": "5f5b4e"}


def aspen():
    door = aspen_door()
    return {"aspen_log": aspen_bark(3, [(SCAR, 9, 3), (NICK, 2, 10)]), "aspen_log_eye": aspen_bark(4, [(EYE, 4, 6)]), "aspen_log_brow": aspen_bark(5, [(SCAR, 2, 4), (NICK, 10, 11)]),
            "aspen_thin": aspen_bark(14, [(NICK, 7, 4)]), "aspen_thin_eye": aspen_bark(15, [(SCAR, 5, 6)]), "aspen_thin_brow": aspen_bark(16, [(NICK, 5, 11)]),
            "aspen_log_top": square_rings(WOOD, BARK), "stripped_aspen_log": runs({**WOOD, "x": "c7b99d"}, 12, "aaxxb", (2, 6), False), "stripped_aspen_log_top": square_rings(WOOD),
            "aspen_planks": boards(WOOD, (11, 3, 8, 14)), "aspen_latillas": aspen_latillas(), "aspen_poles": aspen_poles(), "aspen_trapdoor": mirrored(SHUTTER, BLUE),
            "aspen_leaves": leafage(77, [["bb", "bb"], ["bb"], ["b", "b"], ["b"], ["b"]]),
            "aspen_sapling": stamp(blank(), SAPLING, 0, 0, LEAF), "aspen_door_top": door[:16], "aspen_door_bottom": door[16:]}


# --- drawing tools shared by the woods below --------------------------------------------------------------------------
def grey(img, mean=144):
    """Leaves as bright as vanilla's oak leaves, so regions color them alike."""
    lit = [int(v[:2], 16) for row in img for v in row if v]; k = mean / (sum(lit) / len(lit))
    return [[v and f"{min(255, round(int(v[:2], 16) * k)):02x}" * 3 for v in row] for row in img]


def fill(img, x, y, w, h, c):
    for j in range(h):
        for i in range(w): img[y + j][x + i] = c


def leafage(seed, shapes, tones="ccbbbaad", cover=.67):
    """Leaves as vanilla draws them: small dabs of a few greys over two thirds of the block, the rest sky."""
    r = random.Random(seed); img = blank()
    while sum(v is not None for row in img for v in row) < cover * 256:
        c = LEAF_GREY[r.choice(tones)]; stamp(img, r.choice(shapes), r.randrange(16), r.randrange(16), {"b": c})
    return grey(img)


def halves(wood, door): return {f"{wood}_door_top": door[:16], f"{wood}_door_bottom": door[16:]}


# --- larch: the log houses of Siberia ---------------------------------------------------------------------------------
# Rust-brown bark that flakes to cinnamon, orange-brown wood. House logs with moss in the seams, white sawn lace, green shutters.
LBARK = {"h": "94735f", "a": "836351", "b": "735544", "c": "634839", "d": "50392e", "e": "a4694a"}
LWOOD = {"h": "cd9c6c", "a": "bf8c5c", "b": "ae7c4e", "c": "986a42", "d": "805636", "x": "b68454", "m": "7f7f55"}
LACE = {"h": "e8e4d8", "a": "d6d0c0", "b": "bcb5a3", "i": "6f9a80", "g": "5b866d", "G": "4c745d", "d": "3b5d4a"}


def larch():
    def bark(seed, flakes):
        img = runs(LBARK, seed, "aabbbcchd", (3, 7), False); r = random.Random(seed)
        for _ in range(flakes): stamp(img, r.choice([["e", "e"], ["ee", "e."], [".e", "ee"]]), r.randrange(16), r.randrange(16), LBARK)
        return img
    img = blank(); r = random.Random(14)                 # planks: squared logs in courses, moss in the seams
    for p in range(2):
        for k, (main, other) in enumerate(("ha", "ah", "ax", "xa", "xb", "bx", "cb", "dm")):
            x = 0
            while x < 16:
                c = main if r.random() < .7 else other
                for _ in range(r.randint(2, 5)):
                    if x < 16: img[p * 8 + k][x] = LWOOD[c]; x += 1
    planks = img
    fret = blank(16, 16, LWOOD["c"])                     # a board of sawn lace, scalloped along its foot
    for y in range(16):
        for x in range(16):
            tip = 10 + 2 * min(x % 4, 3 - x % 4)
            if y < 3: c = "hha"[y]
            elif y == 6 and x % 4 in (1, 2): c = None
            else: c = "h" if y < tip else "b" if y == tip else None
            if c: fret[y][x] = LACE[c]
            elif y == 15: fret[y][x] = LWOOD["d"]
    def frame(h):
        img = blank(16, h, LACE["g"])
        for y in range(h): img[y][0], img[y][14], img[y][15] = LACE["i"], LACE["G"], LACE["d"]
        for x in range(16): img[0][x], img[h - 1][x] = LACE["i"], LACE["d"]
        return img
    door = frame(32)
    for y in range(15, 30):
        for x in range(2, 14):
            u = x if x < 8 else 15 - x; door[y][x] = LWOOD["haxb"[(y - u) % 4]]
    fill(door, 2, 2, 12, 11, LACE["h"]); fill(door, 2, 12, 12, 1, LACE["b"]); fill(door, 3, 4, 10, 7, None)
    fill(door, 7, 4, 2, 7, LACE["a"]); fill(door, 3, 7, 10, 1, LACE["a"]); stamp(door, ["h", "d"], 12, 18, LWOOD)
    shutter = mirrored(["dddddddd", "dggggggg", "dghhhhhh", "dghggggg", "dghggggh", "dghggghg", "dghgghg.", "dghghg.."], LACE)
    return {"larch_log": bark(3, 2), "larch_log_flake": bark(9, 5), "larch_log_plate": bark(12, 0), "larch_thin": bark(21, 2), "larch_thin_flake": bark(22, 5), "larch_thin_plate": bark(23, 0),
            "larch_log_top": square_rings(LWOOD, LBARK), "stripped_larch_log": runs(LWOOD, 6, "aaxxb", (2, 6), False), "stripped_larch_log_top": square_rings(LWOOD),
            "larch_planks": planks, "larch_fretwork": fret, "larch_trapdoor": shutter, "larch_leaves": leafage(5, [["b", "b"], ["b", "b", "b"], ["b"], ["b.", ".b"]], cover=.6),
            "larch_sapling": stamp(blank(), ["................", ".......G........", ".......g........", "......gsG.......", ".....d.g.g......", "......gsg.G.....", "....Gg.s.gg.....", "...gdgdsdgdg....",
                                             "......gsg.......", "...Gg.dsd.gG....", "..ggdggsggdgg...", ".gd...dsd...dg..", ".......s........", ".......s........", ".......k........", "......sk........"],
                                   0, 0, {"g": "86a94e", "G": "aac968", "d": "66873c", "s": "735544", "k": "50392e"}), **halves("larch", door)}


# --- elm: the joiners' houses of Shanxi and Beijing -------------------------------------------------------------------
# Grey-brown bark in long crossing ridges, chestnut wood. Doors and windows of straight bars in worn red, over paper.
EBARK = {"h": "8f8574", "a": "7f7565", "b": "706657", "c": "60574a", "d": "4e463c"}
EWOOD = {"h": "a67c55", "a": "976e49", "b": "87603f", "c": "745135", "d": "5f412b", "x": "8f6744"}
LACQ = {"h": "a3533f", "a": "8f4334", "b": "7c372c", "c": "672c25", "p": "e2d8bd", "q": "cfc3a5"}


def elm():
    def bark(seed, turns):
        r = random.Random(seed); img = blank(); f = r.randrange(16)
        for y in range(16):
            for x in range(16):
                a = (turns * x / 16 + (y + f) / 16) % 1; b = (turns * x / 16 - (y + f) / 16) % 1
                v = min(a, 1 - a, b, 1 - b) + r.uniform(-.06, .06)      # how far from the nearest of two crossing ridges
                img[y][x] = EBARK["h" if v < .02 else "a" if v < .1 else "b" if v < .2 else "c" if v < .31 else "d"]
        return img
    img = blank(); r = random.Random(4); y0 = 0          # planks: wide and narrow boards by turns
    for h, joint in ((5, 4), (3, 12), (5, 9), (3, 1)):
        for k in range(h):
            main, other = ("ha", "ax", "xb", "ax", "dc")[k if k < h - 1 else 4]; x = 0
            while x < 16:
                c = main if r.random() < .72 else other
                for _ in range(r.randint(2, 5)):
                    if x < 16: img[y0 + k][x] = EWOOD[c]; x += 1
            if k < h - 1: img[y0 + k][joint] = EWOOD["c"]
        y0 += h
    planks = img
    steps = ["################", "#.....#..#.....#", "#.....#..#.....#", "#..####..####..#", "#..#........#..#", "#..#........#..#", "####........####", "#..............#"]
    steps = steps[:7] + ["#..#........#..#"] * 2 + steps[:7][::-1]
    def lattice(rows, behind):
        h = len(rows); img = blank(16, h)
        for y in range(h):
            for x in range(16):
                if rows[y][x] == "#": img[y][x] = LACQ["h" if y == 0 or rows[y - 1][x] == "." else "b" if y == h - 1 or rows[y + 1][x] == "." else "a"]
                elif behind: img[y][x] = LACQ["q" if rows[y - 1][x] == "#" else "p"]
        return img
    door = lattice(["################", "################"] + ["##" + row[2:14] + "##" for row in steps] + ["################"], False) + blank(16, 13, LACQ["a"])
    fill(door, 2, 21, 12, 8, LACQ["b"]); fill(door, 2, 21, 12, 1, LACQ["c"]); fill(door, 2, 21, 1, 8, LACQ["c"]); fill(door, 2, 28, 12, 1, LACQ["h"]); fill(door, 13, 21, 1, 8, LACQ["h"])
    for y in range(32): door[y][0], door[y][15] = LACQ["h"], LACQ["c"]
    fill(door, 0, 31, 16, 1, LACQ["c"]); stamp(door, ["h", "a"], 14, 18, {"h": "d9b56a", "a": "a98242"})
    r = random.Random(2); lacquer = [[LACQ[c if r.random() > .1 else "b"] for c in "ahaabaaahaabaaba"] for _ in range(16)]
    return {"elm_log": bark(3, 3), "elm_log_deep": bark(8, 2), "elm_log_moss": bark(15, 3), "elm_thin": bark(21, 4), "elm_thin_deep": bark(22, 3), "elm_thin_moss": bark(23, 4),
            "elm_log_top": square_rings(EWOOD, EBARK), "stripped_elm_log": runs(EWOOD, 6, "aaxxb", (2, 6), False), "stripped_elm_log_top": square_rings(EWOOD),
            "elm_planks": planks, "elm_lattice": lattice(steps, True), "elm_trapdoor": mirrored(["bbbbbbbb", "b.....a.", "b.....a.", "b..aaaaa", "b..a....", "b..a....", "baaa....", "b..a...."], LACQ), "elm_lacquer": lacquer,
            "elm_leaves": leafage(11, [["bb", "bb"], ["b.", "bb"], ["bb"], ["b"], ["b", "b"]], cover=.7),
            "elm_sapling": stamp(blank(), ["................", ".....gG...gG....", "....gGgg.gGgg...", "....dggdsgggd...", ".gG..dds.sdd....", "gGgg...s.s..gG..", "dggds..s.s.gGgg.", ".dd.ss.ss.sgggd.",
                                           "......ssssddd...", "...gG..ss...gG..", "..gGgg.ss.sgGgg.", "...dgds.sss.dgd.", ".......ss.......", ".......sk.......", ".......sk.......", "......sskk......"],
                                 0, 0, {"g": "648f45", "G": "86ae5c", "d": "4a7034", "s": "706657", "k": "4e463c"}), **halves("elm", door)}


# --- beech: the carved chests and wattle yards of the Carpathians -----------------------------------------------------
# Smooth pewter bark, rosy tan wood. Chests and doors stained brown, with one cut diamond; fences woven of withies.
CBARK = {"h": "b3b4ae", "a": "a5a6a0", "b": "979892", "c": "868781", "d": "6c6d68", "l": "b9c0a8"}
CWOOD = {"h": "d9ae8d", "a": "cb9d7b", "b": "bb8c6b", "c": "a5785a", "d": "8b6249", "x": "c39573"}
STAIN = {"h": "a87a58", "a": "7b5139", "b": "6f4833", "c": "5e3c2b", "d": "4b2f22"}
WITHY = {"h": "a08564", "b": "84694c", "d": "5d4833"}
DIAMOND = ["....hh....", "...h..h...", "..h.hh.h..", ".h.h..h.h.", "h.h.hh.h.h", "h.h.hh.h.h", ".h.h..h.h.", "..h.hh.h..", "...h..h...", "....hh...."]


def beech():
    def bark(seed, lichen, marks=()):
        img = runs(CBARK, seed, "aaabbbhc", (3, 8)); r = random.Random(seed)
        for _ in range(lichen): stamp(img, r.choice([["ll", ".l"], ["l.", "ll"], ["ll"]]), r.randrange(16), r.randrange(16), CBARK)
        for rows, x, y in marks: stamp(img, rows, x, y, CBARK)
        return img
    img = blank(); r = random.Random(9)                  # planks: two wide boards, each with a run moulding along its foot
    for p, joint in ((0, 12), (1, 4)):
        for k, (main, other) in enumerate(("ha", "ax", "xa", "ax", "xb", "cb", "ha", "dc")):
            x = 0
            while x < 16:
                c = main if r.random() < .72 else other
                for _ in range(r.randint(2, 5)):
                    if x < 16: img[p * 8 + k][x] = CWOOD[c]; x += 1
            if k < 7: img[p * 8 + k][joint] = CWOOD["c"]
    planks = img
    def board(h, seed):
        r = random.Random(seed); img = [[STAIN[c if r.random() > .15 else "b"] for c in "aabaaabaabaaabaa"] for _ in range(h)]
        for y in range(h): img[y][0], img[y][1], img[y][14], img[y][15] = STAIN["h"], STAIN["b"], STAIN["c"], STAIN["d"]
        for x in range(16): img[0][x], img[h - 1][x] = STAIN["h"], STAIN["d"]
        return img
    carving = board(16, 1); stamp(carving, DIAMOND, 3, 3, STAIN)
    door = board(32, 3); stamp(door, DIAMOND, 3, 3, STAIN); stamp(door, DIAMOND, 3, 19, STAIN)
    fill(door, 1, 15, 14, 1, STAIN["d"]); fill(door, 1, 16, 14, 1, STAIN["h"]); stamp(door, ["h", "b"], 13, 17, CWOOD)
    hatch = mirrored(["dddddddd", "dccccccc", "dcaaaaaa", "dcaaaaah", "dcaaaaha", "dcaaahah", "dcaahaha", "dcahaha."], STAIN)
    wattle = blank()                                     # withies woven in and out of stakes
    for y in range(16):
        for x in range(16):
            out = (x // 4 + y // 2) % 2; wattle[y][x] = WITHY[("h" if y % 2 == 0 else "b") if out else ("b" if y % 2 == 0 else "d")]
    return {"beech_log": bark(3, 1), "beech_log_fold": bark(5, 1, [([".ccc.", "cd.dc"], 5, 6)]), "beech_log_lichen": bark(7, 3), "beech_thin": bark(21, 0), "beech_thin_fold": bark(22, 0, [([".cc.", "d..d"], 6, 7)]), "beech_thin_lichen": bark(23, 2),
            "beech_log_top": square_rings(CWOOD, CBARK), "stripped_beech_log": runs(CWOOD, 4, "aaxxb", (2, 5), False), "stripped_beech_log_top": square_rings(CWOOD),
            "beech_planks": planks, "beech_carving": carving, "beech_trapdoor": hatch, "beech_wattle": wattle,
            "beech_leaves": leafage(17, [["bb", "bb"], ["bbb", ".bb"], ["bb"], ["b"]], cover=.72),
            "beech_sapling": stamp(blank(), ["................", "......gG........", ".....gGgg.gG....", "..gG.dggdgGgg...", ".gGgg.ds.dggd...", ".dggd.ss.sdd....", "..dds..s.s..gG..", ".gG..s.sss.gGgg.",
                                             "gGgg..sss..dggd.", "dggdss.ss.ssdd..", ".dd...sss.gG....", "...gG..ss.dggd..", "...dgg.sk..dd...", ".......sk.......", ".......sk.......", "......sskk......"],
                                   0, 0, {"g": "6a9b48", "G": "8dbb60", "d": "4e7a38", "s": "979892", "k": "6c6d68"}), **halves("beech", door)}


def rgba(v):
    return (0, 0, 0, 0) if v is None else (int(v[:2], 16), int(v[2:4], 16), int(v[4:], 16), 255)


if __name__ == "__main__":
    import sys
    from PIL import Image
    pics = globals()[sys.argv[1]](); S = 8; cols = 7
    names = list(pics); rows = -(-len(names) // cols)
    sheet = Image.new("RGB", (cols * 266, rows * 266), (112, 132, 112))
    for n, name in enumerate(names):
        im = Image.new("RGBA", (16, 16)); im.putdata([rgba(v) for row in pics[name] for v in row])
        if "leaves" in name: im.putdata([(int(r * .85), int(g * .72), int(b * .2), a) for r, g, b, a in list(im.getdata())])
        t = Image.new("RGBA", (32, 32)); one = "door" in name or "sapling" in name
        for a in range(1 if one else 2):
            for b in range(1 if one else 2): t.paste(im, (a * 16, b * 16))
        t = t.resize((32 * S, 32 * S), 0) if not one else im.resize((256, 256), 0)
        sheet.paste(t, (n % cols * 266 + 5, n // cols * 266 + 5), t)
    sheet.save(sys.argv[2]); print(names)
