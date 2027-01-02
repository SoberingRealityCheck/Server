#!/usr/bin/env python3
"""Draws the giant: its boxes (geo/strider.json) and its coats, warm and cold, with what glows on each.

    python3 tools/make.py

Everything is in pixels, 16 to a block, y down, front toward -z. Boxes name a material; the sheet is laid out and
painted here, so a box can be moved or resized without touching a picture. Needs numpy and Pillow.
"""
import json, pathlib
import numpy as np
from PIL import Image

assets = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_striders"
SHEET = (512, 512)
parts, boxes = [], []


def part(name, at=(0, 0, 0), turn=(0, 0, 0), of=None):
    p = {"name": name, "at": list(at), "turn": list(turn), "boxes": [], "parts": []}
    (of["parts"] if of else parts).append(p)
    return p


def box(p, mat, x, y, z, w, h, d, grow=0.0, a=0.0, b=1.0, mirror=False):
    """a and b: how far down the limb the top and the bottom of the box are, for materials that change along it."""
    boxes.append({"part": p, "mat": mat, "at": (x, y, z), "size": (w, h, d), "grow": grow, "a": a, "b": b, "mirror": mirror})


SIDES = ((1, "l"), (-1, "r"))
# ---- the body, around its own middle: deep in the chest, high at the withers, falling away behind
body = part("body")
box(body, "hide", -13, -15, -34, 26, 33, 28)
box(body, "hide", -12, -12, -6, 24, 27, 22)
box(body, "hide", -13, -12, 16, 26, 29, 20)
box(body, "belly", -9, 16, -30, 18, 5, 36)
# back plates, each over the front of the next, hind edge lifted. name, z, y, width, length, flank, lift
PLATES = (("plate0", -36, -12, 24, 12, 9, .10), ("plate1", -25, -18, 30, 15, 15, .10), ("plate2", -12, -19, 30, 15, 17, .05), ("plate3", 1, -15, 28, 14, 14, .05),
          ("plate4", 13, -13, 27, 14, 13, .08), ("plate5", 25, -13, 28, 14, 14, .02), ("plate6", 36, -9, 22, 13, 9, -.22))
for n, (name, z, y, w, l, deep, lift) in enumerate(PLATES):
    p = part(name, (0, y, z), (lift, 0, 0), body)
    box(p, "plate", -w / 2 + 3, 0, -l / 2, w - 6, 4, l + 1)
    for s, side in SIDES:
        f = part(f"{name}{side}", (s * (w / 2 - 3.5), .5, 0), (0, 0, -s * .30), p)
        box(f, "plate", -1 if s > 0 else -3, 0, -l / 2, 4, deep, l + 1, mirror=s < 0)
    # what stands along the spine: soft quills, or fire
    high = (7, 11, 12, 8, 8, 8, 6)[n]
    for s, side in SIDES:
        c = part(f"crest{n}{side}", (s * 1.5, .5, 1), (-.35, 0, s * .28), p)
        box(c, "crest", 0, -high, -6, 0, high, 13)
t = part("tail1", (0, -6, 40), (-.75, 0, 0), body)
box(t, "plate", -6, -4, -2, 12, 8, 13)
t = part("tail2", (0, 0, 10), (-.25, 0, 0), t)
box(t, "plate", -4, -3, 0, 8, 6, 13)
t = part("tail3", (0, 0, 12), (-.15, 0, 0), t)
box(t, "hide", -2, -2, 0, 4, 4, 12)
box(t, "tuft", -4, 0, 8, 8, 0, 16)
box(t, "tuft", 0, -4, 8, 0, 8, 16)
# locks of the belly in rows, each a sheet with a torn end
for i, (x, z, w, l) in enumerate(((-8, -24, 12, 15), (8, -20, 12, 13), (0, -30, 14, 12), (-7, -4, 12, 12), (7, 2, 12, 14), (0, 10, 12, 10))):
    d = part(f"lock{i}", (x, 17 if z < 0 else 14, z), (0, (.25, -.25, 0, -.2, .2, .1)[i], 0), body)
    box(d, "lock", -w / 2, 0, 0, w, l, 0)
