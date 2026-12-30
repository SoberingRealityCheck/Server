"""Tropical Gulf Mexico and the Yucatán (ecoregions 514, 519, 551, 494, 489, 613). Imported by build_trees.py.

Heights give the forest its layers: ceiba above everything (to 33), mahogany just under it, ramón, sapodilla and strangler
fig in the canopy (18-24), palms and small trees below (4-14), xate on the floor.
"""
import math

from build_trees import Tree, trunk, limb

STEPS = [(1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0), (-1, -1), (0, -1), (1, -1)]


def wood(t, p):
    t.log(p); t.mark_bark(p)


def column(t, h, rad):
    """A round trunk of radius `rad` (1: plus shape, 1.5: 3x3, 2.3: heavy), h blocks tall."""
    R = int(math.ceil(rad))
    for x in range(-R, R + 1):                 # one run per column, so bent shape variants stay joined
        for z in range(-R, R + 1):
            if x * x + z * z <= rad * rad: t.path((x, 0, z), (x, h - 1, z), "log")


def buttresses(t, n, reach, height, core=1):
    """Thin plank roots: fins that run out from the trunk, high against it and low at the tip."""
    a0 = t.rng.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + t.rng.uniform(-.25, .25); L = reach * t.rng.uniform(.75, 1.1); H = height * t.rng.uniform(.75, 1.1)
        for s in range(core, int(round(L)) + 1):
            top = int(round(H * (1 - (s - core) / max(1.0, L - core + 1)) ** 1.7))
            for y in range(top + 1): t.path((math.cos(a) * s, y, math.sin(a) * s), (math.cos(a) * (s - 1), y, math.sin(a) * (s - 1)), "log")


def frond(t, top, dx, dz, out, up, droop):
    """One palm frond as face-joined leaves from the crown: out `out` blocks, rising `up`, the tip hanging `droop`."""
    x, y, z = top
    def put(p):
        if p not in t.vox and p[1] > 0: t.vox[p] = "leaf"
    put((x, y, z))
    for k in range(1, out + 1):
        if dx: x += dx; put((x, y, z))
        if dz: z += dz; put((x, y, z))
        if k <= up: y += 1; put((x, y, z))
    for _ in range(droop): y -= 1; put((x, y, z))


# ---- the forest giants ---------------------------------------------------------------------------------------------
def ceiba(form, seed):
    """Ceiba pentandra. A colossal pale bole on wall-like buttresses, clean far above the other crowns, then level limbs
    that carry a wide, flat, layered umbrella. The young tree has tiers of level branches."""
    t = Tree("minecraft:stripped_jungle_log", "elysium_flora:thin_jungle_log", "minecraft:jungle_leaves", seed); r = t.rng
    if form == "young":
        H = 17 + int(r.integers(-1, 2)); column(t, H - 2, 0); buttresses(t, 3, 2.2, 3)
        for j, y in enumerate((H - 9, H - 5, H - 2)):
            a0 = r.uniform(0, 6.28); L = (4.6, 4.0, 2.8)[j]
            for i in range(3 if j < 2 else 4):
                a = a0 + i * 2 * math.pi / (3 if j < 2 else 4); e = (math.cos(a) * L, y + 1, math.sin(a) * L)
                t.path((0, y, 0), e, "thin"); t.leaves(e, 2.3, squash=1.9, hole=.12)
        t.leaves((0, H - 1, 0), 2.0, squash=1.5)
        return t.finish()
    old = form == "old"
    H, fork, R = (33, 24, 12.0) if old else (30, 22, 9.5)
    column(t, fork - 6, 2.3 if old else 1.5); column(t, fork + 1, 1.5 if old else 1)
    buttresses(t, 6 if old else 5, 7.5 if old else 5.5, 11 if old else 8, core=2 if old else 1)
    n = 9 if old else 7; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.2, .2); L = R * r.uniform(.85, 1.05); y = fork - 1 + i % 3
        mid = (math.cos(a) * L * .45, y + 3 + i % 2, math.sin(a) * L * .45); tip = (math.cos(a) * L, H - 4 + r.uniform(-1, .6), math.sin(a) * L)
        t.path((0, y, 0), mid, "log"); t.path(mid, tip, "thin")
        t.leaves(tip, 3.4 if old else 3.0, squash=2.3, hole=.1); t.leaves((mid[0] * 1.5, H - 3, mid[2] * 1.5), 2.8, squash=2.2, hole=.1)
        for s in (-1, 1):
            b = a + s * r.uniform(.35, .55); e = (math.cos(b) * L * .82, H - 4 + r.uniform(-.8, 1), math.sin(b) * L * .82)
            t.path(mid, e, "thin"); t.leaves(e, 2.6, squash=2.2, hole=.12)
    t.path((0, fork, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), 4.0, squash=2.0, hole=.08)
    return t.finish()


