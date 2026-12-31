#!/usr/bin/env python3
"""Mast climber, dredger, gardener, lineman and survey colossus: rough shapes and paint, and sketches of all but the colossus.

    python3 tools/gen_next.py                  # model json + textures into src/main/resources
    python3 tools/gen_next.py --sketch DIR     # a posed picture of each, beside a player for scale

Same family and same rules as ../elysium-robots/tools/gen_models.py, which does the work: parts about their own joints, limbs along +z.
"""
import json, sys
from pathlib import Path
import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE.parent / "elysium-robots/tools"))
import gen_models as m
from gen_models import (g, B, fill, WHITE, SEAM, GRIME, DARK, BLACK, STEEL, RUST, RED, YELLOW, AMBER, HOT, round_shape, rusty, hull, hull_small, dark, steel,
                        black, plated, piston, eye, core, muzzle, copper, sooty, petal, along, knee, put, whole, as_parts)
m.ASSETS = HERE / "src/main/resources/assets/elysium_robots"
MOSS = (86, 100, 52)


# ------------------------------------------------------------------ paint
def striped(a, p, face, rng, look):
    """hazard paint, mostly worn off"""
    fill(a, DARK, rng, 3)
    s = np.floor((p[..., 0] + p[..., 1] + p[..., 2]) / 4) % 2 == 0
    a[s & (rng.random(a.shape[:2]) > look["flaking"] * .8), :3] = YELLOW if look["yellow"] else RED
    rusty(a, rng, .5)

def river(a, p, face, rng, look):
    """a hull that lives in water: weed on its back, a tide line, silt and barnacles below it"""
    y = p[..., 1]
    fill(a, WHITE, rng)
    a[np.abs(p[..., 2] % 12 - 6) < .6, :3] = SEAM
    a[y < 1, :3] = (74, 78, 70)
    a[np.abs(y - 1.5) < 1, :3] = (46, 58, 42)
    a[(y < 0) & (rng.random(a.shape[:2]) < .07), :3] = (190, 186, 170)
    if face == "top": a[rng.random(a.shape[:2]) < .3, :3] = (62, 84, 48)
    rusty(a, rng, .8)

def deck(a, p, face, rng, look):
    """plating that has been out so long that a meadow has started on it"""
    x, z = p[..., 0], p[..., 2]
    fill(a, WHITE if face != "bottom" else DARK, rng)
    if face == "top":
        a[(x % 16 < 1) | (z % 16 < 1), :3] = SEAM
        n = sum(np.sin(x * f + rng.uniform(0, 6)) * np.sin(z * f + rng.uniform(0, 6)) for f in (.09, .16, .31))
        a[n + rng.random(a.shape[:2]) * .8 > .55, :3] = MOSS
        a[n + rng.random(a.shape[:2]) * .8 > 1.15, :3] = (104, 122, 60)
    else:
        a[np.abs(p[..., 1]) < .6, :3] = SEAM
        a[(x + z) % 16 < 1, :3] = SEAM
    rusty(a, rng, .3)

def leaf(a, p, face, rng, look):
    for i, c in enumerate(((70, 110, 46), (92, 132, 58), (54, 88, 40))):
        a[rng.random(a.shape[:2]) < 1 - i * .33, :3] = c
    a[..., 3] = 255
    a[rng.random(a.shape[:2]) < .3, 3] = 0

