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
SHEET = (512, 256)
parts, boxes = [], []


def part(name, at=(0, 0, 0), turn=(0, 0, 0), of=None):
    p = {"name": name, "at": list(at), "turn": list(turn), "boxes": [], "parts": []}
    (of["parts"] if of else parts).append(p)
    return p


def box(p, mat, x, y, z, w, h, d, grow=0.0, a=0.0, b=1.0, mirror=False):
    """a and b: how far down the limb the top and the bottom of the box are, for materials that change along it."""
    boxes.append({"part": p, "mat": mat, "at": (x, y, z), "size": (w, h, d), "grow": grow, "a": a, "b": b, "mirror": mirror})


# ---- the body, around its own middle
body = part("body")
box(body, "hide", -13, -6, -22, 26, 14, 44)
box(body, "belly", -10, 7, -18, 20, 4, 35)
for name, z, y, w, l, tilt in (("plate1", -15, -7, 32, 17, -0.10), ("plate2", -2, -7, 31, 16, -0.03), ("plate3", 10, -6, 29, 15, 0.06), ("plate4", 20, -4, 24, 13, 0.24)):
    p = part(name, (0, y, z), (-tilt, 0, 0), body)
    box(p, "plate", -w / 2, -4, -l / 2, w, 7, l)
    box(p, "ridge", -w / 2 + 6, -6, -l / 2 + 1, w - 12, 3, l - 1)
    for s, side in ((1, "l"), (-1, "r")):
        f = part(f"{name}{side}", (s * (w / 2 - 2), 0, 0), (0, 0, -s * 0.22), p)
        box(f, "plate", -2 if s > 0 else -3, 0, -l / 2 + .5, 5, 12 if l > 13 else 9, l - 1, mirror=s < 0)
    if name == "plate1":
        box(p, "ridge", -7, -9, -5, 14, 4, 11)
# soft quills along the spine, in place of the old bristles
for i, (pl, x, z, l) in enumerate(((0, -5, 1, 13), (0, 5, -2, 15), (0, 0, 5, 17), (2, -4, 2, 12), (2, 4, -3, 13), (3, 0, 0, 11))):
    host = body["parts"][pl]
    q = part(f"quill{i}", (x, -6 if pl else -8, z), (-0.85, 0, x * 0.05), host)
    box(q, "quill", -1, -l, -1, 2, l, 2)
# what grows on the back of an old one: the fungus it likes best
for i, (pl, x, z, s) in enumerate(((2, 9, 2, 7), (2, 12, -4, 5), (3, -7, 1, 6), (0, -12, 4, 6), (2, -11, 3, 5))):
    g = part(f"growth{i}", (x, -4, z), (0, i * 0.7, x * 0.02), body["parts"][pl])
    box(g, "stem", -1, -s + 1, -1, 2, s, 2)
    box(g, "cap", -s / 2, -s - 1, -s / 2, s, 3, s)
t = part("tail1", (0, -1, 21), (-0.35, 0, 0), body)
box(t, "plate", -6, -4, 0, 12, 8, 12)
t = part("tail2", (0, 0, 11), (0.10, 0, 0), t)
box(t, "plate", -4, -3, 0, 8, 6, 13)
t = part("tail3", (0, 0, 12), (0.25, 0, 0), t)
box(t, "plate", -2.5, -2, 0, 5, 4, 13)
for i, (x, z, l) in enumerate(((-7, -13, 13), (6, -10, 17), (-5, -1, 11), (8, 3, 14), (-8, 9, 16), (4, 12, 12))):
    d = part(f"strand{i}", (x, 10, z), (0, 0, 0), body)
    box(d, "strand", -1.5, 0, -1.5, 3, l, 3)

# ---- the head, low and broad
neck = part("neck", (0, 0, -20), (0.22, 0, 0), body)
box(neck, "hide", -8, -7, -13, 16, 14, 15)
box(neck, "plate", -10, -9, -9, 20, 6, 10)
head = part("head", (0, 2, -12), (0, 0, 0), neck)
box(head, "skull", -9, -8, -16, 18, 13, 18)
box(head, "plate", -11, -11, -13, 22, 5, 16)
box(head, "skull", -7, -5, -27, 14, 9, 12)
box(head, "plate", -8, -8, -29, 16, 5, 17)
jaw = part("jaw", (0, 5, -2), (0.06, 0, 0), head)
box(jaw, "jaw", -7, -1, -23, 14, 4, 23)
for i, (x, z, l) in enumerate(((-5, -18, 9), (5, -16, 11), (0, -8, 13))):
    d = part(f"beard{i}", (x, 2, z), (0, 0, 0), jaw)
    box(d, "strand", -1, 0, -1, 2, l, 2)
