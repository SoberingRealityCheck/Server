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


def scene_curse():
    """Fifth of six: it is bound and bowed; the curse goes down from it to the Earth, and the dead stand up.

    Laid out on circles and straight lines, the same left and right: the ring, four identical clamps on it,
    the creature held at the centre, and the curse falling as even rays."""
    s = Scene()
    cx, cy = PW / 2, 48
    def both(pts):
        return [pts, [(2 * cx - x, y) for x, y in pts]]
    def at(r, deg):                                                  # 0 is straight up, turning to the right
        a = math.radians(deg)
        return (cx + r * math.sin(a), cy - r * math.cos(a))
    # frame: a square field with a stepped border and a boss in each upper corner
    for inset, depth in ((3, 4), (8, 2)):
        for x0, y0, x1, y1 in ((inset, inset, PW - inset, inset), (inset, inset, inset, PH - 1), (PW - inset, inset, PW - inset, PH - 1)):
            s.stroke([(x0, y0), (x1, y1)], 2.6, 2.6, depth)
    for x in (18, PW - 18):
        s.poly([(x, 10), (x + 9, 19), (x, 28), (x - 9, 19)], 3)
        s.poly([(x, 15), (x + 4, 19), (x, 23), (x - 4, 19)], 5)
    # the ring it is held on: one true circle, in two bands, with ticks
    for r, w, depth in ((45, 4, 4), (38, 2, 2)):
        s.stroke([at(r, d) for d in range(0, 361, 3)], w, w, depth) if False else None
        for d in range(0, 360, 3):
            s.stroke([at(r, d), at(r, d + 3)], w, w, depth)
    for d in range(0, 360, 15):
        s.stroke([at(39, d), at(44, d)], 1.6, 1.6, 3)
    # wings: four straight blades a side, fanned, each a separate step deeper than the next
    s.groove = True
    for i, (tip, half) in enumerate(((38, 6), (62, 6), (86, 6), (110, 5))):
        length = 43 - i * 3
        for side in (1, -1):
            root = (cx + side * 7, cy - 2)
            end, lo, hi = at(length, side * tip), at(length - 9, side * (tip - half)), at(length - 9, side * (tip + half))
            s.poly([root, lo, end, hi], 2 + (i % 2))
            s.stroke([root, end], 1.6, 1.2, 4 + (i % 2))             # its spar
    # the body: a tall kite, and the legs folded under it
    s.poly([(cx, cy - 26), (cx + 14, cy - 6), (cx, cy + 14), (cx - 14, cy - 6)], 5)
    for pts in both([(cx - 9, cy + 1), (cx - 24, cy + 14), (cx - 17, cy + 26), (cx - 13, cy + 22), (cx - 17, cy + 15), (cx - 5, cy + 8)]):
        s.poly(pts, 4)
    for k in range(4):                                               # spine plates, a column of chevrons
        y = cy - 22 + k * 6
        s.poly([(cx, y), (cx + 6 - k * 0.4, y + 5), (cx, y + 3), (cx - 6 + k * 0.4, y + 5)], 6)
    # the head, bowed over its own breast: seen from the crown, so it is all hung low
    s.poly([(cx - 10, cy + 6), (cx + 10, cy + 6), (cx + 12, cy + 16), (cx + 5, cy + 22), (cx + 3, cy + 33),
            (cx - 3, cy + 33), (cx - 5, cy + 22), (cx - 12, cy + 16)], 6)
    for pts in both([(cx - 8, cy + 8), (cx - 22, cy + 3), (cx - 25, cy - 9), (cx - 18, cy - 1), (cx - 7, cy + 3)]):
        s.poly(pts, 6)                                               # horns
    s.groove = False
    for pts in both([(cx - 10, cy + 14), (cx - 3, cy + 17), (cx - 3, cy + 19), (cx - 9, cy + 17)]):
        s.cut(pts, 1)                                                # shut eyes
    s.cut([(cx - 1, cy + 20), (cx + 1, cy + 20), (cx + 1, cy + 31), (cx - 1, cy + 31)], 3)
    # the clamps: the one shape, four times, gripping the wings from the ring
    s.groove = True
    for d in (50, -50, 98, -98):
        c, along = at(36, d), at(1, d)
        collar(s, c, (along[0] - cx, along[1] - cy), 3, at(45, d))
    s.groove = False
    # the Earth
    r = 300
    def ground(x):
        return 107 + (r - math.sqrt(r * r - (x - cx) ** 2))
    arc = [(x, ground(x)) for x in range(9, PW - 8, 3)]
    s.poly(arc + [(PW - 10, PH - 1), (9, PH - 1)], 2)
    s.stroke(arc, 3, 3, 4)
    # the curse: a drop-shaped seed under the head, and straight rays from it, even as a sunburst
    s.poly([(cx, cy + 37), (cx + 4, cy + 42), (cx, cy + 47), (cx - 4, cy + 42)], 4, gold=True)
    ends = (-56, -34, -12, 12, 34, 56)
    for rr in (17, 27, 37):                                         # it goes down and out in even rings
        arc_at = [(cx + rr * 1.55 * math.sin(math.radians(d)), cy + 40 - rr * 0.8 * math.cos(math.radians(d))) for d in range(104, 257, 4)]
        for p, q in zip(arc_at, arc_at[1:]):
            s.stroke([p, q], 1.3, 1.3, 3, gold=True)
    # the dead: evenly spaced under the rings, straight-backed, arms raised square
    s.groove = True
    for dx in ends:
        x = cx + dx
        y, tall = ground(x) + 1, 14 - abs(dx) / 11
        s.poly([(x - 4, y), (x + 4, y), (x + 1.8, y - tall), (x - 1.8, y - tall)], 5)
        s.poly([(x, y - tall - 6), (x + 3, y - tall - 3), (x, y - tall), (x - 3, y - tall - 3)], 6)
        for side in (-1, 1):
            s.stroke([(x, y - tall + 3), (x + side * 6, y - tall + 3)], 1.8, 1.8, 4)
            s.stroke([(x + side * 6, y - tall + 3), (x + side * 6, y - tall - 4)], 1.8, 1.8, 4)
    s.groove = False
    return s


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
    ap.add_argument("--preview")
    a = ap.parse_args()
    s = scene_curse()
    if a.preview:
        shade(s, a.preview)
    lines = ["execute in minecraft:the_end run forceload add 370 -32 600 32", "sleep 25"]
    for ox, gold in ((400, True),):
        lines += [f"execute in minecraft:the_end run {c}" for c in commands(s, ox, 200, 0, gold)]
    lines += ["sleep 10", "save-all flush", "sleep 10"]
    open(a.out, "w").write("\n".join(lines) + "\n")
    print(len(lines), "lines")