def bloom(col):
    def paint(a, p, face, rng, look):
        fill(a, col, rng, 14)
        if face == "top": a[a.shape[0] // 2, a.shape[1] // 2, :3] = (238, 206, 84)
    return paint
ROSE, BLUE, PALE = bloom((196, 74, 92)), bloom((92, 110, 196)), bloom((226, 222, 206))

def soil(a, p, face, rng, look): fill(a, (92, 66, 46), rng, 9)

def blade(a, p, face, rng, look):
    fill(a, (176, 178, 180), rng, 5)
    a[0, :, :3] = (222, 224, 226)
    rusty(a, rng, .2)


# ------------------------------------------------------------------ shapes
def ring(n, r, make): return [make(np.cos(t) * r, np.sin(t) * r) for t in np.arange(n) * 2 * np.pi / n]

def climber():
    """head end is +z, which hangs down the mast; its back (+y) faces away from the mast"""
    return {
        "body": round_shape((8, 6, 13), 2, hull_small) + [B(0, -6, 0, 8, 3, 18, dark), B(0, 1, 12, 9, 7, 3, dark)],
        "eyes": [B(-2.5, 2, 14, 2, 2, 2, eye), B(2, 1, 14, 3, 3, 2, eye), B(-1, -2, 14, 2, 2, 2, eye)],
        "pack": ring(6, 6, lambda x, z: B(x, 9, z - 4, 3, 8, 3, striped)) + [B(0, 13.5, -4, 13, 2, 13, dark)],
        "core": [B(0, 9, -4, 7, 6, 7, core)],
        "gun": [B(0, 0, 1, 5, 5, 7, dark), B(0, -3.5, 0, 3, 2, 4, steel), B(4, 0, 0, 3, 4, 5, plated)],
        "barrels": ring(4, 1.3, lambda x, z: B(x, z, 9, 1, 1, 10, steel)) + [B(0, 0, 12, 4, 4, 1, dark)],
        "whip": [B(0, 0, 9, 1, 1, 18, steel), B(0, 0, 18, 2, 2, 2, dark)],
        "thigh": [B(0, 0, 6, 3, 4, 12, plated)], "knee": [B(0, 0, 0, 4, 4, 4, steel)], "shin": [B(0, 0, 8, 2, 2, 16, dark), B(0, 1.5, 7, 1, 1, 10, piston)],
        "claw": [B(0, 0, 0, 5, 3, 5, steel), B(-2, 0, 3, 1, 2, 4, dark), B(2, 0, 3, 1, 2, 4, dark)],
    }

def dredger():
    return {
        "head": round_shape((15, 10, 17), 3, river) + [B(0, 3, 13, 24, 8, 12, river), B(-9, 9, 2, 5, 5, 8, dark), B(9, 9, 2, 5, 5, 8, dark), B(0, 11, -6, 4, 8, 12, striped)]
                + [B(x, -2, 18.5, 3, 5, 3, steel) for x in (-9, -4.5, 0, 4.5, 9)],
        "eye": [B(-9, 9, 6.5, 4, 4, 2, eye), B(9, 9, 6.5, 4, 4, 2, eye)],
        "jaw": [B(0, -2, 13, 26, 3, 26, dark), B(-13, 1, 12, 3, 7, 24, river), B(13, 1, 12, 3, 7, 24, river)] + [B(x, 2, 25, 3, 6, 3, steel) for x in (-11, -6.6, -2.2, 2.2, 6.6, 11)],
        "throat": [B(0, -3, 4, 14, 8, 8, core)],
        "segment": round_shape((12, 10, 9), 3, river) + [B(0, 0, -9, 10, 10, 4, dark)],
        "belly": [B(0, -10.5, 0, 9, 2, 12, core), B(-6, -10, 0, 2, 3, 14, dark), B(6, -10, 0, 2, 3, 14, dark)],
        "scoop": [B(0, 12, 0, 12, 2, 8, copper), B(-5.5, 15, 0, 1, 5, 8, copper), B(5.5, 15, 0, 1, 5, 8, copper), B(0, 15, -3.5, 12, 5, 1, copper)],
        "fin": [B(0, 14, 0, 2, 10, 10, striped)],
        "weed": [B(-9, -8, 2, 1, 12, 3, leaf), B(8, -9, -3, 1, 14, 3, leaf)],
        "screw": [B(0, 0, -4, 6, 6, 10, dark)], "blade": [B(0, 8, 0, 5, 14, 2, copper)],
    }

def gardener():
    beds = [(-8, 4, ROSE), (-3, 6, PALE), (3, 3, BLUE), (7, 7, ROSE), (-6, 8, BLUE), (1, 9, PALE)]
    pots = [B(0, 11, -2, 24, 5, 14, copper), B(0, 13.5, -2, 22, 1, 12, soil)]
    for i, (x, h, c) in enumerate(beds):
        z = -6 + (i * 5) % 9
        pots += [B(x, 14 + h / 2, z, 4, h, 4, leaf), B(x, 15 + h, z, 3, 2, 3, c)]
    return {
        "body": round_shape((11, 9, 11), 2, hull_small) + [B(0, -9, 0, 12, 3, 12, dark)],
        "pots": pots,
        "eye": [B(0, 0, 11, 8, 8, 2, black), B(0, 0, 12.5, 5, 5, 1, eye)],
        "tank": [B(0, 0, -14, 12, 15, 7, copper), B(0, 9, -14, 5, 3, 5, steel), B(0, 0, -14, 14, 2, 8, dark)],
        "hat": round_shape((17, 2.6, 17), 2, sooty, p=2) + [B(0, 3, 0, 7, 3, 7, sooty)],
        "stem": [B(0, 0, 8, 2, 2, 16, steel)],
        "thigh": [B(0, 0, 14, 3, 3, 28, plated), B(0, 2.5, 12, 1, 1, 18, piston)], "knee": round_shape((3, 3, 3), 1, dark),
        "shin": [B(0, 0, 16, 2, 2, 32, steel)], "hoof": [B(0, 1.5, 0, 4, 3, 4, dark), B(0, .5, 0, 6, 1, 6, copper)],
        "arm": [B(0, 0, 9, 3, 3, 18, plated)], "wrist": round_shape((2, 2, 2), 1, dark),
        "can": [B(0, -4, 5, 8, 9, 8, copper), B(0, -1, 12, 2, 2, 9, copper), B(0, 0, 17, 5, 4, 2, copper), B(0, 2, 5, 1, 4, 9, steel)],
        "blade": [B(0, 0, 9, 1, 4, 18, blade)],
    }

def lineman():
    return {
        "body": round_shape((8, 11, 6), 2, hull_small) + [B(0, 9, 0, 20, 5, 6, dark), B(0, -9, 0, 11, 4, 8, dark)],
        "reel": [B(0, 0, -9, 12, 12, 2, striped), B(0, 0, -13, 12, 12, 2, striped)] + round_shape((5, 5, 2), 1, copper, at=(0, 0, -11)),
        "head": round_shape((6, 5, 6), 1, hull_small) + [B(0, 4, 0, 13, 2, 13, striped), B(0, 6, 0, 9, 3, 9, striped)],
        "eye": [B(0, 0, 6, 6, 4, 2, black), B(1, 0, 7, 3, 3, 1, eye)],
        "shoulder": round_shape((4, 4, 4), 1, steel),
        "upper": [B(0, 0, 18, 5, 5, 36, plated), B(0, 3.5, 16, 2, 2, 24, piston)], "elbow": round_shape((4, 4, 4), 1, dark),
        "fore": [B(0, 0, 20, 4, 4, 40, sooty), B(0, -3, 18, 1, 2, 30, piston)],
        "hand": [B(0, 0, 0, 7, 5, 7, steel), B(-3, 4, 3, 2, 8, 2, dark), B(3, 4, 3, 2, 8, 2, dark), B(0, 4, -3, 2, 8, 2, dark)], "palm": [B(0, -4, 0, 5, 3, 5, core)],
        "gun": [B(0, 0, 0, 5, 5, 8, dark), B(0, 3.5, -1, 3, 2, 4, steel), B(-4, 0, -1, 3, 4, 5, plated)],
        "barrels": [B(np.cos(t) * 1.3, np.sin(t) * 1.3, 8, 1, 1, 10, steel) for t in np.arange(4) * np.pi / 2] + [B(0, 0, 11, 4, 4, 1, dark)],
        "cable": [B(0, 0, 8, 1, 1, 17, sooty)],
        "leg": [B(0, 0, 6, 3, 3, 12, dark)], "boot": [B(0, 0, 0, 5, 3, 7, steel)],
    }

def lamp(a, p, face, rng, look): a[..., :3], a[..., 3] = AMBER, 255

def ribbed(a, p, face, rng, look):
    """the colossus' underside: plates between ribs, long rust runs, moss where water gathers"""
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    fill(a, WHITE if face not in ("top", "bottom") else DARK, rng)
    t = np.arctan2(z, x) * 24 / np.pi
    a[(t % 1) < .06, :3] = SEAM
    a[np.hypot(x, z) % 22 < 1, :3] = SEAM
    a[(np.floor(t) * 7 % 5 == 0) & (y % 9 < 4), :3] = STEEL
    rusty(a, rng, .9)

def colossus():
    """A round deck 44 blocks across on six legs, 64 blocks up. The big pieces are drawn at twice their size here (COARSE); what a
    player stands beside is drawn at one. Limbs are strung from pieces eight blocks long."""
    disc = lambda r, y, h, cell, paint: [B(c[0], y, c[2], q[0], h, q[2], paint) for c, q in m.solid(lambda x, y, z: x * x + z * z <= r * r, (r, cell / 2, r), cell)]
    return {
        "deck": disc(176, -5, 10, 16, deck) + disc(160, -14, 8, 16, dark),
        "belly": disc(152, -26, 16, 16, ribbed) + disc(128, -40, 12, 16, dark) + disc(104, -53, 14, 16, ribbed) + disc(64, -66, 12, 16, sooty) + disc(32, -76, 8, 16, dark)
                 + [B(x, -40, z, 14, 14, 34, copper) for x, z in ring(9, 134, lambda x, z: (x, z))],
        "fin": [B(0, -16, 0, 5, 26, 30, plated), B(0, -34, -8, 4, 12, 18, dark)],
        "window": [B(0, 0, 0, 5, 3, 1, lamp), B(9, 0, 0, 3, 3, 1, lamp)],
        "hang": [B(0, -14, 0, 3, 28, 3, dark), B(0, -30, 0, 6, 6, 6, copper)],
        "hip": round_shape((28, 24, 28), 4, dark) + [B(0, 0, 0, 66, 14, 14, steel)], "knee": round_shape((26, 26, 26), 4, steel) + [B(0, 0, 0, 64, 14, 14, striped)], "ankle": round_shape((20, 20, 20), 5, steel),
        "thigh": [B(0, 0, 32, 36, 30, 64, plated), B(0, 0, 8, 42, 36, 8, dark), B(0, 22, 32, 12, 10, 64, piston), B(-20, 0, 32, 6, 14, 64, sooty), B(20, 0, 32, 6, 14, 64, sooty)],
        "shin": [B(0, 0, 32, 24, 24, 64, sooty), B(0, 0, 40, 30, 30, 20, plated), B(0, -17, 32, 7, 7, 64, piston), B(14, 8, 32, 4, 4, 64, copper)],
        "foot": round_shape((40, 14, 40), 8, dark, at=(0, 8, 0)) + round_shape((26, 10, 26), 4, steel, at=(0, 24, 0)) + ring(7, 42, lambda x, z: B(x, 6, z, 16, 12, 16, plated)),
        "dome": round_shape((30, 26, 30), 4, hull, cut=lambda x, y, z: y < -9), "lens": [B(0, 0, 29, 24, 24, 4, black), B(0, 0, 31.5, 16, 16, 2, eye)],
        "mast": [B(x, 32, z, 3, 64, 3, steel) for x in (-7, 7) for z in (-7, 7)] + [B(0, y, 0, 19, 2, 19, dark) for y in (2, 24, 46)] + [B(0, 32, 0, 4, 64, 4, copper)],
        "dish": round_shape((38, 38, 7), 4, sooty, p=2) + [B(0, 0, 12, 4, 4, 20, steel), B(0, 0, 23, 8, 8, 5, core)],
        # from here on, drawn as big as they are
        "tile": [B(0, 0, 0, 64, 2, 64, deck)],
        "rail": [B(0, 9, 0, 2, 18, 2, steel)], "bar": [B(0, 0, 24, 2, 2, 48, steel)],
        "desk": [B(0, 8, 0, 10, 16, 8, dark), B(0, 18, 1, 16, 4, 12, hull), B(0, 21, 1, 10, 1, 6, lamp)],
        "tree": [B(0, 24, 0, 7, 48, 7, soil), B(0, 58, 0, 52, 26, 52, leaf), B(6, 76, -4, 34, 14, 34, leaf), B(-12, 44, 10, 24, 10, 24, leaf)],
        "bush": [B(0, 8, 0, 18, 14, 18, leaf), B(5, 16, 3, 10, 8, 10, leaf), B(0, 2, 0, 3, 6, 3, soil)],
        "lift": round_shape((14, 1.5, 14), 1, striped, p=2) + ring(5, 12, lambda x, z: B(x, 9, z, 1, 16, 1, steel)),
        "rope": [B(0, 0, 32, 2, 2, 64, dark)],
    }

m.MACHINES = dict(climber=climber, dredger=dredger, gardener=gardener, lineman=lineman, colossus=colossus)


# ------------------------------------------------------------------ sketches: posed once, by the joints the game solves
def flat(c, n=6):
    def paint(a, p, face, rng, look): fill(a, c, rng, n)
    return paint
def turf(a, p, face, rng, look):
    fill(a, (112, 134, 66) if face == "top" else (112, 84, 58), rng, 7)
def stone(a, p, face, rng, look):
    fill(a, (118, 118, 116), rng, 8)
    a[(p[..., 1] % 8 < .8) | ((p[..., 0] + p[..., 2] + 8 * (np.floor(p[..., 1] / 8) % 2)) % 16 < .8), :3] = (84, 84, 82)
def water(a, p, face, rng, look): fill(a, (58, 92, 104), rng, 5)
def iron(a, p, face, rng, look):
    fill(a, (96, 88, 82), rng, 7); rusty(a, rng, 1.6)

SET = {
    "player": [B(-2, 6, 0, 4, 12, 4, flat((58, 62, 96))), B(2, 6, 0, 4, 12, 4, flat((54, 58, 90))), B(0, 18, 0, 8, 12, 4, flat((66, 142, 146))),
               B(-6, 18, 0, 4, 12, 4, flat((60, 130, 134))), B(6, 18, 0, 4, 12, 4, flat((60, 130, 134))), B(0, 28, 0, 8, 8, 8, flat((168, 122, 92))), B(0, 31, 0, 9, 3, 9, flat((70, 48, 34)))],
    "turf": [B(0, -8, 0, 64, 16, 64, turf)], "stone": [B(0, -8, 0, 64, 16, 64, stone)], "water": [B(0, -2, 0, 64, 4, 64, water)],
    "post": [B(0, 32, 0, 6, 64, 6, iron)], "girder": [B(0, 0, 32, 10, 4, 64, iron), B(0, -8, 32, 10, 4, 64, iron)] + [B(0, -4, z, 6, 6, 3, iron) for z in range(6, 64, 12)],
    "brace": [B(0, 0, 32, 4, 4, 64, iron)], "bed": [B(0, 1, 0, 34, 6, 14, stone), B(0, 5, 0, 30, 1, 10, soil)],
    "plant": [B(0, 5, 0, 4, 8, 4, leaf), B(0, 10, 0, 4, 3, 4, ROSE)], "plant2": [B(0, 4, 0, 4, 6, 4, leaf), B(0, 8, 0, 3, 2, 3, BLUE)],
    "wall": [B(0, 24, 0, 48, 48, 16, stone)], "tree": [B(0, 28, 0, 8, 56, 8, flat((92, 70, 50))), B(0, 66, 0, 48, 34, 48, leaf), B(0, 88, 0, 30, 16, 30, leaf)],
}
V = lambda *a: np.array(a, float)
UP = V(0, 1, 0)

def limb(M, a, b, la, lb, out, names, sizes, end=None, joint=None):
    k = knee(a, b, la, lb, out)
    o = []
    for p, q, n, z in ((a, k, names[0], sizes[0]), (k, b, names[1], sizes[1])):
        d = np.linalg.norm(q - p); u = (q - p) / d; times = int(np.ceil(d / z - .03))
        for j in range(times): o += put(M[n], p + u * j * (d - z) / max(times - 1, 1), along(u, UP))
    if joint: o += put(M[joint], k)
    if end: o += put(M[end], b)
    return o

def scene_climber(M, S):
    o = [];
    for x in (-1, 0, 1):
        for z in (-1, 0, 1): o += put(S["turf"], V(x * 64, 0, z * 64))
    for y in range(3): o += put(S["post"], V(0, y * 64, 0))
    for y in range(20, 190, 28):
        for w in (V(1, 0, 0), V(-1, 0, 0), V(0, 0, 1), V(0, 0, -1)): o += put(S["brace"], V(0, y, 0), along(w), .22)
    for s in (-1, 1): o += put(S["brace"], V(s * 60, 0, s * -44), along(V(-s * 60, 178, s * 44))) + put(S["brace"], V(s * 40, 59, s * -29), along(V(-s * 60, 178, s * 44))) + put(S["brace"], V(s * 20, 118, s * -15), along(V(-s * 60, 178, s * 44)))
    at = V(0, 122, 21); R = np.stack([V(1, 0, 0), V(0, .12, 1) / np.hypot(.12, 1), V(0, -1, .12) / np.hypot(.12, 1)], 1)
    for n in ("body", "eyes", "pack", "core"): o += put(M[n], at, R)
    for i, w in enumerate((-.5, 0, .45)): o += put(M["whip"], at + R @ V(w * 8, 14, -5), along(R @ V(w, 1, -.6 + .2 * i)))
    for sx in (-1, 1):
        for i, (z, dy) in enumerate(((9, -16), (0, 3), (-9, 22))):
            o += limb(M, at + R @ V(7 * sx, -2, z), V(3.5 * sx, at[1] + dy + 4 * sx * (i - 1), 3), 12, 16, V(sx, .25 * (1 - i), 1.0), ("thigh", "shin"), (12, 16), "claw", "knee")
    return o + put(S["player"], V(-30, 0, 30), g.rmat(0, 2.6)), 80

def trail(points, step):
    """equal steps along a curve"""
    p = np.array(points, float); d = np.r_[0, np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))]
    return [V(*[np.interp(s, d, p[:, i]) for i in range(3)]) for s in np.arange(0, d[-1], step)]

