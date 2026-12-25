"""The warp station: an ancient monolith with the End portal on top, climbed in six stages (floors.py).

ELYSIUM_RUINS=/path/to/ruins/code python3 monolith.py OUT_DIR     sites_build.py runs this and keeps the .nbt
Coordinates are x, z from the centre and y above ground; the template keeps G layers below ground.
python3 check_route.py OUT_DIR checks that the climb can be walked.
"""
import json, sys
from pathlib import Path
import numpy as np
from nbtlib import Compound, Int, List, String

HERE = Path(__file__).parent
import os
sys.path.insert(0, os.environ.get("ELYSIUM_RUINS") or str(HERE.parent.parent.parent / "ruins" / "code"))
from megastructures import Site, _smooth_noise, _runes, _grow     # noqa: E402
from decay import hash01                                          # noqa: E402
from volume import VOID                                           # noqa: E402

N, H = 112, 314
G = 24                                                            # template layers below ground
C = N // 2
DECK = 216
s = Site((N, H, N), 0, 3)
v = s.v
s.v.idx[...] = VOID                                               # untouched unless a mask writes it
x, y, z = s.x - C, s.y - G, s.z - C
ax, az = np.abs(x), np.abs(z)
XX, YY, ZZ = np.broadcast_arrays(x, y, z)


def noise(a, b, cell, salt):
    """Smooth 2-D value noise sampled at integer arrays a, b."""
    g = _smooth_noise(420, 420, cell, 3, salt)
    return g[(a + 140) % 420, (b + 60) % 420]


def box(x0, x1, y0, y1, z0, z1):
    return (x >= x0) & (x <= x1) & (y >= y0) & (y <= y1) & (z >= z0) & (z <= z1)


def fill(mask, name, **props):
    s.put(mask, name, **props)


def block(px, py, pz, name, **props):
    s.put(box(px, px, py, py, pz, pz), name, **props)


def data(px, py, pz, nbt):
    v.block_nbt[(C + px, G + py, C + pz)] = nbt


# ------------------------------------------------------------------ the monolith
# Same hull language as the alien machine halls (megastructures.HULLS["dark"] and its carved runes),
# with grey end stone trim to tie it to the orbital ring.
LEVELS, TAPER = [0, 40, 120, 216, 285], [1.0, 0.88, 0.74, 0.62, 0.5]
f = np.interp(y, LEVELS, TAPER)
A, B = 29.0 * f, 22.0 * f


def shape(grow=0.0):
    return (ax / (A + grow)) ** 2.6 + (az / (B + grow)) ** 2.6 <= 1


outer = shape()
shaft = outer & (y >= 0) & (y <= DECK)
# four crown arms: tapering hull blades, flat on top
arms = np.zeros(shaft.shape, bool)
for along, across in ((x, az), (-x, az), (z, ax), (-z, ax)):
    depth = np.interp(along, [8, 20, 46], [26, 15, 3])
    wide = np.interp(along, [0, 20, 36, 46], [7.5, 6.5, 4.5, 2])
    arms |= (along > 4) & (along <= 46) & (across <= wide) & (y <= DECK) & (y >= DECK - depth)
mass = shaft | arms
skin = mass & _grow(_grow(~mass))
u = (XX + ZZ).astype(int)
big, mid, fine = noise(u, YY, 23, 1), noise(u, YY, 9, 2), noise(u, YY, 3, 3)
r = hash01(XX, YY, ZZ, 3, 4)

fill(mass, "deepslate")
fill(skin & (r > 0.75), "cobbled_deepslate")
fill(skin & (r > 0.875), "tuff")
# rust: broad patches that bleed downwards from the seams
rust = skin & (big * 0.6 + mid * 0.4 > 0.64)
fill(rust, "brown_terracotta")
fill(rust & (fine > 0.6), "packed_mud")
col = hash01(u, 0, 0, 3, 11)
seam = np.zeros(mass.shape, bool)
# runes, cut two deep with a blackstone floor, on every face of the shaft
groove = np.zeros(mass.shape, bool)
for face, (across, sel) in enumerate(((XX, (ZZ < 0) & (az * 29 >= ax * 22)), (ZZ, (XX > 0) & (az * 29 < ax * 22)),
                                      (XX, (ZZ > 0) & (az * 29 >= ax * 22)), (ZZ, (XX < 0) & (az * 29 < ax * 22)))):
    m = shaft & ~shape(-2.0) & sel & (y > 34) & (y < DECK - 30)
    groove[m] = _runes(across[m] + 13, YY[m], 3, face, fill=0.7)
fill(groove, "air")
fill(shaft & ~groove & _grow(groove), "blackstone")

# ------------------------------------------------------------------ exterior depth and fittings
# Each face gets its own frame: `across` runs along the wall, `d` is depth into it (negative = proud of it).
LEDGES = (16, 40, 84, 128, 172, 189)
FACES = (  # out, broad, coordinate that points out of the wall, coordinate along it
    ("north", True, -z, x), ("south", True, z, x), ("east", False, x, z), ("west", False, -x, z))
