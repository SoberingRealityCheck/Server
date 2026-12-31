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


def aspen_trapdoor():
    img = painted(16); bars(img, 2, 3, 12, 4); field(img, 2, 9, 5, 5); field(img, 9, 9, 5, 5)
    return img


LEAF_GREY = {"h": "e2e2e2", "a": "b8b8b8", "b": "9c9c9c", "c": "808080", "d": "686868"}


SAPLING = ["................", "......gG........", ".....gGgg.gG....", "....dgggdgggG...", "...gGgsddsggg...", "...ggggsgsddg...", "....ddgsgsgG....", "..gG..dswdgggg..",
           ".dgggsgswssgggd.", "..dgggdswgddgd..", "....dd.sw.dd....", ".......sw.......", ".......kw.......", ".......sw.......", ".......sw.......", "......ssk......."]
LEAF = {"g": "7da847", "G": "a0c65e", "d": "5f8638", "s": "b9b79a", "w": "d9d7c2", "k": "5f5b4e"}


def aspen():
    door = aspen_door()
    return {"aspen_log": aspen_bark(3, [(SCAR, 9, 3), (NICK, 2, 10)]), "aspen_log_eye": aspen_bark(4, [(EYE, 4, 6)]), "aspen_log_brow": aspen_bark(5, [(SCAR, 2, 4), (NICK, 10, 11)]),
            "aspen_thin": aspen_bark(14, [(NICK, 7, 4)]), "aspen_thin_eye": aspen_bark(15, [(SCAR, 5, 6)]), "aspen_thin_brow": aspen_bark(16, [(NICK, 5, 11)]),
            "aspen_log_top": square_rings(WOOD, BARK), "stripped_aspen_log": runs({**WOOD, "x": "c7b99d"}, 12, "aaxxb", (2, 6), False), "stripped_aspen_log_top": square_rings(WOOD),
            "aspen_planks": boards(WOOD, (11, 3, 8, 14)), "aspen_latillas": aspen_latillas(), "aspen_poles": aspen_poles(), "aspen_trapdoor": aspen_trapdoor(),
            "aspen_leaves": leafage(77, [["bb", "bb"], ["bb"], ["b", "b"], ["b"], ["b"]]),
            "aspen_sapling": stamp(blank(), SAPLING, 0, 0, LEAF), "aspen_door_top": door[:16], "aspen_door_bottom": door[16:]}


# --- drawing tools shared by the woods below --------------------------------------------------------------------------
def cells(seed, key, n, tall, tones, gap="k", edge="d", light="h"):
    """Bark in plates: every pixel belongs to its nearest seed, measured `tall` times shorter upwards, with dark cracks between.
    Tiles on both sides."""
    r = random.Random(seed); img = blank()
    pts = [(r.uniform(0, 16), r.uniform(0, 16), r.choice(tones)) for _ in range(n)]
    def near(x, y):
        def d(q):
            a, b = abs(x - q[0]), abs(y - q[1]); a, b = min(a, 16 - a), min(b, 16 - b)
            return a * a + (b / tall) ** 2
        return min(range(n), key=lambda i: d(pts[i]))
    own = [[near(x, y) for x in range(16)] for y in range(16)]
    for y in range(16):
        for x in range(16):
            me = own[y][x]; c = pts[me][2]
            if own[y][(x + 1) % 16] != me: c = gap if r.random() < .6 else edge
            elif own[(y + 1) % 16][x] != me: c = edge
            elif own[y][x - 1] != me: c = light if r.random() < .45 else c
            elif r.random() < .12: c = r.choice(tones)
            img[y][x] = key[c]
    return img


def rings(key, bark, width, seed=8, edge=7.6, tones="abab"):
    """The end of a log: rings, squarer towards the rim, inside a band of bark (None: stripped)."""
    img = blank(); r = random.Random(seed)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)) * .45 + ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** .5 * .55
            k = int(d / width); img[y][x] = key["c" if d < 1.1 or k % 3 == 2 else tones[k % len(tones)]]
            if d > edge - 1 and bark: img[y][x] = bark[r.choice("abc" if d < edge else "bcd")]
            elif d > 6.9: img[y][x] = key["b"]
    return img