def scene_dredger(M, S):
    o = []
    for x in range(-3, 4):
        for z in range(-2, 3): o += put(S["water"], V(x * 64, 0, z * 64))
    for x, z, h in ((-150, -70, 1), (-102, -86, .6), (-60, -150, .9), (-130, 120, .7)): o += put(S["wall"], V(x, 48 * h - 48, z))
    t = np.linspace(0, 1, 60)
    path = np.stack([90 - 250 * t, 34 * np.exp(-(t / .13) ** 2) - 3 + 5 * np.sin(t * 15) * (t > .2), 44 * np.sin(t * 7) + 20], 1)
    pts = trail(path, 20)
    R = along(pts[0] - pts[1] + V(0, -8, 0)); at = pts[0]
    for n in ("head", "eye", "throat"): o += put(M[n], at, R)
    o += put(M["jaw"], at + R @ V(0, -7, -4), R @ g.rmat(.62, 0))
    for i in range(1, min(11, len(pts) - 1)):
        r = along(pts[i - 1] - pts[i + 1]); o += put(M["segment"], pts[i], r) + put(M["belly"], pts[i], r)
        o += put(M["scoop" if i % 2 else "fin"], pts[i], r)
        if i % 3 == 0: o += put(M["weed"], pts[i], r)
    boat = V(150, 0, -30)
    hullb = [B(0, 3, 0, 20, 6, 32, flat((132, 98, 62))), B(0, 6.5, 0, 14, 1, 26, flat((96, 70, 44)))]; S["boat"] = hullb
    return o + put(S["player"], boat + V(0, 0, 0), g.rmat(0, -1.8)), 22