EYES = ((9, -3.0, -8, 4), (9, -4.0, -2, 3), (9, 1.5, -12, 3), (9, -4.0, -14, 2), (7, -1.0, -20, 2), (7, 1.0, -24, 2))
for s, side in ((1, "l"), (-1, "r")):
    for i, (x, y, z, n) in enumerate(EYES):
        e = part(f"eye{i}{side}", (s * x, y, z), (0, 0, 0), head)
        box(e, "eye", -1, -n / 2, -n / 2, 2, n, n)
        box(e, "socket", -0.5, -n / 2 - 1, -n / 2 - 1, 1, n + 2, n + 2)
    h = part(f"horn1{side}", (s * 9, -8, -1), (0.35, s * 0.75, 0), head)
    box(h, "horn", -3, -3, 0, 6, 6, 10)
    h = part(f"horn2{side}", (0, 0, 9), (-0.75, -s * 0.35, 0), h)
    box(h, "horn", -2.5, -2.5, 0, 5, 5, 10)
    h = part(f"horn3{side}", (0, 0, 9), (-0.95, -s * 0.5, 0), h)
    box(h, "horn", -1.5, -1.5, 0, 3, 3, 9)
    f = part(f"feeler1{side}", (s * 5, -11, -10), (-0.55, -s * 0.35, 0), head)
    box(f, "feeler", -1, -1, -16, 2, 2, 16)
    f = part(f"feeler2{side}", (0, 0, -15), (0.75, -s * 0.15, 0), f)
    box(f, "feeler", -0.5, -0.5, -17, 1, 1, 17, b=2)

# ---- the saddle: a beast of burden's, with a blanket, a bedroll and two packs
sad = part("saddle", (0, -11, -2), (0, 0, 0), body)
box(sad, "cloth", -16.5, -2.5, -6, 33, 3, 13)
box(sad, "leather", -6, -5, -5, 12, 3, 11)
box(sad, "leather", -4, -8, -6, 8, 4, 2)
box(sad, "leather", -6, -8, 5, 12, 5, 2)
box(sad, "roll", -11, -6, 8, 22, 5, 5)
for s, side in ((1, "l"), (-1, "r")):
    f = part(f"flap{side}", (s * 16.5, 0, 0), (0, 0, -s * 0.2), sad)
    box(f, "cloth", -1 if s > 0 else 0, -1, -6, 1, 15, 13, grow=0.6)
    box(f, "pack", 0 if s > 0 else -6, 3, -5, 6, 9, 11)

# ---- legs: each piece is set between two joints by the client, pointing down its own y
for leg in ("fl", "fr", "bl", "br"):
    p = part(f"thigh_{leg}")
    box(p, "limb", -3.5, 0, -3.5, 7, 42, 7, a=0, b=.45)
    box(p, "greave", -6, -6, -6, 12, 15, 12)
    box(p, "greave", -5, 8, -5, 10, 13, 10)
    box(p, "greave", -4.5, 20, -4.5, 9, 11, 9)
    p = part(f"shin_{leg}")
    box(p, "greave", -4.5, -5, -4.5, 9, 9, 9)
    box(p, "limb", -3, 3, -3, 6, 25, 6, a=.45, b=.8)
    box(p, "greave", -4, 3, -4, 8, 11, 8)
    box(p, "greave", -3.5, 13, -3.5, 7, 9, 7)
    box(p, "limb", -2.5, 27, -2.5, 5, 23, 5, a=.8, b=1)
    p = part(f"foot_{leg}")
    box(p, "limb", -3.5, -4, -4, 7, 6, 7, a=.97, b=1)
    for x, yaw in ((-2.5, .35), (0, 0), (2.5, -.35)):
        toe = part(f"toe{'lmr'[int(x > 0) + int(x >= 0)]}_{leg}", (x, 0, -3), (0, yaw, 0), p)
        box(toe, "limb", -1.5, -1.5, -5, 3, 3.5, 6, a=1, b=1)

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
    "crimson": ((58, 20, 28), (112, 35, 42), (168, 66, 62), (38, 22, 28), (74, 58, 56)),
    "basalt": ((36, 30, 38), (66, 54, 64), (112, 92, 98), (28, 22, 28), (120, 98, 84)),
    "rust": ((72, 34, 22), (132, 66, 38), (186, 112, 66), (44, 28, 24), (62, 46, 44)),
}
EMBER = ((90, 20, 12), (222, 84, 20), (255, 196, 84))