BACK = {"north": "south", "south": "north", "east": "west", "west": "east"}
DARK = ("polished_deepslate", "deepslate_tiles", "polished_blackstone_bricks", "smooth_basalt", "cobbled_deepslate")


def flat(out):
    """Connection states for bars lying flat against a wall."""
    ew = out in ("north", "south")
    return dict(east=str(ew).lower(), west=str(ew).lower(), north=str(not ew).lower(), south=str(not ew).lower(), waterlogged="false")


for k, (out, broad, o, t) in enumerate(FACES):
    half = A if broad else B                                     # half width of this face
    deep = B if broad else A
    surf = deep * np.clip(1 - np.clip(np.abs(t) / half, 0, 1) ** 2.6, 0, 1) ** (1 / 2.6)
    d = np.floor(surf - o)                                       # 0 = outermost solid block of the old wall
    face = (o > 0) & (np.abs(t) * deep <= o * half + 2) & (np.abs(t) < half - 1) & (y > 0) & (y < DECK - 27)
    door = (out == "north") & (ax <= 6) & (y <= 16)
    TT, OO, DD = (np.broadcast_to(a, v.shape).astype(int) for a in (t, o, d))

    # 1. plating: staggered panels that stand proud, sit flush or are missing, with a shadow line between
    col = (TT + 64) // 6
    stag = (hash01(col, 0, 0, 3, 40 + k) * 11).astype(int)
    row = (YY + stag) // 11
    kind = hash01(col, row, 0, 3, 50 + k)
    tone = (hash01(col, row, 0, 3, 60 + k) * len(DARK)).astype(int)
    seam = (((TT + 64) % 6 == 0) | ((YY + stag) % 11 == 0))
    for i, name in enumerate(DARK):
        fill(face & ~door & (d >= 0) & (d <= 1) & (tone == i) & (kind > 0.45) & ~seam, name)
        fill(face & ~door & (d == -1) & (tone == i) & (kind > 0.76) & ~seam, name)
    fill(face & ~door & (d >= 0) & (d <= 0) & seam & (kind > 0.3), "air")
    fill(face & (d == 1) & seam & (kind > 0.3), "blackstone")
    gone = face & ~door & (kind < 0.09) & ~seam
    fill(gone & (d >= 0) & (d <= 1), "air")
    fill(gone & (d == 2), "deepslate_bricks")
    fill(gone & (d == 1) & (((TT + 64) % 6 == 3) | (YY % 4 == 0)), "waxed_oxidized_copper")

    # 2. the central slot: a deep shaft with riser pipes and service lamps
    w = np.interp(y, [30, 190], [5, 3]) if broad else np.interp(y, [30, 190], [3, 2])
    slot = face & (np.abs(t) <= w) & (y > 30) & (y < 186)
    fill(slot & (d >= -1) & (d < 5), "air")
    fill(slot & (d >= 5) & (d < 7), "blackstone")
    rim = face & (np.abs(t) > w) & (np.abs(t) <= w + 1.5) & (y > 30) & (y < 186)
    fill(rim & (d >= -2) & (d <= 1), "polished_blackstone")
    for px, name in ((-2, "waxed_weathered_cut_copper"), (2, "waxed_exposed_copper")):
        pipe = slot & (TT == px) & (d == 3)
        fill(pipe, name)
        fill(slot & (np.abs(TT - px) <= 1) & (d >= 3) & (d <= 4) & (YY % 13 == 0), "polished_blackstone")
    fill(slot & (TT == 0) & (d == 4), "iron_bars", **flat(out))
    fill(slot & (TT == 0) & (d == 4) & (YY % 9 == 4), "sea_lantern")
    fill(slot & (d >= 2) & (d <= 4) & (YY % 21 == 7), "waxed_weathered_copper_grate", waterlogged="false")

    # 3. buttresses: stepped fins, deepest at the foot, each step capped with a slope
    at = (0.66 if broad else 0.52) * half
    reach = np.select([y <= 40, y <= 84, y <= 128, y <= 172], [8, 5.5, 4, 2.5], 0)
    fin = face & (np.abs(np.abs(t) - at) <= 2.0) & (reach > 0) & ~door
    slope = np.minimum(reach, np.select([y <= 40, y <= 84, y <= 128], [40 - y + 5.5, 84 - y + 4, 128 - y + 2.5], 172 - y))
    body = fin & (d >= -np.floor(slope)) & (d <= 0)
    fill(body, "deepslate_tiles")
    fill(body & (np.abs(np.abs(t) - at) > 1.0), "polished_deepslate")
    fill(body & (d == -np.floor(slope)) & (np.abs(np.abs(t) - at) <= 1.0), "polished_blackstone_bricks")
    fill(body & (d == -np.floor(slope) + 1) & (np.abs(np.abs(t) - at) <= 0.6) & (YY % 12 < 6), "air")   # slits

    # 4. ledges with brackets under them, lamps hung where the shade is
    for n, level in enumerate(LEDGES):
        proud = 3 if level in (40, 128, 189) else 2
        lf = face & ~door if level > 16 else face & (out == "north") & (ax <= 9)
        fill(lf & (y >= level) & (y <= level + 1) & (d >= -proud) & (d <= 1), "deepslate_tiles")
        fill(lf & (y == level + 1) & (d == -proud), "deepslate_tile_wall")
        if level in (84, 189):
            fill(lf & (y == level) & (d == -proud), "end_stone_bricks")
        for step in range(proud):                                 # corbels
            fill(lf & (((TT + 64) % 5) == 0) & (y == level - 1 - step) & (d >= -(proud - step - 1)) & (d < 0), "polished_blackstone")
        hang = lf & (y == level - 1) & (d == -(proud - 1)) & ((TT + 64) % 10 == 7)
        fill(hang, "soul_lantern", hanging="true", waterlogged="false")
        fill(lf & (y == level + 2) & (d == -proud) & (hash01(TT, level, 0, 3, 70 + k) > 0.93), "lightning_rod", facing="up", waterlogged="false", powered="false")

    # 5. fittings: vents, hatches, horizontal pipe runs, hanging cables
    open_wall = face & ~door & ~((np.abs(t) <= w + 2) & (y > 30)) & (np.abs(np.abs(t) - at) > 3)
    cx = (TT + 64) // 9
    cy = YY // 14
    pick = hash01(cx, cy, 0, 3, 80 + k)
    lu, lv = (TT + 64) % 9, YY % 14
    vent = open_wall & (pick < 0.11) & (lu >= 3) & (lu <= 5) & (lv >= 4) & (lv <= 6)
    fill(vent & (d >= -1) & (d <= 1), "air")
    fill(vent & (d == 2), "blackstone")
    fill(vent & (d == 2) & (lu == 4) & (lv == 5), "ochre_froglight", axis="y")
    fill(vent & (d == 0), "iron_bars", **flat(out))
    frame = open_wall & (pick < 0.11) & (lu >= 2) & (lu <= 6) & (lv >= 3) & (lv <= 7) & ~vent
    fill(frame & (d >= -1) & (d <= 0), "polished_blackstone")
    hatch = open_wall & (pick > 0.88) & (lu >= 3) & (lu <= 4) & (lv >= 4) & (lv <= 6)
    fill(hatch & (d >= -2) & (d <= -1), "air")
    fill(hatch & (d >= 0) & (d <= 1), "polished_blackstone")
    fill(hatch & (d == -1), "iron_trapdoor", facing=out, open="true", half="bottom", powered="false", waterlogged="false")
    for level in (27, 62, 108, 150):
        run = open_wall & (y == level) & (d >= -2) & (d <= -1) & (t * (1 if (level + k) % 2 else -1) > -3)
        fill(run & (d == -1), "waxed_weathered_copper")
        fill(run & ((TT + 64) % 7 == 0), "polished_blackstone")
    for n, (px, top) in enumerate(((-0.4, 84), (0.38, 128), (-0.34, 172), (0.45, 40))):
        cable = face & (TT == np.floor(px * half).astype(int)) & (d == -2) & (y < top) & (y > top - 9 - 7 * ((n + k) % 3))
        fill(cable, "iron_chain", axis="y", waterlogged="false")

    # 6. weather: rust runs down from every ledge, moss settles on whatever faces up near the ground
    drip = hash01(TT, 0, 0, 3, 90 + k)
    wall = face & (v.idx != v.pid("minecraft:air")) & (v.idx != VOID) & (d >= -1) & (d <= 1)
    for level in LEDGES[1:]:
        run = wall & (drip > 0.66) & (y < level) & (y > level - (drip - 0.6) * 45)
        fill(run, "brown_terracotta")
        fill(run & (y > level - 4), "waxed_exposed_copper")
        fill(run & (hash01(TT, YY, OO, 3, 91) > 0.7), "packed_mud")