def scene_gardener(M, S):
    o = []
    for x in range(-2, 3):
        for z in range(-1, 2): o += put(S["turf"], V(x * 64, 0, z * 64))
    o += put(S["wall"], V(-70, 0, -70)) + put(S["wall"], V(-22, -18, -70)) + put(S["wall"], V(74, 0, -70))
    for x, z in ((-52, -40), (34, 36), (76, 30)):
        o += put(S["bed"], V(x, 0, z))
        for i in range(-2, 3): o += put(S["plant" if (i + x) % 2 else "plant2"], V(x + i * 6, 4, z))
    top = V(0, 56, 0); R = g.rmat(.18, .5)
    for n in ("body", "eye", "pots", "tank"): o += put(M[n], top, R)
    o += put(M["stem"], top + R @ V(-9, 8, -8), along(R @ V(.35, 1, .2))) + put(M["stem"], top + R @ V(-5, 19, -6), along(R @ V(.25, 1, .15))) + put(M["hat"], top + R @ V(0, 33, -3), R @ g.rmat(-.1, 0))
    for sx, sz, dx, dz in ((1, 1, 30, 26), (-1, 1, -32, 22), (1, -1, 26, -32), (-1, -1, -26, -28)):
        o += limb(M, top + V(8 * sx, -6, 8 * sz), V(dx, 2, dz), 30, 34, V(sx, 2.2, sz * .5), ("thigh", "shin"), (28, 32), "hoof", "knee")
    hand = V(33, 40, 36); sh = top + R @ V(10, -3, 7)
    o += limb(M, sh, hand, 18, 18, V(.4, 1, .2), ("arm", "arm"), (18, 18), "wrist") + put(M["can"], hand, along(V(.35, -.75, .35)))
    hand = V(-30, 40, 26); o += limb(M, top + R @ V(-10, -3, 7), hand, 18, 18, V(-1, .6, .2), ("arm", "arm"), (18, 18), "wrist")
    for s in (-.22, .22): o += put(M["blade"], hand, along(V(-.5 + s, -.5, .8)))
    return o + put(S["player"], V(-66, 0, 30), g.rmat(0, 2.2)), 46

