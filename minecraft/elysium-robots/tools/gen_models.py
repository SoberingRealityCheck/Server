#!/usr/bin/env python3
"""Walker, sentinel and repair mite: shapes, textures and preview pictures, all from this file.

    python3 tools/gen_models.py                 # write model json + textures into src/main/resources
    python3 tools/gen_models.py --preview DIR   # also draw each machine posed, several paint sheets side by side

Same family as the gun drone, so palette, painters and the box unwrapping come from ../elysium-sentry/tools.
Space: pixels, x right, y up, z forward. Each part is drawn about its own origin and the game places it: nothing here
says where a leg goes, only what one looks like. Limbs run along +z from their joint. Needs numpy and Pillow.
"""
import json, sys
from pathlib import Path
import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE.parent / "elysium-sentry/tools"))
import gen_model as g
from gen_model import B, fill, WHITE, SEAM, GRIME, DARK, BLACK, STEEL, RUST, RED, YELLOW, EYE, HOT, STENCIL, DIGITS

ASSETS = HERE / "src/main/resources/assets/elysium_robots"
WEARS = 6
g.TEX_W = 512
AMBER, FIELD = (255, 138, 36), (120, 200, 255)
g.GLOW = (*g.GLOW, FIELD)


# ------------------------------------------------------------------ shapes
def solid(inside, half, cell):
    """whatever `inside(x, y, z)` says is full, cut into few boxes that don't overlap"""
    n = [int(2 * h // cell) for h in half]
    axes = [(np.arange(k) + .5) * cell - k * cell / 2 for k in n]
    X, Y, Z = np.meshgrid(*axes, indexing="ij")
    full = inside(X, Y, Z)
    left, boxes = full.copy(), []
    while left.any():
        i = tuple(int(v) for v in np.argwhere(left)[0])
        size = [1, 1, 1]
        for axis in (0, 2, 1):
            while True:
                grown = list(size); grown[axis] += 1
                cut = left[tuple(slice(i[a], i[a] + grown[a]) for a in range(3))]
                if cut.shape != tuple(grown) or not cut.all():
                    break
                size = grown
        left[tuple(slice(i[a], i[a] + size[a]) for a in range(3))] = False
        s = [v * cell for v in size]
        c = [i[a] * cell - n[a] * cell / 2 + s[a] / 2 for a in range(3)]
        boxes.append((c, s))
    return boxes

def round_shape(half, cell, paint, cut=lambda x, y, z: False, at=(0, 0, 0), p=2.4):
    hx, hy, hz = half
    f = lambda x, y, z: ((np.abs(x) / hx) ** p + (np.abs(y) / hy) ** p + (np.abs(z) / hz) ** p <= 1.02) & ~np.asarray(cut(x, y, z), bool)
    return [B(c[0] + at[0], c[1] + at[1], c[2] + at[2], *s, paint) for c, s in solid(f, half, cell)]


# ------------------------------------------------------------------ painters
def rusty(a, rng, much):
    h, w = a.shape[:2]
    for _ in range(rng.poisson(much * h * w / 60)):
        x, y, n = rng.integers(w), rng.integers(h), rng.integers(1, 5)
        a[y:y + n, x, :3] = RUST

def hull(a, p, face, rng, look):
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    fill(a, WHITE, rng)
    for s in (-14, 0, 14):
        a[np.abs(z - s) < .6, :3] = SEAM
    a[np.abs(y - 6) < .6, :3] = SEAM
    a[(y < -2) & (y > -7), :3] = DARK                                   # waist the legs come out of
    dirt = np.clip((-y + 2) / 16, 0, 1) * ~((y < -2) & (y > -7))
    a[..., :3] = (a[..., :3] + dirt[..., None] * .8 * (np.array(GRIME) - a[..., :3].astype(float))).astype(np.uint8)
    for sx, sz, top in look["streaks"]:
        a[(np.abs(x - sx * 2) < 1.2) & (np.abs(z - sz * 2) < 1.2) & (y < top * 2) & (y > top * 2 - 10), :3] = RUST
    for c, r in look["holes"]:
        d = np.linalg.norm(p - np.asarray(c) * [2.0, 1.2, 2.4], axis=-1)
        a[d < r * 1.7, :3] = BLACK
        a[(d < r * 1.7) & (np.floor(y) % 4 == 0), :3] = STEEL
        a[(d >= r * 1.7) & (d < r * 1.7 + 1.2), :3] = SEAM
    # moss settles on what faces the sky and has stood still
    if face == "top":
        a[(rng.random(a.shape[:2]) < look["moss"]) & (z < 6), :3] = (86, 100, 52)

def shield(a, p, face, rng, look):
    x, y = p[..., 0], p[..., 1]
    fill(a, DARK, rng, 3)
    if face in ("top", "bottom"):
        a[..., :3] = STEEL
    if face == "front":
        a[(np.floor((x + y) / 3) % 2 == 0) & (y < -9), :3] = YELLOW if look["yellow"] else RED
        for _ in range(int(look["flaking"] * 60)):                      # old dents
            cx, cy = rng.uniform(-26, 26), rng.uniform(-14, 14)
            a[(np.abs(x - cx) < 1.3) & (np.abs(y - cy) < 1.3), :3] = STEEL
        for n, ch in enumerate(look["number"]):
            for i, bit in enumerate(DIGITS[int(ch)]):
                px, py = 13.2 + n * 6.6 + (i % 3 - 1) * 2, 6 - (i // 3) * 2      # one digit to a plate
                m = (np.abs(x - px) < 1) & (np.abs(y - py) < 1)
                if bit == "1" and rng.random() > look["flaking"]:
                    a[m, :3] = STENCIL
    rusty(a, rng, .25)

def dark(a, p, face, rng, look):
    fill(a, DARK, rng, 4)
    rusty(a, rng, .3)

def steel(a, p, face, rng, look):
    fill(a, STEEL, rng, 5)
    rusty(a, rng, .4)

def black(a, p, face, rng, look):
    fill(a, BLACK, rng, 3)

def plated(a, p, face, rng, look):
    """white limb armour, seams across it, dirtier toward the ground end"""
    z = p[..., 2]
    fill(a, WHITE, rng)
    a[np.abs(z % 11 - 5) < .6, :3] = SEAM
    d = np.clip((z - 8) / 30, 0, .8)
    a[..., :3] = (a[..., :3] + d[..., None] * (np.array(GRIME) - a[..., :3].astype(float))).astype(np.uint8)
    rusty(a, rng, .5)

def piston(a, p, face, rng, look):
    fill(a, STEEL, rng, 3)
    a[p[..., 2] % 6 < 1, :3] = (150, 150, 152)

def eye(a, p, face, rng, look):
    fill(a, BLACK, rng, 2)
    if face == "front":
        a[..., :3] = AMBER
        h, w = a.shape[:2]
        a[h // 2 - (h > 3):h // 2 + 1, w // 2 - 1:w // 2 + 1, :3] = HOT

def heat(a, p, face, rng, look):
    """the glowing works under a vent: hot in the middle, slats across"""
    r = np.hypot(p[..., 0], p[..., 2])
    fill(a, BLACK, rng, 2)
    if face == "top":
        a[r < 9, :3] = AMBER
        a[r < 4, :3] = HOT
        a[np.floor(p[..., 0]) % 3 == 0, :3] = BLACK

def core(a, p, face, rng, look):
    fill(a, BLACK, rng, 2)
    a[..., :3] = AMBER
    a[(np.floor(p.sum(-1)) % 4 == 0), :3] = HOT

def muzzle(a, p, face, rng, look):
    fill(a, DARK, rng, 4)
    a[np.floor(p[..., 2]) % 5 == 0, :3] = BLACK
    if face == "front":
        a[..., :3] = BLACK

def copper(a, p, face, rng, look):
    fill(a, (150, 92, 66), rng, 7)
    a[rng.random(a.shape[:2]) < .25, :3] = (82, 128, 108)

def sooty(a, p, face, rng, look):
    """what has stood in the rain: dark plate with pale edges"""
    fill(a, (70, 72, 74), rng, 4)
    a[0, :, :3] = STEEL
    if face == "top":
        a[rng.random(a.shape[:2]) < look["moss"], :3] = (86, 100, 52)


# ------------------------------------------------------------------ age: goes over every painter's work, for every machine
def lattice(q, seed):
    """a repeatable random number, 0 to 1, for each whole point"""
    i = np.floor(q).astype(np.int64)
    h = (i[..., 0] * 374761393 + i[..., 1] * 668265263 + i[..., 2] * 2147483647 + seed * 1274126177) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFFFF) / 65535

def cloud(p, size, seed):
    """smooth blotches about `size` pixels across, 0 to 1, that run on from one box to the next"""
    out = np.zeros(p.shape[:-1])
    for size, w in ((size, .6), (size / 2.6, .4)):
        q = p / size; f = q - np.floor(q); f = f * f * (3 - 2 * f)
        for c in range(8):
            o = np.array([c & 1, c >> 1 & 1, c >> 2])
            out += w * lattice(np.floor(q) + o, seed) * np.prod(np.where(o, f, 1 - f), -1)
    return np.clip((out - .5) * 1.7 + .5, 0, 1)

RUSTS = np.array([(60, 46, 39), (75, 55, 44), (92, 64, 47), (110, 75, 51)], float)
def aged(paint):
    """centuries in the rain: paint left only in a few faded scraps, bare pitted metal, rust that blooms and runs, moss on top"""
    def over(a, p, face, rng, look):
        paint(a, p, face, rng, look)
        c = a[..., :3].astype(float)
        keep = np.zeros(a.shape[:2], bool)
        for glow in (*g.GLOW, AMBER, HOT, BLACK): keep |= (np.abs(c - glow) < 1).all(-1)
        keep |= c.max(-1) < 27
        seed = int(look["number"])
        big, fine = cloud(p, 13, seed), cloud(p + 40, 3.6, seed + 1)
        sat = c.max(-1) - c.min(-1)
        coat = (c.min(-1) > 105) & ~keep | (sat > 85) & (c.max(-1) > 140) & ~((c[..., 0] > 135) & (c[..., 1] < 120) & (c[..., 2] > 55) & (c[..., 1] > 78)) & ~keep
        scrap = coat & (big > .80) & (fine > .35)
        bare = np.array([96, 93, 87]) * (.82 + .26 * np.round(fine * 3) / 3)[..., None]
        c = np.where((coat & ~scrap)[..., None], bare, c)
        c = np.where(scrap[..., None], (c * .5 + c.mean(-1, keepdims=True) * .3 + np.array(GRIME) * .12) * (.8 + .15 * fine[..., None]), c)
        # rust, in blotches, and in runs down the sides from wherever it gathers
        depth = (.40 - big) * 3 + (fine - .5) * .6
        if face not in ("top", "bottom"):
            run = cloud(p * [1, .12, 1] + 90, 2.2, seed + 2)
            depth = np.maximum(depth, (run - .78) * 4)
        rusted = (depth > .12) & ~keep
        c = np.where(rusted[..., None], RUSTS[np.clip((depth * 4).astype(int), 0, 3)] * (.94 + .12 * rng.random(a.shape[:2])[..., None]), c)
        # eaten right through here and there
        pit = (big < .07) & (fine < .45) & ~keep
        c = np.where(pit[..., None], np.array([24, 21, 20]), c)
        if face == "top":
            green = cloud(p + 200, 7, seed + 3) > 1 - .75 * max(look["moss"], .12)
            shade = np.array([[62, 74, 38], [78, 92, 46], [96, 106, 58]], float)[rng.integers(0, 3, a.shape[:2])]
            c = np.where((green & ~keep)[..., None], shade, c)
        elif face != "bottom":
            c = np.where(((cloud(p * [1, .5, 1] + 300, 6, seed + 4) > .93) & (rng.random(a.shape[:2]) < .7) & ~keep)[..., None], [70, 80, 44], c)
        a[..., :3] = np.clip(c, 0, 255).astype(np.uint8)
    return over


# ------------------------------------------------------------------ machines: name -> boxes about the joint
def walker():
    # the works at the back lie open: a hollow in the hull with the radiator glowing at the bottom of it
    hollow = lambda x, y, z: (z < -19) & (np.abs(x) < 12.5) & (np.abs(y - 1) < 8.5)
    body = round_shape((21, 14, 29), 3, hull, cut=hollow)
    out = {
        "body": body + [B(0, -14, -4, 16, 4, 26, dark), B(0, 11, -27, 26, 3, 4, dark), B(0, -9, -27, 26, 3, 4, dark), B(-13.5, 1, -27, 3, 18, 4, dark), B(13.5, 1, -27, 3, 18, 4, dark)],
        "core": [B(0, 1, -20, 22, 14, 2, radiator)],
        "fins": [B(x, 1, -22.5, 1, 14, 3, steel) for x in (-7.5, 1, 7)] + [B(4, -3, -26, 15, 1, 1, steel)],
        "lid_a": [B(0, -4, -.5, 23, 8, 1, sooty), B(-8, -4, -1.5, 2, 7, 1, steel), B(7, -4, -1.5, 2, 7, 1, steel)], "lid_b": [B(0, 4, -.5, 23, 8, 1, sooty), B(3, 4, -1.5, 3, 6, 1, steel)],
        # the brow and the thing that throws the shield, one ring to a cheek
        "brow": [B(0, 6, 29, 26, 5, 5, dark), B(0, -4, 30, 20, 4, 4, dark), B(-14, 0, 27, 5, 15, 6, sooty), B(14, 0, 27, 5, 15, 6, sooty)],
        "emitter": [B(-14, 4, 30.5, 3, 4, 2, field), B(14, 4, 30.5, 3, 4, 2, field), B(-14, -4, 30.5, 3, 4, 2, field), B(14, -4, 30.5, 3, 4, 2, field)],
        "eye": [B(0, 0, 0, 6, 3, 4, eye), B(0, 0, -2, 18, 5, 3, black)],
        "gun": [B(0, 0, 0, 9, 8, 11, dark), B(-7, -2, -1, 6, 9, 9, sooty), B(0, 5, 3, 4, 3, 12, steel), B(0, 0, 7, 8, 8, 3, steel)],
        "barrels": [B(np.cos(t) * 2.4, np.sin(t) * 2.4, 16, 2, 2, 22, muzzle) for t in np.arange(6) * np.pi / 3] + [B(0, 0, 12, 7, 7, 2, steel), B(0, 0, 25, 7, 7, 2, steel)],
        "tubes": [B(x, 0, 5, 5, 5, 14, muzzle) for x in (-6, 0, 6)] + [B(0, -1, 0, 19, 7, 4, dark)],
        "bomb": [B(0, 0, 0, 3, 3, 5, dark), B(0, 0, -3, 4, 4, 1, steel), B(0, 0, 3, 2, 2, 1, ember)],
        "missile": [B(0, 0, 0, 3, 3, 12, steel), B(0, 0, 7, 2, 2, 3, tip), B(0, 0, -5, 7, 1, 3, dark), B(0, 0, -5, 1, 7, 3, dark), B(0, 0, -7, 2, 2, 1, ember)],
        "hip": round_shape((6, 6, 6), 2, dark),
        "thigh": [B(0, 0, 16, 8, 9, 30, plated), B(0, 5.5, 14, 5, 2, 20, dark), B(0, -6, 17, 3, 3, 26, piston)],
        "thigh_bare": [B(0, 0, 16, 5, 5, 30, dark), B(0, 4, 14, 2, 2, 24, piston), B(0, -5, 17, 3, 3, 26, piston), B(0, 0, 6, 7, 7, 3, steel), B(0, 0, 25, 7, 7, 3, steel)],
        "knee": round_shape((5, 5, 5), 2, steel),
        "shin": [B(0, 0, 9, 6, 7, 18, plated), B(0, 0, 26, 5, 5, 20, dark), B(0, -4, 18, 2, 2, 30, piston)],
        "foot": [B(0, 2, 0, 8, 4, 8, steel), B(0, 0, 0, 14, 3, 10, dark), B(0, 0, 0, 10, 3, 14, dark), B(0, 0, 9, 4, 2, 5, steel)],
        "mast": [B(-10, 20, -14, 1, 16, 1, steel), B(-10, 28, -14, 3, 2, 3, dark)],
        "crate": [B(9, 14, -13, 11, 8, 9, sooty)],
        "pipe": [B(16, 11, 2, 4, 4, 30, copper), B(16, 8, 15, 4, 6, 4, copper)],
        "tuft": [B(x, 14 + h / 2, z, 1, h, 1, leaf) for x, z, h in ((-6, 6, 6), (-8, 3, 4), (-4, 9, 3), (2, 12, 5), (5, 8, 3), (-9, 9, 3), (8, 4, 4), (-2, 3, 3))],
    }
    # armour bolted over the hull, piece by piece: every one has lost some
    for i, (x, y, z, w, h, d) in enumerate([(-21, 4, 10, 2, 13, 14), (21, 4, 10, 2, 13, 14), (-21.5, 3, -6, 2, 14, 15), (21.5, 3, -6, 2, 14, 15), (-19, 4, -20, 2, 12, 10), (19, 4, -20, 2, 12, 10),
                                            (-8, 14.5, 12, 13, 2, 14), (8, 14.5, 12, 13, 2, 14), (-9, 14.5, -14, 12, 2, 12), (0, 12, 25, 22, 2, 7)]):
        out[f"plate_{i}"] = [B(x, y, z, w, h, d, plate)]
    return out

def plate(a, p, face, rng, look):
    """a loose piece of armour: worn edges, bolts, and what is left of a number"""
    fill(a, WHITE, rng)
    a[0, :, :3] = a[-1, :, :3] = a[:, 0, :3] = a[:, -1, :3] = DARK
    if min(a.shape[:2]) > 5:
        for y in (1, -2):
            for x in (1, -2): a[y, x, :3] = BLACK

def radiator(a, p, face, rng, look):
    """what glows at its back: hot in the middle, burnt out at one side"""
    fill(a, BLACK, rng, 2)
    if face == "back":
        x, y = p[..., 0], p[..., 1] - 1
        r = np.hypot(x / 11, y / 7)
        a[(r < .98) & (np.floor(y) % 3 != 0), :3] = AMBER
        a[(r < .5) & (np.floor(y) % 3 != 0), :3] = HOT

def field(a, p, face, rng, look):
    fill(a, BLACK, rng, 2)
    if face == "front": a[..., :3] = FIELD

def tip(a, p, face, rng, look): fill(a, (138, 62, 44), rng, 5)

def ember(a, p, face, rng, look): a[..., :3] = AMBER; a[..., 3] = 255

def leaf(a, p, face, rng, look):
    a[..., 3] = 255
    a[..., :3] = np.array([[74, 88, 44], [94, 104, 54], [118, 116, 66]])[rng.integers(0, 3, a.shape[:2])]

def sentinel():
    head = round_shape((11, 11, 13), 2, hull_small, cut=lambda x, y, z: (z < -5) & (np.hypot(x, y) < 7))
    return {
        "base": round_shape((13, 7, 13), 2, sooty) + [B(0, 7, 0, 12, 6, 12, dark)],
        "leg": [B(0, 0, 13, 5, 6, 26, sooty), B(0, 4, 10, 3, 3, 16, piston)],
        "claw": [B(0, 1, 0, 8, 3, 8, dark), B(0, -2, 0, 3, 8, 3, steel)],
        "arm": [B(0, 0, 10, 6, 6, 20, plated), B(4, 0, 10, 2, 3, 18, piston), B(-4, 0, 10, 2, 3, 18, piston)],
        "joint": round_shape((5, 5, 5), 2, dark),
        "head": head + [B(0, 0, 13, 13, 13, 2, dark)],
        "eye": [B(0, 0, 15, 7, 7, 2, eye)],
"lance": [B(0, -9, 12, 5, 6, 18, muzzle), B(0, -9, 28, 3, 3, 20, muzzle), B(0, -9, 38, 6, 5, 5, steel), B(0, -9, 1, 7, 7, 10, dark), B(0, -4.5, 8, 2, 3, 12, steel)],
        "gun": [B(-12, 0, 0, 7, 9, 12, sooty), B(-7.5, 0, 0, 4, 4, 5, steel), B(-12, -6, -1, 5, 5, 7, dark)],
        "barrels": [B(np.cos(t) * 2.1, np.sin(t) * 2.1, 14, 2, 2, 18, muzzle) for t in np.arange(5) * 2 * np.pi / 5] + [B(0, 0, 9, 6, 6, 2, steel), B(0, 0, 20, 6, 6, 2, steel)],
        "pod": [B(12, 0, 0, 8, 13, 16, dark), B(7.5, 0, 0, 4, 4, 5, steel)] + [B(12 + x, 7, z, 3, 1, 3, tip) for x in (-2, 2) for z in (-3, 3)],
        "lid": [B(0, .5, -8, 9, 1, 17, plate)],
        "core": [B(0, 0, -8, 8, 8, 6, core)],
        "petal": [B(0, 0, -6, 11, 2, 13, petal), B(0, 0, -14, 7, 2, 4, petal)],
        "dish": [B(0, 14, -2, 1, 8, 1, steel), B(0, 19, -1, 7, 5, 1, dark)],
    }

def hull_small(a, p, face, rng, look):
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    fill(a, WHITE, rng)
    a[(np.abs(z) < .6) | (np.abs(y - 4) < .6), :3] = SEAM
    a[(np.abs(y) < 2.5) & (np.abs(x) > 7), :3] = DARK
    dirt = np.clip((-y - 1) / 10, 0, 1)
    a[..., :3] = (a[..., :3] + dirt[..., None] * .7 * (np.array(GRIME) - a[..., :3].astype(float))).astype(np.uint8)
    rusty(a, rng, .5)

def petal(a, p, face, rng, look):
    fill(a, WHITE if face == "top" else DARK, rng)
    a[0, :, :3] = SEAM
    rusty(a, rng, .5)

def mite():
    return {
        "body": round_shape((6, 3.5, 7), 1, mite_shell),
        "eye": [B(0, 0, 0, 3, 2, 2, eye)],
        "thigh": [B(0, 0, 2.5, 1, 2, 5, dark)], "shin": [B(0, 0, 3.5, 1, 1, 7, steel)],
        "torch": [B(0, 0, 3, 1, 1, 6, copper), B(0, 0, 6.5, 2, 2, 1, dark)],
        "antenna": [B(0, 3, 0, 1, 6, 1, steel)],
        "tank": [B(0, 0, 0, 5, 3, 4, copper)],
    }

def mite_shell(a, p, face, rng, look):
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    fill(a, WHITE, rng)
    a[np.abs(x) < .6, :3] = SEAM
    a[y < -1, :3] = DARK
    a[(np.abs(z + 2) < 1) & (y > 0), :3] = YELLOW if look["yellow"] else RED
    rusty(a, rng, .5)

MACHINES = dict(walker=walker, sentinel=sentinel, mite=mite)


# ------------------------------------------------------------------ writing
_look = g.look_of
def look_of(wear):
    look = _look(wear)
    look["moss"] = [0, .05, .35, .6, .15, .02][wear % 6]
    return look
g.look_of = look_of

def as_parts(boxes): return [dict(name=n, pivot=(0, 0, 0), boxes=b, optional=False) for n, b in boxes.items()]

def whole(boxes):
    """textures are laid out in whole pixels; the shapes themselves may be any size"""
    for b in (b for part in boxes.values() for b in part):
        b["s"] = tuple(int(np.ceil(v)) for v in b["s"])
        if not getattr(b["paint"], "old", False):
            b["paint"] = aged(b["paint"])
            b["paint"].old = True
    return boxes

def export():
    out = ASSETS / "textures/entity"
    out.mkdir(parents=True, exist_ok=True)
    Image.new("RGBA", (16, 16), (255, 255, 255, 255)).save(out / "light.png")           # what beams are made of
    for name, make in MACHINES.items():
        parts = as_parts(whole(make()))
        for w in range(WEARS):
            sheet = g.unwrap(parts, w)
            Image.fromarray(sheet).save(out / f"{name}_{w}.png")
            Image.fromarray(g.specular_of(sheet)).save(out / f"{name}_{w}_s.png")
            if w == 0:
                Image.fromarray(g.glow_of(sheet)).save(out / f"{name}_glow.png")
        clean = lambda v: round(float(v), 3)
        (ASSETS / f"{name}.json").write_text(json.dumps(dict(width=g.TEX_W, height=int(sheet.shape[0]), parts={
            p["name"]: [[clean(v) for v in (*b["c"], *b["s"], b["u"], b["v"])] for b in p["boxes"]] for p in parts}), separators=(",", ":")))
        print(name, sum(len(p["boxes"]) for p in parts), "boxes", sheet.shape)


# ------------------------------------------------------------------ preview: the same joints the game solves, posed once
def along(way, up=(0, 1, 0)):
    z = np.array(way, float); z /= np.linalg.norm(z)
    x = np.cross(up, z)
    x = np.array([1., 0, 0]) if np.linalg.norm(x) < 1e-4 else x / np.linalg.norm(x)
    return np.stack([x, np.cross(z, x), z], 1)

def knee(a, b, la, lb, out):
    d = b - a; n = np.linalg.norm(d); n2 = min(n, (la + lb) * .999); u = d / n
    k = (la * la - lb * lb + n2 * n2) / (2 * n2)
    side = np.array(out, float) - u * np.dot(out, u); side /= np.linalg.norm(side)
    return a + u * k + side * np.sqrt(max(la * la - k * k, 0))

def put(boxes, at, R=np.eye(3), stretch=1):
    return [dict(b, c=tuple(R @ (np.array(b["c"]) * [1, 1, stretch]) + at), rot=R) for b in boxes]

def pose_walker(m, rng):
    out = []
    lean = g.rmat(rng.uniform(-.08, .08), rng.uniform(-.1, .1))
    top = np.array([0, 38, 0.])
    P = lambda v: lean @ np.array(v, float) + top
    for n in ("body", "core", "fins", "brow", "emitter"): out += put(m[n], top, lean)
    for i in range(10):
        if rng.random() < .65: out += put(m[f"plate_{i}"], top, lean)
    out += put(m["eye"], P((0, 1, 30)), lean) + put(m["gun"], P((0, -17, 17)), lean @ g.rmat(.1, .3)) + put(m["barrels"], P((0, -17, 17)), lean @ g.rmat(.1, .3))
    out += put(m["tubes"], P((0, 16, -10)), lean @ g.rmat(-.5, 0)) + put(m["lid_a"], P((0, 10, -29)), lean @ g.rmat(-.6, 0)) + put(m["lid_b"], P((0, -8, -29)), lean @ g.rmat(.5, 0))
    for n in ("mast", "crate", "pipe", "tuft"):
        if rng.random() < .5: out += put(m[n], top, lean)
    for sx in (-1, 1):
        for sz in (-1, 1):
            hip = P((17 * sx, -4, 17 * sz))
            foot = np.array([36 * sx + rng.uniform(-5, 5), rng.choice([0, 0, 8]), 30 * sz + rng.uniform(-8, 8)])
            k = knee(hip, foot + [0, 3, 0], 31, 37, (sx, 2.2, .3 * sz))
            out += put(m["hip"], hip) + put(m["thigh_bare" if rng.random() < .35 else "thigh"], hip, along(k - hip)) + put(m["knee"], k)
            out += put(m["shin"], k, along(foot + [0, 3, 0] - k), 1) + put(m["foot"], foot, along((sx, 0, sz * .4)))
    return out

def pose_sentinel(m, rng):
    out = put(m["base"], np.array([0, 16, 0.]))
    for i in range(3):
        t = i * 2.094 + .5
        foot = np.array([np.cos(t) * 30, rng.uniform(-3, 5), np.sin(t) * 30]); hip = np.array([np.cos(t) * 9, 17, np.sin(t) * 9])
        out += put(m["leg"], hip, along(foot - hip), np.linalg.norm(foot - hip) / 26) + put(m["claw"], foot)
    up = rng.uniform(.3, 1)
    a = np.array([0, 26, 0.]); b = a + np.array([0, 14 + 8 * up, -10]); c = b + np.array([0, 8 + 12 * up, 9])
    out += put(m["arm"], a, along(b - a)) + put(m["joint"], b) + put(m["arm"], b, along(c - b)) + put(m["joint"], c)
    R = g.rmat(rng.uniform(-.1, .4), rng.uniform(-.4, .4)); h = c + np.array([0, 9, 2])
    for n in ("head", "eye", "lance", "core", "gun", "pod"): out += put(m[n], h, R)
    out += put(m["barrels"], h + R @ np.array([-12, 0, 0.]), R) + put(m["lid"], h + R @ np.array([12, 7, 8.]), R @ g.rmat(-rng.choice([0, 1.9]), 0))
    if rng.random() < .5: out += put(m["dish"], h, R)
    open_ = rng.uniform(0, 1.1)
    for i in range(5):
        t = i * 2 * np.pi / 5
        spin = np.array([[np.cos(t), -np.sin(t), 0], [np.sin(t), np.cos(t), 0], [0, 0, 1]])
        out += put(m["petal"], h + R @ spin @ np.array([0, 9, -5.]), R @ spin @ g.rmat(open_, 0))
    return out

def pose_mite(m, rng):
    top = np.array([0, 6, 0.]); out = put(m["body"], top) + put(m["eye"], top + [0, 1, 6.5]) + put(m["torch"], top + [3, 2, 4], along((.2, .5, 1)))
    if rng.random() < .6: out += put(m["antenna"], top + [-3, 2, -2])
    if rng.random() < .6: out += put(m["tank"], top + [0, 3.5, -3])
    for sx in (-1, 1):
        for i in (-1, 0, 1):
            hip = top + [5 * sx, -1, 4 * i]; foot = np.array([11 * sx + rng.uniform(-1, 1), 0, 8 * i + rng.uniform(-2, 2)])
            k = knee(hip, foot, 5, 7, (sx, 2, 0))
            out += put(m["thigh"], hip, along(k - hip)) + put(m["shin"], k, along(foot - k))
    return out

def preview(folder):
    folder.mkdir(parents=True, exist_ok=True)
    for name, pose, scale, lift in (("walker", pose_walker, 3.6, 34), ("sentinel", pose_sentinel, 4.2, 38), ("mite", pose_mite, 12, 6)):
        out = Image.new("RGB", (440 * 3, 400 * 2))
        for n, (yaw, pitch) in enumerate([(-32, 12), (38, 22), (150, 28), (0, 4), (90, 6), (-60, 40)]):
            m = whole(MACHINES[name]()); sheet = g.unwrap(as_parts(m), n % WEARS)
            boxes = pose(m, np.random.default_rng(n * 7 + 1))
            for b in boxes: b["c"] = tuple(np.array(b["c"]) - [0, lift, 0])
            im = g.render([dict(boxes=boxes)], sheet, size=(440, 400), scale=scale, yaw=yaw, pitch=pitch)
            out.paste(im, (n % 3 * 440, n // 3 * 400))
        out.save(folder / f"{name}.png")

if __name__ == "__main__":
    export()
    if "--preview" in sys.argv:
        preview(Path(sys.argv[sys.argv.index("--preview") + 1]))