solid = (v.idx != VOID) & (v.idx != v.pid("minecraft:air"))
shelf = solid & ~np.roll(solid, -1, 1) & (y < 48) & (y > 0)                 # tops open to the sky, near the ground
fill(shelf & (noise(u, YY + ZZ.astype(int), 5, 13) > 0.52) & (v.idx != v.pid("minecraft:soul_lantern", (("hanging", "true"), ("waterlogged", "false")))), "moss_block")

# ------------------------------------------------------------------ overgrowth and ground
green = noise(u, YY, 11, 5) + noise(u, YY, 4, 6) * 0.5
low = np.clip(1.1 - y / 55.0, 0, 1)                    # moss only climbs the first ~50 blocks
moss = skin & (green * low > 0.62)
fill(moss, "moss_block")
fill(skin & ~moss & (green * low > 0.54), "mossy_cobblestone")
solid = (v.idx != VOID) & (v.idx != v.pid("minecraft:air"))
empty = ~solid & ~outer & ~((ax <= 4) & (z < -14) & (y <= 12))
hang = noise(u, np.zeros_like(u), 3, 7)
drape = (noise(u, YY + (hang * 40).astype(int), 13, 8) > 0.62) & (y < 30 + hang * 45) & (noise(u, YY, 2, 12) > 0.28)
for prop, dx, dz in (("south", 0, 1), ("north", 0, -1), ("east", 1, 0), ("west", -1, 0)):
    beside = np.roll(np.roll(solid, -dx, 0), -dz, 2)             # is the neighbour in that direction solid
    flags = {p: str(p == prop).lower() for p in ("north", "south", "east", "west")}
    fill(empty & beside & drape & (y >= 1), "vine", up="false", **flags)
    empty &= ~(beside & drape & (YY >= 1))