def face(mat, side, h, w, b, coat):
    """One face, and what glows on it. side: top, bottom, left, right, front, back."""
    dark, shell, light, hide, horn = (np.array(c, float) for c in coat)
    glow = np.zeros((h, w, 3))
    yy, xx = np.mgrid[0:h, 0:w].astype(float)
    n = .55 * noise(h, w, 5) + .45 * rng.random((h, w))
    edge = np.minimum.reduce([yy, xx, h - 1 - yy, w - 1 - xx])
    v = yy / max(1, h - 1)
    if mat in ("plate", "ridge", "greave"):
        # growth lines run across a plate from side to side, each scalloped, the newest and palest at the hind edge
        greave = mat == "greave"
        down = yy if greave or side in ("top", "bottom") else xx if side == "left" else w - 1 - xx
        length = h if greave or side in ("top", "bottom") else w
        across = xx if greave or side in ("top", "bottom") else yy
        if side in ("front", "back") and not greave: down, length = np.full((h, w), h * (.1 if side == "front" else .7)), h
        if greave and side in ("top", "bottom"): down = np.full((h, w), length * .4)
        way = down + 1.6 * noise(h, w, 4) + .9 * np.sin(across * .9)
        line = (way % 5 < 1.1) & (down > 1)
        t = .30 + .30 * down / max(1, length) + .34 * (n - .5) + (.14 if side == "top" else -.10 - .22 * v * (not greave)) + (.06 if mat == "ridge" else 0) - .15 * line
        rim = down > length - 1.5
        if side not in ("front", "back", "bottom") or greave: t = np.where(rim, .88, t)
        c = np.where((t < .5)[..., None], mix(dark, shell, steps(t * 2, 5)), mix(shell, light, steps(t * 2 - 1, 5)))
        if side in ("left", "right") and not greave: c[yy > h - 1.5] = mix(shell, light, n[yy > h - 1.5])
        c[rng.random((h, w)) < .015] = dark * .8
        return c, glow
    if mat in ("hide", "belly", "skull", "jaw"):
        t = steps(n * .8 + (.2 if mat in ("skull", "jaw") else 0), 4)
        c = mix(hide * .8, hide * 1.5 + 6, t)
        if mat in ("belly", "hide"):      # the heat shows through the folds of the underside
            k = np.abs(noise(h, w, 7) - .5)
            seam = k < (.055 if mat == "belly" else .028)
            fade = 1 if mat == "belly" else np.where(v > .35, 1, .0)
            hot = seam * fade if side != "top" else seam * 0
            g = mix(EMBER[0], EMBER[1], np.clip(1 - k * 16, 0, 1))
            c = np.where(hot[..., None] > 0, g, c)
            glow = np.where(hot[..., None] > 0, g * .8, 0)
        if mat == "jaw" and side in ("left", "right", "front"): c[0] = np.array((196, 168, 132))
        return c, glow
    if mat == "limb":
        t = b["a"] + (b["b"] - b["a"]) * (v if side not in ("top", "bottom") else (0 if side == "top" else 1)) * np.ones((h, w))
        s = steps(n, 4)
        up = mix(hide, hide * 1.7 + 8, s)
        char = mix((18, 14, 16), (44, 34, 34), s)
        k = np.clip((t - .35) / .35, 0, 1)[..., None]
        c = up * (1 - k) + char * k
        heat = np.clip((t - .74) / .26, 0, 1) * 1.15 - (n - .3) * .55
        vein = np.abs(noise(h, w, 4) - .5) < .10
        heat = np.clip(np.where(vein, heat + .30 * (t > .62), heat), 0, 1)
        q = steps(heat, 6)
        g = np.where((q < .5)[..., None], mix(EMBER[0], EMBER[1], np.clip(q * 2, 0, 1)), mix(EMBER[1], EMBER[2], np.clip(q * 2 - 1, 0, 1)))
        on = (q > .15)[..., None]
        return np.where(on, g, c), np.where(on, g * np.clip(q * 1.3, 0, 1)[..., None], 0)
    if mat == "eye":
        c = np.zeros((h, w, 3)) + (255, 176, 46)
        if h > 2 and w > 2: c[edge < 1] = (226, 120, 24)
        c[h // 2 - (h % 2 == 0):h // 2 + 1, w // 2] = (255, 244, 196) if h > 3 else (255, 220, 120)
        return c, c * .95
    if mat == "socket": return np.zeros((h, w, 3)) + dark * .45, glow
    if mat == "horn":
        c = mix(horn * .7, horn * 1.35, steps(n, 4))
        along = yy if side in ("top", "bottom") else xx
        c[(along % 3) < 1] *= .68
        return c, glow
    if mat == "quill":
        c = mix(dark, light, np.clip(1 - v, 0, 1)) if side not in ("top", "bottom") else np.zeros((h, w, 3)) + light
        return c, glow
    if mat == "strand": return mix(hide * 1.3, shell * .8, steps(np.clip(v + (n - .5) * .5, 0, 1), 4)), glow
    if mat == "feeler":
        c = mix(hide * 1.2, hide * 1.9, steps(n, 3))
        if b["b"] == 2:
            tip = yy if side in ("top", "bottom") else xx
            lit = (tip < 2) if side != "right" else (tip >= w - 2)
            c[lit] = EMBER[2]; glow[lit] = np.array(EMBER[2]) * .8
        return c, glow
    if mat == "stem": return mix((120, 62, 74), (164, 92, 98), steps(n, 3)), glow
    if mat == "cap":
        c = mix((16, 96, 94), (34, 156, 142), steps(n, 4))
        dots = rng.random((h, w)) < .10
        c[dots] = (246, 150, 62); glow[dots] = (150, 84, 30)
        return c, glow
    if mat == "cloth":
        c = mix((108, 76, 44), (134, 98, 58), steps(n, 3))
        stripe = xx if side in ("top", "bottom") else yy
        if side in ("left", "right"):
            c[(yy == h - 4) | (yy == h - 7)] = (206, 168, 104)
            c[(yy == h - 5) | (yy == h - 6)] = (38, 104, 100)
            c[(yy == h - 1) & (xx % 2 == 0)] = (206, 168, 104)
        return c, glow
    if mat == "leather":
        c = mix((74, 40, 24), (112, 66, 38), steps(n, 4)); c[edge < 1] = (138, 86, 50)
        return c, glow
    if mat == "roll":
        c = mix((150, 128, 94), (186, 164, 124), steps(n, 4))
        if side not in ("left", "right"):
            for k in (4, w - 6): c[:, k:k + 2] = (74, 40, 24)
        return c, glow
    if mat == "pack":
        c = mix((92, 58, 36), (128, 84, 52), steps(n, 4)); c[edge < 1] = (70, 42, 26)
        if side in ("left", "right") and w > 6: c[:5] = np.array((112, 70, 42)); c[5] = (58, 34, 22); c[4:7, w // 2 - 1:w // 2 + 1] = (206, 168, 84)
        return c, glow
    raise ValueError(mat)

def cold(img):
    """Out of the heat it greys toward violet."""
    g = img @ np.array((.30, .55, .15))
    return .30 * img * (.82, .82, 1.0) + .70 * np.stack([g * .96 + 10, g * .90 + 8, g * 1.18 + 22], -1)

def sheet(coat):
    global rng
    rng = np.random.default_rng(26)
    base, lit = np.zeros((SHEET[1], SHEET[0], 4)), np.zeros((SHEET[1], SHEET[0], 3))
    gear = np.zeros(SHEET[::-1], bool)
    for b in boxes:
        w, h, d = (int(np.ceil(v)) for v in b["size"]); u, v = b["uv"]
        for side, x, y, fw, fh in (("top", d, 0, w, d), ("bottom", d + w, 0, w, d), ("right", 0, d, d, h), ("front", d, d, w, h), ("left", d + w, d, d, h), ("back", 2 * d + w, d, w, h)):
            c, g = face(b["mat"], side, fh, fw, b, coat)
            at = np.s_[v + y:v + y + fh, u + x:u + x + fw]
            base[at + (slice(0, 3),)] = c; base[at + (3,)] = 255
            lit[at] = g
            gear[at] = b["mat"] in ("cloth", "leather", "roll", "pack")
    return base, lit, gear

out = assets / "textures/entity"
out.mkdir(parents=True, exist_ok=True)
def save(a, name): Image.fromarray(np.clip(a, 0, 255).round().astype(np.uint8)).save(out / f"{name}.png", optimize=True)
for name, coat in COATS.items():
    base, lit, gear = sheet(coat)
    save(base, name)
    chill = base.copy(); chill[..., :3] = np.where(gear[..., None], base[..., :3], cold(np.where(lit.max(-1, keepdims=True) > 0, base[..., :3] * .30 + 14, base[..., :3])))
    save(chill, name + "_cold")
    save(np.concatenate([lit, (lit.max(-1, keepdims=True) > 0) * 255.], -1), "glow")      # the same for every coat

for b in boxes:
    b["part"]["boxes"].append([*b["uv"], *b["at"], *b["size"], b["grow"], int(b["mirror"])])
geo = assets / "geo"
geo.mkdir(exist_ok=True)
(geo / "strider.json").write_text(json.dumps({"size": SHEET, "parts": parts}, separators=(",", ":")) + "\n")
print(len(boxes), "boxes")