# bubbles in the boiling skin
BUBBLES = ((12, -3, -28, 6), (14, 3, -16, 5), (-13, 0, -22, 7), (-12, 6, -12, 4), (11, 2, 0, 5), (-11, -1, 4, 6), (12, 4, 22, 6), (-12, 0, 28, 7), (13, -6, 30, 4), (-13, 7, 20, 4),
           (6, -19, -18, 5), (-7, -14, 6, 5), (5, -13, 20, 6), (-4, -12, 34, 4), (10, 10, -24, 4), (-9, 11, -4, 5))
for i, (x, y, z, n) in enumerate(BUBBLES):
    box(part(f"bubble{i}", (x, y, z), (0, 0, 0), body), "bubble", -n / 2, -n / 2, -n / 2, n, n, n)

# ---- the head: long, low, plated on top
neck = part("neck", (0, -2, -32), (.10, 0, 0), body)
box(neck, "hide", -9, -9, -16, 18, 20, 18)
box(neck, "plate", -11, -12, -12, 22, 9, 12)
head = part("head", (0, -2, -14), (.34, 0, 0), neck)
box(head, "skull", -7, -7, -14, 14, 14, 18)
box(head, "skull", -6, -3, -27, 12, 9, 13)
box(head, "ridge", -8.5, -10, -7, 17, 7, 12)
box(head, "ridge", -7.5, -8, -15, 15, 5, 10)
box(head, "ridge", -6.5, -6, -23, 13, 5, 10)
box(head, "ridge", -6.5, -5, -29, 13, 7, 7)
jaw = part("jaw", (0, 6, -1), (.05, 0, 0), head)
box(jaw, "jaw", -5, -1, -23, 10, 4, 24)
for i, (x, z, w, l) in enumerate(((-4, -12, 14, 9), (4, -12, 14, 9), (0, -20, 8, 7))):
    d = part(f"beard{i}", (x, 2.5, z), (0, 1.57 if x else 0, 0), jaw)
    box(d, "lock", -w / 2, 0, 0, w, l, 0)
EYES = ((7, -.5, -6, 4), (7, .5, -11, 3), (7, 0, -1.5, 3), (6, .5, -16, 2), (7, 4, -8.5, 2), (7, 4, -4, 2))
for s, side in SIDES:
    for i, (x, y, z, n) in enumerate(EYES):
        e = part(f"eye{i}{side}", (s * x, y, z), (0, 0, 0), head)
        box(e, "eye", -.6, -n / 2, -n / 2, 1.2, n, n)
    # a ram's horn: up and back, round and down, and forward again beside the cheek
    h = part(f"horn0{side}", (s * 6.5, -6, 1), (.95, s * .35, 0), head)
    for k, (long, thick) in enumerate(((9, 7), (9, 7), (9, 6), (8, 6), (8, 5), (7, 4), (6, 3))):
        if k: h = part(f"horn{k}{side}", (0, 0, (9, 9, 9, 8, 8, 7)[k - 1] - 1), (-.80, s * .07, 0), h)
        box(h, "horn", -thick / 2, -thick / 2, 0, thick, thick, long, a=k / 7, b=(k + 1) / 7)
        if k in (1, 4): part(f"tie{0 if k == 1 else 1}{side}", (s * thick / 2, 0, 4), (0, 0, 0), h)
    # and a stag's antler from the crown. What hangs from it hangs at its tips.
    def branch(name, of, at, turn, long, thick, kids, tip=None):
        p = part(name + side, at, turn, of)
        box(p, "antler", -thick / 2, -long, -thick / 2, thick, long, thick, a=1 - len(kids) * .35, b=1)
        for k, kid in enumerate(kids): branch(f"{name}{k}", p, (0, -long + 1, 0), *kid)
        if tip is not None: part(f"hang{tip}{side}", (0, -long + 1, 0), (0, 0, 0), p)
    branch("antler", head, (s * 4, -9, 2), (-.70, 0, s * .40), 18, 4, [
        ((.50, 0, s * .10), 19, 3, [((.50, 0, s * .30), 14, 2, [], 0), ((-.35, 0, -s * .10), 16, 2, [], 1)]),
        ((-.45, 0, s * .45), 16, 3, [((.50, 0, s * .15), 13, 2, [], 2), ((-.25, 0, s * .40), 12, 2, [], 3)])])
    branch("brow", head, (s * 4.5, -9, -4), (.30, 0, s * .45), 10, 2, [], 4)