# leaf clumps rooted on the seams
rng = np.random.default_rng(9)
for i in range(46):
    ang, level = rng.random() * 2 * np.pi, [40, 40, 40, 40, 84, 84][int(rng.integers(6))]
    ff = np.interp(level, LEVELS, TAPER)
    ca, sa = np.cos(ang), np.sin(ang)
    px = 29 * ff * np.sign(ca) * abs(ca) ** (2 / 2.6)
    pz = 22 * ff * np.sign(sa) * abs(sa) ** (2 / 2.6)
    r = 1.5 + rng.random() * 2.0
    clump = ((XX - px) ** 2 + (YY - level - 1) ** 2 * 2.2 + (ZZ - pz) ** 2 <= r * r) & ~outer
    fill(clump & (fine > 0.2), "oak_leaves", persistent="true", distance="7", waterlogged="false")
# ground, roots of rubble, trees and grass
ground = y == 0
fill(ground & ~outer & (noise(XX, ZZ, 7, 9) > 0.62), "coarse_dirt")
for i in range(70):
    ang, d = rng.random() * 2 * np.pi, 26 + rng.random() ** 2 * 24
    px, pz = d * np.cos(ang), d * np.sin(ang) * 0.9
    if pz < -12 and abs(px) < 11:                                # keep the approach clear
        continue
    r = 1 + rng.random() * 3.2
    rock = ((XX - px) ** 2 + (YY * 1.5) ** 2 + (ZZ - pz) ** 2 <= r * r) & ~outer & (y >= 1)
    fill(rock, "mossy_cobblestone")
    fill(rock & (fine > 0.6), "moss_block")
for i in range(90):
    px, pz = int(rng.integers(-52, 53)), int(rng.integers(-52, 53))
    if (abs(px) / 36) ** 2 + (abs(pz) / 30) ** 2 < 1 or (pz < -14 and abs(px) < 14):
        continue
    th = int(rng.integers(4, 11))
    log = "spruce_log" if rng.random() < 0.3 else "oak_log"
    fill(box(px, px, 1, th, pz, pz), log, axis="y")
    r = 2.2 + rng.random() * 1.6
    leaf = ((XX - px) ** 2 + (YY - th) ** 2 * 1.6 + (ZZ - pz) ** 2 <= r * r + hash01(XX, YY, ZZ, 3, 20) * 3 - 1.5)
    fill(leaf & ~((XX == px) & (ZZ == pz) & (YY <= th)), "oak_leaves", persistent="true", distance="7", waterlogged="false")
tuft = (y == 1) & (v.idx == VOID) & ~outer & (hash01(XX, 0, ZZ, 3, 21) > 0.82)
fill(tuft, "short_grass")
fill(tuft & (hash01(XX, 0, ZZ, 3, 22) > 0.7), "fern")

# ------------------------------------------------------------------ sealed interior, ground floor
# lounge: x -18..18, z -13..-1, floor y=2, ceiling y=12.  machine hall behind the bulkhead: z 1..13, up to y=30
lounge = box(-18, 18, 3, 11, -13, -1)
fill(box(-19, 19, 0, 13, -14, 0), "dark_oak_planks")
fill(lounge, "air")
fill(box(-18, 18, 2, 2, -13, -1), "spruce_planks")
rug = box(-11, 11, 2, 2, -11, -3)
fill(rug, "brown_concrete_powder")
fill(rug & ((ax == 11) | (z == -11) | (z == -3)), "orange_terracotta")
fill(rug & ((ax == 9) | (z == -9) | (z == -5)) & (ax <= 9) & (z >= -9) & (z <= -5), "brown_terracotta")
# panelled walls: vertical ribs, a dado rail and a lit cove under the ceiling
walls = lounge & ((ax == 18) | (z == -13) | (z == -1))
pos = np.where(ax == 18, z, x)
fill(walls, "stripped_dark_oak_log", axis="y")
fill(walls & (pos % 4 == 0), "stripped_spruce_log", axis="y")
fill(walls & (y == 5), "dark_oak_planks")
fill(walls & (y == 10), "ochre_froglight", axis="y")
fill(box(-18, 18, 12, 12, -13, -1), "dark_oak_planks")
fill(box(-18, 18, 12, 12, -13, -1) & (x % 6 == 0), "stripped_dark_oak_log", axis="z")
fill(box(-18, 18, 12, 12, -13, -1) & (x % 6 == 3) & (z >= -10) & (z <= -4), "ochre_froglight", axis="y")
fill(box(-17, 17, 11, 11, -12, -2) & ((ax == 17) | (z == -12) | (z == -2)), "dark_oak_slab", type="top", waterlogged="false")
# columns
for px in (-12, 12):
    for pz in (-10, -4):
        fill(box(px, px, 3, 11, pz, pz), "stripped_dark_oak_log", axis="y")
        for py in (3, 9):
            block(px, py, pz, "waxed_exposed_cut_copper")
