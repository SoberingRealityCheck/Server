"""Textures of our own woods, drawn from the real tree and one building tradition each (../README.md, "Our own woods").

    python3 tools/wood_art.py SHEET.png     # a contact sheet to look at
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
# Bark: smooth cream with a green cast (it holds chlorophyll), black brows and eyes where the tree dropped its lower branches.
BARK = {"h": "e4e1cb", "a": "d5d2b8", "b": "c4c2a5", "c": "adad8e", "d": "8c8d70", "m": "635c4a", "k": "35302a", "K": "1e1b18"}
# Peeled wood: pale straw with brown shadows. The shader bleaches light woods, so it is drawn darker than it is.
WOOD = {"h": "e2d0ab", "a": "d2bd95", "b": "bfa87f", "c": "a38a62", "d": "7c6443", "k": "523f2a"}
# Door paint: the sun-faded blue of village doors and window frames, worn to the wood at the edges.
BLUE = {"h": "8fc3c9", "a": "6ba8b5", "b": "5291a3", "c": "3f778c", "d": "2c566b", "k": "1f3d4e", "w": "dccca9", "W": "c5b28b"}

EYE = ["...mKm...", ".mKk.kKm.", "Kk.....kK", "..mkKKm..", ".kKKKKKk.", "..mKKkm..", "....d...."]
BROW = ["..mKKm..", "mKk..kKm", "k......k"]
SCAR = ["mKKkm"]
NICK = ["kKm"]
# Shepherds from New Mexico and the Basque Country cut pictures into aspens along their summer trails; the cut heals black.
SHEEP = [".KKKKK...", "K.....KK.", "K......kK", "K.....KK.", ".KKKKK...", ".k.k.k.k.", ".k.k.k.k."]


def aspen_bark(seed, marks):
    """marks: (picture, x, y). The skin is a cream sheet with faint upright shading and fine level wrinkles."""
    r = random.Random(seed); img = blank()
    col = [r.choice("aabb") for _ in range(16)]
    for x in range(16):
        for y in range(16): img[y][x] = BARK[col[x]]
    for _ in range(7):      # light and shaded patches, taller than wide
        x, y, h, c = r.randrange(16), r.randrange(16), r.randint(3, 6), r.choice("hhcb")
        for j in range(h): img[(y + j) % 16][x] = BARK[c]
    for _ in range(6):      # wrinkles run round the trunk
        x, y, n = r.randrange(16), r.randrange(16), r.randint(2, 4)
        for i in range(n): img[y][(x + i) % 16] = BARK["c" if i else "d"]
    for rows, x, y in marks: stamp(img, rows, x, y, BARK)
    return img


def aspen_logs():
    return {"aspen_log": aspen_bark(3, [(SCAR, 9, 3), (NICK, 2, 9), (NICK, 11, 13)]),
            "aspen_log_eye": aspen_bark(4, [(EYE, 4, 4), (NICK, 13, 14)]),
            "aspen_log_brow": aspen_bark(5, [(BROW, 1, 2), (BROW, 8, 10), (NICK, 11, 5)]),
            "aspen_log_carved": aspen_bark(6, [(SHEEP, 4, 5), (SCAR, 11, 1)])}


SMALL_EYE = [".mKKm.", "Kk..kK", ".mKKm.", "kKkkKk", ".mKKm."]
SMALL_BROW = [".mKKm.", "Kk..kk", "......", ".kKm.."]


def aspen_thin():
    """Bark for thin stems: only the middle six pixels show, so the marks are smaller and sit there."""
    return {"aspen_thin": aspen_bark(14, [(NICK, 6, 2), (NICK, 9, 13)]),
            "aspen_thin_eye": aspen_bark(15, [(SMALL_EYE, 5, 5)]), "aspen_thin_brow": aspen_bark(16, [(SMALL_BROW, 5, 6)])}


def aspen_top(bark=True):
    img = blank(); r = random.Random(8)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)) * .45 + ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** .5 * .55
            img[y][x] = WOOD["c" if d < 1.2 else "abab"[int(d / 1.35) % 4] if int(d / 1.35) % 2 == 0 else "b"]
            if int(d / .9) % 3 == 2: img[y][x] = WOOD["c"]
            if d > 6.6 and bark: img[y][x] = BARK[r.choice("abc" if d < 7.6 else "bcd")]
            elif d > 6.9: img[y][x] = WOOD["b"]
    return img


def aspen_stripped():
    r = random.Random(12); img = blank()
    shade = "abaabhabcabahbab"
    for x in range(16):
        for y in range(16): img[y][x] = WOOD[shade[x]]
    for _ in range(9):
        x, y = r.randrange(16), r.randrange(16)
        for j in range(r.randint(3, 7)): img[(y + j) % 16][x] = WOOD[r.choice("hbc")]
    stamp(img, [".cc.", "cddc", ".cc."], 9, 6, WOOD); stamp(img, ["cd"], 3, 13, WOOD)
    return img


def aspen_planks():
    """Latillas: peeled aspen poles laid side by side, round in section, as on the ceilings of adobe houses."""
    r = random.Random(21); img = blank()
    for p in range(4):
        for x in range(16):
            for k, c in enumerate("habd"): img[p * 4 + k][x] = WOOD[c]
        for _ in range(3):                              # the drawknife leaves long flats
            x, n = r.randrange(16), r.randint(3, 5)
            for i in range(n): img[p * 4 + 1][(x + i) % 16] = WOOD["h"]
        for _ in range(2):
            x, n = r.randrange(16), r.randint(2, 4)
            for i in range(n): img[p * 4 + 2][(x + i) % 16] = WOOD["c"]
        for x in range(16):
            if r.random() < .3: img[p * 4 + 3][x] = WOOD["k"]
    for x, p in ((4, 0), (12, 2)):                       # a knot here and there, and where the next pole begins
        stamp(img, ["dc", "kd"], x, p * 4 + 1, WOOD)
    for x, p in ((9, 1), (2, 3)):
        for k, c in enumerate("cddk"): img[p * 4 + k][x] = WOOD[c]
    return img


def aspen_latillas():
    """The same poles laid slantwise between beams, in a herringbone."""
    r = random.Random(5); img = blank(); knots = {(r.randrange(16), r.randrange(16)) for _ in range(5)}
    for y in range(16):
        for x in range(16):
            u = x if x < 8 else 15 - x
            k = (y + u) % 4
            img[y][x] = WOOD["habd"[k]]
            if x in (7, 8): img[y][x] = WOOD["bcdk"[k]]
            elif (x, y) in knots and k in (1, 2): img[y][x] = WOOD["d"]
    return img


def frame(w, h, r):
    """A painted board frame, lit from the top left."""
    img = [[BLUE[r.choice("aaaaab")] for _ in range(w)] for _ in range(h)]
    for y in range(h): img[y][0], img[y][w - 1] = BLUE["h"], BLUE["c"]
    for x in range(w): img[0][x], img[h - 1][x] = BLUE["h"], BLUE["c"]
    return img


def panel(img, x, y, w, h):
    """A raised field in a sunk groove."""
    for j in range(h):
        for i in range(w):
            c = "d" if i == 0 or j == 0 else "h" if i == w - 1 or j == h - 1 else None
            if c is None: c = "a" if i == 1 or j == 1 else "c" if i == w - 2 or j == h - 2 else "b"
            img[y + j][x + i] = BLUE[c]


def spindles(img, x, y, w, h):
    """An open light with turned spindles every third pixel, each with a bead in the middle and at its ends."""
    for j in range(-1, h + 1):
        for i in range(w):
            if j == -1: img[y + j][x + i] = BLUE["d"]; continue
            if j == h: img[y + j][x + i] = BLUE["h"]; continue
            on = i % 3 == 1
            img[y + j][x + i] = BLUE["h" if j in (0, h // 2, h - 1) else "b"] if on else None
            if not on and j == h // 2: img[y + j][x + i] = BLUE["a" if i % 3 == 0 else "c"]


def worn(img, spots):
    """Bare wood where hands, feet and sun took the paint."""
    for x, y in spots: img[y][x] = WOOD["b" if (x + y) % 2 else "c"]


def aspen_door():
    """A paneled village door: turned spindles above raised fields, pegged together, with a wooden latch and no iron."""
    img = frame(16, 32, random.Random(31))
    spindles(img, 2, 3, 12, 9)
    for y, h in ((14, 8), (23, 7)):
        panel(img, 2, y, 6, h); panel(img, 8, y, 6, h)
    worn(img, [(0, 31), (1, 31), (2, 31), (3, 31), (0, 30), (1, 30), (0, 29), (7, 31), (8, 31), (13, 31), (14, 31), (15, 31), (15, 30), (15, 17), (15, 18), (15, 19), (14, 18), (15, 0), (14, 0), (0, 12)])
    for x, y in ((1, 1), (14, 1), (1, 13), (14, 13), (1, 22), (14, 22)): img[y][x] = WOOD["d"]     # pegs
    stamp(img, ["ha", "dk"], 13, 15, WOOD)
    return img


def aspen_trapdoor():
    """A window shutter of the same blue."""
    img = frame(16, 16, random.Random(41))
    spindles(img, 2, 3, 12, 5)
    panel(img, 2, 9, 6, 5); panel(img, 8, 9, 6, 5)
    worn(img, [(0, 15), (1, 15), (2, 15), (0, 14), (15, 15), (14, 15), (15, 3), (15, 4), (9, 15), (15, 0)])
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)): img[y][x] = WOOD["d"]
    return img


LEAF_GREY = {"h": "e2e2e2", "a": "c0c0c0", "b": "a0a0a0", "c": "7c7c7c", "d": "5e5e5e"}


def aspen_leaves():
    """Small round leaves, each hanging free of the next, a few turned to show a pale back. Grey: the region and season give the color."""
    r = random.Random(77); img = blank()
    for tone, count in (("d", 26), ("c", 22), ("b", 20), ("a", 13), ("h", 6)):         # deep leaves first
        for _ in range(count):
            x, y = r.randrange(16), r.randrange(16)
            lit, body = {"d": ("d", "d"), "c": ("c", "d"), "b": ("b", "c"), "a": ("a", "b"), "h": ("h", "a")}[tone]
            stamp(img, r.choice([["lb", "bb"], ["lb", "bb"], ["lb"], ["l", "b"]]), x, y, {"l": LEAF_GREY[lit], "b": LEAF_GREY[body]})
    for _ in range(30): img[r.randrange(16)][r.randrange(16)] = None                    # sky
    lit = [int(v[:2], 16) for row in img for v in row if v]; k = 144 / (sum(lit) / len(lit))      # as bright as vanilla's oak leaves
    return [[v and f"{min(255, round(int(v[:2], 16) * k)):02x}" * 3 for v in row] for row in img]


SAPLING = ["................", "......gg........", ".....gGgg.gg....", "....gggGg.Ggg...", ".....gg.ggggg...", "...gg.gGgsgg....", "..gGgg.ggs..gg..",
           "..ggGggs.sg.Ggg.", "...gg..ssggggg..", ".....gg.sgGg.g..", "....gGgsw.gg....", ".....gg.w.......", "........w.......", ".......kw.......", "........w.......", ".......cwk......"]
LEAF = {"g": "7fae45", "G": "a9cd62", "s": "8d8f6c", "w": "e6e3cd", "k": "3f3a33", "c": "c6c6a8"}


def aspen():
    out = {**aspen_logs(), **aspen_thin(), "aspen_log_top": aspen_top(), "stripped_aspen_log": aspen_stripped(), "stripped_aspen_log_top": aspen_top(False),
           "aspen_planks": aspen_planks(), "aspen_latillas": aspen_latillas(), "aspen_leaves": aspen_leaves(), "aspen_trapdoor": aspen_trapdoor(),
           "aspen_sapling": stamp(blank(), SAPLING, 0, 0, LEAF)}
    door = aspen_door()
    out["aspen_door_top"], out["aspen_door_bottom"] = door[:16], door[16:]
    return out


def rgba(v):
    return (0, 0, 0, 0) if v is None else (int(v[:2], 16), int(v[2:4], 16), int(v[4:], 16), 255)


if __name__ == "__main__":
    import sys
    from PIL import Image
    pics = aspen(); S = 8; cols = 5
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
    sheet.save(sys.argv[1]); print(names)