def scene_lineman(M, S):
    o = []
    for x in range(-2, 3): o += put(S["stone"], V(x * 64, 0, 0))
    for z in (-26, 26):
        for x in (-2, -1, 0, 1): o += put(S["girder"], V(x * 64, 150, z), along(V(1, 0, 0)))
        for x in (-124, 124):
            for y in (0, 64, 80): o += put(S["post"], V(x, y, z))
    for x in range(-124, 125, 62): o += put(S["girder"], V(x, 150, -26), along(V(0, 0, 1)), 52 / 64)
    a, b = V(-34, 142, 26), V(44, 142, 26); body = V(6, 84, 26)
    R = np.array([[np.cos(-.22), -np.sin(-.22), 0], [np.sin(-.22), np.cos(-.22), 0], [0, 0, 1.]]) @ g.rmat(.05, .25)
    for n in ("body", "reel"): o += put(M[n], body, R)
    h = body + R @ V(0, 17, 3); H = g.rmat(.7, -.3)
    for n in ("head", "eye"): o += put(M[n], h, H)
    for s, to in ((-1, a), (1, b)):
        sh = body + R @ V(11 * s, 9, 0)
        o += put(M["shoulder"], sh) + limb(M, sh, to, 36, 40, V(s, -.5, .4), ("upper", "fore"), (36, 40), "hand", "elbow") + put(M["palm"], to)
        hip = body + R @ V(4 * s, -11, 0); o += limb(M, hip, hip + V(-7 + 3 * s, -21, 2), 12, 12, V(.4, 0, 1), ("leg", "leg"), (12, 12), "boot")
    return o + put(S["player"], V(-60, 0, 8), g.rmat(0, 2)), 78