# seating bays either side of the rug
for side in (-1, 1):
    for pz in (-9, -8, -7, -6, -5):
        block(side * 8, 3, pz, "dark_oak_stairs", facing="east" if side > 0 else "west", half="bottom", shape="straight", waterlogged="false")
    for pz in (-10, -4):
        for px in (6, 7):
            block(side * px, 3, pz, "dark_oak_stairs", facing="north" if pz == -10 else "south", half="bottom", shape="straight", waterlogged="false")
    for pz in (-8, -7, -6):
        block(side * 6, 3, pz, "dark_oak_slab", type="bottom", waterlogged="false")
    block(side * 8, 3, -10, "barrel", facing="up", open="false")
    block(side * 8, 4, -10, "lantern", hanging="false", waterlogged="false")
# walls of old terminals at both ends
for side in (-1, 1):
    bank = box(min(side * 17, side * 17), max(side * 17, side * 17), 3, 7, -12, -2)
    fill(bank, "polished_blackstone")
    fill(bank & ((y == 4) | (y == 6)) & ((z % 3) != 0), "green_stained_glass")
    fill(box(side * 18, side * 18, 3, 7, -12, -2), "black_concrete")
    fill(box(side * 16, side * 16, 3, 3, -12, -2) & (z % 3 == 1), "polished_blackstone_slab", type="top", waterlogged="false")
    fill(box(side * 15, side * 15, 3, 3, -12, -2) & (z % 6 == 1), "spruce_stairs", facing="east" if side > 0 else "west", half="bottom", shape="straight", waterlogged="false")
# the bulkhead: thick, with a long window into the machine hall
fill(box(-19, 19, 3, 31, 0, 0), "polished_deepslate")
fill(box(-18, 18, 3, 11, -1, -1) & (ax % 4 == 2), "stripped_spruce_log", axis="y")
window = box(-13, 13, 5, 8, -1, 0)
fill(box(-14, 14, 4, 9, -1, -1), "waxed_exposed_cut_copper")
fill(window, "air")
fill(window & (z == 0), "glass")
fill(window & (x % 7 == 0), "waxed_exposed_cut_copper")

# machine hall
hallz = box(-18, 18, 3, 30, 1, 13)
fill(box(-19, 19, 0, 31, 1, 14), "deepslate_bricks")
fill(hallz, "air")
fill(box(-18, 18, 2, 2, 1, 13), "deepslate_tiles")
fill(box(-18, 18, 2, 2, 1, 13) & ((x % 6 == 0) | (z == 7)), "polished_deepslate")
# coolant channels
pool = box(7, 15, 1, 2, 3, 12) | box(-15, -7, 1, 2, 3, 12)
fill(pool, "water", level=0)
fill(pool & (y == 0), "deepslate_tiles")
fill(box(-15, 15, 0, 0, 3, 12) & (ax >= 7) & (x % 4 == 1) & (z % 4 == 1), "sea_lantern")
for px in (-16, -6, 6, 16):
    fill(box(px, px, 3, 3, 3, 12), "iron_bars", north="true", south="true", east="false", west="false", waterlogged="false")
# the energy conduit that feeds the beam
core = np.hypot(x, z - 8)
fill((core <= 2.6) & (y >= 3) & (y <= 30), "light_blue_stained_glass")
fill((core <= 1.2) & (y >= 3) & (y <= 30), "sea_lantern")
for level in (3, 4, 11, 19, 27, 30):
    fill((core <= 3.7) & (core > 2.4) & (y == level), "waxed_weathered_cut_copper")
for dx in (-3, 3):
    fill(box(dx, dx, 3, 30, 8, 8), "polished_blackstone")
# pipes along the back wall and overhead
for px in (-17, -13, -9, 9, 13, 17):
    fill(box(px, px, 3, 30, 13, 13), "waxed_exposed_copper")
    fill(box(px, px, 3, 30, 13, 13) & (y % 7 == 0), "polished_blackstone")
for py, pz in ((22, 3), (24, 11)):
    fill(box(-18, 18, py, py, pz, pz), "waxed_weathered_copper")
    fill(box(-18, 18, py, py, pz, pz) & (x % 5 == 0), "polished_blackstone")
