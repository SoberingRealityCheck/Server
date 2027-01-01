#!/usr/bin/env python3
"""The potter's bench for the pottery screens: brushes, their jars, a sponge, a test tile and a splashed board.

usage: bench_art.py JARS.png OUT.png       (JARS.png comes from Jars.java)

One 256x256 sheet; Bench.java knows the places. What takes a colour in the game is drawn in greys on a layer of its own.
"""
import math, random, sys
from PIL import Image

OUTLINE = (64, 34, 24, 255)
WOODS = [(214, 142, 84), (186, 104, 66), (150, 84, 58), (206, 166, 92), (122, 92, 74), (176, 72, 54)]
sheet = Image.new("RGBA", (256, 256))


def shade(c, f): return tuple(max(0, min(255, round(v * f))) for v in c[:3]) + (255,)


def outline(im, color=OUTLINE):
    out = im.copy()
    for y in range(im.height):
        for x in range(im.width):
            if im.getpixel((x, y))[3]: continue
            if any(0 <= x + a < im.width and 0 <= y + b < im.height and im.getpixel((x + a, y + b))[3] for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))): out.putpixel((x, y), color)
    return out


def brush(size, w, h, tip, axis, length, seed):
    """Body and bristles as two pictures. tip: where the bristles end; axis: the way the handle goes from there."""
    r = random.Random(seed); body, hair = Image.new("RGBA", (w, h)), Image.new("RGBA", (w, h))
    half = (1.1, 1.6, 2.2, 3.0, 3.9, 5.0)[size]; long = 6 + half * 1.5; wood = WOODS[size]; n = math.hypot(*axis); ax, ay = axis[0] / n, axis[1] / n
    for y in range(h):
        for x in range(w):
            dx, dy = x + .5 - tip[0], y + .5 - tip[1]; t = dx * ax + dy * ay; s = dx * ay - dy * ax; side = s / max(half, 1)
            lit = 1.12 if side < -.35 else .78 if side > .4 else 1
            if 0 <= t < long:
                at = t / long; wide = half * (min(1, .25 + 1.5 * at) if size < 3 else min(1, .72 + .8 * at))
                if abs(s) <= wide: hair.putpixel((x, y), shade((214, 214, 214), lit * (.86 + .22 * r.random()) * (1.05 - .25 * at)))
            elif long <= t < long + 5 and abs(s) <= half * .92:
                body.putpixel((x, y), shade((176, 172, 160) if int(t - long) != 2 else (120, 112, 104), lit))
            elif long + 5 <= t < length and abs(s) <= max(.8, min(half * .8, 2.4) * (1 - .55 * (t - long - 5) / (length - long - 5)) + .25):
                body.putpixel((x, y), shade(wood, lit * (.95 + .1 * r.random())))
    both = Image.alpha_composite(body, hair); line = outline(both)
    for y in range(h):
        for x in range(w):
            if not both.getpixel((x, y))[3] and line.getpixel((x, y))[3]: body.putpixel((x, y), OUTLINE)
    return body, hair


# 0,0: six brushes as they stand in the jar, 20 x 64 each, bristles up; 0,64 their bristles
for i, lean in enumerate((-.30, .20, -.14, .30, -.05, .12)):
    b, hair = brush(i, 20, 64, (10 + lean * 26, 2), (-lean, 1), 62, 10 + i)
    sheet.paste(b, (i * 20, 0)); sheet.paste(hair, (i * 20, 64))
