#!/usr/bin/env python3
"""Shapes and paints the animals: writes geo/<name>.json (read by client/Geo.java) and textures/entity/<name>.png.

usage: models.py [--preview DIR]      needs numpy and pillow

Units are sixteenths of a block, y down, the ground at y = 24, the animal facing -z, as in the game's own models.
A part is (pivot, turn in radians, boxes, children); a box is (x, y, z, w, h, d, paint). A paint is a function of the
face and of where a texel lies in the animal at rest, so one coat runs across every box of the body.
"""
import json, math, os, sys
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "../src/main/resources/assets/elysium_moments")


class Part:
    def __init__(self, name, at=(0, 0, 0), turn=(0, 0, 0), boxes=(), parts=()):
        self.name, self.at, self.turn, self.boxes, self.parts = name, at, turn, list(boxes), list(parts)


def noise(seed):
    """Smooth 3D noise in -1..1, for mottled coats."""
    table = np.random.default_rng(seed).uniform(-1, 1, (16, 16, 16))

    def at(x, y, z, size):
        p = np.array([x, y, z]) / size
        i = np.floor(p).astype(int); f = p - i; f = f * f * (3 - 2 * f)
        out = 0
        for a in (0, 1):
            for b in (0, 1):
                for c in (0, 1):
                    w = (f[0] if a else 1 - f[0]) * (f[1] if b else 1 - f[1]) * (f[2] if c else 1 - f[2])
                    out += w * table[(i[0] + a) % 16, (i[1] + b) % 16, (i[2] + c) % 16]
        return out
    return at


def mix(a, b, t):
    t = max(0, min(1, t))
    return tuple(p + (q - p) * t for p, q in zip(a, b))


def coat(seed, colour, fleck=0.05, patch=0.05):
    """colour(face, x, y, z) with hair: fine flecks and slow mottling in brightness."""
    n, rng = noise(seed), np.random.default_rng(seed)

    def paint(face, x, y, z):
        c = colour(face, x, y, z)
        k = 1 + patch * n(x, y, z, 5) + fleck * rng.uniform(-1, 1)
        return tuple(max(0, min(255, v * k)) for v in c)
    return paint


# ---- geometry

def matrix(at, turn):
    (cx, sx), (cy, sy), (cz, sz) = [(math.cos(a), math.sin(a)) for a in turn]
    rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    m = np.eye(4)
    m[:3, :3] = rz @ ry @ rx
    m[:3, 3] = at
    return m


def faces(w, h, d):
    """The game's box unwrapping: face, its corner on the sheet, its size, and texel to box position."""
    return [
        ("up", (d, 0), (w, d), lambda u, v: (u, 0, d - v)),
        ("down", (d + w, 0), (w, d), lambda u, v: (u, h, d - v)),
        ("right", (0, d), (d, h), lambda u, v: (0, v, d - u)),
        ("front", (d, d), (w, h), lambda u, v: (u, v, 0)),
        ("left", (d + w, d), (d, h), lambda u, v: (w, v, u)),
        ("back", (d + w + d, d), (w, h), lambda u, v: (w - u, v, d)),
    ]


def build(name, root, size):
    """Packs every box on the sheet, paints it, and returns the model as json-ready data and the picture."""
    boxes = []

    def walk(part, m):
        m = m @ matrix(part.at, part.turn)
        for i, b in enumerate(part.boxes): boxes.append((part, i, b, m))
        for p in part.parts: walk(p, m)
    walk(root, np.eye(4))
    sheet = np.zeros((size, size, 4), np.uint8)
    spots, x, y, row = {}, 0, 0, 0
    ceil = lambda v: max(1, math.ceil(v))
    for part, i, b, m in sorted(boxes, key=lambda e: -(ceil(e[2][4]) + ceil(e[2][5]))):
        w, h, d = map(ceil, b[3:6])
        if x + 2 * (w + d) > size: x, y, row = 0, y + row, 0
        assert y + h + d <= size, f"{name}: the sheet is too small"
        spots[part.name, i] = (x, y)
        for face, (u0, v0), (fw, fh), at in faces(w, h, d):
            for v in range(fh):
                for u in range(fw):
                    p = at(u + 0.5, v + 0.5)
                    q = (m @ [b[0] + p[0] * b[3] / w, b[1] + p[1] * b[4] / h, b[2] + p[2] * b[5] / d, 1])[:3]
                    c = b[6](face, *q)
                    if c is not None: sheet[y + v0 + v, x + u0 + u] = (*[round(t) for t in c[:3]], 255)
        x, row = x + 2 * (w + d), max(row, h + d)

    def dump(part):
        out = {"name": part.name, "at": part.at, "turn": part.turn}
        if part.boxes: out["boxes"] = [[*spots[part.name, i], *b[:6]] for i, b in enumerate(part.boxes)]
        if part.parts: out["parts"] = [dump(p) for p in part.parts]
        return out
    return {"size": size, "parts": [dump(p) for p in root.parts]}, sheet, spots


