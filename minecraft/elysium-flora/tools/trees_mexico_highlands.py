"""Signature trees of the southern Mexican highlands (ecoregions 559, 558, 557, 610, 553).

Imported by build_trees.py; same rules as the species there.
"""
import math

from build_trees import CACTUS, Tree, arm, hanging_moss, limb, limb_moss, noise, trunk

ORANGE, TAN = "biomesoplenty:orange_autumn_leaves", "biomesoplenty:dead_leaves"


def oyamel(form, seed):
    """Abies religiosa, the sacred fir. A dead straight dark pole under a tight narrow spire: many close whorls, each
    swept slightly down and lifted at the tips, the point sharp even in old trees."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:fir_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 1, 2.8), "mature": (28, 8, 4.0), "old": (32, 12, 4.8)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick=7 if form == "old" else 2 if form == "mature" else 0, flare=form == "old")
    y, a0 = base, r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base); L = max(1.2, R * (1 - f) ** .6 * r.uniform(.85, 1.12))
        for i in range(4 if L < 2.5 else 6):
            a = a0 + i * 2 * math.pi / (4 if L < 2.5 else 6); d = 1 if L > 2.4 else 0
            tip = (math.cos(a) * L, y - d, math.sin(a) * L)
            if L >= 2: t.path((0, y, 0), (tip[0] * .65, y, tip[2] * .65), "thin")
            t.leaves((tip[0] * .65, y - d * .5, tip[2] * .65), max(1.0, L * .38), squash=1.8, hole=.05); t.leaves(tip, .9, hole=0)
        t.leaves((0, y, 0), max(1.0, L * .55), squash=2.0, hole=0); t.leaves((0, y + 1, 0), 1.0, squash=1.6, hole=0)
        a0 += .7; y += 2
    for q in range(H - 4, H + 2): t.leaves((0, q, 0), 1.4 if q < H - 2 else 1.0 if q < H else .5, squash=1, hole=0)
    return t.finish()


def monarch_oyamel(form, seed):
    """An oyamel in a wintering monarch colony: whole boughs of the lower and middle crown hung solid with butterflies."""
    t = oyamel(form, seed)
    for p, k in list(t.vox.items()):
        if k == "leaf" and 6 < p[1] < 22 and noise(tuple(v // 3 for v in p), seed + 5) < .4 and noise(p, seed + 6) < .85: t.alt[p] = ORANGE
    return t


def hartweg_pine(form, seed):
    """Pinus hartwegii, the treeline pine. A thick, near-black bole under a short rounded head of stout limbs, each ending
    in a dense tuft. Old ones are squat, lopsided and broken-topped from wind and lightning."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R, n = {"young": (10, 3, 2.8, 7), "mature": (22, 9, 5.2, 11), "old": (23, 7, 6.4, 12)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 3, thick={"young": 0, "mature": 5, "old": 10}[form], flare=form != "young")
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = int(base + f * (H - 5 - base)); a = a0 + i * 2.4
        L = R * (.6 + .4 * math.sin(math.pi * (.2 + .65 * f))) * r.uniform(.75, 1.1)
        if form == "old" and math.cos(a - a0) < -.4: L *= .55
        pts = limb(t, y, a, L, 1.5 + L * .35, thin_from=.35 if form == "old" else 0)
        t.leaves(pts[3], 1.7 if form == "young" else r.uniform(2.1, 2.6), squash=1.25, hole=.1)
    if form == "old":
        t.path((0, H - 4, 0), (1, H + 1, 0), "dead"); t.leaves((0, H - 4, 1), 2.4, squash=1.5)
    else:
        t.path((0, H - 4, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 1.8 if form == "young" else 2.7, squash=1.2)
    return t.finish()


def montezuma_pine(form, seed):
    """Pinus montezumae. A tall red-brown bole and a broad domed crown of up-curved limbs; the very long needles hang from
    each branch end in heavy drooping brushes."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R, n = {"young": (13, 4, 3.0, 7), "mature": (28, 12, 6.0, 12), "old": (32, 13, 8.0, 14)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 6, thick={"young": 0, "mature": 4, "old": 9}[form], flare=form == "old")
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = int(base + f * (H - 7 - base)); L = R * (1 - .45 * f) * r.uniform(.75, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, 2 + L * .35, thin_from=.35 if form == "old" else 0)
        e = pts[3]; t.leaves(e, 1.7 if form == "young" else r.uniform(2.0, 2.4), squash=1.4, hole=.1)
        t.leaves((e[0] * 1.1, e[1] - 2, e[2] * 1.1), 1.2, squash=.65, hole=.25)      # the hanging brush
    t.path((0, H - 7, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 3, 0), 1.8 if form == "young" else 3.0, squash=1.2)
    return t.finish()


def weeping_pine(form, seed):
    """Pinus patula. A slim bole and level branches in open tiers, every one dripping long soft needles straight down."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "minecraft:birch_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 3, 3.0), "mature": (26, 10, 5.0), "old": (30, 13, 6.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick=5 if form == "old" else 0)
    y, a0 = base, r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base)
        for i in range(4):
            a = a0 + i * math.pi / 2 + r.uniform(-.3, .3); L = R * (1 - .55 * f) * r.uniform(.75, 1.15)
            e = (math.cos(a) * L, y + 1, math.sin(a) * L); t.path((0, y, 0), e, "thin")
            t.leaves(e, 1.6, squash=1.5, hole=.08)
            for d in range(1, 4 if form != "young" else 3):                       # the curtain
                t.leaves((e[0], e[1] - d, e[2]), 1.0, squash=1, hole=.3)
        a0 += .8; y += 4
    for q in range(H - 3, H + 1): t.leaves((0, q, 0), 1.8 if q < H - 1 else 1.0, squash=1.3, hole=.05)
    return t.finish()