def mahogany(form, seed):
    """Swietenia macrophylla. A tall, straight, red-brown bole with short plank buttresses; steep limbs open high up into a
    rounded, somewhat ragged dome that stands over the canopy."""
    t = Tree("biomesoplenty:mahogany_log", "elysium_flora:thin_mahogany_log", "biomesoplenty:mahogany_leaves", seed); r = t.rng
    H, base, R = {"young": (15, 8, 3.4), "mature": (27, 17, 6.5), "old": (31, 19, 8.4)}[form]; H += int(r.integers(-1, 2))
    column(t, base + 1, {"young": 0, "mature": 1, "old": 1.5}[form])
    if form != "young": buttresses(t, 4, 3.0 if form == "mature" else 4.2, 4 if form == "mature" else 6)
    n = {"young": 4, "mature": 7, "old": 9}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base - 1 + f * 3; a = a0 + i * 2.4; L = R * (1 - .35 * f) * r.uniform(.8, 1.1)
        pts = limb(t, y, a, L, (H - 3 - y) * (.55 + .45 * f), thin_from=.35)
        big = 2.0 if form == "young" else r.uniform(2.5, 3.2)
        t.leaves(pts[3], big, squash=1.5, hole=.13); t.leaves(pts[2], big * .75, squash=1.6, hole=.16)
    t.path((0, base, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), R * .45, squash=1.3, hole=.1)
    return t.finish()


def ramon(form, seed):
    """Brosimum alicastrum, the Maya breadnut. Straight grey trunk with low buttresses under a deep, dense, oval crown of
    small dark leaves: the bulk of the Petén canopy."""
    t = Tree("minecraft:stripped_spruce_log", "elysium_flora:thin_spruce_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, base, R = {"young": (11, 4, 3.0), "mature": (21, 9, 5.2), "old": (24, 10, 6.8)}[form]; H += int(r.integers(-1, 2))
    column(t, H - 5, {"young": 0, "mature": 1, "old": 1.5}[form])
    if form != "young": buttresses(t, 4, 2.6, 3 if form == "mature" else 4)
    n = {"young": 6, "mature": 13, "old": 16}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 6 - base); L = R * math.sin(math.pi * (.25 + .62 * f)) ** .6 * r.uniform(.75, 1.05)
        pts = limb(t, y, a0 + i * 2.4, L, 1 + L * .45, thin_from=0)
        t.leaves(pts[3], r.uniform(2.3, 2.9) if form != "young" else 1.9, hole=.07)
    t.path((0, H - 6, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 3, 0), R * .55, squash=1.2, hole=.06)
    return t.finish()


