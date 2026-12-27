#!/usr/bin/env python3
"""Builds the raven: its shape (elysium_forage/raven.json, read by RavenModel) and its painted texture.

usage: raven.py [--preview OUT.png]     (needs Pillow, numpy)

One unit is half a model pixel, so that a bird this size has room for feathers. y points down and -z is forward, as in the
game. The left side is written here and the right side mirrors it. Proportions follow the common raven: a wingspan twice
the length, a wedge-shaped tail, fingered wingtips, a heavy arched bill and a shaggy throat.
"""
import argparse, json, math, pathlib, random
import numpy as np
from PIL import Image, ImageDraw

RES = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources"
W, H, SCALE = 128, 128, 0.5

# name: (parent, pivot, rotation, [(paint, corner, size)]); a name with "left_" gets a mirrored "right_" twin
PARTS = {
    "bird": (None, (0, 0, 0), (0, 0, 0), []),
    "body": ("bird", (0, -9.5, 0), (-0.42, 0, 0), [
        ("body", (-3, -3, -5), (6, 6, 9)), ("body", (-2.5, -2.4, 4), (5, 5, 3)), ("body", (-2.5, -2.6, -7), (5, 5, 2))]),
    "neck": ("bird", (0, -13.2, -5), (0.25, 0, 0), [("body", (-2.3, -3, -2.6), (4.6, 5.4, 4.6))]),
    "head": ("bird", (0, -15.2, -5.6), (0, 0, 0), [("head", (-2, -3.4, -4), (4, 4, 5)), ("crown", (-1.5, -4, -2.8), (3, 1, 3))]),
    "bill": ("head", (0, -1.4, -4), (0, 0, 0), [("bill", (-1, -1.3, -3.4), (2, 1.4, 3.4)), ("bill", (-0.5, -1.1, -4.4), (1, 2, 1)), ("bristle", (-1.2, -1.3, -1.6), (2.4, 1, 2))]),
    "jaw": ("head", (0, -1.4, -4), (0, 0, 0), [("jaw", (-0.75, 0, -3.3), (1.5, 1, 3.5))]),
    "throat": ("head", (0, 0.2, -2.2), (0.35, 0, 0), [("shag", (-1.8, -0.4, -1.6), (3.6, 4, 2.6)), ("shag", (-1.2, 1, -2.3), (2.4, 4, 1.4))]),
    # folded: the wing lies along the flank and its long tips cross over the tail
    "left_folded": ("body", (2.7, -2.4, -4.6), (0.05, -0.05, -0.08), [("covert", (0, 0, 0), (1, 5, 8)), ("folded", (0.1, 0.6, 7), (1, 3, 6))]),
    "left_foldtip": ("left_folded", (0.4, 1, 12), (0.03, -0.16, 0), [("folded", (-0.3, 0, 0), (0.6, 2, 5))]),
    # spread: arm, hand, and five loose feathers at the tip
    "left_arm": ("body", (2.2, -2.2, -4), (0, 0, 0), [("arm", (0, -0.5, -0.5), (9, 1, 9))]),
    "left_hand": ("left_arm", (9, 0, 0), (0, 0, 0), [("hand", (0, -0.4, -0.5), (6, 0.8, 8))]),
    **{f"left_finger{i}": ("left_hand", (5, -0.12 * i + 0.2, z), (0, r, 0), [("finger", (0, -0.15, -0.8), (n, 0.3, 2))])
       for i, (z, r, n) in enumerate([(0.4, 0.06, 8), (1.9, -0.06, 9), (3.4, -0.2, 9), (4.9, -0.36, 8), (6.2, -0.55, 7)])},
    "tail": ("body", (0, -1.2, 6.2), (0.12, 0, 0), [("tail", (-1.5, -0.4, 0), (3, 0.6, 10))]),
    "left_tail1": ("tail", (0.7, 0.1, 0), (0, 0, 0), [("tail", (-1.1, -0.25, 0), (2.4, 0.5, 9))]),
    "left_tail2": ("tail", (1, 0.3, 0), (0, 0, 0), [("tail", (-1, -0.2, 0), (2.4, 0.4, 7.5))]),
    "left_leg": ("bird", (1.6, -7.2, 0.4), (0, 0, 0), [("thigh", (-1, -0.5, -1.3), (2, 3, 3)), ("shin", (-0.4, 2.5, -0.2), (0.8, 4.4, 0.8)),
                                                    ("toe", (-0.4, 6.7, -3), (0.8, 0.5, 5)), ("toe", (0.4, 6.72, -2.2), (0.8, 0.48, 2)), ("toe", (-1.2, 6.72, -2.2), (0.8, 0.48, 2))]),
}