# 120,0: the same in the hand, 32 x 32 each, tip at the lower left
for i in range(6):
    b, hair = brush(i, 32, 32, (1.5, 30.5), (1, -1), 40, 30 + i)
    sheet.paste(b, (120 + i % 4 * 32, i // 4 * 64)); sheet.paste(hair, (120 + i % 4 * 32, 32 + i // 4 * 64))

# 0,128: four jars, 56 x 64
jars = Image.open(sys.argv[1]).convert("RGBA")
for i in range(4): sheet.paste(outline(jars.crop((i * 56, 0, i * 56 + 56, 64))), (i * 56, 128))

# 0,192: the sponge, 36 x 24
r = random.Random(4); sp = Image.new("RGBA", (36, 24))
for y in range(1, 22):
    for x in range(1, 35):
        cx, cy = min(x - 1, 34 - x), min(y - 1, 21 - y)
        if cx + cy < 3: continue
        sp.putpixel((x, y), shade((224, 190, 88) if y < 15 else (184, 142, 62), 1 + .05 * r.uniform(-1, 1)))
for _ in range(26):
    x, y, d = r.randrange(3, 31), r.randrange(3, 19), r.choice((1, 2, 2, 3))
    for a in range(d):
        for b in range(max(1, d - 1)):
            if sp.getpixel((x + a, y + b))[3]: sp.putpixel((x + a, y + b), shade((150, 108, 50), .9 if b else .75))
sheet.paste(outline(sp), (0, 192))

# 40,192: the test tile, 32 x 40: its clay, 72,192 a dab of paint on it, 104,192 clear glaze on the lower half
tile, dab, glaze = (Image.new("RGBA", (32, 40)) for _ in range(3)); r = random.Random(9)
for y in range(1, 39):
    for x in range(1, 31):
        if min(x - 1, 30 - x) + min(y - 1, 38 - y) < 2 or (x - 15.5) ** 2 + (y - 5.5) ** 2 < 6: continue
        edge = 1.1 if x < 3 or y < 3 else .8 if x > 28 or y > 36 else 1
        tile.putpixel((x, y), shade((236, 236, 236), edge * (.95 + .07 * r.random())))
        if y > 23: glaze.putpixel((x, y), (255, 255, 255, 120 if x + y in (36, 37, 41) else 26))
for k in range(5):                                  # a few strokes of a loaded brush, drying out to the right
    y0 = 11 + k * 5
    for x in range(5 + r.randrange(3), 26 + r.randrange(3)):
        for y in range(y0, y0 + 5):
            if y < 36 and r.random() > (x - 14) / 26: dab.putpixel((x, y), shade((244, 244, 244), .94 + .1 * r.random()))
sheet.paste(outline(tile), (40, 192)); sheet.paste(dab, (72, 192)); sheet.paste(glaze, (104, 192))
sheet.save(sys.argv[2])



def board(seed, dyes, name):
    """176 x 44 on a sheet of 192 x 48"""
    im = Image.new("RGBA", (192, 48)); r = random.Random(seed); W, H, TOP = 176, 44, 31
    grain = [r.uniform(-.07, .07) for _ in range(H)]; knots = [(r.randrange(20, W - 10), r.randrange(6, TOP - 5), r.uniform(2, 4)) for _ in range(3)]
    for y in range(H):
        left = 1 if y > 1 else 2
        for x in range(left + (1 if (y * 7) % 11 == 0 else 0), W):
            wave = y + 2.2 * math.sin(x * .045) + sum(3 * math.exp(-((x - a) ** 2 / 60 + (y - b) ** 2 / 14)) for a, b, _ in knots)
            f = 1 + grain[int(wave) % H] + .025 * r.uniform(-1, 1)
            if any(((x - a) / 1.7) ** 2 + (y - b) ** 2 < c * c for a, b, c in knots): f *= .74
            c = (176, 120, 74) if y < TOP else (118, 74, 48)
            if y in (0, TOP): f *= 1.18
            if y in (TOP - 1, 15): f *= .72
            im.putpixel((x, y), shade(c, f))
    for _ in range(17):                             # splashes: a blot, and drops thrown from it
        x, y, c, s = r.uniform(6, W - 6), r.uniform(3, TOP - 4), r.choice(dyes), r.uniform(.8, 2.9); way = r.uniform(0, 6.28)
        drops = [(x, y, s)] + [(x + math.cos(way + r.uniform(-.5, .5)) * d, y + .6 * math.sin(way + r.uniform(-.5, .5)) * d, s * r.uniform(.2, .45)) for d in (s * 2.2, s * 3.4, s * 5)]
        for a, b, q in drops:
            for py in range(int(b - q - 1), int(b + q + 2)):
                for px in range(int(a - 2 * q - 1), int(a + 2 * q + 2)):
                    if 1 <= px < W and 1 <= py < TOP - 1 and ((px + .5 - a) / 1.35) ** 2 + (py + .5 - b) ** 2 <= max(.4, q * q):
                        old = im.getpixel((px, py)); im.putpixel((px, py), tuple(round(o * .25 + n * .75) for o, n in zip(old[:3], shade(c, 1.1 if py < b - q * .3 else .92)[:3])) + (255,))
    outline(im).save(sys.argv[2].replace("bench.png", name))


board(21, [(58, 92, 168), (176, 62, 52), (232, 224, 206), (92, 138, 74), (222, 170, 58), (122, 74, 148)], "bench_board.png")
CLAYS = [(150, 128, 112), (170, 150, 134), (128, 100, 86), (186, 172, 158)]
board(5, CLAYS, "wheel_board.png"); board(8, CLAYS, "wheel_board_2.png")

# ---- the wheel's tools, 128 x 128
tools = Image.new("RGBA", (128, 128))


def drawn(rows, key):
    im = Image.new("RGBA", (max(map(len, rows)), len(rows)))
    for y, row in enumerate(rows):
        for x, k in enumerate(row):
            if k in key: im.putpixel((x, y), key[k])
    return im


# 0,0: a slate in a wooden frame, 72 x 32, with what a pot can be for in chalk
r = random.Random(3); slate = Image.new("RGBA", (72, 32))
for y in range(1, 31):
    for x in range(1, 71):
        frame = x < 4 or x > 67 or y < 4 or y > 27
        if frame: slate.putpixel((x, y), shade((186, 128, 78), (1.12 if x == 1 or y == 1 else .78 if x in (3, 70) or y in (3, 30) else 1) * (.95 + .1 * r.random())))
        else: slate.putpixel((x, y), shade((58, 62, 68), .94 + .1 * r.random() + (.10 if math.sin(x * .31 + y * .7) + math.sin(y * .5 - x * .13) > 1.5 else 0)))
ICONS = [[  # cup, bowl, flower in a vase
    "...#..#.......", "..#..#........", "...#..#.......", "..............", ".########.....", ".#......###...", ".#......#..#..", ".#......#..#..", ".#......###...", ".#......#.....", "..######......"],
    ["..............", ".....#..#.....", "....#..#......", "..............", "############..", "#..........#..", ".#........#...", "..#......#....", "...######.....", "....####......", ".............."],
    ["....#.#.......", "...#.#.#..#...", "....#.#..#.#..", ".....#....#...", "......#..#....", "....#######...", ".....#...#....", "....#.....#...", "...#.......#..", "....#.....#...", ".....#####...."]]
for i, icon in enumerate(ICONS):
    for y, row in enumerate(icon):
        for x, k in enumerate(row):
            if k == "#": slate.putpixel((8 + i * 21 + x, 11 + y), shade((226, 224, 214), r.uniform(.78, 1.04)))
tools.paste(outline(slate), (0, 0))
# 72,0: the chalk ring around the one chosen, 22 x 20
for k in range(150):
    a = k / 150 * 6.9 - .6; x, y = 11 + math.cos(a) * (9.6 - k * .004), 10 + math.sin(a) * (8.4 + k * .003)
    if r.random() < .93: tools.putpixel((72 + int(x), int(y)), shade((240, 206, 120), r.uniform(.85, 1.05)))
# 0,32: a lump of clay, 30 x 22, in greys; 32,32 a handle, 16 x 24; 48,32 the cutting wire, 64 x 20
for y in range(1, 21):
    for x in range(1, 29):
        d = ((x - 14.5) / 13.4) ** 2 + ((y - 12.5) / (10.6 if y < 13 else 8)) ** 2 + .12 * math.sin(x * .9 + y * .5)
        if d < 1: tools.putpixel((x, 32 + y), shade((206, 206, 206), 1.16 - .0105 * (x + 1.4 * y) + .04 * r.uniform(-1, 1) + (-.14 if (x * 2 + y * 3) % 23 == 0 else 0)))
for y in range(24):
    for x in range(16):
        d = math.hypot((x - 2.5) / 10.5, (y - 11.5) / 9.5)
        if .66 < d < 1.05 and x > 1: tools.putpixel((32 + x, 32 + y), shade((206, 206, 206), 1.1 - .012 * (x + y * 1.6) + (.1 if .8 < d < .9 else 0)))
for x in range(6, 58): tools.putpixel((48 + x, 32 + 10 + round(5 * math.sin(x / 52 * 6.3))), (214, 210, 198, 255) if x % 5 else (150, 146, 138, 255))
for cx in (4, 59):
    for y in range(2, 18):
        for x in range(-3, 4):
            if abs(x) <= (2.6 if 4 < y < 15 else 3.2): tools.putpixel((48 + cx + x, 32 + y), shade((178, 108, 62), (1.15 if x < -1 else .8 if x > 1 else 1) * (.7 if y in (4, 15) else 1)))
for box in ((0, 32, 30, 54), (32, 32, 48, 56), (48, 32, 112, 52)):
    tools.paste(outline(tools.crop(box)), box[:2])
# 0,64 and 24,64: a potter's hand, open and closed, 20 x 22
SKIN = {"o": OUTLINE, "s": (222, 222, 222, 255), "l": (246, 246, 246, 255), "d": (184, 184, 184, 255), "c": (204, 204, 204, 255), "m": (168, 168, 168, 255)}     # all clay, and takes its colour
OPEN = ["......oo............", ".....olsooo.........", "..oo.olsolsoo.......", ".olsoolsolsolso.....", ".olssolsolsolso.....", "..olsolsolsolso.....", "..olssssssssslso....", "ooo.olsssssssssso...",
        "olsoolsssssssssso...", "olssosssssssssso....", ".olssssssssssdo.....", "..olsssssssssdo.....", "...olssssssssdo.....", "....olssssssdo......", ".....olssssddo......", ".....occcccmmo......", ".....omcccccmo......", "......oooooo........"]
SHUT = ["....................", "....................", "....................", "......oooooo........", ".....olsolsoloo.....", "....oolsolsolslo....", "...olosssssssslso...", "...olsssssssssslo...",
        "..oolssssssssssdo...", ".olslsssssssssdo....", ".olssssssssssddo....", "..olsssssssssdo.....", "...olssssssssdo.....", "....olssssssdo......", ".....olssssddo......", ".....occcccmmo......", ".....omcccccmo......", "......oooooo........"]
r2 = random.Random(6)
for i, rows in enumerate((OPEN, SHUT)):
    im = drawn(rows, SKIN)
    for _ in range(16):                             # clay on it
        x, y = r2.randrange(3, 14), r2.randrange(1, 14)
        if im.getpixel((x, y))[3] and im.getpixel((x, y)) != OUTLINE: im.putpixel((x, y), SKIN["c"])
    tools.paste(im, (i * 24, 64))
tools.save(sys.argv[2].replace("bench.png", "wheel.png"))

# ---- the glazing bench, 256 x 128
g = Image.new("RGBA", (256, 128)); r = random.Random(12)
for y in range(1, 9):                               # 0,0: a shelf, 256 x 10
    for x in range(1, 255): g.putpixel((x, y), shade((176, 120, 74) if y < 4 else (118, 74, 48), (1.15 if y == 1 else .8 if y == 8 else 1) * (1 + .07 * math.sin(x * .11 + y * 2) + .03 * r.uniform(-1, 1))))
g.paste(outline(g.crop((0, 0, 256, 10))), (0, 0))


def jar(kind):                                      # 26 x 32: what is behind the things in it, and the glass before them, clear or clouded
    im = Image.new("RGBA", (26, 32))
    for y in range(1, 31):
        for x in range(1, 25):
            if y < 6:
                if 4 <= x <= 21 and kind: im.putpixel((x, y), shade((196, 150, 96), (1.15 if y == 1 else .8 if y == 5 else 1) * (.94 + .1 * r.random())))
                continue
            if min(x - 1, 24 - x) + min(y - 6, 30 - y) < 2: continue
            if kind == 0: im.putpixel((x, y), (214, 200, 178, 150))
            elif x in (3, 4) and 9 < y < 24 or x == 6 and 9 < y < 15: im.putpixel((x, y), (255, 255, 255, 130))
            elif kind == 2: im.putpixel((x, y), (44, 36, 32, 196))
            elif x > 21 or y > 28: im.putpixel((x, y), (30, 30, 40, 50))
    return outline(im) if kind else im


for k in range(3): g.paste(jar(k), (k * 28, 16))
bowl, top = Image.new("RGBA", (84, 48)), Image.new("RGBA", (84, 24))      # 88,16: the mixing bowl; 172,16: the glaze in it, in greys
for y in range(48):
    for x in range(84):
        rim = ((x - 41.5) / 40) ** 2 + ((y - 12) / 11) ** 2; hole = ((x - 41.5) / 36.5) ** 2 + ((y - 12) / 8.8) ** 2; wall = 40 * math.sqrt(max(0, 1 - ((y - 12) / 33) ** 2.2)) if y >= 12 else 0
        if hole < 1:
            bowl.putpixel((x, y), shade((206, 184, 152), .62 + .25 * (x / 84)))
            if ((x - 41.5) / 34) ** 2 + ((y - 14) / 6.6) ** 2 < 1: top.putpixel((x, y), shade((226, 226, 226), 1.06 - .012 * y + .03 * r.uniform(-1, 1)))
        elif rim < 1: bowl.putpixel((x, y), shade((232, 216, 188), 1.04 - .0025 * x))
        elif abs(x - 41.5) < max(wall, 15 if 40 <= y < 46 else 0) and y < 46:
            band = 24 <= y <= 26 or y == 29; side = (x - 41.5) / 40
            bowl.putpixel((x, y), shade((92, 112, 140) if band else (216, 196, 164), (1.05 if side < -.45 else .7 if side > .55 else .92) * (.97 + .05 * r.random())))
g.paste(outline(bowl), (88, 16)); g.paste(top, (172, 16))
spoon, wet = Image.new("RGBA", (20, 24)), Image.new("RGBA", (20, 24))     # 176,48: a wooden spoon; 198,48: what is on it
for y in range(24):
    for x in range(20):
        t, s = ((x - 2) - (y - 22)) / 1.414, ((x - 2) + (y - 22)) / 1.414
        if ((t - 4) / 4.6) ** 2 + (s / 3) ** 2 < 1:
            spoon.putpixel((x, y), shade((186, 128, 78), 1.1 if s < 0 else .85))
            if ((t - 4) / 3.3) ** 2 + (s / 1.9) ** 2 < 1: wet.putpixel((x, y), shade((226, 226, 226), 1.05 if s < 0 else .9))
        elif 8 <= t < 23 and abs(s) < 1.1: spoon.putpixel((x, y), shade((186, 128, 78), 1.12 if s < 0 else .8))
g.paste(outline(spoon), (176, 48)); g.paste(wet, (198, 48))
puff = drawn(["...lll....", "..lssslll.", ".lsssssssl", "lsssssssss", "ssssssssdd", ".ddssdddd.", "...dd....."], {"l": (226, 222, 216, 235), "s": (178, 174, 170, 225), "d": (128, 122, 120, 215)}); g.paste(puff, (220, 48))
for f in range(4):                                  # 0,72 and on: the swirl of the spoon, four pictures of 84 x 24
    im = Image.new("RGBA", (84, 24))
    for y in range(24):
        for x in range(84):
            a, b = (x - 41.5) / 33, (y - 14) / 6.2; d = math.hypot(a, b)
            if d < .96 and math.sin(d * 9 - math.atan2(b, a) * 2 + f * math.pi / 2) > .72: im.putpixel((x, y), (255, 255, 255, 255))
    g.paste(im, (84 * (f % 2), 72 + 24 * (f // 2)))
g.save(sys.argv[2].replace("bench.png", "glaze.png"))

# ---- the kiln's slate, 128 x 64
k = Image.new("RGBA", (128, 64)); r = random.Random(17)
for y in range(1, 47):                              # 0,0: 84 x 48
    for x in range(1, 83):
        if x < 4 or x > 79 or y < 4 or y > 43: k.putpixel((x, y), shade((186, 128, 78), (1.12 if x == 1 or y == 1 else .78 if x in (3, 82) or y in (3, 46) else 1) * (.95 + .1 * r.random())))
        else: k.putpixel((x, y), shade((58, 62, 68), .94 + .1 * r.random() + (.10 if math.sin(x * .31 + y * .7) + math.sin(y * .5 - x * .13) > 1.5 else 0)))
k.paste(outline(k.crop((0, 0, 84, 48))), (0, 0))
WOOD = {"#": (176, 120, 74, 255), "o": (222, 176, 118, 255), "d": (126, 80, 50, 255)}
k.paste(drawn([".##.", "#oo#", "#oo#", ".dd."], WOOD), (88, 0))                                          # a log end, and where one could lie
k.paste(drawn([".##.", "#..#", "#..#", ".##."], {"#": (120, 122, 124, 255)}), (94, 0))
CONE = {"#": (236, 226, 204, 255), "d": (190, 176, 150, 255), "b": (150, 96, 66, 255)}
k.paste(drawn(["...#....", "...#....", "..##....", "..##d...", "..##d...", ".###d...", ".###d...", ".###dd..", "####dd.."], CONE), (88, 8))      # a cone before the fire, and after
k.paste(drawn(["........", "........", "........", "..###...", ".##dd##.", ".##d..##", ".##d...#", ".###d..#", "####dd.."], {"#": (246, 176, 84, 255), "d": (206, 112, 52, 255)}), (98, 8))
k.paste(drawn(["######.", "#....##", "#....##", "#....#.", ".####.."], {"#": (226, 224, 214, 255)}), (108, 0))                                # a cup in chalk
k.save(sys.argv[2].replace("bench.png", "kiln.png"))
