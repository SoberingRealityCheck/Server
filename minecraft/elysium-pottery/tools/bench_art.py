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

# the board: 176 x 44, on its own sheet of 192 x 48
board = Image.new("RGBA", (192, 48)); r = random.Random(21); W, H, TOP = 176, 44, 31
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
        board.putpixel((x, y), shade(c, f))
DYES = [(58, 92, 168), (176, 62, 52), (232, 224, 206), (92, 138, 74), (222, 170, 58), (122, 74, 148)]
for _ in range(17):                                 # splashes: a blot, and drops thrown from it
    x, y, c, s = r.uniform(6, W - 6), r.uniform(3, TOP - 4), r.choice(DYES), r.uniform(.8, 2.9); way = r.uniform(0, 6.28)
    drops = [(x, y, s)] + [(x + math.cos(way + r.uniform(-.5, .5)) * d, y + .6 * math.sin(way + r.uniform(-.5, .5)) * d, s * r.uniform(.2, .45)) for d in (s * 2.2, s * 3.4, s * 5)]
    for a, b, q in drops:
        for py in range(int(b - q - 1), int(b + q + 2)):
            for px in range(int(a - 2 * q - 1), int(a + 2 * q + 2)):
                if 1 <= px < W and 1 <= py < TOP - 1 and ((px + .5 - a) / 1.35) ** 2 + (py + .5 - b) ** 2 <= max(.4, q * q):
                    old = board.getpixel((px, py)); board.putpixel((px, py), tuple(round(o * .25 + n * .75) for o, n in zip(old[:3], shade(c, 1.1 if py < b - q * .3 else .92)[:3])) + (255,))
outline(board).save(sys.argv[2].replace(".png", "_board.png"))