# the charm: a ring of silver about a lapis stone, on the brow, chained to both horns
ch = part("charm", (0, -8.5, -12), (.95, 0, 0), head)
box(ch, "ring", -5.5, -5.5, 0, 11, 11, 1)
box(ch, "stone", -2, -2, -1.5, 4, 4, 2)
for s, side in SIDES:
    c = part(f"browchain{side}", (s * 5, 0, .5), (0, -s * .55, s * .10), ch)
    box(c, "chain", 0 if s > 0 else -10, -1.5, 0, 10, 3, 0, mirror=s < 0)

# ---- the saddle: a beast of burden's, with a blanket, a bedroll, packs, and a ladder of chain down each side
sad = part("saddle", (0, -15, 3), (0, 0, 0), body)
box(sad, "cloth", -15, -2, -8, 30, 4, 20)
box(sad, "leather", -5, -4, -5, 10, 3, 12)
box(sad, "leather", -4, -8, -6, 8, 5, 2)
box(sad, "leather", -5, -7, 6, 10, 5, 2)
box(sad, "roll", -10, -7, 9, 20, 5, 5)
for s, side in SIDES:
    f = part(f"flap{side}", (s * 15, -1, 0), (0, 0, -s * .06), sad)
    box(f, "cloth", 0 if s > 0 else -2, 0, -8, 2, 20, 20, mirror=s < 0)
    box(f, "pack", 1 if s > 0 else -6, 9, -8, 5, 9, 7, mirror=s < 0)
    box(f, "pack", 1 if s > 0 else -6, 8, 5, 5, 10, 8, mirror=s < 0)
    for k in range(5):
        f = part(f"ladder{k}{side}", (s * 2.6 if not k else 0, 1 if not k else 16, 2 if not k else 0), (0, 0, 0), f)
        box(f, "ladder", 0, 0, -3, 0, 16, 6)

# ---- legs: each piece is set between two joints by the client, pointing down its own y
for leg in ("fl", "fr", "bl", "br"):
    p = part(f"thigh_{leg}")
    box(p, "greave", -7, -9, -8, 14, 20, 16, a=0, b=.2)
    box(p, "greave", -6, 9, -6.5, 12, 11, 13, a=.2, b=.3)
    box(p, "greave", -5.5, 19, -5.5, 11, 10, 11, a=.3, b=.38)
    box(p, "greave", -5, 28, -5, 10, 10, 10, a=.38, b=.46)
    box(p, "greave", -4.5, 37, -4.5, 9, 13, 9, a=.46, b=.54)
    p = part(f"shin_{leg}")
    box(p, "greave", -5.5, -5, -5.5, 11, 11, 11, a=.50, b=.56)
    for k in range(4): box(p, "greave", -4.5 + k * .25, 5 + k * 9, -4.5 + k * .25, 9 - k * .5, 10, 9 - k * .5, a=.56 + k * .08, b=.64 + k * .08)
    box(p, "limb", -3.5, 40, -3.5, 7, 21, 7, a=.88, b=1)
    p = part(f"foot_{leg}")
    box(p, "limb", -4, -5, -4, 8, 7, 8, a=.97, b=1)
    for s, side in SIDES: box(p, "limb", .25 if s > 0 else -4.25, -2, -9, 4, 4, 6, a=1, b=1)

# ---- lay the boxes out on the sheet, tallest first
def extent(b):
    w, h, d = (int(np.ceil(v)) for v in b["size"])
    return 2 * (w + d), h + d
