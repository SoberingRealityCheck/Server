#!/usr/bin/env python3
"""Carved relief murals: a depth picture, cut into blocks at half-block precision.

The scene is drawn as a depth image with two pixels to a block. Each block cell then holds 2x2x2 octants, and
the slab or stair (straight, inner corner or outer corner) that matches them best is chosen.
usage: mural.py OUT.txt [--preview shade.png]     lines are setblock commands for a server console; view from +z
"""
import argparse, math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 81, 61            # blocks
PW, PH = W * 2, H * 2    # depth pixels
DEEP = 6                 # half-blocks of relief


class Scene:
    """Depth layers in half blocks. Later strokes sit on top where they are prouder."""

    def __init__(self):
        self.depth = np.zeros((PH, PW), np.float32)
        self.gold = np.zeros((PH, PW), bool)
        self.groove = False

    def _lay(self, mask_img, depth, soft, gold):
        if soft:                                   # round the edges off
            mask_img = mask_img.filter(ImageFilter.GaussianBlur(soft))
        m = np.asarray(mask_img, np.float32) / 255
        if self.groove:                            # a cut line round the form, or neighbours melt together
            wide = np.asarray(mask_img.filter(ImageFilter.MaxFilter(3)), np.float32) / 255
            ring = (wide > 0.5) & (m <= 0.5)
            self.depth[ring] = np.minimum(self.depth[ring], max(depth - 4, 1))
        self.depth = np.maximum(self.depth, m * depth)
        if gold:
            self.gold |= m > 0.5
        elif depth > 3:                            # prouder stone stands clear of the gold
            self.gold &= m <= 0.5

    def cut(self, pts, depth):
        """Carve back into what is already there: eyes, mouths, joints."""
        im = Image.new("L", (PW, PH))
        ImageDraw.Draw(im).polygon(pts, fill=255)
        self.depth[np.asarray(im) > 127] = depth

    def poly(self, pts, depth, soft=0, gold=False):
        im = Image.new("L", (PW, PH))
        ImageDraw.Draw(im).polygon(pts, fill=255)
        self._lay(im, depth, soft, gold)

    def disc(self, x, y, r, depth, soft=0):
        im = Image.new("L", (PW, PH))
        ImageDraw.Draw(im).ellipse((x - r, y - r, x + r, y + r), fill=255)
        self._lay(im, depth, soft, False)

    def stroke(self, pts, w0, w1, depth, soft=0, gold=False):
        """A tapering line through pts."""
        im = Image.new("L", (PW, PH))
        d = ImageDraw.Draw(im)
        pts = bezier(pts, 90)
        for i, (x, y) in enumerate(pts):
            r = (w0 + (w1 - w0) * i / (len(pts) - 1)) / 2
            d.ellipse((x - r, y - r, x + r, y + r), fill=255)
        self._lay(im, depth, soft, gold)


def bezier(ctrl, n):
    out = []
    for i in range(n):
        t, p = i / (n - 1), [np.array(c, float) for c in ctrl]
        while len(p) > 1:
            p = [a + (b - a) * t for a, b in zip(p, p[1:])]
        out.append((float(p[0][0]), float(p[0][1])))
    return out


def collar(s, at, along, half, anchor):
    """The one restraint shape, the same as on the warp stations: a toothed band round a limb, braced to the frame."""
    (x, y), (ax, ay) = at, along
    n = math.hypot(ax, ay)
    ax, ay = ax / n, ay / n
    px, py = -ay, ax                                       # across the limb
    def p(u, v):
        return (x + ax * u + px * v, y + ay * u + py * v)
    s.stroke([anchor, p(0, half + 2 if (anchor[0] - x) * px + (anchor[1] - y) * py > 0 else -half - 2)], 4, 3.4, 3)
    s.groove = True
    s.poly([p(-4, -half - 3), p(4, -half - 3), p(4, half + 3), p(-4, half + 3)], 6)
    s.groove = False
    s.poly([p(-1, -half - 3), p(1, -half - 3), p(1, half + 3), p(-1, half + 3)], 4)      # the channel down its middle
    for side in (-1, 1):
        s.poly([p(-2, side * (half + 1)), p(2, side * (half + 1)), p(2, side * (half + 5)), p(-2, side * (half + 5))], 6)