def render(root, sheet, spots, yaw, pitch=0.18, scale=9, dims=(520, 420), pose=None):
    """A flat-lit picture of the model, to look at without the game."""
    W, H = dims
    view = matrix((0, 0, 0), (pitch, 0, 0)) @ matrix((0, 0, 0), (0, yaw, 0))
    colour, depth = np.full((H, W, 3), 214, np.uint8), np.full((H, W), 1e9)
    light = np.array([0.35, -0.85, -0.45]); light = light / np.linalg.norm(light)

    def walk(part, m):
        at, turn = part.at, part.turn
        if pose and part.name in pose: turn = tuple(a + b for a, b in zip(turn, pose[part.name]))
        m = m @ matrix(at, turn)
        for i, b in enumerate(part.boxes):
            w, h, d = [max(1, math.ceil(v)) for v in b[3:6]]
            sx, sy = spots[part.name, i]
            for face, (u0, v0), (fw, fh), fat in faces(w, h, d):
                pt = lambda u, v: (view @ m @ [b[0] + fat(u, v)[0] * b[3] / w, b[1] + fat(u, v)[1] * b[4] / h, b[2] + fat(u, v)[2] * b[5] / d, 1])[:3]
                o, eu, ev = pt(0, 0), pt(fw, 0) - pt(0, 0), pt(0, fh) - pt(0, 0)
                n = np.cross(eu, ev); n = n / (np.linalg.norm(n) + 1e-9)
                shade = 0.62 + 0.38 * abs(n @ light) if n @ light * np.sign(n[2] or 1) else 0.6
                nu, nv = int(np.linalg.norm(eu) * scale * 1.6) + 2, int(np.linalg.norm(ev) * scale * 1.6) + 2
                a, c = np.meshgrid((np.arange(nu) + .5) / nu, (np.arange(nv) + .5) / nv)
                p = o + a[..., None] * eu + c[..., None] * ev
                px, py = (W / 2 + p[..., 0] * scale).astype(int), (H * 0.93 + (p[..., 1] - 24) * scale).astype(int)
                tex = sheet[sy + v0 + (c * fh).astype(int), sx + u0 + (a * fw).astype(int)]
                ok = (px >= 0) & (px < W) & (py >= 0) & (py < H) & (tex[..., 3] > 0)
                px, py, z, t = px[ok], py[ok], p[..., 2][ok], tex[ok][:, :3]
                order = np.argsort(-z)
                px, py, z, t = px[order], py[order], z[order], t[order]
                near = z <= depth[py, px] + 1e-6
                depth[py[near], px[near]] = z[near]
                colour[py[near], px[near]] = (t[near] * shade).astype(np.uint8)
        for p in part.parts: walk(p, m)
    walk(root, np.eye(4))
    return Image.fromarray(colour)


# ---- the bull elk