def sapodilla(form, seed):
    """Manilkara zapota, the chicle tree. A stout dark trunk (scarred by tappers), level branches in tiers and a very dense,
    dark, rounded crown."""
    t = Tree("minecraft:dark_oak_log", "elysium_flora:thin_dark_oak_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, base, R = {"young": (9, 3, 2.8), "mature": (18, 8, 5.0), "old": (21, 8, 6.4)}[form]; H += int(r.integers(-1, 2))
    column(t, H - 4, {"young": 0, "mature": 1, "old": 1.5}[form])
    y, j, a0 = base, 0, r.uniform(0, 6.28)
    while y < H - 2:
        f = (y - base) / (H - base); L = R * (1 - .5 * f ** 1.6) * r.uniform(.85, 1.1)
        for i in range(4):
            a = a0 + i * math.pi / 2 + j * .8; e = (math.cos(a) * L, y + 1, math.sin(a) * L)
            t.path((0, y, 0), e, "thin"); t.leaves(e, 1.9 if form == "young" else 2.5, squash=1.8, hole=.05)
        y += 2 if form == "young" else 3; j += 1
    t.leaves((0, H - 2, 0), R * .5, squash=1.2, hole=.05)
    return t.finish()


def strangler_fig(form, seed):
    """Ficus aurea and kin. No single trunk: a basket of fused roots that once wrapped a host, more roots hanging from the
    limbs, and a very broad, low crown."""
    t = Tree("minecraft:stripped_oak_log", "elysium_flora:thin_oak_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, fork, R, n = {"young": (11, 6, 3.6, 4), "mature": (19, 10, 8.0, 7), "old": (23, 12, 10.5, 9)}[form]; a0 = r.uniform(0, 6.28)
    wood(t, (0, 0, 0))
    base = 1.6 if form == "young" else 3.0
    for i in range(n):                                               # the lattice: each root twists part way round the core
        a = a0 + i * 2 * math.pi / n; b = a + r.uniform(.8, 1.6) * (1 if i % 2 else -1)
        foot = (math.cos(a) * base, 0, math.sin(a) * base); waist = (math.cos((a + b) / 2) * 1.6, fork * .5, math.sin((a + b) / 2) * 1.6)
        t.path((0, 0, 0), foot, "log"); t.path(foot, waist, "thin" if i % 3 else "log")
        t.path(waist, (math.cos(b), fork, math.sin(b)), "thin" if i % 3 else "log"); t.path((math.cos(b), fork, math.sin(b)), (0, fork, 0), "log")
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.7, 1.05)
        pts = limb(t, fork, a, L, (H - fork - 2) * r.uniform(.45, 1.0), thin_from=.6)
        big = 2.2 if form == "young" else 3.1; t.leaves(pts[3], big, squash=1.6, hole=.08); t.leaves(pts[2], big, squash=1.6, hole=.08)
        if form != "young" and i % 2 == 0:                           # an aerial root reaching the ground
            x, y, z = (int(round(v)) for v in pts[2]); t.path((x, y, z), (x, 0, z), "thin")
    t.path((0, fork, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), R * .4, squash=1.4, hole=.08)
    return t.finish()


def tzalam(form, seed):
    """Lysiloma latisiliquum. A short, often leaning trunk that forks into slender limbs under a wide, thin, feathery
    crown that lets light to the floor."""
    t = Tree("minecraft:acacia_log", "elysium_flora:thin_acacia_log", "minecraft:acacia_leaves", seed); r = t.rng
    H, fork, R = {"young": (8, 3, 3.0), "mature": (14, 5, 6.2), "old": (17, 6, 8.0)}[form]; H += int(r.integers(-1, 2))
    column(t, fork, 1 if form == "old" else 0)
    n = {"young": 3, "mature": 5, "old": 6}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.35, .35); L = R * r.uniform(.6, 1.0)
        pts = limb(t, fork - 1, a, L, H - fork - 1 - r.uniform(0, 2), thin_from=.35)
        t.leaves(pts[3], R * .45 + .6, squash=2.6, hole=.24)
        e = (pts[2][0] + math.cos(a + 1) * R * .35, pts[2][1] + 2, pts[2][2] + math.sin(a + 1) * R * .35)
        t.path(pts[2], e, "thin"); t.leaves(e, R * .35 + .5, squash=2.4, hole=.26)
    return t.finish()