CX = PW / 2


def both(pts):
    return [pts, [(2 * CX - x, y) for x, y in pts]]


def at(cy, r, deg, cx=CX):
    """A point on a circle; 0 is straight up, turning to the right."""
    a = math.radians(deg)
    return (cx + r * math.sin(a), cy - r * math.cos(a))


def frame(s, ornate=1):
    """A square field with a stepped border; ornate 0 is a single plain fillet."""
    for inset, depth in ((3, 4), (8, 2))[:1 + (ornate > 0)]:
        for x0, y0, x1, y1 in ((inset, inset, PW - inset, inset), (inset, inset, inset, PH - 1), (PW - inset, inset, PW - inset, PH - 1)):
            s.stroke([(x0, y0), (x1, y1)], 2.6, 2.6, depth)
    if ornate:
        for x in (18, PW - 18):
            s.poly([(x, 10), (x + 9, 19), (x, 28), (x - 9, 19)], 3)
            s.poly([(x, 15), (x + 4, 19), (x, 23), (x - 4, 19)], 5)
    if ornate > 1:
        for x in range(30, PW - 29, 8):
            s.poly([(x - 3, 9), (x + 3, 9), (x, 15)], 3)


def circle(s, cy, r, w, depth, gaps=()):
    for d in range(0, 360, 3):
        if not any(lo <= d < hi for lo, hi in gaps):
            s.stroke([at(cy, r, d), at(cy, r, d + 3)], w, w, depth)


def ring(s, cy, r=45, gaps=(), ticks=15):
    """The ring it is held on: one true circle, in two bands, with ticks."""
    circle(s, cy, r, 4, 4, gaps)
    circle(s, cy, r - 7, 2, 2, gaps)
    for d in range(0, 360, ticks):
        if not any(lo <= d < hi for lo, hi in gaps):
            s.stroke([at(cy, r - 6, d), at(cy, r - 1, d)], 1.6, 1.6, 3)


def creature(s, cy, k=1.0, bow=1.0, spread=1.0, shut=True):
    """It: a kite of a body, four straight blades a side, legs folded under, a horned head.

    k is its size, bow how far the head hangs (0 raised, 1 over its breast), spread how open the wings are."""
    def p(x, y):
        return (CX + x * k, cy + y * k)
    s.groove = True
    for i, tip in enumerate((38, 62, 86, 110)):
        length, half = 43 - i * 3, 6 if i < 3 else 5
        tip = 20 + (tip - 20) * spread
        for side in (1, -1):
            def w(r, deg):
                a = math.radians(side * deg)
                return p(r * math.sin(a), -r * math.cos(a))
            s.poly([p(side * 7, -2), w(length - 9, tip - half), w(length, tip), w(length - 9, tip + half)], 2 + (i % 2))
            s.stroke([p(side * 7, -2), w(length, tip)], 1.6, 1.2, 4 + (i % 2))
    s.poly([p(0, -26), p(14, -6), p(0, 14), p(-14, -6)], 5)
    for side in (1, -1):
        s.poly([p(side * x, y) for x, y in ((9, 1), (24, 14), (17, 26), (13, 22), (17, 15), (5, 8))], 4)
    for n in range(4):
        y = -22 + n * 6
        s.poly([p(0, y), p(6 - n * 0.4, y + 5), p(0, y + 3), p(-6 + n * 0.4, y + 5)], 6)
    hy = -44 + 50 * bow                       # the crown of the head
    if bow < 0.6:
        s.stroke([p(0, -20), p(0, hy + 20)], 8 * k, 7 * k, 4)
    s.poly([p(x, hy + y) for x, y in ((-10, 0), (10, 0), (12, 10), (5, 16), (3, 27), (-3, 27), (-5, 16), (-12, 10))], 6)
    for side in (1, -1):
        s.poly([p(side * x, hy + y) for x, y in ((8, 2), (22, -3), (25, -15), (18, -7), (7, -3))], 6)
    s.groove = False
    for side in (1, -1):
        eye = ((10, 8), (3, 11), (3, 13), (9, 11)) if shut else ((10, 6), (3, 10), (3, 14), (9, 12))
        s.cut([p(side * x, hy + y) for x, y in eye], 1)
    s.cut([p(-1, hy + 14), p(1, hy + 14), p(1, hy + 25), p(-1, hy + 25)], 3)


