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
        s.disc(*p(0, side * (half + 3)), 3.6, 6)


def scene_curse():
    """Fifth of six: it is bound and bowed; something pours from it to the Earth, and the dead stand up."""
    s = Scene()
    cx = PW / 2
    # the arch the picture sits in
    for inset, depth in ((0, 6), (5, 3)):
        for side in (-1, 1):
            x = cx + side * (cx - 3 - inset)
            s.stroke([(x, PH - 1), (x, 44)], 3, 3, depth)
            s.stroke([(x, 44), (x, 14 + inset), (cx + side * 24, 8 + inset), (cx, 1 + inset * 1.6)], 3, 3, depth)
    for y in range(34, PH - 8, 22):
        for x in (4, PW - 5):
            s.disc(x, y, 4.2, 6)
    # the creature: hunched in profile at the right, one great wing folded up, the head hung low at the left
    shoulder = (100, 46)
    wing = [(86, 14), (128, 18), (148, 46)]
    s.poly([shoulder, wing[0], (108, 26), wing[1], (131, 37), wing[2], (122, 56)], 2)
    s.groove = True
    for tip in wing:                                                         # its three fingers
        s.stroke([shoulder, ((shoulder[0] + tip[0]) / 2 + 2, min(shoulder[1], tip[1]) - 8), tip], 5, 1.6, 4)
    s.stroke([(131, 62), (158, 76), (132, 92), (96, 82)], 11, 2, 4, soft=0.8)                       # tail
    s.stroke([(94, 50), (108, 40), (132, 46), (132, 66)], 24, 26, 5, soft=1.6)                      # body
    s.stroke([(96, 57), (92, 70), (102, 78), (90, 80)], 9, 4, 6)                                    # fore leg
    s.stroke([(129, 66), (138, 78), (120, 82), (112, 80)], 12, 4, 6)                                # hind leg
    s.stroke([(98, 49), (70, 22), (38, 30), (39, 56)], 19, 11, 6, soft=1.0)                         # neck
    s.poly([(33, 50), (47, 52), (47, 62), (39, 72), (30, 82), (24, 80), (28, 66)], 6)               # head, hung
    s.poly([(41, 68), (43, 76), (36, 86), (32, 85), (36, 77)], 5)                                   # open lower jaw
    s.stroke([(44, 53), (58, 50), (62, 38)], 5, 1, 5)                                               # horns
    s.stroke([(45, 60), (58, 61), (66, 52)], 4, 1, 4)
    s.stroke([(32, 55), (46, 58)], 3, 3, 4)                                                        # brow ridge
    s.groove = False
    s.poly([(34, 61), (42, 60), (41, 64), (35, 65)], 1)                                             # closed eye
    for x, y in ((53, 23), (65, 21), (78, 25), (89, 33), (141, 42), (147, 55)):                     # spines
        s.poly([(x - 3, y + 4), (x + 3, y + 4), (x + 2, y - 5)], 4)
    collar(s, (68, 29), (1, -0.25), 10, (7, 18))
    collar(s, (139, 66), (-0.1, 1), 11, (PW - 8, 66))
    # the Earth: a long arc with the towers gone dark
    r = 260
    def ground(x):
        return 101 + (r - math.sqrt(r * r - (x - cx) ** 2))
    arc = [(x, ground(x)) for x in range(10, PW - 9, 3)]
    s.poly(arc + [(PW - 11, PH - 1), (10, PH - 1)], 2)
    s.stroke(arc, 3, 3, 4)
    for x, y, rx in ((34, 114, 13), (64, 117, 9), (112, 113, 14), (138, 117, 8)):
        s.poly([(x - rx, y), (x - rx / 2, y - 4), (x + rx / 3, y - 3), (x + rx, y + 1), (x, y + 3)], 3, soft=0.7)
    # what pours from its mouth
    for off, w0, w1 in ((0, 1.6, 3.4),):
        s.stroke([(31, 84), (26 + off, 92), (56 + off, 90), (52 + off * 2, 102)], w0, w1, 3, gold=True)
    s.stroke([(42, 102), (52, 100), (64, 101)], 1.6, 1.6, 3, gold=True)
    # the dead, standing up: nearest the fall upright, those farther off still on a knee
    s.groove = True
    for x in (19, 31, 68, 81, 94, 108, 122, 136, 148):
        y = ground(x) + 1
        rise = max(0.15, 1 - abs(x - 52) / 100)
        tall, lean = 7 + 10 * rise, (1 - rise) * 9 * (1 if x > 52 else -1)
        toward = -1 if x > 52 else 1
        s.poly([(x - 3, y), (x + 3, y), (x + lean + 2.4, y - tall), (x + lean - 2.4, y - tall)], 5)
        s.disc(x + lean + toward, y - tall - 3, 2.8, 6)
        s.stroke([(x + lean, y - tall + 2), (x + lean + toward * 5, y - tall + 4),
                  (x + lean + toward * 8, y - tall - 3 * rise)], 2, 1.6, 4)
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
    if gold and with_gold:
        return "ochre_froglight"
    if state == "full":
        return "polished_tuff"
    kind, props = state.split("[")
    return f"polished_tuff_{kind}[{props}"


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
    for ox, gold in ((400, True), (500, False)):
        lines += [f"execute in minecraft:the_end run {c}" for c in commands(s, ox, 200, 0, gold)]
    lines += ["sleep 10", "save-all flush", "sleep 10"]
    open(a.out, "w").write("\n".join(lines) + "\n")
    print(len(lines), "lines")