SCENES = dict(climber=(scene_climber, 4.4, -62, 8, (900, 900)), dredger=(scene_dredger, 4.8, -100, 13, (1100, 800)), gardener=(scene_gardener, 5.2, -24, 13, (1000, 800)),
              lineman=(scene_lineman, 3.9, 22, -4, (1100, 800)))

def sketch(folder):
    folder.mkdir(parents=True, exist_ok=True)
    for n, (name, (scene, scale, yaw, pitch, size)) in enumerate(SCENES.items()):
        M, S = whole(m.MACHINES[name]()), whole({k: [dict(b) for b in v] for k, v in SET.items()})
        parts = as_parts({**M, **{"set_" + k: v for k, v in S.items()}})
        sheet = g.unwrap(parts, n % 6)
        boxes, lift = scene(M, S)
        for b in boxes: b["c"] = tuple(np.array(b["c"]) - [0, lift, 0])
        g.render([dict(boxes=[b for b in boxes if "u" in b])], sheet, size=size, scale=scale, yaw=yaw, pitch=pitch, bg=(170, 184, 196)).save(folder / f"{name}.png")
        print(name, len(boxes))

if __name__ == "__main__":
    if "--sketch" in sys.argv: sketch(Path(sys.argv[sys.argv.index("--sketch") + 1]))
    else:
        every = m.MACHINES
        for name, make in every.items():
            if len(sys.argv) > 1 and name not in sys.argv[1:]: continue
            g.TEX_W = 2048 if name == "colossus" else 512
            m.MACHINES = {name: make}
            m.export()
            if name == "colossus":          # 256 of its 650 colors, no pixel far off, at a fifth of the size
                from PIL import Image
                for f in (Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_robots/textures/entity").glob("colossus_[0-5].png"):
                    Image.open(f).convert("RGBA").quantize(256, method=2).save(f, optimize=True)