def clamps(s, cy, grip, anchor, angles=(50, -50, 98, -98)):
    """The one shape, the same size in every panel."""
    s.groove = True
    for d in angles:
        c, a = at(cy, grip, d), at(cy, anchor, d)
        collar(s, c, (c[0] - CX, c[1] - cy), 3, a)
    s.groove = False


def ground(x, top=107):
    return top + (300 - math.sqrt(300 * 300 - (x - CX) ** 2))


def earth(s, top=107):
    arc = [(x, ground(x, top)) for x in range(9, PW - 8, 3)]
    s.poly(arc + [(PW - 10, PH - 1), (9, PH - 1)], 2)
    s.stroke(arc, 3, 3, 4)


def figure(s, x, y, tall, arms="up", look=0):
    """A person: a straight robe and a diamond head. look turns the head aside."""
    s.poly([(x - 4, y), (x + 4, y), (x + 1.8, y - tall), (x - 1.8, y - tall)], 5)
    h = x + look * 3
    s.poly([(h, y - tall - 6), (h + 3, y - tall - 3), (h, y - tall), (h - 3, y - tall - 3)], 6)
    for side in (-1, 1):
        if arms == "up":
            s.stroke([(x, y - tall + 3), (x + side * 6, y - tall + 3)], 1.8, 1.8, 4)
            s.stroke([(x + side * 6, y - tall + 3), (x + side * 6, y - tall - 4)], 1.8, 1.8, 4)
    if arms == "pull":
        s.stroke([(x, y - tall + 3), (x + (6 if x < CX else -6), y - tall - 3)], 1.8, 1.8, 4)


def tower(s, x, y, tall, w=4.5, lean=0.0, lit=True):
    """A city spire in three setbacks; fallen ones lean, dead ones have no windows."""
    for i, (frac, half) in enumerate(((0.5, w), (0.8, w * 0.65), (1.0, w * 0.35))):
        top, dx = y - tall * frac, lean * tall * frac
        s.poly([(x - half, y), (x + half, y), (x + half + dx, top), (x - half + dx, top)], 3 + i)
    s.stroke([(x + lean * tall, y - tall), (x + lean * tall * 1.2, y - tall * 1.2)], 1.6, 1.0, 4)
    if lit:
        for j in range(1, 4):
            h = y - tall * j * 0.13
            s.cut([(x - 1, h - 2), (x + 1, h - 2), (x + 1, h), (x - 1, h)], 1)


def scene_tear():
    """First: a rent in the world, and the creature whole and free beyond it."""
    s = Scene()
    frame(s)
    cy = 60
    pts = []
    for i in range(24):                                   # the torn edge: long and short teeth
        x, y = at(0, (58, 47)[i % 2], i * 15, 0)
        pts.append((CX + x * 1.2, cy + y))
    for a, b in zip(pts, pts[1:] + pts[:1]):
        s.stroke([a, b], 3, 3, 4)
    for i in range(0, 24, 2):
        x, y = pts[i]
        s.stroke([(x, y), (CX + (x - CX) * 1.3, cy + (y - cy) * 1.3)], 3, 1, 2)
    creature(s, cy + 8, k=1.0, bow=0.0, spread=1.15, shut=False)
    return s