def elk():
    TAN, DARK, BUFF, LEG = (150, 116, 80), (66, 45, 32), (206, 180, 138), (82, 59, 43)
    HORN, TIP = (112, 84, 58), (214, 198, 166)

    def body(face, x, y, z):
        c = mix(TAN, DARK, (y - 3) / 6)                         # the belly is darker than the back
        c = mix(c, DARK, (-z - 11) / 5 * 0.75)                  # toward the mane
        if z > 13.2 and y < 6 or face == "back" and z > 15: c = mix(BUFF, c, (abs(x) - 4.4) / 1.2)
        return c

    def mane(face, x, y, z): return mix(DARK, (92, 64, 44), (-y - 8) / 8)
    def head(face, x, y, z): return mix((98, 70, 48), DARK, (-z - 27) / 5)
    def leg(face, x, y, z): return mix(mix(TAN, LEG, (y - 7) / 5), (34, 28, 25), (y - 22.2) * 3)
    def nose(face, x, y, z): return (30, 25, 23) if face == "front" else head(face, x, y, z)
    b, m, h, l = coat(1, body), coat(2, mane, 0.11, 0.1), coat(3, head), coat(4, leg)
    n = coat(5, nose)
    ear = coat(6, lambda f, *p: (150, 122, 92) if f == "front" else (92, 66, 46))
    eye = coat(10, lambda *a: (18, 14, 12), 0)
    horn = coat(7, lambda f, x, y, z: HORN, 0.1)
    tip = coat(8, lambda f, x, y, z: mix(HORN, TIP, 0.75), 0.06)

    def tine(name, at, turn, long, thick=1.0):
        t = thick
        return Part(name, at, turn, [(-t / 2, -long * 0.6, -t / 2, t, long * 0.6, t, horn)],
                    [Part(name + "_tip", (0, -long * 0.6, 0), (-0.22, 0, 0), [(-t * 0.35, -long * 0.45, -t * 0.35, t * 0.7, long * 0.45, t * 0.7, tip)])])

    def antler(side, s):
        # A six-point beam: out and back from the brow, then sweeping up, a tine forward at each bend.
        top = Part(side + "_top", (0, -7.5, 0), (0.42, 0, -0.12 * s), [(-0.6, -5.5, -0.6, 1.2, 5.5, 1.2, horn)],
                   [tine(side + "_fork", (0, -5, 0), (0.45, 0, 0.15 * s), 5.5, 0.9), tine(side + "_end", (0, -5, 0), (-0.55, 0, 0.1 * s), 6, 0.9)])
        upper = Part(side + "_upper", (0, -8.5, 0), (0.34, 0, -0.26 * s), [(-0.75, -8, -0.75, 1.5, 8, 1.5, horn)],
                     [top, tine(side + "_royal", (0, -6.8, -0.3), (0.85, 0, 0.1 * s), 8.5)])
        return Part(side + "_antler", (1.9 * s, -4.4, 0.6), (-0.95, 0, 0.8 * s), [(-0.95, -9, -0.95, 1.9, 9, 1.9, horn)],
                    [upper, tine(side + "_brow", (0, -1, -0.5), (1.75, 0, -0.2 * s), 7), tine(side + "_bez", (0, -3.4, -0.5), (1.6, 0, 0.05 * s), 6.5),
                     tine(side + "_trez", (0, -7.6, -0.3), (1.5, 0, 0.1 * s), 6.5)])

    skull = Part("head", (0, -14.5, -0.5), (-0.62, 0, 0), [(-2.75, -4.5, -5, 5.5, 6, 7, h), (-2, -3.2, -10, 4, 3.4, 5.4, h), (-1.6, -2.9, -12, 3.2, 3, 2.4, n), (-2.95, -3.1, -3.6, 5.9, 1.2, 1.3, eye)],
                 [Part("jaw", (0, 0.4, -3), (0, 0, 0), [(-1.5, -0.3, -8, 3, 1.4, 8, h)]),
                  Part("left_ear", (2.4, -3.4, 0.6), (0.2, -0.5, 1.15), [(-1, -4.6, -0.5, 2.2, 4.8, 1, ear)]),
                  Part("right_ear", (-2.4, -3.4, 0.6), (0.2, 0.5, -1.15), [(-1.2, -4.6, -0.5, 2.2, 4.8, 1, ear)]),
                  antler("left", 1), antler("right", -1)])
    neck = Part("neck", (0, -2.5, -12), (0.66, 0, 0), [(-3.6, -8, -4.5, 7.2, 12, 9.5, m), (-3, -15.5, -3.2, 6, 9, 7, m)], [skull])
    trunk = Part("body", (0, 3, 0), (0, 0, 0), [(-5.4, -7, -14.5, 10.8, 12.6, 11.6, b), (-5.1, -6.2, -3.1, 10.2, 11, 10.8, b), (-5, -6.8, 7.4, 10, 10.6, 8, b)],
                 [neck, Part("tail", (0, -5.8, 15.4), (0.25, 0, 0), [(-1.2, 0, -0.6, 2.4, 4, 1.2, coat(9, lambda *a: BUFF))])])

    def limb(name, x, z, fore):
        up = 3.4 if fore else 4.4
        return Part(name, (x, 7, z), (0, 0, 0), [(-1.6, -1.5, -up / 2, 3.2, 8.5, up, l)],
                    [Part(name + "_low", (0, 6.8, 0), (0, 0, 0), [(-1, 0, -1.1, 2, 8.9, 2.2, l), (-1.25, 8.6, -1.7, 2.5, 1.6, 3, l)])])
    return Part("root", parts=[trunk, limb("left_arm", 3.4, -10.5, True), limb("right_arm", -3.4, -10.5, True),
                               limb("left_leg", 3.2, 11.5, False), limb("right_leg", -3.2, 11.5, False)]), 128


