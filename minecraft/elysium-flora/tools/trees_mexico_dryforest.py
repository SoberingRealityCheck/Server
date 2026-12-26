"""Central and southern Mexican dry forests (ecoregions 521, 534, 522, 547, 550, 528)."""
import math

from build_trees import Tree, trunk, limb, arm, flower_clumps, noise, YELLOW

PINK = "minecraft:cherry_leaves"


def copal(form, seed):
    """Bursera copallifera. A short, thick, twisted trunk splitting low into stubby crooked limbs; a small-leaved,
    open, flat-topped crown of separate tufts."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:birch_leaves", seed); r = t.rng
    H, R, n = {"young": (5, 2.6, 3), "mature": (9, 5.0, 5), "old": (11, 6.4, 6)}[form]; a0 = r.uniform(0, 6.28)
    fork = 2 if form == "young" else 3
    trunk(t, fork, thick={"young": 0, "mature": 2, "old": 3}[form])
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.35, .35); L = R * r.uniform(.7, 1.0)
        elbow = (math.cos(a + .5) * L * .45, fork + (H - fork) * .45, math.sin(a + .5) * L * .45)
        tip = (math.cos(a) * L, H - 2 - int(r.integers(0, 2)), math.sin(a) * L)
        t.path((0, fork - 1, 0), elbow, "log" if form == "old" else "thin"); t.path(elbow, tip, "thin")
        t.leaves(tip, 1.9 if form != "young" else 1.5, squash=1.7, hole=.22)
        if form != "young":
            e = (math.cos(a - .8) * L * .75, tip[1] + 1, math.sin(a - .8) * L * .75)
            t.path(elbow, e, "thin"); t.leaves(e, 1.7, squash=1.7, hole=.25)
    t.path((0, fork - 1, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 2.0, squash=1.7, hole=.2)
    return t.finish()


def parota(form, seed):
    """Enterolobium cyclocarpum. A massive short trunk with buttress roots under an enormous, evenly domed crown far wider
    than it is tall."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, fork, R, n = {"young": (9, 4, 4.5, 5), "mature": (17, 6, 11.0, 8), "old": (21, 6, 13.0, 10)}[form]
    trunk(t, fork + 2, thick={"young": 0, "mature": 6, "old": 7}[form], flare=form != "young")
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        inner = i % 3 == 2
        a = a0 + i * 2 * math.pi / n + r.uniform(-.2, .2); L = R * (.5 if inner else .9) * r.uniform(.85, 1.05)
        rise = (H - fork - 3) * (1.0 if inner else .65) + r.uniform(-.7, .7)
        pts = limb(t, fork + i % 2, a, L, rise, thin_from=.7 if form == "old" else .4)
        big = 2.4 if form == "young" else 3.6
        t.leaves(pts[3], big, squash=1.7, hole=.07); t.leaves(pts[2], big * .8, squash=1.7, hole=.08)
        if form != "young":
            for s in (-1, 1):
                b = a + s * r.uniform(.4, .7); m = pts[2]
                e = (m[0] + math.cos(b) * L * .36, m[1] + r.uniform(1, 2.5), m[2] + math.sin(b) * L * .36)
                t.path(m, e, "thin"); t.leaves(e, big * .85, squash=1.7, hole=.08)
    t.path((0, fork + 1, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.4 if form == "young" else 4.0, squash=1.8, hole=.05)
    return t.finish()


def cazahuate(form, seed):
    """Ipomoea murucoides. A small tree on a pale trunk with a few smooth upright branches and a rounded, rather thin head,
    dotted with pale winter flowers."""
    t = Tree("minecraft:stripped_birch_log", "elysium_flora:thin_stripped_birch_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, R, n = {"young": (5, 1.8, 3), "mature": (8, 3.4, 4), "old": (10, 4.2, 5)}[form]; a0 = r.uniform(0, 6.28)
    trunk(t, 3, thick=2 if form == "old" else 0)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = R * r.uniform(.55, .85)
        tip = (math.cos(a) * L, H - 2 + r.uniform(-1, .5), math.sin(a) * L)
        t.path((0, 2, 0), (tip[0] * .5, H * .55, tip[2] * .5), "thin"); t.path((tip[0] * .5, H * .55, tip[2] * .5), tip, "thin")
        t.leaves(tip, R * .48 + .4, squash=1.25, hole=.24)
    t.path((0, 2, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), R * .5 + .4, squash=1.3, hole=.2)
    return t.finish()


def ceiba_aesculifolia(form, seed):
    """Ceiba aesculifolia. A bottle-swollen green-grey trunk and a few level tiers of branches ending in open clusters of
    hand-shaped leaves."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "minecraft:acacia_leaves", seed); r = t.rng
    H, tiers, R = {"young": (8, 2, 2.8), "mature": (15, 3, 6.0), "old": (19, 3, 8.0)}[form]; H += int(r.integers(0, 2))
    trunk(t, H - 1, thick={"young": 3, "mature": 6, "old": 8}[form], flare=form == "old")
    a0 = r.uniform(0, 6.28)
    for k in range(tiers):
        y = H - 2 - (tiers - 1 - k) * (3 if form != "young" else 2); L = R * (1 - .18 * k)
        for i in range(4):
            a = a0 + i * math.pi / 2 + k * .8 + r.uniform(-.2, .2)
            tip = (math.cos(a) * L, y + 1, math.sin(a) * L)
            t.path((0, y - 1, 0), tip, "thin"); t.leaves(tip, 1.6 if form == "young" else 2.3, squash=1.8, hole=.2)
    t.leaves((0, H, 0), 2.0 if form == "young" else 2.6, squash=1.6, hole=.15)
    return t.finish()


def amate_amarillo(form, seed):
    """Ficus petiolaris. The yellow rock fig: pale yellow roots and several trunks sprawling from one base, under a broad,
    heavy crown of large heart-shaped leaves."""
    t = Tree("minecraft:stripped_oak_log", "elysium_flora:thin_stripped_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, R, n = {"young": (6, 3.0, 3), "mature": (11, 7.0, 5), "old": (13, 9.5, 6)}[form]; a0 = r.uniform(0, 6.28)
    trunk(t, 3, thick={"young": 0, "mature": 3, "old": 3}[form], flare=True)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = R * r.uniform(.6, .95)
        knee = (math.cos(a) * L * .4, 3 + r.uniform(0, 2), math.sin(a) * L * .4)
        tip = (math.cos(a) * L, H - 3 + r.uniform(-1, 1), math.sin(a) * L)
        t.path((0, 1, 0), knee, "log" if form == "old" else "thin"); t.path(knee, tip, "thin")
        t.leaves(tip, 1.8 if form == "young" else 3.0, squash=1.5, hole=.1)
        t.path((math.cos(a) * 1, 0, math.sin(a) * 1), (math.cos(a) * L * .3, 0, math.sin(a) * L * .3), "thin")   # surface root
    t.path((0, 2, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.2 if form == "young" else 3.8, squash=1.6, hole=.07)
    return t.finish()


def rosa_morada(form, seed):
    """Tabebuia rosea. A straight trunk, clear to half height, under an oval crown in tiers, washed pink with bloom."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, base, R = {"young": (9, 4, 2.6), "mature": (17, 8, 4.8), "old": (21, 9, 6.0)}[form]; H += int(r.integers(0, 2))
    trunk(t, H - 3, thick=5 if form == "old" else 0, flare=form == "old")
    n = {"young": 6, "mature": 11, "old": 14}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 5 - base); L = R * (1 - .45 * f) * r.uniform(.8, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, 1.5 + L * .3, thin_from=0)
        t.leaves(pts[3], 1.7 if form == "young" else 2.3, squash=1.5, hole=.15)
    t.path((0, H - 4, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.2, hole=.1)
    flower_clumps(t, PINK, chance=.45, cell=3)
    return t.finish()


def palo_mulato(form, seed):
    """Bursera simaruba. Peeling coppery-red bark on a stout trunk and crooked ascending limbs; a rounded, open crown."""
    t = Tree("minecraft:stripped_acacia_log", "elysium_flora:thin_stripped_acacia_log", "minecraft:birch_leaves", seed); r = t.rng
    H, base, R = {"young": (8, 3, 2.8), "mature": (14, 4, 5.6), "old": (18, 5, 7.0)}[form]; H += int(r.integers(0, 2))
    trunk(t, base + 3, thick={"young": 0, "mature": 4, "old": 5}[form])
    n = {"young": 4, "mature": 6, "old": 8}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + i % 3; L = R * (1 - .35 * f) * r.uniform(.8, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, (H - y - 3) * (.45 + .55 * f), thin_from=.7 if form != "young" else 0)
        t.leaves(pts[3], 1.8 if form == "young" else 2.6, squash=1.4, hole=.18)
        if form != "young": t.leaves(pts[2], 1.8, squash=1.5, hole=.25)
    t.path((0, base + 2, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.2 if form == "young" else 2.8, hole=.15)
    return t.finish()


def gigante_mezcala(form, seed):
    """Neobuxbaumia mezcalaensis. One straight unbranched green column, very tall, standing over the low Balsas forest."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H = {"young": 5, "mature": 13, "old": 18}[form] + int(r.integers(0, 3))
    t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    if form == "old" and noise((1, 0, 1), seed) < .6: arm(t, H // 2, r.uniform(0, 6.28), 2, H // 3)
    return t.finish()


def candelabro_oaxaca(form, seed):
    """Neobuxbaumia scoparia. A clear trunk topped by a tight broom of many parallel upright stems."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, n = {"young": (6, 3, 2), "mature": (12, 4, 7), "old": (15, 5, 10)}[form]; H += int(r.integers(0, 2)); a0 = r.uniform(0, 6.28)
    t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    for i in range(n):
        a = a0 + i * 2.4; y = base + i % 3; out = 2 if i % 2 else 3
        arm(t, y, a, out, max(2, H - y - int(r.integers(1, 4))))
    return t.finish()


def pongolote(form, seed):
    """Cochlospermum vitifolium. A sparse young-looking tree of a few upright branches that carries big yellow flowers on
    bare wood in the dry season."""
    t = Tree("minecraft:stripped_jungle_log", "elysium_flora:thin_stripped_jungle_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, R, n = {"young": (6, 2.0, 3), "mature": (10, 3.6, 5), "old": (12, 4.6, 6)}[form]; a0 = r.uniform(0, 6.28)
    trunk(t, H // 2)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = R * r.uniform(.7, 1.0); y = H // 2 - 1 - i % 2
        mid = (math.cos(a) * L * .7, y + 2, math.sin(a) * L * .7); tip = (math.cos(a) * L, H - 1 - int(r.integers(0, 3)), math.sin(a) * L)
        t.path((0, y, 0), mid, "thin"); t.path(mid, tip, "thin"); t.leaves(tip, 1.5, squash=1.2, hole=.25)
    t.path((0, H // 2 - 1, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 1.6, hole=.2)
    flower_clumps(t, YELLOW, chance=.4, cell=1)
    return t.finish()


TREES = [copal, parota, cazahuate, ceiba_aesculifolia, amate_amarillo, rosa_morada, palo_mulato, gigante_mezcala,
         candelabro_oaxaca, pongolote]

SHAPES = {
    "copal": ("broad", "crooked", "leaning"), "parota": ("broad", "forked", "leaning"), "cazahuate": ("leaning", "crooked", "clump"),
    "ceiba_aesculifolia": ("tall", "broad", "leaning"), "amate_amarillo": ("broad", "crooked", "leaning"),
    "rosa_morada": ("tall", "leaning", "forked"), "palo_mulato": ("leaning", "crooked", "forked"),
    "gigante_mezcala": ("tall", "leaning", "clump"), "candelabro_oaxaca": ("tall", "broad", "leaning"),
    "pongolote": ("tall", "crooked", "clump"),
}