def scene_catching():
    """Second: figures and machines draw it through; the clamps close."""
    s = Scene()
    frame(s)
    cy = 46
    creature(s, cy, k=0.94, bow=0.35, spread=1.05, shut=False)
    clamps(s, cy, 34, 66, angles=(52, -52, 100, -100))
    for side in (-1, 1):
        for x in (20, 48):                                # lines hauled from below
            px = CX + side * (CX - x)
            s.stroke([(px, PH - 26), (CX + side * 24, cy + 6 + x / 4)], 1.8, 1.8, 3)
    earth(s, 112)
    s.groove = True
    for side in (-1, 1):
        for x in (20, 34, 48, 62):
            px = CX + side * (CX - x)
            figure(s, px, ground(px, 112) + 1, 13, "pull")
        mx = CX + side * 68                               # a hauling machine: a square on four legs
        s.poly([(mx - 7, 66), (mx + 7, 66), (mx + 7, 78), (mx - 7, 78)], 4)
        s.poly([(mx - 3, 69), (mx + 3, 69), (mx + 3, 75), (mx - 3, 75)], 6)
        for dx in (-7, 7):
            s.stroke([(mx + dx, 77), (mx + dx * 1.6, 88)], 2, 2, 4)
    s.groove = False
    return s


def scene_harness():
    """Third, the proud one: bound on the ring above the Earth, its strength running down to the cities."""
    s = Scene()
    frame(s, ornate=2)
    cy = 46
    for d in range(-120, 121, 12):                        # a sunburst behind all of it
        s.stroke([at(cy, 47, d), at(cy, 53 if d % 24 else 62, d)], 2, 1, 2)
    ring(s, cy, 45, ticks=10)
    creature(s, cy, k=0.82, bow=0.6, spread=1.0)
    clamps(s, cy, 34, 45)
    earth(s, 108)
    for x, y in ((30, 90), (62, 88), (100, 88), (132, 90)):
        s.stroke([at(cy, 45, 180 + (CX - x) * 0.5), (x, y)], 1.6, 1.6, 4)
    s.groove = True
    for x, tall in zip((16, 30, 45, 62, 81, 100, 117, 132, 146), (15, 20, 16, 23, 17, 23, 16, 20, 15)):
        tower(s, x, ground(x, 108) + 1, tall)
    s.groove = False
    return s


def scene_lash():
    """Fourth: it strains, the ring breaks, the cities go dark."""
    s = Scene()
    frame(s)
    cy = 50
    ring(s, cy, 45, gaps=((24, 42), (318, 336), (150, 210)))
    for r, d, size in ((55, 33, 6), (52, -33, 6), (58, 24, 3), (56, -42, 3), (50, 164, 5), (54, 196, 4)):
        x, y = at(cy, r, d)                               # pieces thrown off
        s.poly([(x, y - size), (x + size, y), (x - 1, y + size * 0.6), (x - size * 0.6, y - 1)], 4)
    creature(s, cy, k=0.79, bow=0.25, spread=1.3, shut=False)
    clamps(s, cy, 34, 45)
    for side in (-1, 1):                                  # jagged strokes where it pulls
        for d in (20, 74, 122):
            a, b, c = at(cy, 48, side * d), at(cy, 55, side * (d + 5)), at(cy, 63, side * (d - 2))
            s.stroke([a, b], 2.2, 2.0, 3)
            s.stroke([b, c], 2.0, 0.8, 3)
    earth(s, 112)
    s.groove = True
    for x, tall, lean in zip((18, 36, 56, 78, 104, 126, 144), (13, 17, 11, 9, 14, 16, 12),
                             (-0.5, 0.15, 0.8, -0.9, -0.2, 0.55, 0.3)):
        tower(s, x, ground(x, 112) + 1, tall, lean=lean, lit=False)
    s.groove = False
    return s


def scene_curse():
    """Fifth: it is bound and bowed; the curse goes down from it to the Earth, and the dead stand up."""
    s = Scene()
    cy = 48
    frame(s)
    ring(s, cy)
    creature(s, cy, k=0.76, bow=1.0)
    clamps(s, cy, 34, 45)
    earth(s)
    s.poly([(CX, cy + 33), (CX + 4, cy + 39), (CX, cy + 45), (CX - 4, cy + 39)], 4, gold=True)
    for rr in (17, 27, 37):                               # it goes down and out in even rings
        arc_at = [(CX + rr * 1.55 * math.sin(math.radians(d)), cy + 40 - rr * 0.8 * math.cos(math.radians(d)))
                  for d in range(104, 257, 4)]
        for p, q in zip(arc_at, arc_at[1:]):
            s.stroke([p, q], 1.3, 1.3, 3, gold=True)
    s.groove = True
    for dx in (-56, -34, -12, 12, 34, 56):
        figure(s, CX + dx, ground(CX + dx) + 1, 14 - abs(dx) / 11)
    s.groove = False
    return s