def egg_cone_pine(form, seed):
    """Pinus oocarpa. The fire pine of the Chiapas hills: a short, often crooked bole under an open, rounded, rather flat
    head with sky between the limbs, studded with tan egg-shaped cones."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R, n = {"young": (9, 3, 2.8, 5), "mature": (19, 9, 6.0, 7), "old": (22, 9, 7.6, 9)}[form]
    H += int(r.integers(-1, 2)); trunk(t, base + 2, thick={"young": 0, "mature": 2, "old": 5}[form])
    t.path((0, base + 1, 0), (0, H - 3, 0), "log"); a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); pts = limb(t, int(base + f * (H - 5 - base)), a0 + i * 2.4, R * r.uniform(.65, 1.05) * (1 - .3 * f), 2 + r.uniform(0, 2), thin_from=.35)
        t.leaves(pts[3], 1.8 if form == "young" else r.uniform(2.1, 2.7), squash=1.6, hole=.15)
    t.leaves((0, H - 2, 0), 1.8 if form == "young" else 2.8, squash=1.6, hole=.1)
    for p, k in list(t.vox.items()):
        if k == "leaf" and noise(p, seed + 3) < .035: t.alt[p] = TAN
    return t.finish()


def mexican_cypress(form, seed):
    """Cupressus lusitanica (cedro blanco). A fluted bole and a dense, ragged egg-shaped cone, the branch tips nodding out
    of the outline."""
    t = Tree("terrestria:cypress_log", "elysium_flora:thin_acacia_log", "biomesoplenty:cypress_leaves", seed); r = t.rng
    H, base, R = {"young": (11, 1, 2.6), "mature": (23, 4, 4.6), "old": (27, 6, 6.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick=6 if form == "old" else 0, flare=form != "young")
    a0 = r.uniform(0, 6.28)
    for y in range(base, H - 1, 2):
        f = (y - base) / (H - base); w = R * math.sin(math.pi * (.2 + .72 * f)) ** .8 * (1 - .35 * f)
        t.leaves((0, y, 0), max(1.0, w * .75), squash=1.2, hole=.06)
        for i in range(3):
            a0 += 2.4; L = w * r.uniform(.8, 1.15); e = (math.cos(a0) * L, y, math.sin(a0) * L)
            if L > 2: t.path((0, y, 0), e, "thin")
            t.leaves(e, 1.4, squash=1.1, hole=.15); t.leaves((e[0] * 1.15, y - 1, e[2] * 1.15), .9, hole=.25)
    for q in range(H - 2, H + 2): t.leaves((0, q, 0), 1.0 if q < H else .5, squash=1, hole=0)
    return t.finish()


def netleaf_oak(form, seed):
    """Quercus rugosa. A short rough bole and a compact, lumpy, very dense dome of stiff cupped leaves."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, fork, R, n = {"young": (7, 2, 2.6, 4), "mature": (14, 4, 5.4, 8), "old": (17, 4, 7.2, 10)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 2, thick={"young": 0, "mature": 3, "old": 6}[form], flare=form == "old")
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); pts = limb(t, fork + i % 2, a0 + i * 2.4, R * (1 - .5 * f) * r.uniform(.8, 1.05), 1 + f * (H - fork - 5), thin_from=.4)
        t.leaves(pts[3], 1.8 if form == "young" else r.uniform(2.3, 3.0), squash=1.25, hole=.07)
    t.path((0, fork, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), 2.0 if form == "young" else 3.2, squash=1.2, hole=.05)
    return t.finish()