BLACK, DEEP = np.array([25, 25, 32]), np.array([14, 14, 19])
BLUE, VIOLET = np.array([52, 58, 78]), np.array([57, 50, 72])


def paint(kind, face, x, y, z, size, rnd):
    """The colour of one texel of a box; x, y, z run 0 to 1 across it, and size is in units. None is a hole."""
    w, h, d = size
    n = rnd.uniform(-1, 1)
    up = {"top": 1.0, "bottom": 0.1}.get(face, 0.75 - 0.5 * y)
    def coat(gloss, dark=0.0):
        c = BLACK * (1 - dark) + DEEP * dark
        c = c + (BLUE - BLACK) * np.clip(gloss, 0, 1) + n * 2.5
        return c + (VIOLET - BLUE) * np.clip(gloss, 0, 1) * 0.6 * (rnd.random() < 0.3)
    if kind in ("body", "crown", "thigh"):
        a, b = (x * w, z * d) if face in ("top", "bottom") else (z * d, y * h) if face in ("left", "right") else (x * w, y * h)
        scale = (int(a) + int(b) * 2) % 4 == 0                      # overlapping body feathers catch the light at their edge
        return coat(0.12 + 0.3 * up + 0.28 * scale * up, 0.45 * (1 - up))
    if kind == "head":
        if face in ("left", "right"):
            u, v = int(z * d), int(y * h)
            if (u, v) == (1, 1): return np.array([104, 100, 104])   # a dim glint
            if (u, v) == (2, 1): return np.array([44, 28, 20])      # dark brown eye
            if (u, v) in ((1, 0), (2, 0), (3, 1)): return coat(0.05, 0.6)
        return coat(0.15 + 0.4 * up)
    if kind == "bill":
        ridge = face == "top"
        return np.array([72, 73, 80]) * (1.0 if ridge else 0.72 - 0.15 * y) + n * 3 - (1 - z) * 8
    if kind == "jaw": return np.array([42, 42, 48]) + n * 2
    if kind == "bristle":
        if face == "front" or z < 0.5 and rnd.random() < 0.35: return None if rnd.random() < 0.4 else coat(0.1)
        return coat(0.16)
    if kind == "shag":
        if y * h > h - 1 and int(x * w + z * d) % 2: return None    # ragged ends
        return coat(0.42 if int(x * w * 1.01 + z * d) % 2 else 0.08, 0.2 * y)
    if kind in ("covert", "folded"):
        if face in ("left", "right"):
            back = z * d
            if kind == "covert" and y * h < 3:                      # small coverts in rows, like scales
                return coat(0.5 if (int(back) + int(y * h)) % 3 == 0 else 0.2)
            return coat(0.55 if int(y * h) % 2 == 0 else 0.06, 0.15)      # long feathers lie one under the other
        return coat(0.3 * up)
    if kind in ("arm", "hand"):
        chord, along = z * d, x * w                                 # chord: 0 at the leading edge
        if face == "bottom": return coat(0.18 if int(along) % 2 else 0.05, 0.15 if chord < 4 else 0.0) + (9 if chord > 4 else 0)
        if chord < 4: return coat(0.55 if (int(along) + 2 * int(chord)) % 3 == 0 else 0.22)
        if chord > d - 1 and int(along) % 2: return None            # the trailing edge is a row of feather ends
        return coat(0.5 if int(along) % 2 == 0 else 0.1)
    if kind in ("finger", "tail"):
        across, along, far = (z * d, x, w) if kind == "finger" else (x * w, z, d)
        wide = d if kind == "finger" else w
        if along * far > far - 1 and (across < 0.9 or across > wide - 0.9) and wide > 2.1: return None
        shaft = abs(across - wide / 2) < 0.6
        return coat((0.55 if shaft else 0.2) * (1 - 0.4 * along), 0.0 if face == "top" else 0.1)
    if kind in ("shin", "toe"): return np.array([40, 39, 43]) + (8 if (int(y * h) % 2 == 0) else 0) + n * 2
    raise KeyError(kind)