# ---- the pronghorn

def pronghorn():
    TAN, WHITE, BLACK = (190, 136, 82), (240, 232, 214), (38, 31, 29)

    def body(face, x, y, z):
        if z > 7.4 and y < 14.5: return WHITE                                   # the rump
        edge = 13.6 + 0.6 * math.sin(z * 0.9)
        if y > edge or face == "down": return WHITE
        if face == "up" and abs(x) < 0.9: return mix(TAN, BLACK, 0.3)
        return TAN

    def neck(face, x, y, z):
        if face == "front" or z < -9.8 + 0.35 * (y - 6): 
            return WHITE if int((y + 30) / 1.9) % 2 else mix(TAN, BLACK, 0.12)  # the two bands across the throat
        return mix(TAN, BLACK, 0.35) if face == "back" else TAN

    def head(face, x, y, z):
        if face == "front" or z < -17.6: return BLACK
        if face == "up": return mix(TAN, BLACK, 0.55 if z < -13.6 else 0.1)
        if y > 0.9: return WHITE if z < -11.8 else BLACK                        # the buck's black cheek patch
        return TAN

    def eye(face, x, y, z): return (20, 17, 17)
    b, k, h = coat(11, body, 0.04), coat(12, neck, 0.04), coat(13, head, 0.04)
    l = coat(14, lambda f, x, y, z: mix((206, 158, 104), WHITE, 0.7 if f in ("back",) else 0) if y < 22.6 else BLACK, 0.04)
    horn, ear = coat(15, lambda *a: BLACK, 0.1), coat(16, lambda f, *a: WHITE if f == "front" else mix(TAN, BLACK, 0.25))

    def horns(side, s):
        return Part(side + "_horn", (1.2 * s, -2.4, -0.2), (0.12, 0, 0.2 * s), [(-0.6, -5, -0.9, 1.2, 5, 1.8, horn)],
                    [Part(side + "_prong", (0, -3.2, -0.7), (0.95, 0, 0), [(-0.4, -2, -0.4, 0.8, 2, 0.8, horn)]),
                     Part(side + "_hook", (0, -4.8, 0), (-0.6, 0, -0.3 * s), [(-0.4, -2.6, -0.4, 0.8, 2.6, 0.8, horn)])])
    skull = Part("head", (0, -8.4, -0.3), (-0.5, 0, 0), [(-1.9, -2.6, -3.4, 3.8, 4.2, 4.8, h), (-1.35, -1.5, -7.6, 2.7, 2.7, 4.4, h),
                                                         (-2.15, -1.8, -2, 4.3, 1.2, 1.3, coat(17, eye, 0))],
                 [Part("left_ear", (1.7, -2, 0.9), (0, -0.4, 0.75), [(-0.7, -3, -0.4, 1.5, 3.2, 0.8, ear)]),
                  Part("right_ear", (-1.7, -2, 0.9), (0, 0.4, -0.75), [(-0.8, -3, -0.4, 1.5, 3.2, 0.8, ear)]), horns("left", 1), horns("right", -1)])
    neck_ = Part("neck", (0, -1.6, -7), (0.52, 0, 0), [(-1.8, -9, -2.2, 3.6, 11, 4.4, k)], [skull])
    white = coat(18, lambda *a: (252, 246, 232), 0.02)
    trunk = Part("body", (0, 11.2, 0), (0, 0, 0), [(-3.6, -4.2, -8.5, 7.2, 8.4, 8, b), (-3.3, -3.8, -0.6, 6.6, 7.4, 5.4, b), (-3.6, -4.1, 4.6, 7.2, 7.4, 4.6, b)],
                 [neck_, Part("tail", (0, -3, 9), (0.35, 0, 0), [(-0.7, 0, -0.3, 1.4, 2.6, 0.9, white)]),
                  Part("flare", (0, -1.1, 9.1), (0, 0, 0), [(-3.2, -2.7, -0.3, 6.4, 5.4, 0.8, white)])])

    def limb(name, x, z):
        return Part(name, (x, 13.8, z), (0, 0, 0), [(-1.05, -1, -1.3, 2.1, 5.4, 2.6, l)],
                    [Part(name + "_low", (0, 4.2, 0), (0, 0, 0), [(-0.65, 0, -0.7, 1.3, 6, 1.4, l)])])
    return Part("root", parts=[trunk, limb("left_arm", 2.3, -6), limb("right_arm", -2.3, -6), limb("left_leg", 2.3, 6.6), limb("right_leg", -2.3, 6.6)]), 64