def gumbo_limbo(form, seed):
    """Bursera simaruba, chaká. Smooth copper-red bark, thick crooked limbs that elbow upward and a light, open crown."""
    t = Tree("minecraft:stripped_acacia_log", "elysium_flora:thin_acacia_log", "minecraft:oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (8, 3, 2.6), "mature": (13, 4, 4.8), "old": (16, 4, 6.0)}[form]; H += int(r.integers(-1, 2))
    column(t, fork + 1, 1 if form == "old" else 0)
    n = {"young": 3, "mature": 5, "old": 6}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.7, 1.05); b = a + r.uniform(-1.1, 1.1); top = H - 2 - r.uniform(0, 3)
        elbow = (math.cos(a) * L * .65, (fork + top) / 2 - 1, math.sin(a) * L * .65); tip = (math.cos(b) * L, top, math.sin(b) * L)
        t.path((0, fork, 0), elbow, "log" if form != "young" else "thin"); t.path(elbow, tip, "thin")
        t.leaves(tip, r.uniform(1.9, 2.5), squash=1.5, hole=.22)
    t.path((0, fork, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.2, squash=1.4, hole=.2)
    return t.finish()


def logwood(form, seed):
    """Haematoxylum campechianum, palo de tinte. A small, gnarled tree of the flooded lowlands: fluted crooked stems from
    the base and a dense, bushy, irregular head."""
    t = Tree("minecraft:dark_oak_log", "elysium_flora:thin_dark_oak_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, R, n = {"young": (5, 1.8, 2), "mature": (9, 3.2, 3), "old": (11, 4.0, 4)}[form]; H += int(r.integers(0, 2)); a0 = r.uniform(0, 6.28)
    wood(t, (0, 0, 0)); wood(t, (0, 1, 0))
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; L = R * r.uniform(.45, .8); b = a + r.uniform(-1, 1)
        mid = (math.cos(a) * L, H * .45, math.sin(a) * L); tip = (math.cos(b) * L * .9, H - 2 - r.uniform(0, 1.5), math.sin(b) * L * .9)
        t.path((0, 1, 0), mid, "thin"); t.path(mid, tip, "thin")
        t.leaves(tip, R * .62 + .5, squash=1.3, hole=.18); t.leaves(mid, 1.3, hole=.3)
    return t.finish()


def black_mangrove(form, seed):
    """Avicennia germinans. A dark short trunk and rounded grey-green crown, ringed by the pencil roots that stick up out
    of the mud."""
    t = Tree("minecraft:mangrove_log", "elysium_flora:thin_mangrove_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, fork, R, pegs = {"young": (6, 2, 2.4, 3), "mature": (10, 3, 4.4, 5), "old": (13, 4, 5.6, 7)}[form]; H += int(r.integers(-1, 2))
    column(t, fork + 1, 1 if form == "old" else 0)
    n = {"young": 3, "mature": 5, "old": 7}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.55, .85)
        pts = limb(t, fork, a, L, H - fork - 2 - r.uniform(0, 2), thin_from=0)
        t.leaves(pts[3], R * .48 + .4, squash=1.5, hole=.14)
    t.path((0, fork, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), R * .55, squash=1.4, hole=.1)
    for i in range(pegs):                                            # a cable root along the mud with upright pegs
        a = a0 + i * 2 * math.pi / pegs + .4; L = R * r.uniform(.7, 1.1)
        t.path((0, 0, 0), (math.cos(a) * L, 0, math.sin(a) * L), "thin")
        for s in (.6, 1.0):
            x, z = int(round(math.cos(a) * L * s)), int(round(math.sin(a) * L * s))
            if (x, 1, z) not in t.vox and abs(x) + abs(z) > 1: t.path((x, 0, z), (x, 1, z), "thin")
    return t.finish()


# ---- palms ---------------------------------------------------------------------------------------------------------
def royal_palm(form, seed):
    """Roystonea regia. A smooth pale column, a little swollen at the middle, a green crownshaft and long arching fronds."""
    t = Tree("biomesoplenty:palm_log", "elysium_flora:thin_palm_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    H = {"young": 9, "mature": 19, "old": 24}[form] + int(r.integers(-1, 2))
    column(t, H, 0)
    if form != "young":
        for y in range(int(H * .3), int(H * .6)):
            wood(t, (1, y, 0))
        column(t, 2, 1)
    for y in range(H, H + 3): t.log((0, y, 0))                       # crownshaft: green wrapped round the top
    for d in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        for y in range(H, H + 2): t.vox[(d[0], y, d[1])] = "leaf"
    top = H + 2; L = 3 if form == "young" else 4
    for i, (dx, dz) in enumerate(STEPS):
        if dx and dz: frond(t, (0, top + 1, 0), dx, dz, L - 2, 1, 2)
        else: frond(t, (dx, top, dz), dx, dz, L, 1, 2)
    for y in (top + 1, top + 2): t.vox[(0, y, 0)] = "leaf"
    return t.finish()


def cohune_palm(form, seed):
    """Attalea cohune, corozo. A thick rough trunk, short for its size, under enormous feather fronds that rise nearly
    upright and bend over at the tips: a fountain."""
    t = Tree("biomesoplenty:palm_log", "elysium_flora:thin_palm_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    H = {"young": 2, "mature": 7, "old": 10}[form] + int(r.integers(0, 2))
    column(t, H, 0 if form == "young" else 1); wood(t, (0, H, 0))
    L = 4 if form == "young" else 5
    for i, (dx, dz) in enumerate(STEPS):
        t.path((0, H - 1, 0), (dx, H, dz), "log")
        if dx and dz: frond(t, (dx, H + 1, dz), dx, dz, 2, 2 if form == "young" else 3, 1)
        else:
            t.path((dx, H, dz), (dx * 3, H + 3, dz * 3), "thin")          # the woody midrib keeps the long blade alive
            frond(t, (dx, H + 1, dz), dx, dz, L, 3, 2 + int(r.integers(0, 2)))
            frond(t, (dx, H + 1, dz), dx, dz, 1, 1, 0)
    for y in range(H + 1, H + (3 if form == "young" else 5)): t.vox[(0, y, 0)] = "leaf"
    return t.finish()


def chit_palm(form, seed):
    """Thrinax radiata. A slender understory fan palm with a small round head."""
    t = Tree("biomesoplenty:palm_log", "elysium_flora:thin_palm_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    H = {"young": 2, "mature": 5, "old": 8}[form] + int(r.integers(0, 2))
    t.path((0, 0, 0), (0, H - 1, 0), "thin" if form == "young" else "log")
    for i, (dx, dz) in enumerate(STEPS):
        if dx and dz: frond(t, (0, H, 0), dx, dz, 1, 1, 0)
        else: frond(t, (0, H - 1, 0), dx, dz, 2, 1 if i % 4 == 0 else 0, 1)
    for y in (H, H + 1): t.vox[(0, y, 0)] = "leaf"
    return t.finish()


def tasiste_palm(form, seed):
    """Acoelorraphe wrightii. A tight thicket of thin stems of different heights, each with a small fan head: the tasistal
    of the flooded savannas."""
    t = Tree("biomesoplenty:palm_log", "elysium_flora:thin_palm_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    H, n = {"young": (4, 3), "mature": (7, 6), "old": (9, 8)}[form]; a0 = r.uniform(0, 6.28)
    wood(t, (0, 0, 0))
    for i in range(n):
        a = a0 + i * 2.4; L = .8 + 2.2 * i / n; h = max(2, H - int(r.integers(0, H // 2 + 1)))
        x, z = int(round(math.cos(a) * L)), int(round(math.sin(a) * L))
        t.path((0, 0, 0), (x, 0, z), "thin"); t.path((x, 0, z), (x, h, z), "thin")
        for dx, dz in STEPS[::2]: frond(t, (x, h, z), dx, dz, 1, 0, 1)
        t.leaves((x, h + 1, z), 1.0, squash=1.2, hole=0)
    return t.finish()


def xate_palm(form, seed):
    """Chamaedorea elegans, xate. A knee-to-head-high palm of the forest floor: thin green canes and a few soft fronds."""
    t = Tree("biomesoplenty:palm_log", "elysium_flora:thin_palm_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    H = {"young": 1, "mature": 2, "old": 3}[form]
    t.path((0, 0, 0), (0, H - 1, 0), "thin")
    k = int(r.integers(0, 2))
    for i, (dx, dz) in enumerate(STEPS[k::2]): frond(t, (0, H, 0), dx, dz, 1, 0, 1 if H > 1 and i % 2 else 0)
    t.vox[(0, H + 1, 0)] = "leaf"
    return t.finish()


TREES = [ceiba, mahogany, ramon, sapodilla, strangler_fig, tzalam, gumbo_limbo, logwood, black_mangrove,
         royal_palm, cohune_palm, chit_palm, tasiste_palm, xate_palm]

_PALM = ("tall", "leaning", "crooked")
SHAPES = {"ceiba": ("tall", "broad", "leaning"), "mahogany": ("tall", "broad", "forked"), "ramon": ("tall", "broad", "leaning"),
          "sapodilla": ("tall", "broad", "crooked"), "strangler_fig": ("broad", "tall", "leaning"),
          "tzalam": ("broad", "leaning", "crooked"), "gumbo_limbo": ("broad", "leaning", "crooked"),
          "logwood": ("broad", "crooked", "clump"), "black_mangrove": ("broad", "leaning", "crooked"),
          "cohune_palm": ("broad",), "chit_palm": _PALM}