FACES = ("top", "bottom", "right", "front", "left", "back")


def spot(face, i, j, w, h, d):
    """Where the texel i, j of a face lies in its box, as fractions. Left is +x."""
    a = {"top": (w, d), "bottom": (w, d), "right": (d, h), "left": (d, h), "front": (w, h), "back": (w, h)}[face]
    s, t = min(0.999, (i + 0.5) / a[0]), min(0.999, (j + 0.5) / a[1])
    return {"top": (s, 0, 1 - t), "bottom": (s, 1, 1 - t), "right": (0, t, 1 - s), "front": (s, t, 0), "left": (1, t, s), "back": (1 - s, t, 1)}[face]


def corner(face, w, h, d):
    return {"top": (d, 0), "bottom": (d + w, 0), "right": (0, d), "front": (d, d), "left": (d + w, d), "back": (2 * d + w, d)}[face]


def layout():
    boxes = [(name, k, kind, size) for name, (_, _, _, bs) in PARTS.items() for k, (kind, _, size) in enumerate(bs)]
    tex, at, x, y, row = Image.new("RGBA", (W, H)), {}, 0, 0, 0
    for name, k, kind, size in sorted(boxes, key=lambda b: -(math.ceil(b[3][2]) + math.ceil(b[3][1]))):
        w, h, d = (math.ceil(s) for s in size)
        if x + 2 * (w + d) > W: x, y, row = 0, y + row, 0
        assert y + d + h <= H, "the texture is full"
        at[name, k] = (x, y)
        rnd = random.Random(f"{name} {k}")
        for face in FACES:
            # the game maps the true, fractional size, so the drawing starts where its faces do
            fx, fy = corner(face, *size)
            fw, fh = {"top": (size[0], size[2]), "bottom": (size[0], size[2]), "right": (size[2], size[1]), "left": (size[2], size[1])}.get(face, (size[0], size[1]))
            for i in range(math.ceil(fw)):
                for j in range(math.ceil(fh)):
                    c = paint(kind, face, *spot(face, i, j, *size), size, rnd)
                    px = (x + math.floor(fx + i), y + math.floor(fy + j))
                    if px[0] < W and px[1] < H: tex.putpixel(px, (0, 0, 0, 0) if c is None else tuple(int(v) for v in np.clip(c, 0, 255)) + (255,))
        x, row = x + 2 * (w + d), max(row, d + h)
    print("texture rows used:", y + row)
    return tex, at


def model(at):
    out = {}
    for name, (parent, pos, rot, boxes) in PARTS.items():
        for side in (1, -1) if "left_" in name else (1,):
            flip = lambda s: s.replace("left_", "right_") if side < 0 and s else s
            out[flip(name)] = {"parent": flip(parent), "at": [side * pos[0], *pos[1:]], "turn": [rot[0], side * rot[1], side * rot[2]], "boxes": [
                {"uv": at[name, k], "from": [c[0] if side > 0 else -c[0] - s[0], c[1], c[2]], "size": s, "mirror": side < 0} for k, (_, c, s) in enumerate(boxes)]}
    return {"texture": [W, H], "scale": SCALE, "parts": out}


def turn(rx, ry, rz):
    c, s = np.cos, np.sin
    X = np.array([[1, 0, 0], [0, c(rx), -s(rx)], [0, s(rx), c(rx)]]); Y = np.array([[c(ry), 0, s(ry)], [0, 1, 0], [-s(ry), 0, c(ry)]])
    return np.array([[c(rz), -s(rz), 0], [s(rz), c(rz), 0], [0, 0, 1]]) @ Y @ X


FOLDED, SPREAD = ("folded", "foldtip"), ("arm", "hand", "finger")