# ---- the sandhill crane

PLUMAGE = (156, 157, 158), (156, 128, 98), (70, 72, 78), (150, 44, 38)      # grey, rust, dark, red crown


def crane():
    GREY, RUST, DARK, RED = PLUMAGE

    def body(face, x, y, z):
        stain = noise_(x, y, z, 3.5)                              # iron-stained feathers, different on every part
        return mix(GREY, RUST, 0.55 if stain > 0.18 else 0.08)
    noise_ = noise(23)
    b = coat(21, body, 0.05, 0.08)
    dark = coat(22, lambda *a: DARK, 0.08)
    pale = coat(24, lambda f, x, y, z: mix(GREY, (214, 214, 212), 0.35), 0.03)
    leg = coat(25, lambda *a: (52, 52, 54))
    beak = coat(26, lambda *a: (74, 72, 70))

    def head(face, x, y, z):
        return RED if z < -3.7 and (face == "up" or y < -0.9) else (222, 220, 214)

    def wing(side, s):
        def box(x, y, z, w, h, d, p): return (x if s > 0 else -x - w, y, z, w, h, d, p)
        def vane(face, x, y, z): return mix(GREY, DARK, (z - 1.4) / 2.2)
        v = coat(27, vane, 0.05)
        return Part(side + "_wing", (1.9 * s, -1.8, -2.4), (0, 0, 0), [box(0, -0.3, -1.2, 8, 0.6, 6.4, v)],
                    [Part(side + "_tip", (8 * s, 0, 0), (0, 0, 0), [box(0, -0.25, -1.1, 6, 0.5, 5, v), box(5.8, -0.2, -1, 4.6, 0.4, 1, dark),
                                                                   box(5.8, -0.2, 0.4, 4.2, 0.4, 1, dark), box(5.8, -0.2, 1.8, 3.4, 0.4, 1, dark)])])
    skull = Part("head", (0, -5.8, 0), (0, 0, 0), [(-0.95, -1.7, -1.6, 1.9, 1.9, 2.8, coat(28, head, 0.03)), (-0.4, -0.9, -5.2, 0.8, 0.8, 3.7, beak)])
    upper = Part("neck_top", (0, -5, 0), (0, 0, 0), [(-0.7, -6, -0.7, 1.4, 6.3, 1.4, pale)], [skull])
    neck = Part("neck", (0, -1.2, -3.8), (0, 0, 0), [(-0.95, -5.2, -1, 1.9, 6, 2, b)], [upper])
    trunk = Part("body", (0, 12, 0), (0, 0, 0), [(-2.3, -2.4, -4.6, 4.6, 4.8, 8.4, b), (-1.6, -1.5, -5.6, 3.2, 3.4, 1.2, b)],
                 [neck, wing("left", 1), wing("right", -1),
                  Part("folded", (0, 0, 0), (0, 0, 0), [(-2.7, -2.6, -3, 1, 4, 7.6, b), (1.7, -2.6, -3, 1, 4, 7.6, b)],
                       [Part("bustle", (0, -1.8, 3.2), (-0.55, 0, 0), [(-2, -0.4, 0, 4, 2.8, 4.4, b), (-1.4, 0.4, 3.9, 2.8, 2, 1.6, dark)])]),
                  Part("fan", (0, -0.9, 3.6), (0, 0, 0), [(-1.6, -0.3, 0, 3.2, 0.6, 3.4, dark)]),
                  Part("left_leg", (1.1, 1.8, 0.4), (0, 0, 0), [(-0.7, -0.6, -0.8, 1.4, 2, 1.6, b)],
                       [Part("left_shin", (0, 1.4, 0), (0, 0, 0), [(-0.35, 0, -0.35, 0.7, 8.8, 0.7, leg), (-0.8, 8.4, -1.9, 1.6, 0.4, 2.4, leg)])]),
                  Part("right_leg", (-1.1, 1.8, 0.4), (0, 0, 0), [(-0.7, -0.6, -0.8, 1.4, 2, 1.6, b)],
                       [Part("right_shin", (0, 1.4, 0), (0, 0, 0), [(-0.35, 0, -0.35, 0.7, 8.8, 0.7, leg), (-0.8, 8.4, -1.9, 1.6, 0.4, 2.4, leg)])])])
    return Part("root", parts=[trunk]), 64