def bigleaf_oak(form, seed):
    """Quercus magnoliifolia. A crooked, open, low-forking oak whose huge leaves sit in separate heavy bunches."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, fork, R, n = {"young": (8, 3, 2.8, 3), "mature": (14, 4, 6.0, 5), "old": (16, 4, 8.0, 7)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 1, thick={"young": 0, "mature": 3, "old": 5}[form]); a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.4, .4); L = R * r.uniform(.6, 1.05)
        elbow = (math.cos(a) * L * .6, fork + r.uniform(2, max(2.5, H - fork - 5)), math.sin(a) * L * .6)
        b = a + r.choice((-1, 1)) * r.uniform(.4, .9)
        tip = (elbow[0] + math.cos(b) * L * .45, elbow[1] + r.uniform(1, 3), elbow[2] + math.sin(b) * L * .45)
        t.path((0, fork, 0), elbow, "thin"); t.path(elbow, tip, "thin")
        t.leaves(tip, 1.8 if form == "young" else r.uniform(2.3, 2.9), squash=1.3, hole=.18)
        if form != "young": t.leaves((elbow[0], elbow[1] + 1, elbow[2]), 1.8, squash=1.4, hole=.2)
    t.path((0, fork, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 2, 0), 2.2, squash=1.3, hole=.15)
    return t.finish()


def cloud_oak(form, seed):
    """Quercus laurina of the cloud forest: a tall clean bole, a high spreading crown, limbs cushioned with moss and hung
    with Tillandsia."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, R, n = {"young": (12, 5, 2.8, 4), "mature": (23, 11, 6.0, 7), "old": (27, 12, 8.0, 9)}[form]
    H += int(r.integers(-1, 2)); trunk(t, base + 2, thick={"young": 0, "mature": 4, "old": 8}[form], flare=form != "young")
    t.path((0, base, 0), (0, H - 4, 0), "log"); a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); pts = limb(t, int(base + f * (H - 7 - base) * .7), a0 + i * 2.4, R * r.uniform(.7, 1.05), 2 + r.uniform(1, 4), thin_from=.6)
        t.leaves(pts[3], 1.9 if form == "young" else r.uniform(2.3, 3.0), squash=1.4, hole=.14)
    t.leaves((0, H - 3, 0), 2.2 if form == "young" else 3.4, squash=1.4, hole=.1)
    t = t.finish()
    if form != "young": limb_moss(t, .45); hanging_moss(t, .14)
    return t


def tree_fern(form, seed):
    """Alsophila firma. A bare slender stem and one flat umbrella of long arching fronds, sky between them."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, L, n = {"young": (3, 2, 5), "mature": (8, 4, 7), "old": (12, 5, 8)}[form]
    H += int(r.integers(0, 2)); t.log((0, 0, 0)); top = t.path((0, 0, 0), (0, H, 0), "thin"); a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; reach = L * r.uniform(.85, 1.1)
        for k in range(1, int(reach * 2) + 1):                      # a frond: one block wide, up and then down
            f = k / (reach * 2); p = (math.cos(a) * reach * f, H + 1.6 * math.sin(math.pi * min(1, f * 1.2)) - (1.6 if f > .85 else 0), math.sin(a) * reach * f)
            t.leaves(p, 1.15 if f < .75 else .6, squash=1.4, hole=0)
    t.leaves((top[0], H + 1, top[2]), 1.3, squash=1.2, hole=0)
    return t.finish()


def tetecho(form, seed):
    """Neobuxbaumia tetetzo. The columns of the Tehuacan "tetechera": one straight ribbed pole, far taller than anything
    around it; old ones carry one to three short upright arms near the top."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H = {"young": 5, "mature": 13, "old": 17}[form] + int(r.integers(0, 3)); t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    a0 = r.uniform(0, 6.28)
    for i in range({"young": 0, "mature": int(r.integers(0, 2)), "old": int(r.integers(1, 4))}[form]):
        arm(t, int(H * .6) + i, a0 + i * 2.2, 1, int(r.integers(2, 5)))
    return t.finish()