x = y = row = 0
for b in sorted(boxes, key=lambda b: -extent(b)[1]):
    w, h = extent(b)
    if x + w > SHEET[0]: x, y, row = 0, y + row, 0
    b["uv"] = (x, y)
    x, row = x + w, max(row, h)
    assert y + row <= SHEET[1], "the sheet is full"
print("sheet used down to", y + row)

# ---- paint
rng = np.random.default_rng(26)
def noise(h, w, scale):
    gh, gw = int(h / scale) + 2, int(w / scale) + 2
    g = rng.random((gh, gw))
    yy, xx = np.arange(h) / scale, np.arange(w) / scale
    yi, xi = yy.astype(int), xx.astype(int)
    fy, fx = (yy - yi)[:, None], (xx - xi)[None]
    return (g[yi][:, xi] * (1 - fy) + g[yi + 1][:, xi] * fy) * (1 - fx) + (g[yi][:, xi + 1] * (1 - fy) + g[yi + 1][:, xi + 1] * fy) * fx
def mix(a, b, t): return np.asarray(a, float) * (1 - t[..., None]) + np.asarray(b, float) * t[..., None]
def steps(t, n): return np.floor(np.clip(t, 0, .9999) * n) / (n - 1)     # few flat tones, as pixel art has

COATS = {      # shell dark, shell, shell light, hide, horn
    "umber": ((54, 30, 32), (104, 62, 56), (176, 122, 100), (52, 31, 31), (104, 84, 76)),
    "basalt": ((42, 37, 45), (78, 69, 80), (142, 127, 130), (38, 32, 37), (128, 112, 98)),
    "rust": ((74, 36, 25), (134, 72, 48), (200, 136, 92), (58, 35, 28), (84, 68, 62)),
}
HEAT = np.array(((34, 14, 14), (74, 20, 14), (142, 34, 12), (206, 66, 12), (240, 106, 20), (255, 152, 40), (255, 208, 100)), float)
SILVER, BLUE = np.array((206, 216, 232), float), np.array((64, 108, 232), float)

def heat(t): return HEAT[np.clip(np.round(t * (len(HEAT) - 1)), 0, len(HEAT) - 1).astype(int)]
def torn(h, w, short=.45):
    """Strands side by side, each its own length."""
    yy = np.arange(h)[:, None]
    return yy < np.round(h * (1 - short * rng.random(w)))[None]
def crack(h, w, bold=1.0):
    """Jagged lines a pixel wide, running down."""
    on = np.zeros((h, w), bool)
    for _ in range(rng.poisson(w * h / 260 * bold)):
        x, y = rng.integers(w), rng.integers(h)
        for _ in range(rng.integers(6, 16)):
            if 0 <= x < w and 0 <= y < h: on[y, x] = True
            if rng.random() < .7: y += 1
            if rng.random() < .55: x += rng.choice((-1, 1))
    return on