def without(part, names):
    return Part(part.name, part.at, part.turn, part.boxes, [without(p, names) for p in part.parts if p.name not in names])


if __name__ == "__main__":
    for make in (elk, pronghorn, crane):
        root, size = make()
        data, sheet, spots = build(make.__name__, root, size)
        for folder in ("geo", "textures/entity"): os.makedirs(os.path.join(ASSETS, folder), exist_ok=True)
        with open(os.path.join(ASSETS, "geo", make.__name__ + ".json"), "w") as f: json.dump(data, f, separators=(",", ":"))
        Image.fromarray(sheet).save(os.path.join(ASSETS, "textures/entity", make.__name__ + ".png"))
        if "--preview" in sys.argv:
            out = sys.argv[sys.argv.index("--preview") + 1]
            os.makedirs(out, exist_ok=True)
            s = {"elk": 6.4, "pronghorn": 13, "crane": 13}[make.__name__]
            shown = without(root, ("flare", "left_wing", "right_wing", "fan"))
            views = [render(shown, sheet, spots, yaw, scale=s) for yaw in (math.pi / 2, 0.75, 0, math.pi)]
            if make is crane:
                fly = {"neck": (1.45, 0, 0), "neck_top": (0.1, 0, 0), "head": (-1.5, 0, 0), "left_leg": (1.5, 0, 0), "right_leg": (1.5, 0, 0),
                       "left_wing": (0, 0, -0.3), "right_wing": (0, 0, 0.3), "left_tip": (0, 0, 0.2), "right_tip": (0, 0, -0.2)}
                views[2:] = [render(without(root, ("folded",)), sheet, spots, yaw, 0.7, 11, pose=fly) for yaw in (0.75, 2.6)]
            board = Image.new("RGB", (1040, 840))
            for i, v in enumerate(views): board.paste(v, (i % 2 * 520, i // 2 * 420))
            board.save(os.path.join(out, make.__name__ + ".png"))
        print("wrote", make.__name__)
    # Flat colours for the birds of a flock too far off for the model, in the order of FlockRenderer.
    GREY, RUST, DARK, RED = PLUMAGE
    far = Image.new("RGBA", (64, 8))
    for i, c in enumerate((GREY, DARK, mix(GREY, RUST, 0.5), RED, (44, 42, 42), mix(GREY, DARK, 0.18))):
        far.paste(tuple(int(v) for v in c[:3]) + (255,), (i * 8, 0, i * 8 + 8, 8))
    far.save(os.path.join(ASSETS, "textures/entity/crane_far.png"))