def scene_leaving():
    """Sixth, cut plain and spare: the builders file out through a doorway. It stays. One looks back."""
    s = Scene()
    frame(s, ornate=0)
    cy = 38
    circle(s, cy, 30, 2, 2)
    creature(s, cy, k=0.52, bow=1.0, spread=0.7)
    clamps(s, cy, 22, 30)
    s.stroke([(12, 104), (PW - 12, 104)], 3, 3, 3)
    x0 = 124                                              # the door: a pointed arch and nothing beyond
    for a, b in (((x0, 104), (x0, 82)), ((x0 + 22, 104), (x0 + 22, 82)), ((x0, 82), (x0 + 11, 68)), ((x0 + 22, 82), (x0 + 11, 68))):
        s.stroke([a, b], 4, 4, 4)
    s.groove = True
    for i, x in enumerate((38, 58, 78, 96, 112, 127)):
        figure(s, x, 103, 16, arms="down", look=-1 if i == 1 else 1)
    s.groove = False
    return s


SCENES = (scene_tear, scene_catching, scene_harness, scene_lash, scene_curse, scene_leaving)


# ---- cutting ------------------------------------------------------------------------------------------------

def octants():
    """Every state we may use, as the set of (right, up, front) octants it fills."""
    every = {(i, j, k) for i in (0, 1) for j in (0, 1) for k in (0, 1)}
    states = {"air": set(), "full": every,
              "slab[type=bottom]": {o for o in every if o[1] == 0}, "slab[type=top]": {o for o in every if o[1] == 1}}
    side = {"east": lambda i, k: i == 1, "west": lambda i, k: i == 0, "south": lambda i, k: k == 1, "north": lambda i, k: k == 0}
    left = {"north": "west", "west": "south", "south": "east", "east": "north"}
    right = {v: k for k, v in left.items()}
    for half, base in (("bottom", 0), ("top", 1)):
        for facing in side:
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                turn = side[left[facing] if shape.endswith("left") else right[facing]]
                fill = set()
                for i, j, k in every:
                    a, b = side[facing](i, k), turn(i, k)
                    if j == base or (a if shape == "straight" else (a or b) if shape.startswith("inner") else (a and b)):
                        fill.add((i, j, k))
                states[f"stairs[facing={facing},half={half},shape={shape}]"] = fill
    return states