# catwalks
for py in (12, 21):
    walk = box(-18, 18, py, py, 11, 12) | box(-18, -16, py, py, 1, 12) | box(16, 18, py, py, 1, 12)
    fill(walk, "waxed_exposed_copper_grate", waterlogged="false")
    fill(box(-15, 15, py + 1, py + 1, 11, 11), "iron_bars", north="false", south="false", east="true", west="true", waterlogged="false")
    for px in (-16, 16):
        fill(box(px, px, py + 1, py + 1, 1, 10), "iron_bars", north="true", south="true", east="false", west="false", waterlogged="false")
    for px in (-17, 17):
        for pz in (2, 7, 12):
            block(px, py - 1, pz, "lantern", hanging="true", waterlogged="false")
for px in (-11, -5, 5, 11):
    fill(box(px, px, 25, 30, 6, 6), "iron_chain", axis="y", waterlogged="false")
    block(px, 24, 6, "lantern", hanging="true", waterlogged="false")
# door from the lounge into the machine hall
fill(box(-17, -16, 3, 5, -1, 0), "air")
fill(box(16, 17, 3, 5, -1, 0), "air")

# airlock: a ribbed tunnel from the front face into the lounge
tube = box(-4, 4, 1, 10, -26, -14)
fill(tube & ((ax >= 3) | (y >= 8)), "polished_deepslate")
fill(tube & (ax == 4) & (z % 3 == 0), "polished_blackstone")
fill(box(-2, 2, 3, 7, -26, -13), "air")
fill(box(-3, 3, 1, 2, -26, -14), "deepslate_tiles")
for pz in (-22, -16):
    block(-3, 5, pz, "ochre_froglight", axis="y")
    block(3, 5, pz, "ochre_froglight", axis="y")
for pz in (-24, -14):                                             # two hatches, the inner one sealed
    fill(box(-2, 2, 3, 7, pz, pz), "polished_blackstone")
    fill(box(-1, 0, 3, 4, pz, pz), "air")
    for px, hinge in ((-1, "left"), (0, "right")):
        for py, half in ((3, "lower"), (4, "upper")):
            block(px, py, pz, "iron_door", facing="south", half=half, hinge=hinge, open="false", powered="false")
    for bz in (pz - 1, pz + 1):
        block(1, 4, bz, "polished_blackstone_button", face="wall", facing="north" if bz < pz else "south", powered="false")
for i, pz in enumerate((-29, -28, -27)):
    fill(box(-3, 3, i + 1, i + 1, pz, pz), "cobbled_deepslate_stairs", facing="south", half="bottom", shape="straight", waterlogged="false")
    fill(box(-3, 3, 0, i, pz, pz), "cobbled_deepslate")
fill(box(-3, 3, 3, 12, -34, -27) & ~((y <= 3) & (z >= -27)), "air")

# loot and spawners
for px, pz, table in ((-14, -12, "stronghold_library"), (14, -12, "stronghold_corridor"), (0, 13, "stronghold_crossing")):
    block(px, 3, pz, "chest", facing="south" if pz < 0 else "north", type="single", waterlogged="false")
    data(px, 3, pz, Compound({"id": String("minecraft:chest"), "LootTable": String("minecraft:chests/" + table)}))


def spawner(px, py, pz, mob):
    block(px, py, pz, "trial_spawner", ominous="false", trial_spawner_state="waiting_for_players")
    cfg = Compound({"spawn_potentials": List[Compound]([Compound({"weight": Int(1), "data": Compound({"entity": Compound({"id": String("minecraft:" + mob)})})})])})
    data(px, py, pz, Compound({"id": String("minecraft:trial_spawner"), "normal_config": cfg, "ominous_config": cfg, "required_player_range": Int(12)}))


spawner(0, 3, 3, "blaze")
spawner(-11, 2, 7, "guardian")
spawner(11, 2, 7, "guardian")

# ------------------------------------------------------------------ the warp deck and the four arms
top = shape(3.0) | (arms & (y == DECK))
fill((y > DECK) & (y <= DECK + 9) & (shape(4.0) | (np.minimum(ax, az) <= 9) & (np.maximum(ax, az) <= 47)), "air")
fill(shape(3.0) & (y >= DECK - 3) & (y <= DECK), "polished_deepslate")
fill(top & (y == DECK), "deepslate_tiles")
fill((y == DECK) & shape(3.0) & ~shape(1.0), "end_stone")
for along, across in ((x, az), (-x, az), (z, ax), (-z, ax)):
    wide = np.interp(along, [0, 20, 36, 46], [7.5, 6.5, 4.5, 2])
    on = (along > 14) & (along <= 46)
    fill(on & (y == DECK) & (across <= 2), "polished_deepslate")
    fill(on & (y == DECK) & (across == np.floor(wide)), "end_stone")
    fill(on & (y == DECK + 1) & (across == np.floor(wide)) & (along % 3 == 0), "polished_blackstone_wall")
    # rusted stays from under the arm back to the shaft
    fill((across <= 0.5) & (along > 14) & (along <= 38) & (np.abs(y - (DECK - 46 + (along - 14) * 1.4)) < 1.0), "brown_terracotta")
    fill((along >= 45) & (along <= 47) & (across <= 2) & (y >= DECK - 5) & (y <= DECK + 2), "blackstone")