def grain(key, seed, shade, streaks, tones="hbc", knots=()):
    """Peeled wood, upright grain."""
    r = random.Random(seed); img = [[key[c] for c in shade] for _ in range(16)]
    for _ in range(streaks):
        x, y, c = r.randrange(16), r.randrange(16), r.choice(tones)
        for j in range(r.randint(3, 8)): img[(y + j) % 16][x] = key[c]
    for rows, x, y in knots: stamp(img, rows, x, y, key)
    return img


def grey(img, mean=144):
    """Leaves as bright as vanilla's oak leaves, so regions color them alike."""
    lit = [int(v[:2], 16) for row in img for v in row if v]; k = mean / (sum(lit) / len(lit))
    return [[v and f"{min(255, round(int(v[:2], 16) * k)):02x}" * 3 for v in row] for row in img]


def foliage(seed, counts, shapes, holes):
    """Leaves laid over one another, deep ones first. shapes: text rows with l (lit) and b (body)."""
    r = random.Random(seed); img = blank()
    pair = {"d": "dd", "c": "cd", "b": "bc", "a": "ab", "h": "ha"}
    for tone, count in zip("dcbah", counts):
        for _ in range(count):
            lit, body = pair[tone]
            stamp(img, r.choice(shapes), r.randrange(16), r.randrange(16), {"l": LEAF_GREY[lit], "b": LEAF_GREY[body], "s": "4a4a4a"})
    for _ in range(holes): img[r.randrange(16)][r.randrange(16)] = None
    return grey(img)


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
# Bark: thick grey-brown plates that flake off and show cinnamon beneath. Wood: orange, close-grained, full of resin.
LBARK = {"h": "ab8d78", "a": "927260", "b": "7f5f4f", "c": "a4603f", "d": "5d4136", "e": "b9714a", "k": "38261f", "K": "1d1613"}
LWOOD = {"h": "d9a069", "a": "c4874f", "b": "ac713f", "c": "905a31", "d": "6c4126", "k": "452a1b", "m": "6d7550", "M": "525a3d"}
LACE = {"h": "eee9da", "a": "d8d1be", "b": "b5ad98", "g": "47705a", "G": "355845", "d": "24402f", "i": "62907a"}

FLAKE = [".cec.", "ceecb", "ceeck", ".cecb", "..ck."]
CHAR = ["...KK...", "..KKKK..", ".dKKKKd.", ".kKKKKk.", ".kKKKKKd", "dKKKKKk.", ".KKKKKKd", "dKKkKKKk", "kKKKKKKk"]