def cut(scene):
    """(x, y, z) -> state name. z 0 is against the wall; y 0 is the bottom row."""
    states = octants()
    names = list(states)
    table = np.array([[(i, j, k) in states[n] for i in (0, 1) for j in (0, 1) for k in (0, 1)] for n in names])
    d = np.rint(scene.depth).astype(int)[::-1]        # row 0 at the bottom
    gold = scene.gold[::-1]
    cells = {}
    for x in range(W):
        for y in range(H):
            here = d[2 * y:2 * y + 2, 2 * x:2 * x + 2]
            for z in range(DEEP // 2):
                want = np.array([here[j, i] > 2 * z + k for i in (0, 1) for j in (0, 1) for k in (0, 1)])
                if not want.any():
                    continue
                miss = (table != want).sum(1)
                best = names[int(miss.argmin())]
                cells[x, y, z] = (best, gold[2 * y:2 * y + 2, 2 * x:2 * x + 2].sum() >= 2)
    return cells


# ---- baking for the station ---------------------------------------------------------------------------------

BW, BH = 65, 49          # blocks: what fits a mural hall wall
FACINGS = ("east", "south", "west", "north")
SHAPES = ("straight", "inner_left", "inner_right", "outer_left", "outer_right")


def code(state, gold):
    if gold:
        return 43
    if state == "full":
        return 0
    if state.startswith("slab"):
        return 1 if "bottom" in state else 2
    props = dict(p.split("=") for p in state[state.index("[") + 1:-1].split(","))
    return 3 + FACINGS.index(props["facing"]) * 10 + (props["half"] == "top") * 5 + SHAPES.index(props["shape"])


def bake(path):
    """All six scenes as (x, y, z, code) bytes, for StationGen. Drawn full size, then brought down to the wall."""
    global W, H
    out = bytearray()
    for scene in SCENES:
        s = scene()
        s.depth = np.asarray(Image.fromarray(s.depth).resize((BW * 2, BH * 2), Image.BILINEAR), np.float32)
        s.gold = np.asarray(Image.fromarray(s.gold).resize((BW * 2, BH * 2), Image.NEAREST))
        full = W, H
        W, H = BW, BH
        cells = [(x, y, z, code(st, g)) for (x, y, z), (st, g) in sorted(cut(s).items()) if st != "air"]
        W, H = full
        out += len(cells).to_bytes(4, "big")
        for c in cells:
            out += bytes(c)
    open(path, "wb").write(out)
    print(len(out), "bytes")


def block(state, gold, with_gold):
    if gold and with_gold:          # metal, not lamps: lit froglight drowns the carving round it
        return "gold_block"
    if state == "full":
        return "polished_diorite"
    kind, props = state.split("[")
    return f"polished_diorite_{kind}[{props}"


def commands(scene, ox, oy, oz, with_gold=True):
    for x in range(-2, W + 2):
        for y in range(-2, H + 2):
            yield f"setblock {ox + x} {oy + y} {oz - 1} deepslate_tiles"
    for (x, y, z), (state, gold) in sorted(cut(scene).items()):
        if state != "air":
            yield f"setblock {ox + x} {oy + y} {oz + z} {block(state, gold, with_gold)} strict"
    for y in range(6, H + 6, 10):     # lit from the upper left, strongest there, so the carving casts shade
        for x, level in ((-3, 15), (13, 15), (29, 13), (45, 11)):
            yield f"setblock {ox + x} {oy + y} {oz + 7} light[level={level}]"


def shade(scene, path):
    d = np.asarray(Image.fromarray(scene.depth).resize((PW * 6, PH * 6), Image.NEAREST), np.float32)
    gy, gx = np.gradient(d)
    lit = np.clip(35 + d * 30 + (gx + gy) * 35, 0, 255).astype(np.uint8)
    rgb = np.dstack([lit] * 3)
    g = np.asarray(Image.fromarray(scene.gold).resize((PW * 6, PH * 6), Image.NEAREST))
    rgb[g] = (rgb[g] * np.array([1.0, 0.75, 0.25])).astype(np.uint8)
    Image.fromarray(rgb).save(path)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("out")
    ap.add_argument("--bake", action="store_true", help="write all six to OUT for the station")
    ap.add_argument("--preview")
    ap.add_argument("--scene", type=int, default=5, help="1 to 6, read upward")
    ap.add_argument("--sheet", help="draw all six previews into one picture")
    a = ap.parse_args()
    if a.bake:
        bake(a.out)
        raise SystemExit
    if a.sheet:
        sheet = Image.new("RGB", (PW * 9 + 24, PH * 6 + 12), "black")
        for i, scene in enumerate(SCENES):
            shade(scene(), a.sheet)
            sheet.paste(Image.open(a.sheet).resize((PW * 3, PH * 3)), ((i % 3) * (PW * 3 + 12), (i // 3) * (PH * 3 + 12)))
        sheet.save(a.sheet)
    s = SCENES[a.scene - 1]()
    if a.preview:
        shade(s, a.preview)
    lines = ["execute in minecraft:the_end run forceload add 370 -32 600 32", "sleep 25"]
    for ox, gold in ((400, True),):
        lines += [f"execute in minecraft:the_end run {c}" for c in commands(s, ox, 200, 0, gold)]
    lines += ["sleep 10", "save-all flush", "sleep 10"]
    open(a.out, "w").write("\n".join(lines) + "\n")
    print(len(lines), "lines")