def candelabro(form, seed):
    """Pachycereus weberi. The giant candelabra: a short massive trunk and a whole thicket of arms rising bolt upright in
    two rings, as tall as a house."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, stem, n = {"young": (7, 2, 3), "mature": (16, 3, 9), "old": (20, 3, 13)}[form]; H += int(r.integers(0, 2)); a0 = r.uniform(0, 6.28)
    t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    for i in range(n):
        a = a0 + i * 2.4; out = 2 if i % 2 else 4; y = stem + (i % 3)
        arm(t, y, a, out if form != "young" else 2, max(2, H - y - 1 - int(r.integers(0, 5)) - (out == 4) * 2))
    return t.finish()


def viejito_columna(form, seed):
    """Cephalocereus columna-trajani. A single leaning column with a tawny bristly cephalium down one side of its tip."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H = {"young": 4, "mature": 10, "old": 13}[form] + int(r.integers(0, 3)); a = r.uniform(0, 6.28)
    d = (round(math.cos(a)), round(math.sin(a))); d = (d[0], 0) if d[0] else d
    lo = max(2, H * 2 // 3); t.path((0, 0, 0), (0, lo, 0), "cactus"); top = t.path((0, lo, 0), (d[0], H - 1, d[1]), "cactus")
    if form != "young":
        for y in range(H - 4, H):
            p = (top[0] + d[0], y, top[2] + d[1])
            if p not in t.vox: t.vox[p] = "leaf"; t.alt[p] = TAN
    return t.finish()


def sotolin(form, seed):
    """Beaucarnea gracilis, the Tehuacan ponytail palm. A hugely swollen bottle base narrowing to a few short arms, each
    ending in a mop of thin hanging leaves."""
    t = Tree("terrestria:yucca_palm_log", "elysium_flora:thin_jungle_log", "terrestria:yucca_palm_leaves", seed); r = t.rng
    H, n, swell = {"young": (3, 1, 1.0), "mature": (7, 4, 1.5), "old": (9, 6, 2.3)}[form]; a0 = r.uniform(0, 6.28)
    H += int(r.integers(0, 2)); trunk(t, H)
    for y in range(H // 2 + 1):
        rad = swell * (1 - y / (H / 2 + 1)) + .5
        for x in range(-2, 3):
            for z in range(-2, 3):
                if (x or z) and x * x + z * z <= rad * rad: t.log((x, y, z)); t.mark_bark((x, y, z))
    for i in range(n):
        if n == 1: tip = (0, H + 1, 0); t.path((0, H - 1, 0), tip, "thin")
        else:
            a = a0 + i * 2 * math.pi / n; tip = (math.cos(a) * 2.6, H + r.uniform(0, 2.5), math.sin(a) * 2.6)
            t.path((0, H - 1, 0), tip, "thin")
        t.leaves((tip[0], tip[1] + 1, tip[2]), 1.6, squash=1.2, hole=.15)
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):            # the hanging ends
            if r.random() < .7: t.leaves((tip[0] + dx * 1.6, tip[1] - .5, tip[2] + dz * 1.6), .9, squash=.6, hole=0)
    return t.finish()


TREES = [oyamel, monarch_oyamel, hartweg_pine, montezuma_pine, weeping_pine, egg_cone_pine, mexican_cypress, netleaf_oak,
         bigleaf_oak, cloud_oak, tree_fern, tetecho, candelabro, viejito_columna, sotolin]

_CONIFER, _OAK = ("tall", "leaning", "forked"), ("broad", "crooked", "forked")
SHAPES = {
    "oyamel": ("tall", "leaning", "clump"), "hartweg_pine": ("leaning", "crooked", "forked"), "montezuma_pine": _CONIFER,
    "weeping_pine": _CONIFER, "egg_cone_pine": ("leaning", "crooked", "broad"), "mexican_cypress": ("tall", "broad", "forked"),
    "netleaf_oak": _OAK, "bigleaf_oak": _OAK, "cloud_oak": ("tall", "leaning", "forked"), "tree_fern": ("tall", "leaning", "crooked"),
    "tetecho": ("tall", "leaning", "clump"), "candelabro": ("tall", "broad", "leaning"),
    "viejito_columna": ("tall", "leaning", "clump"), "sotolin": ("broad", "leaning", "clump"),
}