def larch():
    def bark(seed, marks, n=11):
        img = cells(seed, LBARK, n - 3, 2.6, "aaabbc")
        for rows, x, y in marks: stamp(img, rows, x, y, LBARK)
        return img
    out = {"larch_log": bark(3, []), "larch_log_flake": bark(9, [(FLAKE, 2, 3), (FLAKE, 9, 10)]), "larch_log_plate": bark(12, [(["ce", "ec"], 11, 4)], 8),
           "larch_log_scar": bark(5, [(CHAR, 4, 7)]),                    # ground fires hollow the foot; the tree lives on
           "larch_thin": bark(21, [], 13), "larch_thin_flake": bark(22, [(["cec", "eec", "cek"], 6, 6)], 13), "larch_thin_plate": bark(23, [], 10),
           "larch_log_top": rings(LWOOD, LBARK, 1.0), "stripped_larch_log_top": rings(LWOOD, None, 1.0),
           "stripped_larch_log": grain(LWOOD, 6, "abacabhabbacabab", 10, "hbcc", [(["cdc", "dkd", "cdc"], 4, 9), (["d"], 11, 2)])}
    # planks: squared house logs laid in courses, hewn with an adze, the seams stuffed with moss
    r = random.Random(14); img = blank()
    for p in range(2):
        for k, c in enumerate("haaabbc"): fill(img, 0, p * 8 + k, 16, 1, LWOOD[c])
        for x in range(16): img[p * 8 + 7][x] = LWOOD[r.choice("mmMMk")]
        for _ in range(7):                              # adze marks
            x, y = r.randrange(16), p * 8 + r.randint(1, 5); stamp(img, r.choice([["cb"], ["hb", ".c"], ["bbc"], ["hhh"]]), x, y, LWOOD)
    stamp(img, [".c.", "cdc", ".c."], 10, 2, LWOOD); stamp(img, ["dc"], 3, 12, LWOOD)
    out["larch_planks"] = img
    # fretwork: sawn white lace nailed over dark boards, as round the windows and along the eaves
    img = blank(c=LWOOD["c"])
    for x in range(16):
        for y in range(16):
            if x % 8 == 7: img[y][x] = LWOOD["d"]
    lace = ["hhhhhhhh", "aaaaaaaa", "h.hhhhh.", "hh.hhh.h", "ahh.h.hh", ".ahh.hha", "..ah.ha.", "...hhh..", "..h.a.h.", ".hh...hh", "hhah.hah", "ha.hhh.a", "a...h...", "........", "bbbbbbbb", "kkkkkkkk"]
    key = {**LACE, "k": LWOOD["k"]}
    stamp(img, lace, 0, 0, key); stamp(img, lace, 8, 0, key)
    out["larch_fretwork"] = img
    # door: boards laid in a herringbone under a small paned light with a lace head
    door = blank(16, 32); r = random.Random(33)
    for y in range(32):
        for x in range(16):
            u = x if x < 8 else 15 - x; k = (y - u) % 4
            door[y][x] = LWOOD["habd"[k]] if r.random() > .08 else LWOOD["b"]
    for y in range(32): door[y][0], door[y][1], door[y][14], door[y][15] = (LACE[c] for c in "igGd")
    for x in range(16): door[0][x], door[1][x], door[30][x], door[31][x] = (LACE[c] for c in "iggG")
    for x in range(2, 14): door[13][x], door[14][x], door[15][x] = (LACE[c] for c in "igd")
    fill(door, 2, 2, 12, 11, LACE["g"]); fill(door, 3, 6, 10, 6, None); fill(door, 7, 6, 2, 6, LACE["h"]); fill(door, 3, 9, 10, 1, LACE["a"])
    stamp(door, ["hhhhhhhhhhhh", "hahhahhahhah", "h..h..h..h..", ".hh.hh.hh.hh"], 2, 2, LACE)
    stamp(door, ["hhhhhhhhhhhh"], 2, 12, LACE); stamp(door, ["hd", "ck"], 12, 18, LWOOD)
    out |= halves("larch", door)
    # trapdoor: a painted shutter with a sawn diamond
    img = blank(c=LACE["g"])
    for x in (0, 5, 10):
        for y in range(16): img[y][x] = LACE["i"]
    for x in (4, 9, 15):
        for y in range(16): img[y][x] = LACE["d"]
    for y in (1, 13):
        fill(img, 0, y, 16, 1, LACE["h"]); fill(img, 0, y + 1, 16, 1, LACE["b"])
    stamp(img, ["...hh...", "..haah..", ".ha..ah.", "ha....ah", "ab....ba", ".ab..ba.", "..abba..", "...bb..."], 4, 4, LACE)
    fill(img, 7, 7, 2, 2, None); out["larch_trapdoor"] = img
    needles = [["l.l", ".s.", "b.b"], ["lsb", ".b."], ["l..", ".sl", "b.."], [".l.", "bsl", ".b."]]
    out["larch_leaves"] = foliage(5, (22, 20, 17, 12, 6), needles, 14)
    out["larch_sapling"] = stamp(blank(), ["................", ".......G........", "......gsg.......", ".......s........", ".....G.s.G......", "....gsgsgsg.....", ".....g.s.g......",
                                           "...G...s...G....", "..gsg.gsg.gsg...", "...gsgssgsg.....", ".G....s.....G...", "gsgsgssgsgsgsg..", ".g.g..s..g..g...", ".......w........", ".......w........", "......wwk......."],
                                 0, 0, {"g": "8fb54e", "G": "bcd873", "s": "7d6240", "w": "8a5a3c", "k": "4a3024"})
    return out


# --- elm: the joiners' houses of Shanxi and Beijing -------------------------------------------------------------------
# Bark: grey-brown ridges that cross and part again, leaving long diamonds. Wood: honey, with peaked, wavy figure.
EBARK = {"h": "a59a87", "a": "8b7f6d", "b": "766a59", "c": "62574a", "d": "4a4138", "k": "2f2923", "g": "7f8a5e"}
EWOOD = {"h": "d3ac72", "a": "bd9257", "b": "a57b46", "c": "886137", "d": "67472a", "k": "40291a"}
LACQ = {"h": "a14a33", "a": "843325", "b": "6b271e", "c": "521c17", "d": "381210", "p": "e4d7b4", "P": "cfbf97", "q": "b7a67d"}