ch = np.maximum(ax, az)
fill((y == DECK) & (ch <= 7), "polished_blackstone")
fill((y == DECK) & (ch == 5), "end_stone")
fill((y == DECK - 2) & (ch <= 1), "iron_block")
block(0, DECK - 1, 0, "beacon")
block(0, DECK, 0, "cyan_stained_glass")
for px, pz, facing in [(i, -2, "south") for i in (-1, 0, 1)] + [(i, 2, "north") for i in (-1, 0, 1)] \
        + [(-2, i, "east") for i in (-1, 0, 1)] + [(2, i, "west") for i in (-1, 0, 1)]:
    block(px, DECK + 1, pz, "end_portal_frame", facing=facing, eye="false")
fill((ax == 0) & (az == 0) & (y > DECK), "air")

# ------------------------------------------------------------------ crown: volume above, below and around the deck
def hull(mask, a="deepslate_tiles"):
    fill(mask, a)


# stepped hood flaring out of the shaft under the deck, ribbed
for i, (lo, hi, grow) in enumerate(((DECK - 22, DECK - 17, 2.0), (DECK - 16, DECK - 10, 4.0), (DECK - 9, DECK - 4, 6.0), (DECK - 3, DECK - 1, 7.0))):
    ring = shape(grow) & ~shape(grow - 4.0) & (y >= lo) & (y <= hi)
    hull(ring)
    fill(shape(grow + 1.0) & ~shape(grow) & (y >= lo) & (y <= hi) & ((u % 6 == 0) | (y == hi)), "polished_deepslate")
fill((y == DECK) & shape(7.0) & ~shape(3.0), "deepslate_tiles")
fill((y == DECK + 1) & shape(7.0) & ~shape(6.0) & (np.minimum(ax, az) > 9), "polished_blackstone_wall")
for along, across in ((x, az), (-x, az), (z, ax), (-z, ax)):
    wide = np.floor(np.interp(along, [0, 20, 36, 46], [7.5, 6.5, 4.5, 2]))
    depth = np.floor(np.interp(along, [8, 20, 46], [42, 24, 7]))
    # keel: a narrow deep web under each arm, pierced by truss openings
    keel = (along > 10) & (along <= 45) & (across <= 2) & (y < DECK) & (y >= DECK - depth)
    hole = (((along + y) % 9 < 5) & ((along - y) % 9 < 5)) & (y > DECK - depth + 2) & (y < DECK - 3)
    hull(keel & ~hole)
    fill(keel & hole & (across <= 0), "iron_chain", axis="y", waterlogged="false")
    fill((along > 10) & (along <= 45) & (across <= 3) & (np.abs(y - (DECK - depth)) <= 1), "polished_deepslate")
    fill((along > 12) & (along <= 44) & (across == wide + 1) & (y >= DECK - 3) & (y <= DECK - 1), "polished_blackstone")
    # joints: fat collars with a portal frame over the walkway
    for at_ in (21, 33):
        w_ = np.floor(np.interp(at_, [0, 20, 36, 46], [7.5, 6.5, 4.5, 2]))
        dp = np.floor(np.interp(at_, [8, 20, 46], [42, 24, 7]))
        band = (np.abs(along - at_) <= 1)
        fill(band & (across <= w_ + 2) & (y < DECK) & (y >= DECK - 8), "polished_deepslate")
        fill(band & (across <= 4) & (y < DECK - 8) & (y >= DECK - dp - 2), "polished_deepslate")
        fill(band & (across >= w_ + 1) & (across <= w_ + 2) & (y >= DECK) & (y <= DECK + 7), "deepslate_tiles")
        fill(band & (across <= w_ + 2) & (y >= DECK + 7) & (y <= DECK + 8), "deepslate_tiles")
        fill((along == at_) & (across == 0) & (y == DECK + 6), "soul_lantern", hanging="true", waterlogged="false")
    # claw at the tip: rises and hangs, hooking back toward the beam
    up = y - DECK
    bend = 46.5 - np.maximum(up, 0) ** 2 / 45.0
    claw = (np.abs(along - bend) <= np.interp(up, [-14, 0, 20], [1.0, 3.0, 0.7])) & (across <= np.interp(up, [-14, 0, 20], [0.6, 3.0, 0.6])) & (up >= -14) & (up <= 20)
    hull(claw, "polished_blackstone_bricks")
    fill((np.abs(along - bend) <= 0.6) & (across == 0) & (up == 21), "lightning_rod", facing="up", waterlogged="false", powered="false")