def face(mat, side, h, w, b, coat, hot):
    """One face: its picture with alpha, and what glows on it. side: top, bottom, left, right, front, back."""
    dark, shell, light, hide, horn = (np.array(c, float) for c in coat)
    glow, alpha = np.zeros((h, w, 3)), np.ones((h, w)) * 255
    if not h or not w: return np.zeros((h, w, 4)), glow
    yy, xx = np.mgrid[0:h, 0:w].astype(float)
    n = .84 * noise(h, w, 4) + .16 * rng.random((h, w))
    edge = np.minimum.reduce([yy, xx, h - 1 - yy, w - 1 - xx])
    v = yy / max(1, h - 1)
    def done(c): return np.concatenate([c, alpha[..., None]], -1), glow
    def boil(t, bright=1.0):      # t from 0, crust, to 1, white heat
        c = heat(np.clip(t, 0, 1)); lit = np.clip((t - .30) * 2.2, 0, 1)[..., None]
        return c, c * lit * bright
    if mat in ("plate", "ridge", "greave", "hide", "belly", "skull", "jaw", "limb"):
        armor = mat in ("plate", "ridge", "greave")
        if armor:
            greave = mat == "greave"
            # the shell grows toward its hind edge, or down a leg, in a few broad scalloped bands
            flat_ = greave or side in ("top", "bottom")
            down, across = (yy, xx) if flat_ else ((xx if side == "left" else w - 1 - xx), yy)
            length = h if flat_ else w
            if not greave and side in ("front", "back"): down = np.zeros((h, w))
            line = ((down + np.round(1.2 * np.sin(across * .8))) % 5 < 1) & (down > 1) & (down < length - 2)
            t = .34 + .22 * down / max(1, length) + .30 * (n - .5) + (.10 if side == "top" else -.06 - .16 * v * (not greave)) - .14 * line
            t = np.where(down >= length - 1, .86, np.where(down >= length - 2, t + .12, t))
            c = np.where((t < .5)[..., None], mix(dark, shell, steps(t * 2, 4)), mix(shell, light, steps(t * 2 - 1, 4)))
        else:
            c = mix(hide * .8, hide * 1.45 + 5, steps(n * .8 + (.15 if mat in ("skull", "jaw") else 0), 4))
            if mat == "jaw" and side in ("left", "right", "front"): c[0] = hide * .5
        if hot:
            # boiling: bright seams in a dark crust, more of it the higher on the body
            k = np.clip((noise(h, w, 4.5) - .18) * 1.5, 0, 1)      # islands of crust afloat on it
            much = {"plate": .84, "ridge": .46, "skull": .44, "jaw": .46, "hide": 1.05, "belly": 1.2}.get(mat, .80 - .3 * abs(b["a"] - .5) + 1.2 * max(0, b["b"] - .8))
            t = much + .02 - k * 1.05
            if armor: t = np.where(down >= length - 2, t - .25, t)
            if mat == "limb": t = t + v * .5
            g, glow = boil(np.clip(t, .0, .93))
            return done(np.where((t > .12)[..., None], g, mix((26, 13, 14), (62, 30, 26), steps(n, 3))))
        if mat in ("greave", "limb"):      # burnt dark going down, and molten where it has stood in the lava
            at = b["a"] + (b["b"] - b["a"]) * (v if side not in ("top", "bottom") else float(side == "bottom")) * np.ones((h, w))
            c = c * (1 - .55 * np.clip((at - .45) / .3, 0, 1))[..., None]
            k = np.abs(noise(h, w, 4) - .5) * 2
            t = (at - .68) * 4.2 + .20 - k * .55 * (1 - np.clip((at - .84) * 8, 0, 1)) + .18 * (n - .5)
            g, lit = boil(np.clip(t, 0, .97))
            on = ((at > .58) & (t > .24))[..., None]
            c, glow = np.where(on, g, c), np.where(on, lit, 0)
        if mat in ("plate", "hide") or mat == "greave" and b["b"] < .35:      # where it was split: silver, with the cold blue in it
            on = crack(h, w, .8 if mat == "hide" else .45)
            by = np.zeros_like(on); by[:, 1:] |= on[:, :-1]; by &= ~on
            c = np.where(by[..., None], mix(c, BLUE * .6, np.full((h, w), .6)), np.where(on[..., None], mix(SILVER, BLUE * 1.15, steps(rng.random((h, w)), 3)), c))
            glow = np.where(on[..., None], BLUE * .75, glow)
        return done(c)
    if mat == "eye":
        if hot:
            c = np.zeros((h, w, 3)) + (255, 206, 104); c[edge >= (1 if min(h, w) > 2 else 0)] = (255, 248, 214)
            glow = c.copy(); return done(c)
        c = np.zeros((h, w, 3)) + (16, 16, 26)
        if side in ("left", "right"):
            if h >= 4: c[1:3, :] = (70, 128, 214); c[1, 1:3] = (168, 212, 252); c[2, 1:3] = (12, 16, 34)
            elif h == 3: c[1, :] = (96, 156, 232); c[1, 1] = (14, 18, 38); c[0, 1] = (168, 212, 252)
            else: c[0, :] = (110, 168, 236); c[1, 0] = (52, 92, 176)
            glow = np.where((c.sum(-1) > 250)[..., None], c * .55, 0)
        return done(c)
    if mat in ("horn", "antler"):
        along = yy if mat == "antler" or side in ("top", "bottom") else xx
        at = b["a"] + (b["b"] - b["a"]) * (1 - along / max(1, h - 1) if mat == "antler" else along / max(1, (h if side in ("top", "bottom") else w) - 1))
        if hot:
            g, glow = boil((.26 if mat == "horn" else .42) + .42 * at + .2 * (n - .5) - (.24 * ((along % 4) < 1) if mat == "horn" else 0), .9)
            return done(g)
        c = mix(horn * .62, horn * 1.15, steps(n * .6 + at * .4, 4))
        if mat == "horn": c[(along % 3) < 1] *= .70
        else: c = mix(c, (206, 196, 180), np.clip(at - .55, 0, 1))
        return done(c)
    if mat == "crest":      # leaning back from the plate
        high = np.round(h * (.45 + .55 * rng.random(w))) if side in ("left", "right") else np.zeros(w)
        up = h - 1 - yy
        alpha = np.where((up < high[None]) & ((xx % 3 < 2) | (up < h * .35)), 255, 0)
        if hot:
            g, glow = boil(1.0 - .62 * up / np.maximum(1, high[None]) + .15 * (n - .5)); glow = np.where(alpha[..., None] > 0, glow, 0)
            return done(g)
        return done(np.where((xx % 3 < 1)[..., None], .72, 1) * mix((62, 54, 60), (222, 228, 238), steps(np.clip(up / np.maximum(1, high[None]), 0, 1), 5)))
    if mat in ("lock", "tuft"):
        if mat == "lock": on, along = torn(h, w), v
        else:
            # laid along the tail: the strands run from front to back
            length, wide = (h, w) if side in ("top", "bottom") else (w, h)
            on, along = torn(length, wide, .5), np.linspace(0, 1, length)[:, None] * np.ones((1, wide))
            if side == "bottom": on, along = on[::-1], along[::-1]
            if side not in ("top", "bottom"): on, along = on.T, along.T
            if side == "right": on, along = on[:, ::-1], along[:, ::-1]
        gaps = (xx if mat == "lock" or side in ("top", "bottom") else yy) % 4 == 3
        alpha = np.where(on & ~(gaps & (along > .25)), 255, 0)
        if hot:
            g, glow = boil(.62 + .30 * along + .25 * (n - .5)); glow = np.where(alpha[..., None] > 0, glow, 0)
            return done(g)
        return done(mix(hide * .55, hide * 1.35, steps(np.clip(n * .8 + .2 * along, 0, 1), 4)))
    if mat == "bubble":
        t = .62 + .3 * (1 - v) + .2 * (n - .5); t = np.where(edge < 1, t - .2, t)
        if h > 3: t[1, 1:3] = 1
        g, glow = boil(t); return done(g)
    if mat == "ring":
        r = np.hypot(xx - (w - 1) / 2, yy - (h - 1) / 2)
        on = (np.abs(r - 4) < .75) | ((r > 4) & ((np.abs(xx - yy) < .5) | (np.abs(xx + yy - w + 1) < .5) | (np.abs(xx - (w - 1) / 2) < .5) | (np.abs(yy - (h - 1) / 2) < .5)) & (r < 5.6))
        if side not in ("front", "back"): on[:] = False
        alpha = np.where(on, 255, 0)
        return done(mix((150, 162, 186), (240, 246, 252), steps(np.clip(1 - (xx + yy) / (w + h) + .3 * (n - .5), 0, 1), 4)))
    if mat == "stone":
        c = np.zeros((h, w, 3)) + (38, 74, 190); c[yy + xx < 3] = (96, 142, 244); c[yy + xx > 4] = (24, 46, 138)
        if h > 3 and w > 3: c[2, 1] = (232, 204, 112)
        glow = c * .7; return done(c)
    if mat in ("chain", "ladder"):
        links = lambda a, x: np.where(a % 4 < 3, np.abs(x) < (1.1 if 1 else 0), np.abs(x) < .6)
        if mat == "chain":
            on = np.where(xx % 4 == 1, yy != 1, np.where(xx % 4 == 3, yy == 1, (yy == 1) | (xx % 4 != 1) & (yy != 1) & (xx % 4 < 3)))
            if side not in ("front", "back"): on = np.zeros((h, w), bool)
            c = mix((150, 162, 186), (232, 238, 248), steps(n, 3))
        else:
            rail = (xx < 2) | (xx >= w - 2)
            hole = (yy % 4 == 1) & ((xx == 0) | (xx == w - 1)) | (yy % 4 == 3) & ((xx == 1) | (xx == w - 2))
            rung = (yy % 5 == 2)
            on = rail & ~hole | rung
            if side not in ("left", "right"): on = np.zeros((h, w), bool)
            c = mix((70, 72, 82), (158, 162, 172), steps(n * .7 + .3 * (xx % 2 == 0), 4)); c[rung & ~rail] = (176, 180, 188)
        alpha = np.where(on, 255, 0)
        return done(c)
    if mat == "cloth":
        c = np.zeros((h, w, 3)) + (40, 66, 132)
        band = np.abs((xx if side in ("top", "bottom") else xx) - (w - 1) / 2) if side in ("left", "right") else np.abs(yy - (h - 1) / 2) if side in ("top", "bottom") else np.zeros((h, w))
        run = yy if side in ("left", "right") else xx
        zig = np.abs((run % 8) - 3.5) < .1 + 0
        c[np.abs(band - 2.5 - np.abs(run % 6 - 2.5) * .8) < .6] = (196, 200, 212)
        c[(band >= 5) & (band < 6)] = (196, 200, 212); c[(band >= 6) & (band < 8)] = (136, 50, 40); c[band >= 8] = (196, 200, 212)
        c = c * (.82 + .22 * steps(n, 3))[..., None]
        if side in ("left", "right"): alpha = np.where((yy == h - 1) & (xx % 3 == 1), 0, 255)
        return done(c)
    if mat == "leather":
        c = mix((66, 38, 24), (104, 64, 40), steps(n, 4)); c[edge < 1] = (126, 80, 50)
        return done(c)
    if mat == "roll":
        c = mix((146, 126, 94), (180, 160, 122), steps(n, 4))
        if side not in ("left", "right"):
            for k in (4, w - 6): c[:, k:k + 2] = (74, 44, 28)
        return done(c)
    if mat == "pack":
        c = mix((78, 50, 34), (110, 74, 48), steps(n, 4)); c[edge < 1] = (58, 36, 25)
        if side in ("left", "right") and w > 5: c[:4] = (92, 60, 40); c[4] = (48, 30, 22); c[3:6, w // 2 - 1:w // 2 + 1] = (172, 176, 186)
        return done(c)
    raise ValueError(mat)

GEAR = ("cloth", "leather", "roll", "pack", "ladder", "ring", "stone", "chain")
def cold(img):
    """Out of the heat it greys toward violet."""
    g = img @ np.array((.30, .55, .15))
    return .45 * img * (.86, .86, 1.0) + .55 * np.stack([g * .94 + 8, g * .90 + 7, g * 1.12 + 16], -1)

def sheet(coat, hot):
    global rng
    base, lit, gear = np.zeros((SHEET[1], SHEET[0], 4)), np.zeros((SHEET[1], SHEET[0], 3)), np.zeros(SHEET[::-1], bool)
    for i, b in enumerate(boxes):
        rng = np.random.default_rng(260 + i)
        w, h, d = (int(np.ceil(v)) for v in b["size"]); u, v = b["uv"]
        for side, x, y, fw, fh in (("top", d, 0, w, d), ("bottom", d + w, 0, w, d), ("right", 0, d, d, h), ("front", d, d, w, h), ("left", d + w, d, d, h), ("back", 2 * d + w, d, w, h)):
            at = np.s_[v + y:v + y + fh, u + x:u + x + fw]
            base[at], lit[at] = face(b["mat"], side, fh, fw, b, coat, hot)
            gear[at] = b["mat"] in GEAR
    return base, lit, gear

out = assets / "textures/entity"
out.mkdir(parents=True, exist_ok=True)
for old in out.glob("*.png"): old.unlink()
def save(a, name): Image.fromarray(np.clip(a, 0, 255).round().astype(np.uint8)).save(out / f"{name}.png", optimize=True)
def glow(base, lit, name, over=1.0, part=1.0):
    """What glows is laid over the coat in the coat's own colors, as strongly as it glows."""
    strong = np.clip(lit.max(-1, keepdims=True) / np.maximum(1, base[..., :3].max(-1, keepdims=True)), 0, 1)
    save(np.concatenate([np.clip(base[..., :3] * over + (over - 1) * 40, 0, 255) * (strong > 0), strong * part * 255], -1), name)
for name, coat in [*COATS.items(), ("molten", COATS["umber"])]:
    hot = name == "molten"
    base, lit, gear = sheet(coat, hot)
    save(base, name)
    chill = base.copy(); chill[..., :3] = np.where(gear[..., None], base[..., :3], cold(np.where(lit.max(-1, keepdims=True) > 90, base[..., :3] * .30 + 14, base[..., :3])))
    save(chill, name + "_cold")
    # two halves that take turns, so the boil moves
    if hot:
        rng = np.random.default_rng(5)
        m = np.clip(noise(SHEET[1], SHEET[0], 9) * 1.6 - .3, 0, 1)[..., None]
        glow(base, lit, "molten_glow_a", 1.3, m); glow(base, lit, "molten_glow_b", 1.3, 1 - m)
    elif name == "umber": glow(base, lit, "glow")      # the same for every coat

for b in boxes:
    b["part"]["boxes"].append([*b["uv"], *b["at"], *b["size"], b["grow"], int(b["mirror"])])
geo = assets / "geo"
geo.mkdir(exist_ok=True)
(geo / "strider.json").write_text(json.dumps({"size": SHEET, "parts": parts}, separators=(",", ":")) + "\n")
print(len(boxes), "boxes")

# ---- the two items and the ribbon as it is worn, drawn pixel by pixel
PALETTE = {".": None, "k": "3c4258", "d": "7c88a4", "s": "aab6cc", "w": "dfe6f2", "W": "ffffff", "n": "16265e", "b": "2448b4", "l": "4a78ea", "L": "9cc0ff", "g": "e8c870",
           "1": "6e6e6e", "2": "9a9a9a", "3": "c4c4c4", "4": "e6e6e6"}
ICONS = {"charm": """
.......kk.......
.......sw.......
......kddk......
..w...ksdk...d..
...wswwwwsssd...
...sw......sd...
...w...Ll...s...
.kww..Llbb..sdk.
.wsw..lbgb..sdd.
.kws..lbbn..sdk.
...s...bn...d...
...ss......dd...
...dssssssddk...
..d...ksdk...k..
......k.sk......
.......d.k......""", "ribbon": """
................
..333.....22....
.34443...3332...
.34..443344.32..
.34...24432.32..
..344442123432..
....333123332...
......41233.....
.....443.332....
....443...332...
...443.....332..
..443......2332.
..43.......1.32.
.443..........3.
.4.3............
................"""}
def pixels(text):
    rows = text.strip("\n").split("\n")
    a = np.zeros((len(rows), len(rows[0]), 4), np.uint8)
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if PALETTE[ch]: a[y, x] = (*bytes.fromhex(PALETTE[ch]), 255)
    return a
(assets / "textures/item").mkdir(exist_ok=True)
for name, text in ICONS.items(): Image.fromarray(pixels(text)).save(assets / f"textures/item/{name}.png", optimize=True)
Image.fromarray(pixels("\n".join(["342", "432", "343", "432"] * 7)[:4 * 26 - 1] + "\n4.2")).save(out / "ribbon.png", optimize=True)