def elm():
    import math
    def bark(seed, turns, moss=0):
        r = random.Random(seed); img = blank(); f = r.randrange(16)
        shift = [round(1.2 * math.sin(2 * math.pi * y / 16 + seed)) for y in range(16)]
        for y in range(16):
            for x in range(16):
                a = (turns * (x + shift[y]) / 16 + (y + f) / 16) % 1; b = (turns * (x + shift[y]) / 16 - (y + f) / 16) % 1
                v = min(a, 1 - a, b, 1 - b) + r.uniform(-.05, .05)      # how far from the nearest of two crossing ridges
                img[y][x] = EBARK["h" if v < .03 else "a" if v < .1 else "b" if v < .16 else "c" if v < .22 else "d" if v < .3 else "k"]
        for _ in range(moss): stamp(img, [".g.", "ggg"], r.randrange(16), r.randrange(16), EBARK)
        return img
    out = {"elm_log": bark(3, 3), "elm_log_deep": bark(8, 2), "elm_log_moss": bark(15, 3, 3), "elm_log_burl": stamp(bark(6, 3), ["..bccb..", ".bahhac.", "bahkkhac", "chkddkhc", "cakddkac", "dcakkacd", ".dcaacd.", "..dccd.."], 4, 4, EBARK),
           "elm_thin": bark(21, 4), "elm_thin_deep": bark(22, 3), "elm_thin_moss": bark(23, 4, 2),
           "elm_log_top": rings(EWOOD, EBARK, 1.3), "stripped_elm_log_top": rings(EWOOD, None, 1.3)}
    img = blank()                                        # stripped: the figure climbs in peaks
    for y in range(16):
        for x in range(16):
            k = int(y + 2.4 * abs(x - 7.5) + (x % 5 == 2)) % 16 // 2
            img[y][x] = EWOOD["aahabbcb"[k]]
    out["stripped_elm_log"] = img
    img = blank(); r = random.Random(4)                  # planks: wide boards, planed smooth, the figure lying in long peaks
    for y0, cx in ((0, 3), (8, 11)):
        for y in range(8):
            for x in range(16):
                k = int((x - cx) % 16 / 2 + 1.5 * abs(y - 3)) % 8
                img[y0 + y][x] = EWOOD["ahabacbb"[k]]
        for x in range(16): img[y0 + 7][x] = EWOOD["d" if r.random() < .8 else "k"]
        for y in range(7): img[y0 + y][cx] = EWOOD["d"]
    out["elm_planks"] = img
    # lattice: straight bars that step inwards, mortised without a nail, over window paper
    steps = ["################", "#.....#..#.....#", "#.....#..#.....#", "#..####..####..#", "#..#..#..#..#..#", "#..#..#..#..#..#", "################", "#..#..#..#..#..#",
             "#..#..#..#..#..#", "################", "#..#..#..#..#..#", "#..#..#..#..#..#", "#..####..####..#", "#.....#..#.....#", "#.....#..#.....#", "################"]
    def lattice(rows, behind):
        h = len(rows); img = blank(16, h)
        for y in range(h):
            for x in range(16):
                if rows[y][x] == "#": img[y][x] = LACQ["h" if y and rows[y - 1][x] == "." else "c" if y + 1 < h and rows[y + 1][x] == "." else "a"]
                elif behind: img[y][x] = LACQ["q" if rows[y - 1][x] == "#" else "P" if x and rows[y][x - 1] == "#" else "p"]
        return img
    out["elm_lacquer"] = [[LACQ[c if r.random() > .12 else "b"] for c in "ahaabaaahaababaa"] for _ in range(16)]     # posts and rails
    out["elm_lattice"] = lattice(steps, True)
    out["elm_trapdoor"] = lattice(steps, False)
    tall = ["################", "################", "##............##", "##.##########.##", "##.#..#..#..#.##", "##.#..#..#..#.##", "##.####..####.##", "##....#..#....##", "##....####....##", "####..#..#..####",
            "##.#..#..#..#.##", "##.####..####.##", "##....#..#....##", "##....####....##", "####..#..#..####", "##.#..#..#..#.##", "##.####..####.##", "##.#..#..#..#.##", "##.##########.##", "##............##"]
    door = lattice(tall, False) + blank(16, 12, LACQ["a"])
    for y0, h in ((20, 4), (25, 6)):                    # a waist panel and a skirt panel
        fill(door, 2, y0, 12, h, LACQ["b"])
        for x in range(2, 14): door[y0][x], door[y0 + h - 1][x] = LACQ["d"], LACQ["h"]
        for y in range(y0, y0 + h): door[y][2], door[y][13] = LACQ["d"], LACQ["h"]
    stamp(door, ["hhhhhh"], 5, 22, LACQ); stamp(door, [".hhhhhh.", "h..hh..h", ".hh..hh."], 4, 27, LACQ)
    for y in range(32): door[y][0] = LACQ["h"]; door[y][15] = LACQ["c"]
    fill(door, 0, 31, 16, 1, LACQ["d"]); stamp(door, ["h", "d", "d"], 14, 17, EWOOD)
    out |= halves("elm", door)
    out["elm_leaves"] = foliage(11, (22, 20, 18, 13, 5), [["l.", "lb", "bb", ".b"], [".l", "lb", "bb", "b."], ["llb.", ".bbb"], [".bll", "bbb."]], 18)
    out["elm_sapling"] = stamp(blank(), ["................", "....gG...gg.....", "...gGgg.gGgg....", "....ggsgggg.gg..", ".gg...sgg..gGgg.", "gGgg..s...sggg..", ".gggs.s..s..g...", "..g.ssss.s.gg...",
                                         "...gg.ssss.gGgg.", "..gGgg.ss.s.ggg.", "...gg..ssss.....", ".......s........", ".......s........", ".......s........", ".......s........", "......ssk......."],
                               0, 0, {"g": "5f9140", "G": "8fbb5c", "s": "75654f", "k": "3d342a"})
    return out