# four horns on the diagonals curving in over the deck, joined by a ring round the beam
up = y - DECK
for sx in (1, -1):
    for sz in (1, -1):
        rad = np.interp(up, [0, 6, 16, 26, 34], [14.5, 17, 15.5, 11, 7])
        thick = np.interp(up, [0, 20, 34], [2.4, 1.8, 0.8])
        horn = (up >= 0) & (up <= 34) & (np.abs(sx * x - rad * 0.707) <= thick) & (np.abs(sz * z - rad * 0.707) <= thick)
        hull(horn)
        fill(horn & (up % 7 == 0), "polished_deepslate")
rr = np.hypot(x, z)
halo = (rr >= 9.5) & (rr <= 12.5) & (up >= 24) & (up <= 26)
hull(halo, "polished_deepslate")
fill(halo & (up == 25) & (rr > 11.5) & ((x + z) % 4 == 0), "sea_lantern")
fill((np.abs(rr - 11) <= 0.6) & (up == 23) & ((x + 2 * z) % 9 == 0), "soul_lantern", hanging="true", waterlogged="false")
# stepped plinth under the portal ring's edge, with low pylons at the corners
for px in (-6, 6):
    for pz in (-6, 6):
        fill(box(px - 1, px + 1, DECK + 1, DECK + 2, pz - 1, pz + 1), "polished_blackstone")
        fill(box(px, px, DECK + 3, DECK + 6, pz, pz), "polished_blackstone_wall")
        block(px, DECK + 7, pz, "soul_lantern", hanging="false", waterlogged="false")
fill((ax == 0) & (az == 0) & (y > DECK), "air")

# ------------------------------------------------------------------ gradients: every exterior hull block is re-picked
# Ramps run dark to light by the measured brightness of each texture, so neighbouring steps blend.
HULL = ["blackstone", "polished_blackstone_bricks", "polished_blackstone", "deepslate_tiles", "deepslate_bricks",
        "polished_deepslate", "cobbled_deepslate", "deepslate", "polished_tuff", "tuff"]          # 38 .. 108
DAMP = ["deepslate_tiles", "deepslate", "cobbled_deepslate", "tuff", "mossy_cobblestone", "moss_block"]
RUST = ["black_terracotta", "gray_terracotta", "brown_terracotta", "coarse_dirt", "granite", "exposed_copper"]  # 26 .. 134


def ids(names):
    return [i for i, p in enumerate(v.palette) if p[0].split(":")[1] in names]


def is_any(names):
    return np.isin(v.idx, ids(names))


inside = (ax <= 19) & (az <= 14) & (y <= 31)
grey = is_any(HULL) & ~inside
rusty = is_any(["brown_terracotta", "packed_mud"]) & ~inside
air = (v.idx == VOID) | is_any(["air"])
buried = ~air
for axis in range(3):
    for step in (1, -1):
        buried &= ~np.roll(air, step, axis)
soft = noise((XX + ZZ).astype(int), YY, 17, 30) - 0.5
soft2 = noise((XX - ZZ).astype(int), YY, 6, 31) - 0.5
dither = hash01(XX, YY, ZZ, 3, 32) - 0.5
# how far inside the old wall a block sits: recesses darker, proud work paler
depth = np.maximum(1 - (ax / A) ** 2.6 - (az / B) ** 2.6, -1)
level = np.interp(y, [0, 30, 60, 120, 170, 216, 250], [5.8, 4.4, 4.5, 5.6, 6.8, 8.0, 8.8])
level = level + soft * 3.5 + soft2 * 2.0 + dither * 1.3 - np.clip(depth * 14, -1.0, 3.0)
step = np.clip(np.round(level), 0, len(HULL) - 1).astype(int)
paint = grey & ~buried
for i, name in enumerate(HULL):
    fill(paint & (step == i), name)
damp = paint & (y < 34 + soft * 30 + soft2 * 16 + dither * 8)
wet = np.clip(np.round((1 - y / 40.0) * 4 + soft2 * 5 + dither * 1.5 + 1), 0, len(DAMP) - 1).astype(int)
for i, name in enumerate(DAMP):
    fill(damp & (wet == i), name)
below = np.min([np.where(YY <= lv, lv - YY, 99) for lv in LEDGES[1:] + (DECK,)], axis=0)    # distance under a ledge
heat = np.clip(np.round(5.2 - below / 6.0 + soft2 * 2.5 + dither * 1.4), 0, len(RUST) - 1).astype(int)
for i, name in enumerate(RUST):
    fill(rusty & ~buried & (heat == i), name)

exec((HERE / "floors.py").read_text())

pack = Path(sys.argv[1])
(pack / "data/elysium/structure").mkdir(parents=True, exist_ok=True)
(pack / "pack.mcmeta").write_text(json.dumps({"pack": {"description": "Elysium warp station test", "min_format": [88, 0], "max_format": [200, 0]}}))
v.save_nbt(pack / "data/elysium/structure/warp_station.nbt")
print(v.shape, len(v.block_nbt), int((v.idx != VOID).sum()))
(pack / "route.json").write_text(json.dumps([[int(a) for a in p] for p in ROUTE]))