def pose(name):
    """Rotations of a still pose, as RavenModel sets them."""
    p = {}
    if name == "stand": return p, SPREAD
    if name == "peck": return {"head": (0.95, 0, 0), "neck": (0.7, 0, 0), "body": (0.05, 0, 0)}, SPREAD
    lift = {"glide": 0.12, "up": 0.75, "down": -0.5}[name]
    for s, side in ((1, "left"), (-1, "right")):
        p[f"{side}_arm"] = (0, s * 0.12, -s * lift); p[f"{side}_hand"] = (0, -s * 0.2, s * (0.1 if name != "up" else 0.45))
        p[f"{side}_tail1"] = (0, s * 0.15, 0); p[f"{side}_tail2"] = (0, s * 0.32, 0); p[f"{side}_leg"] = (1.5, 0, 0)
    return {**p, "body": (0, 0, 0), "neck": (0.95, 0, 0), "head": (0.1, 0, 0), "tail": (0, 0, 0)}, FOLDED


def preview(spec, tex, out):
    px, shots = np.asarray(tex), []
    views = [("stand", 90, 5), ("stand", 35, 15), ("stand", 180, 10), ("peck", 60, 12), ("glide", 0, 89), ("glide", 30, 25), ("up", 40, 12), ("down", 10, -35)]
    for name, yaw, pitch in views:
        turns, hidden = pose(name)
        spread, world, quads = name not in ("stand", "peck"), {}, []
        view = turn(-math.radians(pitch), 0, 0) @ turn(0, math.radians(yaw), 0)
        for part, p in spec["parts"].items():
            R, t = world[p["parent"]] if p["parent"] else (np.eye(3), np.zeros(3))
            at = np.array(p["at"], float)
            if spread and part == "neck": at += (0, 3.6, -1.6)
            if spread and part == "head": at += (0, 5.2, -3.6)
            world[part] = (R @ turn(*turns.get(part, p["turn"])), t + R @ at)
            if any(h in part for h in hidden): continue
            R, t = world[part]
            for b in p["boxes"]:
                (w, h, d), (u, v) = b["size"], b["uv"]
                for face in FACES:
                    fx, fy = corner(face, w, h, d)
                    fw, fh = {"top": (w, d), "bottom": (w, d), "right": (d, h), "left": (d, h)}.get(face, (w, h))
                    for i in range(math.ceil(fw)):
                        for j in range(math.ceil(fh)):
                            c = px[min(H - 1, v + math.floor(fy + j)), min(W - 1, u + math.floor(fx + i))]
                            if c[3] == 0: continue
                            pts = []
                            for a, e in ((i, j), (min(i + 1, fw), j), (min(i + 1, fw), min(j + 1, fh)), (i, min(j + 1, fh))):
                                s, q = a / fw, e / fh
                                x, y, z = {"top": (s, 0, 1 - q), "bottom": (s, 1, 1 - q), "right": (0, q, 1 - s), "front": (s, q, 0), "left": (1, q, s), "back": (1 - s, q, 1)}[face]
                                if b["mirror"]: x = 1 - x
                                pts.append(view @ (R @ (np.array(b["from"]) + (x * w, y * h, z * d)) + t))
                            pts = np.array(pts)
                            normal = np.cross(pts[1] - pts[0], pts[3] - pts[0]); normal /= np.linalg.norm(normal) + 1e-9
                            up = abs((view.T @ normal)[1])
                            quads.append((pts[:, 2].mean(), pts, c[:3] * (0.62 + 0.38 * up) * 1.7))
        im = Image.new("RGB", (480, 420), (150, 176, 205)); dr = ImageDraw.Draw(im)
        for _, pts, c in sorted(quads, key=lambda q: -q[0]):
            dr.polygon([(240 + 9 * p[0], (330 if not spread else 290) + 11 * p[1] * 0.9) for p in pts], fill=tuple(int(min(255, v)) for v in c))
        shots.append(im)
    sheet = Image.new("RGB", (480 * 4, 840))
    for i, im in enumerate(shots): sheet.paste(im, (i % 4 * 480, i // 4 * 420))
    sheet.save(out)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--preview")
    a = ap.parse_args()
    tex, at = layout()
    spec = model(at)
    (RES / "assets/elysium_forage/textures/entity").mkdir(parents=True, exist_ok=True)
    tex.save(RES / "assets/elysium_forage/textures/entity/raven.png")
    (RES / "elysium_forage/raven.json").write_text(json.dumps(spec, indent=1) + "\n")
    if a.preview: preview(spec, tex, a.preview)