# --- beech: the carved chests and wattle yards of the Carpathians -----------------------------------------------------
# Bark: smooth pewter for life, faintly banded, with pale lichen. Wood: pinkish tan, freckled with rays.
CBARK = {"h": "c0c1b8", "a": "a9aaa1", "b": "999a92", "c": "85877f", "d": "696b65", "k": "41423f", "l": "c9d0b5", "f": "7a5a42", "F": "b98f63", "K": "272725"}
CWOOD = {"h": "dcb28c", "a": "c99b75", "b": "b68662", "c": "9b6d4c", "d": "744c35", "k": "452b20"}
STAIN = {"h": "b5835a", "a": "7d4b31", "b": "693c28", "c": "54301f", "d": "3a2017"}

FOLD = [".ddddd..", "dc...cd.", "k..d..k."]
FUNGUS = ["..FFFF..", ".FhhhhF.", "FFFFFFFF", "ffffffff", ".kkkkkk."]


def beech():
    def bark(seed, marks, lichen=2):
        r = random.Random(seed); img = blank(); col = [r.choice("aaabb") for _ in range(16)]
        for x in range(16):
            for y in range(16): img[y][x] = CBARK[col[x]]
        for _ in range(9):                               # soft level bands
            x, y, n, c = r.randrange(16), r.randrange(16), r.randint(3, 7), r.choice("hbcc")
            for i in range(n): img[y][(x + i) % 16] = CBARK[c]
        for _ in range(lichen): stamp(img, r.choice([[".ll", "lll", ".l."], ["ll.", ".ll"]]), r.randrange(16), r.randrange(16), CBARK)
        for rows, x, y in marks: stamp(img, rows, x, y, {**CBARK, "h": CWOOD["h"]} if rows is FUNGUS else CBARK)
        return img
    out = {"beech_log": bark(3, []), "beech_log_fold": bark(5, [(FOLD, 4, 5)]), "beech_log_lichen": bark(7, [(["cdc"], 10, 12)], 5),
           "beech_log_fungus": bark(9, [(FUNGUS, 1, 3), (FUNGUS, 7, 10)]),   # tinder fungus, once carried to light fires
           "beech_thin": bark(21, [], 1), "beech_thin_fold": bark(22, [([".ddd.", "k.d.k"], 5, 6)], 1), "beech_thin_lichen": bark(23, [], 4),
           "beech_log_top": rings(CWOOD, CBARK, 1.5), "stripped_beech_log_top": rings(CWOOD, None, 1.5)}
    def freckle(img, seed, n, tall):
        r = random.Random(seed)
        for _ in range(n):
            x, y = r.randrange(16), r.randrange(16); stamp(img, ["c", "c"] if tall else ["cc"], x, y, CWOOD)
        return img
    out["stripped_beech_log"] = freckle(grain(CWOOD, 4, "aabaahabaabaahaa", 5, "hb"), 5, 15, True)
    img = blank()                                        # planks: split boards, each run with a moulding plane along its edge
    for p in range(2):
        for k, c in enumerate("haaaabcd"): fill(img, 0, p * 8 + k, 16, 1, CWOOD[c])
        fill(img, 0, p * 8 + 5, 16, 1, CWOOD["c"]); fill(img, 0, p * 8 + 6, 16, 1, CWOOD["h"])
    freckle(img, 9, 11, False)
    for y in range(7): img[y][13] = CWOOD["d"]; img[y + 8][5] = CWOOD["d"]
    out["beech_planks"] = img
    # carved: bands cut with a V-gouge through a dark stain, down to pale wood
    bands = ["hhhhhhhhhhhhhhhh", "................", "...hh......hh...", "..h..h....h..h..", ".h....h..h....h.", "h..hh..hh..hh..h", "h..hh..hh..hh..h", ".h....h..h....h.", "..h..h....h..h..",
             "...hh......hh...", "................", "hhhhhhhhhhhhhhhh", "...h...h...h...h", "..hh..hh..hh..hh", ".hhh.hhh.hhh.hhh", "dddddddddddddddd"]
    def carved(w, h, rows, x, y, seed=1):
        r = random.Random(seed); img = [[STAIN[r.choice("aaab")] for _ in range(w)] for _ in range(h)]
        return stamp(img, rows, x, y, STAIN)
    out["beech_carving"] = carved(16, 16, bands, 0, 0)
    door = carved(16, 32, [], 0, 0, 3)
    zig = ["...h...h...h", "..h.h.h.h.h.", ".h...h...h.."]; saw = ["...h...h...h", "..hh..hh..hh", ".hhh.hhh.hhh"]
    star = [".....hh.....", "....h..h....", "...h....h...", "..h..hh..h..", ".h..h..h..h.", "h..h.hh.h..h", ".h..h..h..h.", "..h..hh..h..", "...h....h...", "....h..h....", ".....hh....."]
    for rows, y in ((saw, 2), (star, 6), (zig, 18), (star[2:9], 22)): stamp(door, rows, 2, y, STAIN)
    for y in range(32): door[y][0], door[y][1], door[y][14], door[y][15] = STAIN["h"], STAIN["c"], STAIN["c"], STAIN["d"]
    for y in (0, 15, 30): fill(door, 0, y, 16, 1, STAIN["h"]); fill(door, 0, y + 1, 16, 1, STAIN["d"])
    stamp(door, ["hh", "dd"], 12, 17, CWOOD); out |= halves("beech", door)
    img = carved(16, 16, star, 2, 3, 6)
    for i in range(16): img[0][i] = img[i][0] = STAIN["h"]; img[15][i] = img[i][15] = STAIN["d"]
    for i in range(1, 15): img[1][i] = img[14][i] = STAIN["c"]
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)): img[y][x] = None; img[y][x + (1 if x < 8 else -1)] = None
    out["beech_trapdoor"] = img
    img = blank()                                        # wattle: withies woven in and out of stakes
    for y in range(16):
        for x in range(16):
            over = (x // 4 + y // 2) % 2; edge = x % 4 in (0, 3)
            img[y][x] = CBARK[("a" if y % 2 == 0 else "c") if over else ("c" if y % 2 == 0 else "k")] if not edge else CBARK["b" if y % 2 == 0 else "d"]
    out["beech_wattle"] = img
    out["beech_leaves"] = foliage(17, (20, 20, 20, 15, 7), [["ll.", "lbb", ".bb"], [".ll", "bbl", "bb."], ["lbb", "bb."]], 12)
    out["beech_sapling"] = stamp(blank(), ["................", ".......gg.......", "..gg..gGgg.gg...", ".gGgg.ggg.gGgg..", "..gggs.s.sggg...", "....ggssss..gg..", ".gg...gs...gGgg.", "gGggs..s.s.ggg..",
                                           ".ggg.ssss.s.g...", "..g..ggs.gg.....", "....gGgsgGgg....", ".....g.s.gg.....", ".......s........", ".......s........", ".......s........", "......ssk......."],
                                 0, 0, {"g": "639a45", "G": "98c665", "s": "9a9b93", "k": "4a4b47"})
    return out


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
