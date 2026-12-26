"""Signature tree models at the pipeline's 2x size, as Minecraft structure templates.

    python3 tools/build_trees.py [--species european_beech,...]     (needs numpy)

Writes data/elysium_flora/structure/tree/<species>/<form>_<n>.nbt and tools/tree_models.json (sizes, counts, crown
area; gen_assets.py makes the configured features from it). Run it after changing a tree, then build.sh. The templates
are checked in, so build.sh itself does not need numpy.

Each species is one function returning a Tree. Forms are young, mature and old, three seeds each. finish() enforces the
rules every tree must meet, so a species function cannot ship a broken tree:
  - every leaf is within 6 steps of a log through leaves (vanilla decay), others are removed
  - one connected plant, no floating parts
  - no block further than MAX_REACH from the trunk (chunk-write limit), none above MAX_HEIGHT
"""
import argparse, collections, gzip, importlib, json, math, os, struct, sys
from pathlib import Path
import numpy as np

sys.modules.setdefault("build_trees", sys.modules[__name__])   # the group modules below import from this one
MAX_REACH, MAX_HEIGHT = 15, 34
CACTUS = "terrestria:saguaro_cactus"
WOOD, DEAD, SNAG = ("log", "thin", "dead", "snag", "cactus"), "elysium_flora:thin_acacia_log", "minecraft:acacia_wood"   # grey bark
YELLOW = "biomesoplenty:yellow_autumn_leaves"   # second leaf block for bloom and early autumn; its colour is fixed
DIRS = {"east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0), "south": (0, 0, 1), "north": (0, 0, -1)}


WARP = None   # set while a shape variant is being built: species code keeps plain coordinates, placement bends them


def noise(p, s):
    n = (p[0] * 73856093) ^ (p[1] * 19349663) ^ (p[2] * 83492791) ^ (s * 2654435761)
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFFFF) / 0x1000000


class Tree:
    def __init__(self, log, thin, leaves, seed):
        self.bark, self.wood = set(), log.replace("_log", "_wood")   # bark on all faces: limbs, roots and buttresses show no cut ends
        self.blocks_of = {"log": log, "thin": thin, "leaf": leaves}
        self.vox, self.axis, self.link = {}, {}, collections.defaultdict(set)
        self.tone, self.alt = {}, {}                                 # leaf -> 1 sun, 2 shade, 3 pale (LeafTone); leaf -> second block
        self.seed, self.rng = seed, np.random.default_rng(seed)
        self.max_height = MAX_HEIGHT                                  # the two California giants raise it

    def log(self, p, axis="y"):
        if WARP: p = tuple(int(round(v)) for v in WARP(p))
        self.vox[p] = "log"; self.axis[p] = axis
        if WARP: self.bark.add(p)

    def mark_bark(self, p):
        if not WARP: self.bark.add(p)                                 # log() has already marked the bent position

    def path(self, a, b, kind):
        """6-connected run of wood from a to b; returns its last block."""
        if not WARP: return self.run(a, b, kind)
        a, b = np.array(a, float), np.array(b, float); n = max(1, math.ceil(float(np.linalg.norm(b - a))))
        pts = [WARP(a + (b - a) * i / n) for i in range(n + 1)]
        for p, q in zip(pts, pts[1:]): end = self.run(p, q, kind)
        return end

    def run(self, a, b, kind):
        a, b = np.array(a, float), np.array(b, float); cur = np.round(a).astype(int); end = np.round(b).astype(int)
        prev = tuple(int(v) for v in cur)
        if prev not in self.vox or self.vox[prev] == "leaf": self.put_wood(prev, kind, 1)
        n = int(np.abs(end - cur).sum())
        for _ in range(n):
            d = end - cur
            t = 1 - np.abs(d).sum() / n; ideal = a + (b - a) * min(1, t + 1 / n)
            opts = [k for k in range(3) if d[k]]
            k = min(opts, key=lambda k: np.linalg.norm(cur + np.eye(3)[k] * np.sign(d[k]) - ideal))
            cur[k] += int(np.sign(d[k])); q = tuple(int(v) for v in cur)
            self.put_wood(q, kind, k); self.link[prev].add(q); self.link[q].add(prev); prev = q
        return prev

    def put_wood(self, p, kind, k):
        if self.vox.get(p) == "log": return
        self.vox[p] = kind
        if kind == "log": self.axis[p] = "xyz"[k]; self.bark.add(p)

    def leaves(self, c, r, squash=1.35, hole=0.1):
        R = math.ceil(r); c = [int(round(v)) for v in (WARP(c) if WARP else c)]
        for x in range(-R, R + 1):
            for y in range(-R, R + 1):
                for z in range(-R, R + 1):
                    if x * x + (y * squash) ** 2 + z * z <= r * r:
                        p = (c[0] + x, c[1] + y, c[2] + z)
                        if p not in self.vox and p[1] > 0 and noise(p, self.seed) >= hole: self.vox[p] = "leaf"

    def finish(self):
        for p in [p for p in self.vox if max(abs(p[0]), abs(p[2])) > MAX_REACH or p[1] >= self.max_height]: del self.vox[p]
        near = lambda p: [(p[0] + d[0], p[1] + d[1], p[2] + d[2]) for d in DIRS.values()]
        seen, todo = {(0, 0, 0)}, [(0, 0, 0)]                       # wood joined to the trunk base
        while todo:
            for q in near(todo.pop()):
                if q not in seen and self.vox.get(q) in WOOD: seen.add(q); todo.append(q)
        for p in [p for p, k in self.vox.items() if k in WOOD and p not in seen]: del self.vox[p]
        self.dist = {}; todo = collections.deque((p, 0) for p in seen)
        while todo:                                                  # leaf distance to the nearest log
            p, d = todo.popleft()
            if d == 6: continue
            for q in near(p):
                if self.vox.get(q) == "leaf" and q not in self.dist: self.dist[q] = d + 1; todo.append((q, d + 1))
        for p in [p for p, k in self.vox.items() if k == "leaf" and p not in self.dist]: del self.vox[p]
        return self

    def state(self, p):
        k = self.vox[p]
        if k == "snag": return SNAG, {"axis": "y"}
        if k == "cactus":   # ribbed stems: a face shows an arm where the stem runs on, so joins read as elbows
            joined = {n: "true" if (q := (p[0] + d[0], p[1] + d[1], p[2] + d[2])) in self.link[p] and self.vox.get(q) == "cactus" else "false"
                      for n, d in DIRS.items()}
            joined["down"] = "true" if p[1] == 0 else joined["down"]
            return CACTUS, {"axis": "y", **joined, "waterlogged": "false"}
        if k == "log": return self.wood if p in self.bark else self.blocks_of["log"], {"axis": self.axis[p]}
        if k == "leaf":
            tone = {"tone": str(self.tone[p])} if p in self.tone else {}
            return self.alt.get(p, self.blocks_of["leaf"]), {"distance": str(self.dist[p]), "persistent": "false", "waterlogged": "false", **tone}
        if k == "carpet": return "minecraft:moss_carpet", {}
        if k == "moss": return "biomesoplenty:spanish_moss", {}
        joined = {}
        for name, d in DIRS.items():
            q = (p[0] + d[0], p[1] + d[1], p[2] + d[2])
            joined[name] = "true" if q in self.link[p] and self.vox.get(q) in WOOD else "false"
        return DEAD if k == "dead" else self.blocks_of["thin"], {**joined, "waterlogged": "false"}

    def stats(self):
        V = self.vox; crown = {(p[0], p[2]) for p, k in V.items() if k == "leaf"}
        xs, ys, zs = zip(*V)
        return {"height": max(ys) + 1, "width": max(max(xs) - min(xs), max(zs) - min(zs)) + 1, "leaves": sum(k == "leaf" for k in V.values()),
                "wood": sum(k in WOOD for k in V.values()), "crown_area": len(crown), "clear_trunk": min((p[1] for p, k in V.items() if k == "leaf"), default=0)}


# ---- shared parts --------------------------------------------------------------------------------------------------
def trunk(t, h, thick=0, flare=0):
    """1x1 trunk, or a plus-shaped one below `thick`; `flare` adds root buttresses."""
    if WARP: t.path((0, 0, 0), (0, h - 1, 0), "log")
    else:
        for y in range(h): t.log((0, y, 0))
    for i, (dx, dz) in enumerate([(1, 0), (0, 1), (-1, 0), (0, -1)]):
        top = max(0, thick - int(t.rng.integers(0, 3)) - i) if thick else 0
        for y in range(top): t.log((dx, y, dz)); t.mark_bark((dx, y, dz))
        if flare and noise((dx, 0, dz), t.seed) < .8:
            q = (dx * (2 if top else 1), 0, dz * (2 if top else 1)); t.log(q); t.mark_bark(q)


def limb(t, y, ang, length, rise, thin_from=.55):
    """A limb from the trunk that leaves outward and curves up; returns its points from base to tip."""
    pts = [(0, y, 0)]
    for s in (.35, .7, 1.0):
        a = ang + t.rng.uniform(-.18, .18) * s
        pts.append((math.cos(a) * length * s, y + rise * s ** 1.4, math.sin(a) * length * s))
    for i in range(3): t.path(pts[i], pts[i + 1], "log" if (i + 1) / 3 <= thin_from else "thin")
    return pts


# ---- species -------------------------------------------------------------------------------------------------------
def european_beech(form, seed):
    """Fagus sylvatica. Smooth grey column, clear for nearly half its height, limbs rising steeply into a tall oval dome."""
    t = Tree("terrestria:cypress_log", "elysium_flora:thin_acacia_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, R = {"young": (14, 5, 3.4), "mature": (25, 10, 5.4), "old": (30, 11, 7.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 4, thick=9 if form == "old" else 0, flare=form != "young")
    n = {"young": 7, "mature": 12, "old": 16}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 6 - base); prof = math.sin(math.pi * (.22 + .70 * f)) ** .7
        L = R * prof * r.uniform(.8, 1.05); pts = limb(t, y, a0 + i * 2.4, L, 2.2 + L * .55,
                                                                                         thin_from=.35 if form == "old" else 0)   # thick first steps read as lumps on the trunk
        t.leaves(pts[3], r.uniform(2.1, 2.7) if form != "young" else 1.9); t.leaves(pts[2], 2.0 if form != "young" else 1.6)
    t.path((0, H - 5, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.4); t.leaves((0, H - 4, 0), 2.6)
    return t.finish()


def silver_fir(form, seed):
    """Abies alba. Straight pole with level whorls. Young: a cone to the ground. Old: a flattened top, bare lower trunk."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:fir_leaves", seed); r = t.rng
    H, base, R = {"young": (14, 1, 3.2), "mature": (28, 8, 4.4), "old": (32, 11, 5.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 1, thick=6 if form == "old" else 0, flare=form == "old")
    y = base
    while y < H - 2:
        f = (y - base) / (H - base); rad = R * ((1 - f) ** .75 if form != "old" else max(.45, 1 - f ** 3)) * r.uniform(.85, 1.1)
        a0 = r.uniform(0, 6.28); k = 5 if rad > 2.4 else 4
        for i in range(k):                                           # a whorl: arms with flat sprays that droop at the tip
            a = a0 + i * 2 * math.pi / k; L = rad * r.uniform(.8, 1.1)
            tip = (math.cos(a) * L, y - (1 if L > 3 else 0), math.sin(a) * L)
            if L >= 1.5: t.path((0, y, 0), (tip[0] * .7, y, tip[2] * .7), "thin")
            t.leaves((tip[0] * .72, y, tip[2] * .72), max(1.3, L * .42), squash=2.6, hole=.06); t.leaves(tip, 1.0, squash=2, hole=0)
        t.leaves((0, y, 0), max(1.0, rad * .5), squash=2.6, hole=0); t.leaves((0, y + 1, 0), 1.0, squash=2, hole=0)
        y += 2 if (H - y) < 9 or rad < 2.6 else (3 if r.random() < .35 else 2)
    if form == "old": t.leaves((0, H - 2, 0), 2.6, squash=2.2)
    else:
        for q in range(H - 3, H + 2): t.leaves((0, q, 0), 1.0 if q < H - 0 else .5, squash=1, hole=0)
    return t.finish()


def sessile_oak(form, seed):
    """Quercus petraea. Short stout trunk, heavy crooked limbs, broad uneven crown of separate leaf masses with sky between."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, base, R = {"young": (11, 4, 3.4), "mature": (19, 7, 7.2), "old": (22, 6, 10.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 6 if form != "young" else H - 3, thick={"young": 0, "mature": 4, "old": 9}[form], flare=form != "young")
    n = {"young": 5, "mature": 8, "old": 10}[form]; a0 = r.uniform(0, 6.28); top = H - 7 if form != "young" else H - 4
    for i in range(n):
        f = i / (n - 1); y = base + f * (top - base); L = R * (1 - .5 * f) * r.uniform(.8, 1.1)
        a = a0 + i * 2.4; pts = limb(t, y, a, L, 1.5 + f * 4 + r.uniform(0, 2), thin_from=.7)
        big = {"young": 2.5, "mature": 2.6, "old": 3.0}[form]; t.leaves(pts[3], big * r.uniform(.9, 1.1), hole=.13)
        if form != "young":
            for s in (-1, 1):                                        # side branches, each with its own leaf mass
                m = pts[2]; b = a + s * r.uniform(.7, 1.1); e = (m[0] + math.cos(b) * L * .42, m[1] + r.uniform(1, 3), m[2] + math.sin(b) * L * .42)
                t.path(m, e, "thin"); t.leaves(e, big * r.uniform(.75, .95), hole=.13)
    crown = (0, H - 3, 0); t.path((0, max(1, H - 7 if form != "young" else H - 4), 0), crown, "thin"); t.leaves(crown, 2.8 if form != "young" else 2.6, hole=.13)
    return t.finish()


def live_oak(form, seed):
    """Quercus fusiformis. Wider than tall: a short stout trunk that splits low into long, nearly level, crooked limbs under one
    dense flat dome. The outer limbs sag."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (6, 2, 3.0), "mature": (11, 3, 8.0), "old": (13, 3, 11.0)}[form]
    trunk(t, fork + (1 if form == "young" else 2), thick={"young": 0, "mature": 3, "old": 4}[form], flare=form != "young")
    n = {"young": 4, "mature": 7, "old": 9}[form]; a0 = r.uniform(0, 6.28); top = H - fork - 3
    for i in range(n):
        up = i % 3 == 2                                              # one limb in three climbs and fills the middle of the dome
        a = a0 + i * 2 * math.pi / n + r.uniform(-.25, .25); L = R * (.5 if up else 1) * r.uniform(.82, 1.05)
        rise = top * (1.0 if up else .55) + r.uniform(-.5, .5)
        pts = limb(t, fork + i % 2, a, L * .8, rise, thin_from=.7 if form == "old" else .4 if form == "mature" else 0)
        big = {"young": 2.2, "mature": 3.0, "old": 3.4}[form]
        t.leaves(pts[3], big, squash=1.7, hole=.06); t.leaves(pts[2], big * .85, squash=1.7, hole=.06)
        tip = (math.cos(a) * L, pts[3][1] - (0 if up else 1), math.sin(a) * L); t.path(pts[3], tip, "thin"); t.leaves(tip, big * .75, squash=1.5, hole=.08)
        if form != "young" and not up:
            for s in (-1, 1):
                b = a + s * r.uniform(.5, .8); m = pts[2]; e = (m[0] + math.cos(b) * L * .38, m[1] + r.uniform(1, 2), m[2] + math.sin(b) * L * .38)
                t.path(m, e, "thin"); t.leaves(e, big * .85, squash=1.6, hole=.06)
    t.path((0, fork + 1, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.2 if form == "young" else 3.4, squash=1.8, hole=.05)
    return t.finish()


def ashe_juniper(form, seed):
    """Juniperus ashei. Several leaning stems from one base, no clear trunk, foliage almost to the ground: a dense dark mound,
    broader and more broken with age."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "wilderwild:cypress_leaves", seed); r = t.rng
    H, R, n = {"young": (5, 2.2, 1), "mature": (9, 2.6, 3), "old": (11, 3.6, 4)}[form]; H += int(r.integers(0, 2))
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    if form != "young": t.log((0, 1, 0)); t.mark_bark((0, 1, 0))
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; lean = 0 if n == 1 else R * .55; h = H - 1 - (i * 1.2 if n > 1 else 0)
        mid = (math.cos(a) * lean * .7, h * .45, math.sin(a) * lean * .7); tip = (math.cos(a) * lean, h, math.sin(a) * lean)
        t.path((0, 0, 0), mid, "thin"); t.path(mid, (tip[0], h - 1.6, tip[2]), "thin")   # the wood stops inside the crown
        lo = 1.2 if form != "old" else 2.5
        for y in np.arange(lo, h + 1, 1.0):                          # each stem carries its own rounded cone
            f = (y - lo) / max(1, h - lo); c = np.array(mid) * (y / mid[1]) if y < mid[1] else np.array(mid) + (np.array(tip) - np.array(mid)) * (y - mid[1]) / max(.1, tip[1] - mid[1])
            t.leaves((c[0], y, c[2]), max(.9, R * (.78 + .3 * math.sin(math.pi * min(1, f * 1.4 + .1))) * (1 - .62 * f ** 2) * r.uniform(.9, 1.1)), squash=1.6, hole=.1)
    return t.finish()


def yellowstone_lodgepole(form, seed):
    """Pinus contorta var. latifolia. A thin straight pole, bare for half its height, under a short narrow crown."""
    t = Tree("minecraft:acacia_log", "elysium_flora:thin_acacia_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base = {"young": (11, 3), "mature": (18, 8), "old": (23, 12)}[form]; H += int(r.integers(-1, 3))
    for y in range(H - 3): t.path((0, max(0, y - 1), 0), (0, y, 0), "thin" if form != "old" or y > H * .4 else "log")
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin")
    for y in range(base, H):
        f = (y - base) / max(1, H - base)
        rad = (1.9 if form != "young" else 1.7) * (1 - f) ** .55 + .55
        t.leaves((0, y, 0), rad * r.uniform(.8, 1.15), squash=2.2, hole=.18)
    t.leaves((0, H, 0), .6, hole=0)
    return t.finish()


def rocky_subalpine_fir(form, seed):
    """Abies lasiocarpa. A dense narrow spire with branches to the ground."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, R = {"young": (8, 1.8), "mature": (15, 2.4), "old": (20, 2.8)}[form]; H += int(r.integers(-1, 2))
    t.path((0, 0, 0), (0, H - 2, 0), "thin")
    for y in range(1, H + 1):
        t.leaves((0, y, 0), max(.6, R * (1 - y / (H + 1)) ** .8 + .3 + (.35 if y % 2 else 0)), squash=2.0, hole=.05)
    return t.finish()


def yellowstone_burn(form, seed):
    """An old burn: grey standing snags over lodgepole regrowth. young and old forms are snags, mature is regrowth."""
    t = Tree("minecraft:acacia_log", "elysium_flora:thin_acacia_log", "minecraft:spruce_leaves", seed); r = t.rng
    if form == "mature":
        H = int(r.integers(3, 8)); t.path((0, 0, 0), (0, H - 2, 0), "thin")
        for y in range(1, H + 1): t.leaves((0, y, 0), max(.6, 1.7 * (1 - y / (H + 1)) + .45), squash=1.6, hole=.12)
        return t.finish()
    H = int(r.integers(8, 14) if form == "young" else r.integers(13, 21))
    t.path((0, 0, 0), (0, H - 1, 0), "thin")
    for i in range(int(r.integers(1, 4))):                      # short broken limbs
        y, a = int(r.integers(H // 2, H - 1)), int(r.integers(0, 4))
        t.path((0, y, 0), ((1, -1, 0, 0)[a], y, (0, 0, 1, -1)[a]), "thin")
    return t.finish()


def bald_cypress(form, seed):
    """Taxodium distichum. A tall straight stem on a flared, fluted base. Young: a narrow spire. Old: short level limbs and a
    flat, ragged top. Feathery, so the crown lets sky through."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:cypress_leaves", seed); r = t.rng
    H, base, R = {"young": (15, 3, 2.8), "mature": (27, 8, 4.8), "old": (31, 10, 6.6)}[form]; H += int(r.integers(-1, 2))
    trunk(t, H - 2, thick={"young": 2, "mature": 6, "old": 10}[form], flare=form != "young")
    if form == "old":                                                # corner flutes make the butt read as round
        for dx, dz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
            for y in range(int(r.integers(2, 5))): t.log((dx, y, dz)); t.mark_bark((dx, y, dz))
    y, i, a0 = base, 0, r.uniform(0, 6.28)
    while y < H - 2:
        f = (y - base) / (H - base); rad = R * ((1 - f) ** .8 if form == "young" else max(.5, (1 - f ** 2.2) * (.75 + .25 * math.sin(3 * f)))) * r.uniform(.8, 1.1)
        for k in range(2 if form == "young" else 3):
            a = a0 + i * 2.4; i += 1; L = max(1.2, rad * r.uniform(.8, 1.1)); e = (math.cos(a) * L, y + r.uniform(0, 1.2), math.sin(a) * L)
            t.path((0, y, 0), e, "thin"); t.leaves(e, 1.7 if form == "young" else 2.2, squash=1.7, hole=.2); t.leaves((e[0] * .5, y + .5, e[2] * .5), 1.6, squash=1.8, hole=.2)
        y += 1.6 if form == "young" else 2.2
    t.leaves((0, H - 2, 0), 1.6 if form == "young" else 3.2, squash=1.2 if form == "young" else 2.2, hole=.15)
    return t.finish()


# ---- East Texas ----------------------------------------------------------------------------------------------------
def loblolly_pine(form, seed):
    """Pinus taeda. A tall straight bole, bare for two thirds of its height, under an open rounded crown of separate
    needle tufts. Young: a narrow cone on a short bare stem."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 4, 2.6), "mature": (27, 17, 4.6), "old": (31, 19, 5.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick={"young": 0, "mature": 2, "old": 5}[form])
    n = {"young": 9, "mature": 11, "old": 14}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 3 - base); prof = (1 - f * .8) if form == "young" else math.sin(math.pi * (.3 + .6 * f)) ** .8
        L = R * prof * r.uniform(.75, 1.1); pts = limb(t, y, a0 + i * 2.4, L, .6 + L * .25, thin_from=0)
        t.leaves(pts[3], 1.7 if form == "young" else r.uniform(2.0, 2.5), squash=1.6, hole=.14)
        if form == "old" and L > 3: t.leaves(pts[2], 1.7, squash=1.8, hole=.18)
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 1.6 if form == "young" else 2.4, squash=1.3, hole=.1)
    return t.finish()


def longleaf_pine(form, seed):
    """Pinus palustris. Very straight, few stout upturned limbs, each ending in one round pom-pom of long needles; open sky
    between them. Young: the "bottlebrush" stage, a single shaggy candle."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    if form == "young":
        H = 6 + int(r.integers(0, 3)); trunk(t, H - 1)
        for y in range(2, H + 1): t.leaves((0, y, 0), 1.7 if y < H - 1 else 1.1, squash=1.0, hole=.12)
        return t.finish()
    H, base, R = {"mature": (26, 18, 3.8), "old": (30, 20, 4.8)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick={"mature": 0, "old": 3}[form])
    n = {"mature": 6, "old": 8}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); L = R * (1 - .35 * f) * r.uniform(.8, 1.1)
        pts = limb(t, base + f * (H - 5 - base), a0 + i * 2.4, L, 1.0 + L * .5, thin_from=0)
        t.leaves(pts[3], r.uniform(1.9, 2.3), squash=1.15, hole=.08)
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 2.2, squash=1.1, hole=.08)
    return t.finish()


def post_oak(form, seed):
    """Quercus stellata. A short crooked bole and stiff, kinked limbs that spread nearly level, carrying dense rounded clumps
    with gaps between them. Smaller and rougher than a live oak or a European oak."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, R = {"young": (9, 3, 2.6), "mature": (15, 6, 5.2), "old": (17, 6, 6.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 4, thick={"young": 0, "mature": 2, "old": 5}[form], flare=form == "old")
    n = {"young": 4, "mature": 7, "old": 9}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 5 - base); a = a0 + i * 2.4; L = R * (1 - .4 * f) * r.uniform(.75, 1.15)
        elbow = (math.cos(a) * L * .55, y + r.uniform(0, 1), math.sin(a) * L * .55)      # the kink
        b = a + r.choice((-1, 1)) * r.uniform(.4, .8)
        tip = (elbow[0] + math.cos(b) * L * .45, elbow[1] + r.uniform(1, 3), elbow[2] + math.sin(b) * L * .45)
        t.path((0, int(y), 0), elbow, "log" if form != "young" and f < .3 else "thin"); t.path(elbow, tip, "thin")
        big = 1.9 if form == "young" else r.uniform(2.1, 2.8); t.leaves(tip, big, squash=1.4, hole=.08); t.leaves(elbow, big * .65, squash=1.5, hole=.12)
    t.path((0, H - 5, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.0 if form == "young" else 3.0, squash=1.4, hole=.08)
    return t.finish()


def cedar_elm(form, seed):
    """Ulmus crassifolia. A single stem with steep limbs that arch over at the tips: a narrow oval crown, finely broken."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, base, R = {"young": (10, 3, 2.4), "mature": (19, 6, 4.4), "old": (22, 6, 5.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 5, thick={"young": 0, "mature": 3, "old": 6}[form], flare=form == "old")
    n = {"young": 6, "mature": 10, "old": 13}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 7 - base); L = R * math.sin(math.pi * (.3 + .55 * f)) * r.uniform(.8, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, 1.5 + L * .6, thin_from=0)
        t.leaves(pts[3], 1.7 if form == "young" else r.uniform(1.9, 2.4), squash=1.0, hole=.18)
        a = a0 + i * 2.4; t.leaves((pts[3][0] + math.cos(a) * 1.2, pts[3][1] - 1.5, pts[3][2] + math.sin(a) * 1.2), 1.2, hole=.2)   # drooping tip
    t.path((0, H - 6, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 3, 0), 2.4, squash=1.0, hole=.15)
    return t.finish()


def eastern_red_cedar(form, seed):
    """Juniperus virginiana. A dense pointed column of dark scale foliage down to the ground; old ones broaden."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "wilderwild:cypress_leaves", seed); r = t.rng
    H, base, R = {"young": (6, 1, 1.5), "mature": (12, 1, 2.6), "old": (14, 2, 3.4)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2)
    for y in range(base, H):
        f = (y - base) / max(1, H - base); rad = R * (min(1, .65 + 2 * f) * (1 - f ** 1.6)) * r.uniform(.85, 1.1)
        t.leaves((0, y, 0), max(.9, rad), squash=1.6, hole=.05)
    t.leaves((0, H, 0), .9, squash=1, hole=0)
    return t.finish()


# ---- North Texas ---------------------------------------------------------------------------------------------------
def blackjack_oak(form, seed):
    """Quercus marilandica. A scrubby, gnarled oak: several crooked limbs (oak logs, since black bark read as near-black shade) from low on a short bole, the lowest
    ones drooping, under a ragged crown of dense separate clumps."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (6, 1, 2.2), "mature": (9, 2, 3.8), "old": (11, 2, 5.0)}[form]
    H += int(r.integers(0, 2)); trunk(t, fork + 1, thick={"young": 0, "mature": 0, "old": 2}[form])
    n = {"young": 4, "mature": 6, "old": 8}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.6, 1.1); low = i % 3 == 0
        elbow = (math.cos(a) * L * .6, fork + (1 if low else (H - fork) * r.uniform(.4, .7)), math.sin(a) * L * .6)
        b = a + r.choice((-1, 1)) * r.uniform(.5, .9)
        tip = (elbow[0] + math.cos(b) * L * .45, elbow[1] + (-1 if low else r.uniform(1, 2.5)), elbow[2] + math.sin(b) * L * .45)
        t.path((0, fork, 0), elbow, "thin"); t.path(elbow, tip, "thin")
        t.leaves(tip, r.uniform(1.6, 2.2), squash=1.2, hole=.1); t.leaves(elbow, 1.4, squash=1.3, hole=.15)
    t.path((0, fork, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 1.8 if form == "young" else 2.4, squash=1.3, hole=.08)
    return t.finish()


def plains_cottonwood(form, seed):
    """Populus deltoides. A thick pale trunk that forks into a few heavy, steeply rising limbs: a broad, open, billowing
    crown standing alone over the prairie. The one big tree for miles."""
    t = Tree("minecraft:birch_log", "elysium_flora:thin_birch_log", "minecraft:birch_leaves", seed); r = t.rng
    H, fork, R = {"young": (12, 4, 2.8), "mature": (22, 6, 7.0), "old": (26, 7, 9.5)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 2, thick={"young": 0, "mature": 5, "old": 7}[form], flare=form != "young")
    n = {"young": 5, "mature": 8, "old": 10}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.6, 1.05); rise = (H - fork - 4) * r.uniform(.45, 1.0)
        pts = limb(t, fork + i % 3, a, L, rise, thin_from=.4 if form != "young" else 0)
        big = 1.9 if form == "young" else r.uniform(2.6, 3.4)
        t.leaves(pts[3], big, squash=1.15, hole=.14); t.leaves(pts[2], big * .7, squash=1.2, hole=.18)
    t.path((0, fork + 1, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), 2.0 if form == "young" else 3.6, squash=1.1, hole=.12)
    return t.finish()


SPECIES = {f.__name__: f for f in (european_beech, silver_fir, sessile_oak, live_oak, ashe_juniper, bald_cypress)}
SPECIES.update({f.__name__: f for f in (loblolly_pine, longleaf_pine, post_oak, cedar_elm, eastern_red_cedar)})
SPECIES.update({f.__name__: f for f in (blackjack_oak, plains_cottonwood)})
FORMS = ("young", "mature", "old")


# ---- South and West Texas (ecoregions 384, 437, 428) ----------------------------------------------------------------
def coast_live_oak(form, seed):
    """Quercus virginiana with Spanish moss (Tillandsia usneoides): the plateau oak's low spread, hung with grey moss."""
    t = live_oak(form, seed)
    for p in [p for p, k in t.vox.items() if k == "leaf"]:
        q = (p[0], p[1] - 1, p[2])
        if q[1] > 1 and q not in t.vox and noise(q, t.seed + 7) < .14: t.vox[q] = "moss"
    return t


def brush_mesquite(form, seed):
    """Prosopis glandulosa. Several crooked dark stems from one root under a low, wide, thin crown that lets the sky through."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:acacia_leaves", seed); r = t.rng
    H, R, n = {"young": (4, 2.4, 2), "mature": (7, 4.6, 3), "old": (8, 5.8, 4)}[form]; a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.4, .4); L = R * r.uniform(.45, .7); h = H - 1 - int(r.integers(0, 2))
        mid = (math.cos(a) * L * .4, h * .55, math.sin(a) * L * .4); tip = (math.cos(a) * L, h, math.sin(a) * L)
        t.path((0, 0, 0), mid, "thin"); t.path(mid, tip, "thin")
        t.leaves(tip, R * .5, squash=2.1, hole=.28)
        for s in (-1, 1):
            b = a + s * r.uniform(.5, 1.1); e = (tip[0] + math.cos(b) * R * .42, h - r.uniform(.5, 1.6), tip[2] + math.sin(b) * R * .42)
            t.path(tip, e, "thin"); t.leaves(e, R * .36 + .3, squash=1.9, hole=.3)
    return t.finish()


def huisache(form, seed):
    """Vachellia farnesiana. A vase of thin thorny stems from the ground into a dense, round, flat-bottomed crown."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, R, n = {"young": (4, 2.2, 3), "mature": (7, 3.8, 5), "old": (9, 4.6, 6)}[form]; a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = R * r.uniform(.5, .75)
        tip = (math.cos(a) * L, H - 2 + r.uniform(-.5, .5), math.sin(a) * L)
        t.path((0, 0, 0), tip, "thin"); t.leaves(tip, R * .55, squash=1.6, hole=.16)
    t.path((0, 0, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), R * .65, squash=1.5, hole=.14)
    return t.finish()


def sabal_palm(form, seed):
    """Sabal mexicana. A thick bare trunk under a round head of fan leaves, the lowest ones hanging."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "minecraft:jungle_leaves", seed); r = t.rng
    H = {"young": 4, "mature": 9, "old": 13}[form] + int(r.integers(0, 2)); trunk(t, H); a0 = r.uniform(0, 6.28)
    big = 2 if form == "young" else 3
    for ring, (n, up, out) in enumerate([(5, 2, big - 1), (7, 0, big), (6, -2, big - 1)]):
        for i in range(n):
            a = a0 + (i + ring * .5) * 2 * math.pi / n
            e = (math.cos(a) * out, H - 1 + up, math.sin(a) * out); t.path((0, H - 1, 0), e, "thin")
            t.leaves(e, 1.45, squash=1.7, hole=0)
            t.leaves((math.cos(a) * (out + 1), e[1] - (1 if up <= 0 else 0), math.sin(a) * (out + 1)), 1.0, squash=1, hole=.15)
    t.leaves((0, H + 1, 0), 1.6, hole=0)
    return t.finish()


def ocotillo(form, seed):
    """Fouquieria splendens. A small spray of thin, unbranched, leaning canes. One small tuft only, so it stays see-through."""
    t = Tree("minecraft:dark_oak_log", "elysium_flora:thin_dark_oak_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, n = {"young": (2, 3), "mature": (3, 5), "old": (4, 6)}[form]; a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = r.uniform(.9, 1.6) * (H / 3); h = H - int(r.integers(0, 2))
        end = t.path((0, 0, 0), (math.cos(a) * L, h, math.sin(a) * L), "thin")
        q = (end[0], end[1] + 1, end[2])
        if i == 0 and q not in t.vox: t.vox[q] = "leaf"
    return t.finish()


SPECIES.update({f.__name__: f for f in (coast_live_oak, brush_mesquite, huisache, sabal_palm, ocotillo)})
SPECIES.update({f.__name__: f for f in (yellowstone_lodgepole, rocky_subalpine_fir, yellowstone_burn)})


# ---- eastern forests (342, 329, 331, 339) ---------------------------------------------------------------------------
def sugar_maple(form, seed):
    """Acer saccharum. Forest-grown: a straight clear bole under a dense egg of foliage, widest below the middle."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 5, 3.0), "mature": (23, 9, 5.4), "old": (27, 10, 6.8)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 5, thick=8 if form == "old" else 0, flare=form == "old")
    n = {"young": 6, "mature": 11, "old": 14}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 6 - base); L = R * math.sin(math.pi * (.30 + .60 * f)) * r.uniform(.8, 1.05)
        pts = limb(t, y, a0 + i * 2.4, L, 1.5 + L * .5, thin_from=0)
        t.leaves(pts[3], 1.8 if form == "young" else r.uniform(2.2, 2.8), squash=1.1, hole=.07)
        t.leaves(pts[2], 1.5 if form == "young" else 2.1, squash=1.1, hole=.1)
    t.path((0, H - 6, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.2); t.leaves((0, H - 5, 0), 2.8, squash=1.1)
    return t.finish()


def american_beech(form, seed):
    """Fagus grandifolia. Smooth pale-grey trunk, long low limbs held level, foliage in flat separate tiers."""
    t = Tree("terrestria:cypress_log", "elysium_flora:thin_acacia_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, R = {"young": (10, 2, 3.2), "mature": (19, 5, 6.0), "old": (22, 6, 7.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 3, thick=6 if form == "old" else 0, flare=form == "old")
    tiers = {"young": 3, "mature": 4, "old": 5}[form]; a0 = r.uniform(0, 6.28)
    for k in range(tiers):
        f = k / max(1, tiers - 1); y = base + f * (H - 4 - base); L = R * (1 - .5 * f)
        for i in range(3 if form == "young" else 4):
            a = a0 + k * .9 + i * 2 * math.pi / (3 if form == "young" else 4) + r.uniform(-.3, .3); l = L * r.uniform(.75, 1.1)
            tip = (math.cos(a) * l, y + r.uniform(.2, 1.4), math.sin(a) * l); t.path((0, int(y), 0), tip, "thin")
            t.leaves(tip, 2.1 if form == "young" else 2.7, squash=2.4, hole=.06)
            t.leaves((tip[0] * .55, tip[1] + .3, tip[2] * .55), 2.0, squash=2.4, hole=.1)
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 2, 0), 2.2, squash=1.4)
    return t.finish()


def tulip_tree(form, seed):
    """Liriodendron tulipifera. A ruler-straight column, bare for two thirds of its height, under a small high crown:
    the tallest tree of the cove forest."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:acacia_leaves", seed); r = t.rng
    H, base, R = {"young": (15, 7, 2.6), "mature": (27, 16, 4.6), "old": (31, 19, 5.8)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 4, thick={"young": 0, "mature": 12, "old": 19}[form], flare=form != "young")
    n = {"young": 5, "mature": 9, "old": 11}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 5 - base); L = R * (1 - .35 * f) * r.uniform(.8, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, 1 + L * .7, thin_from=0)
        t.leaves(pts[3], 1.8 if form == "young" else r.uniform(2.1, 2.6), squash=1.2, hole=.1)
    t.path((0, H - 5, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 3, 0), 2.4, squash=1.1)
    return t.finish()


def flowering_dogwood(form, seed):
    """Cornus florida. A small understorey tree: two or three slender stems, foliage in shallow level layers."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, R, n = {"young": (5, 2.8, 2), "mature": (8, 3.4, 3), "old": (9, 4.0, 3)}[form]
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0)); a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; lean = 0 if n == 1 else R * .5; h = H - 1 - i
        tip = (math.cos(a) * lean, h, math.sin(a) * lean); mid = (tip[0] * .4, h * .55, tip[2] * .4)
        t.path((0, 0, 0), mid, "thin"); t.path(mid, tip, "thin")
        t.leaves(tip, R * r.uniform(.6, .75), squash=2.3, hole=.1)
        side = (mid[0] + math.cos(a + 1.1) * R * .7, mid[1] + 1, mid[2] + math.sin(a + 1.1) * R * .7)
        t.path(mid, side, "thin"); t.leaves(side, R * .5, squash=2.3, hole=.14)
    return t.finish()


def chestnut_oak(form, seed):
    """Quercus montana. The ridge-top oak: a stout, often leaning bole and a few heavy crooked limbs, the crown
    ragged and one-sided from the wind."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, R = {"young": (8, 3, 2.6), "mature": (15, 5, 5.0), "old": (17, 6, 6.4)}[form]
    H += int(r.integers(-1, 2)); wind = r.uniform(0, 6.28); lean = {"young": .6, "mature": 1.6, "old": 2.2}[form]
    top = (math.cos(wind) * lean, H - 4, math.sin(wind) * lean)
    t.path((0, 0, 0), top, "log" if form != "young" else "thin")
    n = {"young": 4, "mature": 6, "old": 8}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 5 - base); a = a0 + i * 2.4
        L = R * (1.15 if math.cos(a - wind) > 0 else .65) * r.uniform(.8, 1.1)
        root = (top[0] * y / (H - 4), y, top[2] * y / (H - 4))
        tip = (root[0] + math.cos(a) * L, y + r.uniform(1, 3), root[2] + math.sin(a) * L); t.path(root, tip, "thin")
        t.leaves(tip, 2.0 if form == "young" else r.uniform(2.6, 3.3), squash=1.3, hole=.08)
        t.leaves(tuple((u + v) / 2 for u, v in zip(root, tip)), 1.6 if form == "young" else 2.2, squash=1.3, hole=.1)   # hides the limb
    t.leaves((top[0], H - 2, top[2]), 2.0 if form == "young" else 2.8, squash=1.4, hole=.1); t.path(top, (top[0], H - 3, top[2]), "thin")
    return t.finish()


def fraser_fir(form, seed):
    """Abies fraseri. A narrow, sharp spire in dense whorls, the southern Appalachian summit fir."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:fir_leaves", seed); r = t.rng
    H, base, R = {"young": (8, 1, 1.9), "mature": (16, 2, 3.0), "old": (20, 4, 3.4)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2)
    for y in range(base, H - 1):
        f = (y - base) / max(1, H - base); rad = R * (1 - f) ** .8 * (1.0 if (y - base) % 2 == 0 else .62) + .7
        t.leaves((0, y, 0), rad * r.uniform(.9, 1.1), squash=2.6, hole=.06)
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 1.0, hole=0); t.leaves((0, H, 0), .5, hole=0)
    return t.finish()


def wolf_white_oak(form, seed):
    """Quercus alba grown in the open, then swallowed by the wood: a short massive trunk and huge near-level limbs."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (9, 3, 3.2), "mature": (17, 5, 8.0), "old": (20, 5, 10.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 3, thick={"young": 0, "mature": 5, "old": 7}[form], flare=form != "young")
    n = {"young": 5, "mature": 8, "old": 10}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; up = i % 3 == 2; L = R * (.55 if up else 1) * r.uniform(.8, 1.05)
        rise = (H - fork - 4) * (.95 if up else r.uniform(.3, .55))
        pts = limb(t, fork + i % 2, a, L, rise, thin_from=.4 if form != "young" else 0)
        big = 2.0 if form == "young" else r.uniform(2.6, 3.2)
        t.leaves(pts[3], big, squash=1.4, hole=.08); t.leaves(pts[2], big * .8, squash=1.5, hole=.12)
    t.path((0, fork + 2, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 3, 0), 2.2 if form == "young" else 3.6, squash=1.4, hole=.08)
    return t.finish()


def pitch_pine(form, seed):
    """Pinus rigida. A crooked, leaning stem with stiff irregular limbs carrying flat tufts, gaps between them."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base = {"young": (8, 3), "mature": (14, 6), "old": (17, 8)}[form]; H += int(r.integers(-1, 2))
    a = r.uniform(0, 6.28); k = (math.cos(a) * 1.8, H * .55, math.sin(a) * 1.8); top = (k[0] * .3, H - 2, k[2] * .3)
    t.path((0, 0, 0), k, "thin" if form == "young" else "log"); t.path(k, top, "thin")
    n = {"young": 4, "mature": 6, "old": 8}[form]
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 3 - base); b = a + 1 + i * 2.4; L = r.uniform(2, 4.2) * (1 - .35 * f)
        root = (k[0] * min(1, y / k[1]), y, k[2] * min(1, y / k[1])); tip = (root[0] + math.cos(b) * L, y + r.uniform(0, 1.5), root[2] + math.sin(b) * L)
        t.path(root, tip, "thin"); t.leaves(tip, r.uniform(2.0, 2.8), squash=2.1, hole=.1)
    t.leaves((top[0], H - 1, top[2]), 2.6, squash=1.7, hole=.08)
    return t.finish()


def american_sycamore(form, seed):
    """Platanus occidentalis. The white tree of the creek banks: a pale mottled trunk that forks low into a few
    big leaning limbs, bare and bright well up into an open crown."""
    t = Tree("minecraft:birch_log", "elysium_flora:thin_birch_log", "minecraft:birch_leaves", seed); r = t.rng
    H, fork, R = {"young": (12, 4, 2.6), "mature": (23, 6, 6.0), "old": (27, 6, 7.5)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 1, thick={"young": 0, "mature": 4, "old": 6}[form], flare=form != "young")
    n = {"young": 2, "mature": 4, "old": 5}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; L = R * r.uniform(.6, 1.0)
        mid = (math.cos(a) * L * .45, fork + (H - fork) * .45, math.sin(a) * L * .45)
        tip = (math.cos(a) * L, H - 3 - r.uniform(0, 4), math.sin(a) * L)
        t.path((0, fork, 0), mid, "thin"); t.path(mid, tip, "thin")
        t.leaves(tip, r.uniform(2.8, 3.5), squash=1.15, hole=.12); t.leaves(mid, 2.1, squash=1.3, hole=.2)
        side = (mid[0] + math.cos(a + 1.3) * 3, mid[1] + 3, mid[2] + math.sin(a + 1.3) * 3); t.path(mid, side, "thin"); t.leaves(side, 2.0, squash=1.5, hole=.2)
    t.path((0, fork, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), 2.6, squash=1.2, hole=.14)
    return t.finish()
# ---- Gulf coast and Southeast ---------------------------------------------------------------------------------------
def water_tupelo(form, seed):
    """Nyssa aquatica. A hugely swollen butt that narrows fast to a clean straight stem, under a small dense rounded crown."""
    t = Tree("minecraft:mangrove_log", "elysium_flora:thin_mangrove_log", "minecraft:oak_leaves", seed); r = t.rng
    H, butt, R = {"young": (12, 2, 2.6), "mature": (20, 4, 4.2), "old": (23, 6, 5.2)}[form]; H += int(r.integers(-1, 2))
    trunk(t, H - 3, thick=butt, flare=form != "young")
    if form != "young":                                              # corners fill out the bottle-shaped base
        for dx, dz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
            for y in range(int(r.integers(1, butt - 1))): t.log((dx, y, dz)); t.mark_bark((dx, y, dz))
    n = {"young": 5, "mature": 8, "old": 10}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = H * .62 + f * (H * .3); L = R * (1 - .35 * f) * r.uniform(.75, 1.05)
        pts = limb(t, y, a0 + i * 2.4, L, 1 + f * 2, thin_from=0); t.leaves(pts[3], r.uniform(2.0, 2.4), squash=1.4, hole=.12)
    t.leaves((0, H - 1, 0), R * .55, squash=1.2, hole=.1)
    return t.finish()


def slash_pine(form, seed):
    """Pinus elliottii. Straight bole with a short, dense, rounded crown, denser and darker than longleaf."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base, R = {"young": (11, 4, 2.4), "mature": (21, 12, 3.8), "old": (25, 15, 4.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick={"young": 0, "mature": 1, "old": 3}[form])
    n = {"young": 7, "mature": 10, "old": 13}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 3 - base); L = R * math.sin(math.pi * (.3 + .6 * f)) ** .8 * r.uniform(.75, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, .5 + L * .2, thin_from=0); t.leaves(pts[3], r.uniform(1.8, 2.3), squash=1.3, hole=.1)
    t.leaves((0, H - 1, 0), 2.0, squash=1.1, hole=.05)
    return t.finish()


def red_mangrove(form, seed):
    """Rhizophora mangle. Arching prop roots that lift a short trunk clear of the water, under a dense low dome."""
    t = Tree("minecraft:mangrove_log", "elysium_flora:thin_mangrove_log", "minecraft:mangrove_leaves", seed); r = t.rng
    lift, H, R, n = {"young": (2, 5, 2.4, 4), "mature": (3, 8, 4.0, 6), "old": (4, 10, 5.2, 8)}[form]
    H += int(r.integers(0, 2)); a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0)); t.path((0, 0, 0), (0, H - 2, 0), "thin")
    for i in range(n):                                               # roots: out from the trunk, then down to the mud
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = lift * r.uniform(.8, 1.3); y = lift + int(r.integers(-1, 2))
        knee = (math.cos(a) * L * .7, y, math.sin(a) * L * .7)
        t.path((0, y, 0), knee, "thin"); t.path(knee, (math.cos(a) * L, 0, math.sin(a) * L), "thin")
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.45, .75); e = (math.cos(a) * L, H - 2 + r.uniform(-1, .8), math.sin(a) * L)
        t.path((0, max(lift, H - 4), 0), e, "thin"); t.leaves(e, R * .5 + .2, squash=1.5, hole=.1)
    t.leaves((0, H - 1, 0), R * .65, squash=1.5, hole=.08)
    return t.finish()


def ghost_cypress(form, seed):
    """A bald cypress killed by salt water: flared grey stem that thins to a broken top, with a few limbs that leave the
    trunk thick, rise, and thin outward."""
    t = Tree("minecraft:acacia_log", "elysium_flora:thin_acacia_log", "minecraft:spruce_leaves", seed); r = t.rng
    H = {"young": 8, "mature": 13, "old": 18}[form] + int(r.integers(-1, 3)); full = int(H * .65)
    trunk(t, full, thick={"young": 0, "mature": 0, "old": 3}[form], flare=form == "old")
    for y in range(full): t.mark_bark((0, y, 0))
    t.path((0, full - 1, 0), (0, H - 1, 0), "thin")
    a0 = r.uniform(0, 6.28); n = {"young": 2, "mature": 3, "old": 4}[form]
    for i in range(n):
        y = int(H * .45 + (H * .4) * i / n); a = a0 + i * 2.4; L = {"young": 2.2, "mature": 3.5, "old": 4.6}[form] * (1 - .35 * i / n)
        c, sn = math.cos(a), math.sin(a)
        mid = (c * L * .5, y + 1, sn * L * .5); tip = (c * L, y + 1 + L * .35, sn * L)
        t.path((0, y, 0), mid, "snag"); t.path(mid, tip, "thin")
    return t.finish()


def saw_palmetto(form, seed):
    """Serenoa repens. A low clump of stiff fan leaves on creeping stems: no wood shows, and there is sky between fans."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    n = {"young": 2, "mature": 3, "old": 5}[form]; a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    def put(p):
        if p not in t.vox: t.vox[p] = "leaf"
    put((0, 1, 0))                                                # whole blocks read as hedge: keep the clump small and ragged
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.4, .4)
        x, z = round(math.cos(a) * 1.3), round(math.sin(a) * 1.3)
        if x and z: put((x, 0, 0))                                # face-joined steps, or the leaves would decay
        if x or z: put((x, 0, z))
        if r.random() < .35: put((x, 1, z))
    return t.finish()


def cabbage_palm(form, seed):
    """Sabal palmetto. A tall bare trunk and a small head of separate fans with sky between them: some upright, most arching
    out and hanging at the tip."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "biomesoplenty:palm_leaves", seed); r = t.rng
    H, L = {"young": (6, 2), "mature": (12, 3), "old": (17, 3)}[form]; H += int(r.integers(-1, 2))
    t.path((0, 0, 0), (0, H - 1, 0), "log")
    steps = [(1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0), (-1, -1), (0, -1), (1, -1)]
    def put(p):
        if p not in t.vox: t.vox[p] = "leaf"
    for i, (dx, dz) in enumerate(steps):
        diag = dx and dz; n = L - 1 if diag else L; lift = 1 if diag else 0
        x = y = z = 0; y = H - 1 + lift
        if lift: put((0, y, 0))
        for k in range(1, n + 1):
            for ax, d in ((0, dx), (2, dz)):                       # face-joined steps, or the leaves would decay
                if d:
                    if ax == 0: x += d
                    else: z += d
                    put((x, y, z))
            if k == 1 and not diag: put((x, y + 1, z))
        put((x, y - 1, z))
        if not diag and form != "young": put((x, y - 2, z))
    for q in ((0, H, 0), (0, H + 1, 0)): put(q)
    for d in ((1, 0), (-1, 0), (0, 1), (0, -1)): put((d[0], H, d[1]))
    return t.finish()


SPECIES.update({f.__name__: f for f in (water_tupelo, slash_pine, red_mangrove, ghost_cypress, saw_palmetto, cabbage_palm)})


# ---- Southern Rockies and Wyoming Basin (ecoregions 353, 438) --------------------------------------------------------
def engelmann_spruce(form, seed):
    """Picea engelmannii. A dense, very narrow spire with short branches held to near the ground: the dark wall of a
    subalpine stand. Old ones lose their lowest third."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base, R = {"young": (12, 1, 2.3), "mature": (24, 3, 3.2), "old": (31, 8, 3.6)}[form]
    H += int(r.integers(-2, 3)); trunk(t, H - 2, thick=4 if form == "old" else 0)
    for y in range(base, H - 1):
        f = (y - base) / (H - base); skirt = .72 if (y - base) % 3 == 2 else 1.0      # tiers, so the cone is not smooth
        t.leaves((0, y, 0), max(1.0, R * (1 - f) ** .7 * skirt * r.uniform(.88, 1.12)), squash=1.7, hole=.07)
    for y in range(H - 2, H + 2): t.leaves((0, y, 0), .9, squash=1, hole=0)
    return t.finish()


def ponderosa_pine(form, seed):
    """Pinus ponderosa. A thick cinnamon-orange bole, clear for half its height, under an open crown of heavy upturned
    limbs with round needle tufts. Stands are open, with grass between."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R = {"young": (12, 4, 2.8), "mature": (23, 11, 4.8), "old": (28, 13, 6.2)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 3, thick={"young": 0, "mature": 3, "old": 9}[form], flare=form == "old")
    n = {"young": 8, "mature": 10, "old": 13}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 4 - base); L = R * (1 - .55 * f) * r.uniform(.75, 1.15)
        pts = limb(t, y, a0 + i * 2.4, L, 1 + L * .3, thin_from=.35 if form == "old" else 0)
        t.leaves(pts[3], 1.7 if form == "young" else r.uniform(2.0, 2.6), squash=1.5, hole=.12)
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 2, 0), 1.7 if form == "young" else 2.6, squash=1.2, hole=.1)
    return t.finish()


def rocky_mountain_aspen(form, seed):
    """Populus tremuloides. Slim white stems in a tight clone of two or three, bare for most of their height, each with a
    small rounded crown of quivering leaves."""
    t = Tree("minecraft:birch_log", "elysium_flora:thin_birch_log", "minecraft:birch_leaves", seed); r = t.rng
    H, stems, R = {"young": (9, 1, 1.7), "mature": (17, 2, 2.4), "old": (21, 3, 2.7)}[form]
    a0 = r.uniform(0, 6.28); t.log((0, 0, 0)); t.bark.add((0, 0, 0))
    for i in range(stems):
        a = a0 + i * 2.4; d = 0 if i == 0 else r.uniform(2.0, 3.0); h = H - i * int(r.integers(2, 4))
        x, z = round(math.cos(a) * d), round(math.sin(a) * d)
        if i: t.path((0, 0, 0), (x, 0, z), "log")                    # the shared root, at ground level
        t.path((x, 0, z), (x, h - 2, z), "thin")
        for y in range(int(h * .6), h):
            f = (y - h * .6) / (h * .4)
            t.leaves((x + r.uniform(-.5, .5), y, z + r.uniform(-.5, .5)), max(1.0, R * math.sin(math.pi * (.25 + .65 * f))), squash=1.1, hole=.22)
    return t.finish()


def pinyon_pine(form, seed):
    """Pinus edulis. A short, round, bushy pine on a crooked stem, as wide as it is tall; dots dry foothill slopes."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, R = {"young": (4, 1.6), "mature": (7, 2.8), "old": (9, 3.6)}[form]
    lean = (int(r.integers(-1, 2)), int(r.integers(-1, 2)))
    t.log((0, 0, 0)); t.bark.add((0, 0, 0)); top = t.path((0, 0, 0), (lean[0], H - 3, lean[1]), "thin")
    n = {"young": 3, "mature": 6, "old": 8}[form]; a = r.uniform(0, 6.28)
    for i in range(n):                                            # tufts wind up the stem, widest low down
        f = (i + .5) / n; a += 2.4; out = R * .7 * (1 - .55 * f)
        e = (top[0] * f + math.cos(a) * out, 1.4 + f * (H - 3.4), top[2] * f + math.sin(a) * out)
        t.path((round(top[0] * f), int(e[1]), round(top[2] * f)), e, "thin"); t.leaves(e, max(1.4, R * .6), squash=1.05, hole=.14)
    t.leaves((top[0], H - 2, top[2]), max(1.4, R * .55), squash=.95, hole=.1)
    return t.finish()


def utah_juniper(form, seed):
    """Juniperus osteosperma. A squat, gnarled, several-stemmed juniper, as wide as tall, green nearly to the ground: a
    ragged dome of rounded tufts at different heights, with bare dead limbs poking out of the old ones."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "wilderwild:cypress_leaves", seed); r = t.rng
    H, R, n = {"young": (3, 1.2, 3), "mature": (5, 2.2, 4), "old": (7, 2.9, 5)}[form]; a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.bark.add((0, 0, 0))
    t.path((0, 0, 0), (r.uniform(-.6, .6), H - 2, r.uniform(-.6, .6)), "thin")
    t.leaves((0, H - 2, 0), max(1.6, R * r.uniform(.7, .85)), squash=1.0, hole=.14)          # the crown's top, off centre
    for i in range(n):
        a = a0 + (i + r.uniform(-.25, .25)) * 2 * math.pi / n; out = R * r.uniform(.6, .85)
        e = (math.cos(a) * out, max(1, (H - 2) * r.uniform(.3, .75)), math.sin(a) * out)
        t.path((0, 0, 0), e, "thin"); t.leaves(e, max(1.5, R * r.uniform(.55, .8)), squash=1.0, hole=.16)
    if form == "old":
        a = a0 + 1.2; t.path((0, 1, 0), (math.cos(a) * (R + 1), H - 1, math.sin(a) * (R + 1)), "thin")    # dead limb
    return t.finish()


SPECIES.update({f.__name__: f for f in (engelmann_spruce, ponderosa_pine, rocky_mountain_aspen, pinyon_pine, utah_juniper)})


# ---- California and the Great Basin -----------------------------------------------------------------------------
def column(t, h, rad):
    """A round trunk `rad(f)` blocks thick at fraction f of its height, for the giants."""
    for y in range(h):
        r = rad(y / h); R = int(math.ceil(r))
        for x in range(-R, R + 1):
            for z in range(-R, R + 1):
                if (x or z) and x * x + z * z <= r * r: t.log((x, y, z)); t.mark_bark((x, y, z))
    if WARP: t.path((0, 0, 0), (0, h - 1, 0), "log")
    else:
        for y in range(h): t.log((0, y, 0))


def coast_redwood(form, seed):
    """Sequoia sempervirens. A very tall, straight, deeply fluted red trunk, bare for half its height, under a narrow
    ragged crown of short drooping sprays. Drawn at about half the real 90 m."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "terrestria:redwood_leaves", seed); r = t.rng
    t.max_height = 50
    H, base, R, thick = {"young": (18, 5, 2.8, .0), "mature": (38, 18, 4.0, 1.5), "old": (47, 24, 4.8, 2.3)}[form]
    H += int(r.integers(-2, 2))
    column(t, H - 3, lambda f: max(0, thick * (1 - f * 1.1) + (.35 * thick if f < .08 else 0)))
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base); L = R * (1 - .65 * f) * r.uniform(.7, 1.15); a += 2.4
        e = (math.cos(a) * L, y - 1, math.sin(a) * L); t.path((0, int(y), 0), e, "thin")
        t.leaves(e, r.uniform(1.6, 2.1), squash=1.9, hole=.14); t.leaves((e[0] * .5, y, e[2] * .5), 1.5, squash=1.8, hole=.18)
        y += r.uniform(.9, 1.5)
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin")
    for y in range(H - 5, H + 1): t.leaves((0, y, 0), max(.8, (H + 1 - y) * .42), squash=1.5, hole=.08)
    return t.finish()


def giant_sequoia(form, seed):
    """Sequoiadendron giganteum. A massive cinnamon column that barely tapers, then a few huge elbowed limbs holding
    dense rounded clouds of foliage. The thickest tree in the pack."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "terrestria:redwood_leaves", seed); r = t.rng
    t.max_height = 46
    H, base, R, thick = {"young": (19, 4, 3.6, 1.0), "mature": (34, 16, 6.5, 2.4), "old": (41, 21, 8.0, 3.4)}[form]
    H += int(r.integers(-1, 2))
    column(t, H - 5, lambda f: thick * (1 - .45 * f) + (.8 if f < .07 else 0))
    n = {"young": 8, "mature": 9, "old": 11}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 6 - base); L = R * (1 - .45 * f) * r.uniform(.75, 1.1)
        pts = limb(t, y, a0 + i * 2.4, L, 2.0 if form != "young" else 0, thin_from=.4 if form != "young" else 0)
        t.leaves(pts[3], r.uniform(2.2, 3.0) if form != "young" else 1.8, squash=1.35, hole=.08)
    t.path((0, H - 6, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 3, 0), R * .5, squash=1.2, hole=.06)
    return t.finish()


def sugar_pine(form, seed):
    """Pinus lambertiana. The tallest pine: a long clean bole and a flat top of very long level arms that droop at the
    tips with their heavy cones."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 4, 3.5), "mature": (27, 13, 7.0), "old": (32, 16, 9.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick={"young": 0, "mature": 4, "old": 10}[form])
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 2:
        f = (y - base) / (H - base); L = R * (.55 + .45 * math.sin(math.pi * min(1, f * .85 + .15))) * r.uniform(.6, 1.1); a += 2.4
        e = (math.cos(a) * L, y + .5, math.sin(a) * L); t.path((0, int(y), 0), (e[0], e[1], e[2]), "thin")
        t.leaves(e, 2.4, squash=1.9, hole=.08); t.leaves((e[0] * .65, y + .5, e[2] * .65), 1.9, squash=1.9, hole=.1)
        y += r.uniform(1.2, 2.0)
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 2, 0), 2.0, squash=1.5, hole=.1)
    return t.finish()


def bristlecone_pine(form, seed):
    """Pinus longaeva. A short, wind-carved trunk that is mostly bare silver dead wood, with a few tight green tufts on
    one side. Grows alone on high limestone."""
    t = Tree("minecraft:acacia_log", "elysium_flora:thin_acacia_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, n, dead = {"young": (5, 3, 0), "mature": (8, 3, 3), "old": (11, 3, 5)}[form]
    trunk(t, max(2, H // 2), thick=0 if form == "young" else 3, flare=1)
    a0 = r.uniform(0, 6.28)
    for i in range(n):                                              # living side
        a = a0 + r.uniform(-1.0, 1.0); y = H // 2 - 1 + i * (H // 2) / n
        e = (math.cos(a) * r.uniform(1.5, 3.0), y + r.uniform(1, 2), math.sin(a) * r.uniform(1.5, 3.0))
        t.path((0, int(y), 0), e, "thin"); t.leaves(e, r.uniform(1.3, 1.8), squash=1.4, hole=.15)
    for i in range(dead):                                           # bare twisted limbs
        a = a0 + math.pi + r.uniform(-1.3, 1.3); m = (math.cos(a) * 1.5, H * .5 + r.uniform(0, 2), math.sin(a) * 1.5)
        t.path((0, int(H // 2 - 1), 0), m, "dead"); t.path(m, (m[0] + r.uniform(-1, 1), m[1] + r.uniform(1, H * .45), m[2] + r.uniform(-1, 1)), "dead")
    return t.finish()


def joshua_tree(form, seed):
    """Yucca brevifolia. A shaggy trunk that forks and forks again, each crooked arm ending in a fist of stiff spikes."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "terrestria:yucca_palm_leaves", seed); r = t.rng
    H, depth = {"young": (5, 0), "mature": (5, 2), "old": (6, 3)}[form]; H += int(r.integers(0, 2))
    trunk(t, H, thick=0 if form == "young" else 2)

    def arm(p, a, d):
        if d == 0: t.leaves((p[0], p[1] + 1, p[2]), 1.5, squash=.95, hole=.1); return
        for side in (-1, 1):
            b = a + side * r.uniform(.8, 1.5); out = r.uniform(2.0, 3.2)
            q = (p[0] + math.cos(b) * out, p[1] + r.uniform(.5, 1.4), p[2] + math.sin(b) * out)
            top = (q[0], q[1] + r.uniform(1.6, 3.2), q[2])
            t.path(p, q, "thin"); t.path(q, top, "thin"); arm(top, b, d - 1)

    if depth: arm((0, H - 1, 0), r.uniform(0, 6.28), depth)
    else: t.path((0, H - 1, 0), (0, H + 1, 0), "thin"); arm((0, H + 1, 0), 0, 0)
    return t.finish()


def blue_oak(form, seed):
    """Quercus douglasii. A small foothill oak with pale scaly bark, crooked limbs and an open, rounded, blue-green crown."""
    t = Tree("minecraft:acacia_log", "elysium_flora:thin_acacia_log", "minecraft:acacia_leaves", seed); r = t.rng
    H, base, R, n = {"young": (6, 2, 2.2, 3), "mature": (11, 4, 4.5, 5), "old": (13, 4, 5.8, 7)}[form]
    H += int(r.integers(-1, 2)); trunk(t, base + 1, thick={"young": 0, "mature": 2, "old": 4}[form])
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        pts = limb(t, base, a0 + i * 2 * math.pi / n, R * r.uniform(.6, .9), (H - base - 2) * r.uniform(.5, 1.0), thin_from=.35)
        t.leaves(pts[3], max(1.5, R * r.uniform(.4, .55)), squash=1.35, hole=.18)
    t.path((0, base, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 2, 0), max(1.6, R * .5), squash=1.3, hole=.18)
    return t.finish()


def valley_oak(form, seed):
    """Quercus lobata. The largest California oak: a thick short bole, huge arching limbs and a broad high dome with
    weeping outer twigs."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, base, R, n = {"young": (9, 3, 3.5, 4), "mature": (18, 6, 7.5, 7), "old": (22, 6, 10.0, 9)}[form]
    H += int(r.integers(-1, 2)); trunk(t, base + 1, thick={"young": 0, "mature": 4, "old": 7}[form], flare=form == "old")
    a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; pts = limb(t, base - i % 2, a, R * r.uniform(.6, .85), (H - base - 3) * r.uniform(.4, .95))
        t.leaves(pts[3], max(1.8, R * r.uniform(.3, .4)), squash=1.3, hole=.12)
        e = pts[3]; t.leaves((e[0] * 1.15, e[1] - 1.8, e[2] * 1.15), 1.4, squash=.8, hole=.3)   # weeping ends
    t.path((0, base, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), R * .42, squash=1.4, hole=.1)
    return t.finish()


def monterey_cypress(form, seed):
    """Hesperocyparis macrocarpa. Wind-shorn on sea bluffs: leaning bare trunks and flat shelves of dense dark foliage
    swept to one side."""
    t = Tree("terrestria:cypress_log", "elysium_flora:thin_acacia_log", "biomesoplenty:cypress_leaves", seed); r = t.rng
    H, R, n = {"young": (6, 2.5, 2), "mature": (12, 4.5, 4), "old": (15, 6.0, 6)}[form]
    lean = r.uniform(.25, .4); t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    mid = (H * lean * .5, H * .55, 0); top = (H * lean, H - 2, 0)
    t.path((0, 0, 0), mid, "log"); t.path(mid, top, "thin")
    for i in range(n):
        f = i / max(1, n - 1); y = H * .5 + f * (H * .5 - 2); z = r.uniform(-R, R) * .7; x = H * lean * (.4 + .6 * f) + r.uniform(0, R * .6)
        t.path(mid if f < .5 else top, (x, y, z), "thin"); t.leaves((x, y + .5, z), R * r.uniform(.45, .65), squash=2.4, hole=.08)
    t.leaves((top[0] + 1, H - 1, 0), R * .6, squash=2.4, hole=.06)
    return t.finish()


def manzanita(form, seed):
    """Arctostaphylos. A waist-to-head-high shrub of smooth twisting mahogany-red stems with small stiff leaf tufts."""
    t = Tree("minecraft:mangrove_log", "elysium_flora:thin_mangrove_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H, R, n = {"young": (2, 1.0, 2), "mature": (3, 1.8, 4), "old": (4, 2.4, 5)}[form]; a0 = r.uniform(0, 6.28)
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0))
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; m = (math.cos(a) * R * .4, H * .5, math.sin(a) * R * .4)
        e = (math.cos(a + .5) * R, H + r.uniform(-.5, .8), math.sin(a + .5) * R)
        t.path((0, 0, 0), m, "thin"); t.path(m, e, "thin"); t.leaves((e[0], e[1] + .5, e[2]), 1.7, squash=1.2, hole=.12)
    return t.finish()


CALIFORNIA = (coast_redwood, giant_sequoia, sugar_pine, bristlecone_pine, joshua_tree, blue_oak, valley_oak, monterey_cypress, manzanita)
SPECIES.update({f.__name__: f for f in CALIFORNIA})

# ---- Central prairies (ecoregions 388, 392, 387) ---------------------------------------------------------------------
def bur_oak(form, seed):
    """Quercus macrocarpa, open-grown. A short, very thick corky bole and heavy crooked limbs that run out level before
    turning up: a crown much wider than it is tall, the lone tree on a prairie bluff."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (9, 3, 3.0), "mature": (15, 4, 7.0), "old": (18, 5, 9.5)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 1, thick={"young": 0, "mature": 6, "old": 9}[form], flare=form != "young")
    n = {"young": 5, "mature": 7, "old": 9}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.65, 1.05); low = i % 3 == 0
        elbow = (math.cos(a) * L * .65, fork + (1.5 if low else r.uniform(2, (H - fork) * .6)), math.sin(a) * L * .65)
        b = a + r.choice((-1, 1)) * r.uniform(.3, .8)
        tip = (elbow[0] + math.cos(b) * L * .4, elbow[1] + r.uniform(.5, 3), elbow[2] + math.sin(b) * L * .4)
        t.path((0, fork - i % 2, 0), elbow, "thin"); t.path(elbow, tip, "thin")
        big = 1.8 if form == "young" else r.uniform(2.4, 3.1)
        t.leaves(tip, big, squash=1.35, hole=.12); t.leaves(elbow, big * .8, squash=1.4, hole=.15)
    t.path((0, fork, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 3, 0), 2.0 if form == "young" else 3.4, squash=1.25, hole=.1)
    return t.finish()


SPECIES.update({"bur_oak": bur_oak})


# ---- Pacific Northwest -----------------------------------------------------------------------------------------
def coast_douglas_fir(form, seed):
    """Pseudotsuga menziesii var. menziesii. In a stand: a straight, deeply furrowed grey-brown column, bare for half its
    height, under a ragged crown of uneven tiers whose branches dip and lift at the tips. Young ones are green to the ground."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:fir_leaves", seed); r = t.rng
    t.max_height = 46
    H, base, R, thick = {"young": (16, 3, 3.4, 0.0), "mature": (33, 14, 4.8, 1.2), "old": (42, 20, 6.0, 1.9)}[form]
    H += int(r.integers(-2, 2))
    column(t, H - 3, lambda f: max(0, thick * (1 - f * 1.15)))
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base); L = R * (1 - .72 * f) * r.uniform(.65, 1.15); a += 2.4
        e = (math.cos(a) * L, y - (1 if f < .55 and L > 2.5 else 0), math.sin(a) * L)
        t.path((0, int(y), 0), e, "thin")
        t.leaves(e, min(2.3, .8 + L * .33), squash=1.9, hole=.1); t.leaves((e[0] * .55, y, e[2] * .55), 1.5, squash=2, hole=.14)
        y += r.uniform(.75, 1.25)
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin")
    for y in range(H - 5, H + 2): t.leaves((0, y, 0), max(.7, (H + 1 - y) * .4), squash=1.5, hole=.05)
    return t.finish()


def western_hemlock(form, seed):
    """Tsuga heterophylla. A slim straight trunk, fine drooping sprays in a dense narrow cone, and a leading shoot that
    nods over to one side: the mark of a hemlock against the sky."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "terrestria:hemlock_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 2, 3.0), "mature": (25, 7, 4.2), "old": (31, 11, 4.8)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 4, thick=6 if form == "old" else 0)
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 4:
        f = (y - base) / (H - base); L = R * (1 - .7 * f) * r.uniform(.8, 1.1); a += 2.4
        tip = (math.cos(a) * L, y - min(2.0, L * .45), math.sin(a) * L); mid = (tip[0] * .6, y, tip[2] * .6)
        t.path((0, int(y), 0), mid, "thin"); t.leaves(mid, 1.5, squash=1.9, hole=.08); t.leaves(tip, 1.25, squash=1.4, hole=.1)
        y += r.uniform(.7, 1.1)
    a = r.uniform(0, 6.28); bend_at = (0, H - 3, 0); nod = (math.cos(a) * 2, H - 1, math.sin(a) * 2)
    t.path((0, H - 5, 0), bend_at, "thin"); t.path(bend_at, nod, "thin")
    for y in range(H - 5, H - 1): t.leaves((0, y, 0), max(.9, (H - 1 - y) * .5), squash=1.5, hole=.05)
    t.leaves(nod, 1.0, squash=1.2, hole=0); t.leaves((nod[0] * 1.5, H - 2, nod[2] * 1.5), .9, hole=0)
    return t.finish()


def western_red_cedar(form, seed):
    """Thuja plicata. A hugely flared, fluted, stringy red-brown base that tapers fast, long branches that sag and then turn
    up at the ends, and flat drooping sprays. Old trees often carry a second top."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "wilderwild:cypress_leaves", seed); r = t.rng
    H, base, R, thick = {"young": (13, 2, 3.4, 0.0), "mature": (25, 6, 5.2, 1.1), "old": (31, 9, 6.0, 1.8)}[form]
    H += int(r.integers(-1, 2))
    column(t, H - 4, lambda f: max(0, thick * (1 - f * 1.6)) + (.35 * thick if f < .08 else 0))
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base); L = R * (1 - .65 * f) * r.uniform(.75, 1.15); a += 2.4
        low = (math.cos(a) * L * .7, y - min(2.5, L * .45), math.sin(a) * L * .7); up = (math.cos(a) * L, low[1] + 1.2, math.sin(a) * L)
        t.path((0, int(y), 0), low, "thin"); t.path(low, up, "thin")
        t.leaves(low, 1.7, squash=1.4, hole=.08); t.leaves(up, 1.1, squash=1.2, hole=.1); t.leaves((low[0] * .5, y - .5, low[2] * .5), 1.5, squash=1.5, hole=.12)
        y += r.uniform(.9, 1.4)
    t.path((0, H - 5, 0), (0, H - 1, 0), "thin")
    for y in range(H - 5, H + 1): t.leaves((0, y, 0), max(.7, (H + 1 - y) * .42), squash=1.3, hole=.08)
    return t.finish()


def sitka_spruce(form, seed):
    """Picea sitchensis. The big spruce of the fog coast: a buttressed grey trunk and a broad, open cone of stiff level
    boughs in clear tiers, with sky between them."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    t.max_height = 44
    H, base, R, thick = {"young": (15, 2, 4.0, 0.0), "mature": (31, 9, 6.0, 1.4), "old": (40, 14, 7.2, 2.2)}[form]
    H += int(r.integers(-2, 2))
    column(t, H - 3, lambda f: max(0, thick * (1 - f * 1.3)) + (.5 * thick if f < .07 else 0))
    y = base; a0 = r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base); rad = R * (1 - f) ** .7 * r.uniform(.85, 1.1); a0 += 1.3; k = 5 if rad > 3 else 4
        for i in range(k):
            a = a0 + i * 2 * math.pi / k; L = rad * r.uniform(.7, 1.1)
            e = (math.cos(a) * L, y, math.sin(a) * L); t.path((0, y, 0), e, "thin")
            t.leaves(e, 1.5, squash=2.2, hole=.06); t.leaves((e[0] * .6, y, e[2] * .6), max(1.2, L * .3), squash=2.6, hole=.08)
        y += 3 if rad > 3 else 2
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin")
    for y in range(H - 4, H + 2): t.leaves((0, y, 0), max(.7, (H + 1 - y) * .42), squash=1.4, hole=.04)
    return t.finish()


def bigleaf_maple(form, seed):
    """Acer macrophyllum. Several heavy limbs leaving a short trunk low down, arching into a wide open dome of very large
    leaves. In the wet forest the limbs carry thick cushions of moss."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:jungle_leaves", seed); r = t.rng
    H, fork, R = {"young": (10, 3, 3.0), "mature": (17, 4, 6.5), "old": (20, 4, 8.5)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 1, thick={"young": 0, "mature": 3, "old": 4}[form], flare=form != "young")
    n = {"young": 4, "mature": 6, "old": 7}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); L = R * r.uniform(.6, 1.0); rise = (H - fork - 3) * r.uniform(.6, 1.0)
        pts = limb(t, fork + i % 2, a, L, rise, thin_from=.7 if form != "young" else 0)
        big = {"young": 2.0, "mature": 2.8, "old": 3.1}[form]
        t.leaves(pts[3], big, squash=1.4, hole=.12); t.leaves((pts[3][0], pts[3][1] - 2, pts[3][2]), big * .6, hole=.3)
        if form != "young":
            b = a + (1 if i % 2 else -1) * .8; e = (pts[2][0] + math.cos(b) * L * .45, pts[2][1] + 2, pts[2][2] + math.sin(b) * L * .45)
            t.path(pts[2], e, "thin"); t.leaves(e, big * .8, hole=.14)
    t.path((0, fork, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), 2.6 if form != "young" else 2.0, hole=.1)
    return t.finish()


def red_alder(form, seed):
    """Alnus rubra. A straight pale grey-white stem, often two or three together, with a narrow rounded crown: the quick
    tree of stream banks, slides and old clearings."""
    t = Tree("minecraft:birch_log", "elysium_flora:thin_birch_log", "minecraft:oak_leaves", seed); r = t.rng
    H, stems, R = {"young": (9, 1, 1.8), "mature": (16, 2, 2.6), "old": (20, 3, 3.0)}[form]
    a0 = r.uniform(0, 6.28); t.log((0, 0, 0)); t.bark.add((0, 0, 0))
    for i in range(stems):
        a = a0 + i * 2.4; h = H - i * int(r.integers(2, 5)) + int(r.integers(-1, 2)); d = 0 if i == 0 else 1.8
        x, z = round(math.cos(a) * d), round(math.sin(a) * d)
        if i: t.path((0, 0, 0), (x, 0, z), "log")
        top = (x + (math.cos(a) * 1.8 if i else 0), h - 2, z + (math.sin(a) * 1.8 if i else 0))
        t.path((x, 0, z), top, "thin")
        for y in range(int(h * .5), h + 1):
            f = (y - h * .5) / (h * .5); cx, cz = x + (top[0] - x) * y / h, z + (top[2] - z) * y / h
            t.leaves((cx + r.uniform(-.7, .7), y, cz + r.uniform(-.7, .7)), max(1.0, R * math.sin(math.pi * (.2 + .7 * f))), squash=1.1, hole=.16)
    return t.finish()


def oregon_white_oak(form, seed):
    """Quercus garryana. A short stout pale-grey trunk, crooked limbs, and a dense rounded crown about as wide as the tree
    is tall, standing alone in grass."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_acacia_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (8, 2, 2.8), "mature": (15, 4, 6.0), "old": (18, 4, 8.0)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 2, thick={"young": 0, "mature": 4, "old": 6}[form], flare=form != "young")
    n = {"young": 5, "mature": 9, "old": 11}[form]; a0 = r.uniform(0, 6.28); span = H - fork - 2
    for i in range(n):
        f = (i % 3) / 2; a = a0 + i * 2.4; L = R * (1 - .4 * f) * r.uniform(.75, 1.05)
        pts = limb(t, fork + i % 2, a, L * .9, span * (.3 + .65 * f) + r.uniform(-1, 1), thin_from=.7 if form == "old" else .4 if form == "mature" else 0)
        big = {"young": 2.0, "mature": 2.6, "old": 3.0}[form]
        t.leaves(pts[3], big, squash=1.35, hole=.08); t.leaves(pts[2], big * .7, squash=1.4, hole=.14)
    t.path((0, fork, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 3, 0), 3.0 if form != "young" else 2.2, squash=1.3, hole=.08)
    return t.finish()


def western_larch(form, seed):
    """Larix occidentalis. A tall, clean orange-brown pole with a short, narrow, airy crown of light soft needles high up.
    It drops them in autumn after turning gold."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "minecraft:birch_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 3, 2.4), "mature": (27, 12, 3.2), "old": (33, 18, 3.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick=5 if form == "old" else 0, flare=form == "old")
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 2:
        f = (y - base) / (H - base); L = R * (1 - .65 * f) * r.uniform(.65, 1.15); a += 2.4
        e = (math.cos(a) * L, y, math.sin(a) * L); t.path((0, int(y), 0), e, "thin")
        t.leaves(e, 1.9, squash=1.7, hole=.14); t.leaves((e[0] * .5, y, e[2] * .5), 1.3, squash=1.8, hole=.2)
        y += r.uniform(.7, 1.1)
    t.path((0, H - 3, 0), (0, H, 0), "thin")
    for y in range(H - 3, H + 2): t.leaves((0, y, 0), max(.7, (H + 1 - y) * .4), squash=1.3, hole=.1)
    return t.finish()


def interior_douglas_fir(form, seed):
    """Pseudotsuga menziesii var. glauca. The dry-side Douglas fir: shorter and bluer than the coast tree, a full ragged
    cone that keeps its branches low in open stands."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base, R = {"young": (11, 1, 3.0), "mature": (22, 5, 4.8), "old": (29, 9, 5.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 3, thick={"young": 0, "mature": 3, "old": 8}[form], flare=form == "old")
    y, a = float(base), r.uniform(0, 6.28)
    while y < H - 3:
        f = (y - base) / (H - base); L = R * (1 - .75 * f) * r.uniform(.65, 1.2); a += 2.4
        e = (math.cos(a) * L, y - (.5 if L > 3 else 0), math.sin(a) * L); t.path((0, int(y), 0), e, "thin")
        t.leaves(e, 1.5 + L * .12, squash=1.7, hole=.1); t.leaves((e[0] * .5, y, e[2] * .5), 1.4, squash=1.9, hole=.12)
        y += r.uniform(.7, 1.1)
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin")
    for y in range(H - 5, H + 2): t.leaves((0, y, 0), max(.7, (H + 1 - y) * .42), squash=1.4, hole=.05)
    return t.finish()


SPECIES.update({f.__name__: f for f in (coast_douglas_fir, western_hemlock, western_red_cedar, sitka_spruce, bigleaf_maple,
                                        red_alder, oregon_white_oak, western_larch, interior_douglas_fir)})


# ---- accents: the occasional odd tree --------------------------------------------------------------------------------
# A species in ACCENTS gets two extra "rare" models (about 1 tree in 10, gen_assets.FORM_WEIGHTS): a mature or old tree
# from its own function with one or two of the edits below. The other models are untouched. See README "Accents".
def leaf_list(t):
    return sorted(p for p, k in t.vox.items() if k == "leaf")


def heading(p, a):
    """Angle between the block's compass bearing from the trunk and a, 0..pi."""
    return abs((math.atan2(p[2], p[0]) - a + math.pi) % (2 * math.pi) - math.pi)


def depth_tone(t):
    """Sunlit top of every leaf column, shaded interior: the crown reads in layers."""
    top = {}
    for p in leaf_list(t):
        if p[1] > top.get((p[0], p[2]), -1): top[(p[0], p[2])] = p[1]
        if all(t.vox.get((p[0] + d[0], p[1] + d[1], p[2] + d[2])) for d in DIRS.values()): t.tone[p] = 2
    for (x, z), y in top.items(): t.tone[(x, y, z)] = 1


def turned_limb(t, block=YELLOW, width=1.0, chance=.9):
    """One side of the upper crown on a second leaf block: a limb that has turned early."""
    a = t.rng.uniform(-math.pi, math.pi); ys = [p[1] for p in leaf_list(t)]; low = min(ys) + (max(ys) - min(ys)) * .25
    for p in leaf_list(t):
        if p[1] >= low and heading(p, a) < width and noise(p, t.seed + 11) < chance: t.alt[p] = block


def flower_clumps(t, block=YELLOW, chance=.3, cell=2):
    """Clumps of a second leaf block over the outside of the crown: bloom or fruit."""
    for p in leaf_list(t):
        open_air = any(not t.vox.get((p[0] + d[0], p[1] + d[1], p[2] + d[2])) for d in DIRS.values())
        if open_air and noise(tuple(v // cell for v in p), t.seed + 13) < chance: t.alt[p] = block


def hanging_moss(t, chance=.3, block="moss"):
    """Single strands under the crown (Spanish moss)."""
    for p in leaf_list(t):
        q = (p[0], p[1] - 1, p[2])
        if q[1] > 1 and q not in t.vox and noise(q, t.seed + 7) < chance: t.vox[q] = block


def limb_moss(t, chance=.55):
    """Cushions of epiphytic moss lying along the tops of the limbs, as in the Olympic rain forest."""
    for p in [p for p, k in t.vox.items() if k in ("log", "thin") and p[1] > 2 and (p[0] or p[2])]:
        q = (p[0], p[1] + 1, p[2])
        if t.vox.get(q, "leaf") == "leaf" and noise(q, t.seed + 11) < chance: t.vox[q] = "carpet"


def dead_limbs(t, strip=1.25, twigs=3):
    """Stag-headed, as photos of real oaks show it: not new poles, but the tree's own upper limbs on one side gone bare.
    Their leaves drop, the same wood turns grey, and each end breaks into short forked twigs where its leaf clump was."""
    ls = leaf_list(t); ys = [p[1] for p in ls]; mid = min(ys) + (max(ys) - min(ys)) * .4
    wood = sorted(p for p, k in t.vox.items() if k in ("log", "thin"))
    far = [p for p in wood if p[1] > mid and math.hypot(p[0], p[2]) >= 2]
    a = max((math.atan2(p[2], p[0]) for p in far), key=lambda a: sum(heading(q, a) < strip for q in far))   # the side with most limb
    gone = lambda p: p[1] > mid and math.hypot(p[0], p[2]) >= 2 and heading(p, a) < strip
    bare = [p for p in wood if gone(p)]
    for p in bare: t.vox[p] = "dead"                                 # all thin: full blocks side by side read as slabs
    near = np.array(bare, float)
    for p in leaf_list(t):
        if gone(p) or np.linalg.norm(near - p, axis=1).min() < 2: del t.vox[p]
    ends = [p for p in bare if sum(t.vox.get((p[0] + d[0], p[1] + d[1], p[2] + d[2])) in WOOD for d in DIRS.values()) == 1]
    for p in sorted(ends, key=lambda p: (-math.hypot(p[0], p[2]) - p[1], p))[:twigs]:
        out = np.array((int(np.sign(p[0])), 0, 0) if abs(p[0]) >= abs(p[2]) else (0, 0, int(np.sign(p[2]))))
        p = np.array(p); t.path(p, p + out + np.array((0, 1, 0)), "dead")   # one crooked tip, no candelabra


# ---- Northern Rockies (ecoregion 361) --------------------------------------------------------------------------------
def western_white_pine(form, seed):
    """Pinus monticola. A tall, straight grey bole, bare far up, under short level limbs set in open tiers with sky
    between them; the top tiers reach furthest on one side, the flag shape of a ridge pine."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 3, 2.6), "mature": (26, 10, 4.4), "old": (31, 15, 5.2)}[form]
    H += int(r.integers(-2, 2)); trunk(t, H - 1, thick=3 if form == "old" else 0)
    a0 = r.uniform(0, 6.28); y = base; tier = 0
    while y < H - 3:
        f = (y - base) / (H - base)
        for i in range(3):
            L = R * (1 - .6 * f) * r.uniform(.7, 1.2); pts = limb(t, y, a0 + tier * 1.3 + i * 2.1, L, .6, thin_from=0)
            t.leaves(pts[2], 1.3, squash=2.2, hole=.1); t.leaves(pts[3], 1.8, squash=2.0, hole=.1)
        y += 3; tier += 1
    for y in range(H - 3, H + 1): t.leaves((0, y, 0), 1.6 if y < H - 1 else .9, squash=1.4, hole=.05)
    return t.finish()


SPECIES["western_white_pine"] = western_white_pine


def snag(t, keep=.04):
    """A standing dead conifer (balsam woolly adelgid kill): needles gone, grey stem and broken branch stubs."""
    for p in leaf_list(t):
        if noise(p, t.seed + 17) >= keep: del t.vox[p]
    H = max(p[1] for p in t.vox) + 1
    for p in [p for p, k in t.vox.items() if k == "log"]: del t.vox[p]; t.bark.discard(p)
    t.path((0, 0, 0), (0, H + 2, 0), "dead")
    for y in range(int(H * .35), H, 2):
        a = y * 2.4; L = max(1, (H - y) * .25)
        t.path((0, y, 0), (math.cos(a) * L, y, math.sin(a) * L), "dead")


# ---- New England and the Northeast (338, 328, 334, 347) ------------------------------------------------------------
def northern_red_maple(form, seed):
    """Acer rubrum. A short bole that splits into several steep stems under a narrow, dense crown. Its own leaf block,
    so it can turn scarlet beside an orange sugar maple."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:dark_oak_leaves", seed); r = t.rng
    H, fork, R = {"young": (10, 3, 2.4), "mature": (19, 5, 4.4), "old": (22, 6, 5.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, fork + 1, thick=4 if form == "old" else 0)
    n = {"young": 3, "mature": 5, "old": 6}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2.4; L = R * r.uniform(.65, 1.0); top = H - 2 - int(r.integers(0, 4))
        mid = (math.cos(a) * L * .55, fork + (top - fork) * .55, math.sin(a) * L * .55)
        tip = (math.cos(a) * L, top, math.sin(a) * L)
        t.path((0, fork, 0), mid, "thin"); t.path(mid, tip, "thin")
        t.leaves(tip, 1.9 if form == "young" else r.uniform(2.3, 2.9), squash=.95, hole=.08)
        t.leaves(mid, 1.6 if form == "young" else 2.4, squash=1.0, hole=.1)
    t.path((0, fork, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.0 if form == "young" else 2.7, squash=.9)
    return t.finish()


def northern_paper_birch(form, seed):
    """Betula papyrifera. A bare white stem, often slightly bent, under a small open crown of upswept twigs."""
    t = Tree("minecraft:birch_log", "elysium_flora:thin_birch_log", "minecraft:birch_leaves", seed); r = t.rng
    H, base, R = {"young": (10, 4, 2.0), "mature": (18, 8, 3.4), "old": (21, 9, 4.2)}[form]; H += int(r.integers(-1, 2))
    a = r.uniform(0, 6.28); bow = {"young": .5, "mature": 1.4, "old": 1.8}[form]
    k = (math.cos(a) * bow, H * .5, math.sin(a) * bow); top = (k[0] * .6, H - 3, k[2] * .6)
    t.path((0, 0, 0), k, "log" if form != "young" else "thin"); t.path(k, top, "log" if form == "old" else "thin")
    n = {"young": 5, "mature": 8, "old": 10}[form]
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 4 - base); b = a + i * 2.4; L = R * (1 - .3 * f) * r.uniform(.8, 1.1)
        root = (k[0] * min(1, y / k[1]), y, k[2] * min(1, y / k[1]))
        tip = (root[0] + math.cos(b) * L, y + r.uniform(1, 2.5), root[2] + math.sin(b) * L)
        t.path(root, tip, "thin"); t.leaves(tip, 1.7 if form == "young" else r.uniform(2.0, 2.5), squash=1.1, hole=.16)
    t.path(top, (top[0], H - 1, top[2]), "thin"); t.leaves((top[0], H - 2, top[2]), 2.0, squash=.9, hole=.12)
    return t.finish()


def northern_black_cherry(form, seed):
    """Prunus serotina. Forest-grown Allegheny cherry: a long, dark, scaly bole, slightly crooked, with a small crown
    held very high."""
    t = Tree("minecraft:cherry_log", "elysium_flora:thin_cherry_log", "minecraft:oak_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 7, 2.2), "mature": (24, 14, 3.6), "old": (28, 16, 4.6)}[form]; H += int(r.integers(-1, 2))
    a = r.uniform(0, 6.28); k = (math.cos(a) * .9, H * .4, math.sin(a) * .9); top = (0, H - 4, 0)
    t.path((0, 0, 0), k, "log" if form != "young" else "thin"); t.path(k, top, "log" if form != "young" else "thin")
    if form == "old":
        for y in range(5): t.log((1, y, 0)); t.mark_bark((1, y, 0))
    n = {"young": 4, "mature": 7, "old": 9}[form]
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 5 - base); b = a + i * 2.4; L = R * r.uniform(.75, 1.1)
        tip = (math.cos(b) * L, y + r.uniform(1.5, 3), math.sin(b) * L); t.path((0, int(y), 0), tip, "thin")
        t.leaves(tip, 1.7 if form == "young" else r.uniform(2.1, 2.7), squash=1.25, hole=.1)
    t.path(top, (0, H - 1, 0), "thin"); t.leaves((0, H - 2, 0), 2.3, squash=1.1)
    return t.finish()


def acadian_red_spruce(form, seed):
    """Picea rubens. A dense dark cone on a straight stem, ragged in its whorls, ending in a sharp leader."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base, R = {"young": (9, 1, 2.2), "mature": (20, 4, 3.6), "old": (25, 7, 4.2)}[form]; H += int(r.integers(-1, 2))
    trunk(t, H - 3, thick=3 if form == "old" else 0)
    y, i = base, 0
    while y < H - 2:
        f = (y - base) / max(1, H - base); rad = R * (1 - f) ** .7 * r.uniform(.8, 1.15) * (1.0 if i % 2 == 0 else .7) + .8
        t.leaves((0, y, 0), rad, squash=2.4, hole=.14); y += 1; i += 1
    t.path((0, H - 4, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 1.0, hole=0); t.leaves((0, H, 0), .5, hole=0)
    return t.finish()


def atlantic_white_cedar(form, seed):
    """Chamaecyparis thyoides. The swamp cedar of the pine barrens: very narrow, dense dark columns on bare grey stems,
    standing close together."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "wilderwild:cypress_leaves", seed); r = t.rng
    H, base, R = {"young": (8, 2, 1.7), "mature": (17, 7, 2.6), "old": (21, 9, 3.1)}[form]; H += int(r.integers(-1, 2))
    trunk(t, H - 2)
    for y in range(base, H - 1):
        f = (y - base) / max(1, H - base); rad = R * (.55 + .45 * math.sin(math.pi * min(1, f * 1.3))) * (1 - f * .45) * r.uniform(.85, 1.1)
        t.leaves((0, y, 0), rad + .3, squash=1.8, hole=.08)
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 1.0, hole=0)
    return t.finish()


def bear_oak(form, seed):
    """Quercus ilicifolia, the pine barrens' scrub oak: a waist-to-head-high tangle of crooked stems."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, R, n = {"young": (3, 1.4, 2), "mature": (5, 2.4, 4), "old": (6, 3.0, 5)}[form]
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0)); a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; L = R * r.uniform(.6, 1.1)
        mid = (math.cos(a + .5) * L * .5, H * .4, math.sin(a + .5) * L * .5); tip = (math.cos(a) * L, H - 1 - int(r.integers(0, 2)), math.sin(a) * L)
        t.path((0, 0, 0), mid, "thin"); t.path(mid, tip, "thin"); t.leaves(tip, r.uniform(1.3, 1.9), squash=1.4, hole=.18)
    return t.finish()


# species -> (form it starts from, the edits)
ACCENTS = {
    "bald_cypress": ("mature", [depth_tone, lambda t: hanging_moss(t, .45)]),
    "plains_cottonwood": ("mature", [turned_limb]),
    "post_oak": ("old", [dead_limbs]),
    "huisache": ("old", [flower_clumps]),
    "utah_juniper": ("old", [dead_limbs]),                                           # the bleached snags of canyon rims
    "rocky_mountain_aspen": ("mature", [turned_limb]),                      # one clone limb turning before the rest
    "giant_sequoia": ("old", [lambda t: dead_limbs(t, strip=.9, twigs=1)]),       # snag tops and fire scars of old giants
    "manzanita": ("mature", [lambda t: flower_clumps(t, "minecraft:flowering_azalea_leaves", chance=.3, cell=1)]),
    "blue_oak": ("old", [dead_limbs]),                                      # drought kill

    "bur_oak": ("old", [dead_limbs]),            # stag-headed after drought or lightning

    "utah_juniper": ("old", [dead_limbs]),                                   # the bleached snags of canyon rims
    "rocky_mountain_aspen": ("mature", [turned_limb]),                      # one clone limb turning before the rest

    "sugar_maple": ("mature", [lambda t: turned_limb(t, "biomesoplenty:orange_autumn_leaves", 1.2)]),   # one limb turns early
    "tulip_tree": ("mature", [flower_clumps]),                                        # yellow tulip flowers in May
    "flowering_dogwood": ("mature", [lambda t: flower_clumps(t, "biomesoplenty:snowblossom_leaves", .35)]),   # white bracts
    "fraser_fir": ("mature", [snag]),
    "acadian_red_spruce": ("mature", [snag]),                                         # budworm-killed spars
    "northern_paper_birch": ("old", [dead_limbs]),
    "eastern_white_pine": ("old", [dead_limbs]),
    "red_pine": ("mature", [depth_tone]),
    "jack_pine": ("old", [dead_limbs]),
    "black_spruce": ("mature", [snag]),
    "wolf_white_oak": ("old", [dead_limbs]),
    "eastern_redbud": ("mature", [lambda t: flower_clumps(t, "minecraft:flowering_azalea_leaves", .5)]),   # pink pods and late bloom
    "bluff_cedar": ("old", [dead_limbs]),                                             # half-dead ancients
    "western_red_cedar": ("old", [lambda t: dead_limbs(t, strip=.9, twigs=2)]),    # the bleached spike tops of old cedars
    "bigleaf_maple": ("mature", [limb_moss]),
}


def rare(species, seed):
    form, edits = ACCENTS[species]; t = SPECIES[species](form, seed)
    for edit in edits: edit(t)
    return t.finish()


SPECIES.update({f.__name__: f for f in (sugar_maple, american_beech, tulip_tree, flowering_dogwood, chestnut_oak,
                                        fraser_fir, wolf_white_oak, pitch_pine, american_sycamore)})
# ---- moss-hung trees of the Southeast --------------------------------------------------------------------------------
def mossy(t, chance=.42, long=.45):
    """Spanish moss under the whole crown, some strands two or three blocks long."""
    hanging_moss(t, chance)
    for p in sorted(p for p, k in t.vox.items() if k == "moss"):
        for d in (1, 2):
            q = (p[0], p[1] - d, p[2])
            if q[1] <= 1 or q in t.vox or noise(q, t.seed + 17) >= long / d: break
            t.vox[q] = "moss"
    return t


def mossy_live_oak(form, seed): return mossy(coast_live_oak(form, seed))
def mossy_cypress(form, seed): return mossy(bald_cypress(form, seed), .3, .3)


SPECIES.update({f.__name__: f for f in (mossy_live_oak, mossy_cypress)})
SPECIES.update({f.__name__: f for f in (northern_red_maple, northern_paper_birch, northern_black_cherry, acadian_red_spruce,
                                        atlantic_white_cedar, bear_oak)})


# ---- Ozarks and interior hardwoods (ecoregions 336, 340, 341) -------------------------------------------------------
def ozark_shortleaf_pine(form, seed):
    """Pinus echinata. A straight, clean bole with a short, open, oval crown high up: the pine of the Ouachita ridges."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R = {"young": (10, 4, 2.4), "mature": (20, 12, 3.8), "old": (25, 15, 4.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick=3 if form == "old" else 0)
    n = {"young": 5, "mature": 7, "old": 9}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 3 - base); a = a0 + i * 2.4; L = R * (1 - .45 * f) * r.uniform(.75, 1.1)
        tip = (math.cos(a) * L, y + r.uniform(0, 1.5), math.sin(a) * L); t.path((0, y, 0), tip, "thin")
        t.leaves(tip, r.uniform(1.8, 2.5), squash=1.6, hole=.12)
    t.leaves((0, H - 1, 0), 2.2, squash=1.3, hole=.08)
    return t.finish()


def eastern_redbud(form, seed):
    """Cercis canadensis. A small edge tree: a few slanting stems from low down under a wide, rounded, shallow crown."""
    t = Tree("minecraft:dark_oak_log", "elysium_flora:thin_dark_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, R, n = {"young": (5, 2.4, 2), "mature": (8, 3.8, 3), "old": (9, 4.8, 4)}[form]
    t.log((0, 0, 0)); t.mark_bark((0, 0, 0)); a0 = r.uniform(0, 6.28)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n; L = R * r.uniform(.55, .85); h = H - 2 - r.uniform(0, 1.2)
        mid = (math.cos(a) * L * .35, h * .5, math.sin(a) * L * .35); tip = (math.cos(a) * L, h, math.sin(a) * L)
        t.path((0, 0, 0), mid, "thin"); t.path(mid, tip, "thin"); t.leaves(tip, R * r.uniform(.55, .7), squash=1.7, hole=.1)
    t.path((0, 0, 0), (0, H - 3, 0), "thin"); t.leaves((0, H - 2, 0), R * .65, squash=1.6, hole=.08)
    return t.finish()


def bluff_cedar(form, seed):
    """Juniperus virginiana on a bluff edge. Centuries old and dwarfed: a thick bole that leans out and turns, with a
    few dense tufts of dark foliage on crooked limbs."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "wilderwild:cypress_leaves", seed); r = t.rng
    H, lean, n = {"young": (6, 1.0, 3), "mature": (9, 2.6, 4), "old": (11, 4.0, 6)}[form]
    a = r.uniform(0, 6.28); d = (math.cos(a), math.sin(a))
    knee = (d[0] * lean * .9, H * .4, d[1] * lean * .9); top = (d[0] * lean * .5 - d[1], H - 1, d[1] * lean * .5 + d[0])
    t.path((0, 0, 0), knee, "thin" if form == "young" else "log"); t.path(knee, top, "thin")
    for i in range(n):
        f = i / max(1, n - 1); b = a + i * 2.4; L = r.uniform(1.8, 3.6)
        root = tuple(u + (v - u) * f for u, v in zip(knee, top))
        tip = (root[0] + math.cos(b) * L, root[1] + r.uniform(0, 1.5), root[2] + math.sin(b) * L); t.path(root, tip, "thin")
        t.leaves(tip, r.uniform(1.4, 2.1), squash=1.5, hole=.12)
    t.leaves((top[0], H - 1, top[2]), 1.8, squash=1.3, hole=.08)
    return t.finish()


SPECIES.update({f.__name__: f for f in (ozark_shortleaf_pine, eastern_redbud, bluff_cedar)})


# ---- Western Great Lakes and the Canadian Shield (ecoregions 343, 344, 377) -----------------------------------------
def eastern_white_pine(form, seed):
    """Pinus strobus. The tree that stands above the northwoods: a tall straight bole and separate level tiers of soft
    plumes with sky between them, longer on the lee (east) side from the prevailing west wind."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R = {"young": (13, 3, 3.2), "mature": (27, 11, 5.4), "old": (32, 14, 6.8)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick={"young": 0, "mature": 3, "old": 8}[form], flare=form == "old")
    y, a, i = base, r.uniform(0, 6.28), 0
    while y < H - 3:
        f = (y - base) / (H - base)
        for k in range(2 if form == "young" else 3):
            b = a + k * 2.2 + r.uniform(-.4, .4)
            L = R * (1 - .65 * f) * r.uniform(.7, 1.0) * (1 + .3 * math.cos(b))     # flagged: the east side is longer
            tip = (math.cos(b) * L, y + (1 if L > 3 else 0), math.sin(b) * L)
            if L >= 1.5: t.path((0, y, 0), tip, "thin")
            t.leaves(tip, max(1.4, L * .38), squash=2.4, hole=.08); t.leaves((tip[0] * .62, y, tip[2] * .62), max(1.2, L * .3), squash=2.6, hole=.1)
        y += 3 if form != "young" else 2; a += 1.9; i += 1
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin")
    t.leaves((.6, H - 2, 0), 2.2 if form != "young" else 1.4, squash=1.8, hole=.06); t.leaves((0, H, 0), 1.0, hole=0)
    return t.finish()


def red_pine(form, seed):
    """Pinus resinosa. A clean reddish pole and a compact oval crown of dense needle tufts high up; plantation-straight."""
    t = Tree("terrestria:redwood_log", "elysium_flora:thin_jungle_log", "biomesoplenty:pine_leaves", seed); r = t.rng
    H, base, R = {"young": (11, 4, 2.6), "mature": (20, 11, 3.8), "old": (24, 14, 4.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 2, thick=4 if form == "old" else 0)
    n = {"young": 7, "mature": 9, "old": 12}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); L = R * math.sin(math.pi * (.3 + .6 * f)) * r.uniform(.8, 1.1)
        pts = limb(t, base + f * (H - 3 - base), a0 + i * 2.4, L, .8 + L * .25, thin_from=0)
        t.leaves(pts[3], r.uniform(1.8, 2.3), squash=1.3, hole=.08)
    t.path((0, H - 3, 0), (0, H - 1, 0), "thin"); t.leaves((0, H - 1, 0), 2.1, squash=1.1, hole=.06)
    return t.finish()


def jack_pine(form, seed):
    """Pinus banksiana. A small scraggly pine of sand and bare rock: a bent stem, short irregular limbs, thin tufts and
    dead stubs left below the crown."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base = {"young": (6, 2), "mature": (12, 5), "old": (15, 7)}[form]; H += int(r.integers(-1, 2))
    a = r.uniform(0, 6.28); knee = (math.cos(a) * 1.2, H * .5, math.sin(a) * 1.2); top = (math.cos(a + 2) * .8, H - 2, math.sin(a + 2) * .8)
    t.path((0, 0, 0), knee, "thin"); t.path(knee, top, "thin")
    n = {"young": 4, "mature": 6, "old": 7}[form]
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 3 - base); b = a + i * 2.4; L = r.uniform(1.6, 3.4) * (1 - .35 * f)
        at = (knee[0] * min(1, y / knee[1]), y, knee[2] * min(1, y / knee[1])); tip = (at[0] + math.cos(b) * L, y + r.uniform(-.5, 1.2), at[2] + math.sin(b) * L)
        t.path(at, tip, "thin"); t.leaves(tip, r.uniform(1.3, 1.9), squash=1.6, hole=.22)
    t.leaves((top[0], H - 1, top[2]), 1.8, squash=1.4, hole=.15)
    if form != "young":
        for y in (base - 1, base - 3):
            if y > 1: t.path((0, y, 0), (math.cos(a + y) * 1.6, y, math.sin(a + y) * 1.6), "dead")
    return t.finish()


def black_spruce(form, seed):
    """Picea mariana. The bog spruce: a very thin ragged spire, short drooping branches, and a dense club of growth at
    the very top."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "minecraft:spruce_leaves", seed); r = t.rng
    H, base = {"young": (7, 1), "mature": (14, 2), "old": (19, 5)}[form]; H += int(r.integers(-2, 3))
    t.path((0, 0, 0), (0, H - 2, 0), "thin")
    for y in range(base, H - 3):
        f = (y - base) / max(1, H - base)
        rad = (1.9, 1.2, 1.45)[y % 3] * (1 - .25 * f) * r.uniform(.9, 1.15)
        t.leaves((0, y, 0), max(1.0, rad), squash=2.0, hole=.22)
    t.leaves((0, H - 2, 0), 1.8, squash=1.0, hole=.05); t.leaves((0, H, 0), .9, squash=1, hole=0)
    return t.finish()


# the next two are copied unchanged from the New England branch, so both branches name one model
SPECIES.update({f.__name__: f for f in (eastern_white_pine, red_pine, jack_pine, black_spruce)})


# ---- shape variants -------------------------------------------------------------------------------------------------
# Like vanilla's oak, fancy oak and leaning forms: each species in SHAPES gets two models of each listed habit, built by
# its own function with the coordinates bent. The plain forms stay the most common (gen_assets.FORM_WEIGHTS).
def bend(y0=2.0, lean=0.0, sway=0.0, height=10.0, wide=1.0, tall=1.0):
    """A warp. lean: blocks sideways per block of height above y0. sway: S-bend amplitude. wide/tall: scale."""
    def warp(p):
        x, y, z = (float(v) for v in p); up = max(0.0, y - y0)
        dx = lean * up + sway * math.sin(2 * math.pi * min(1.0, up / max(1.0, height - y0)))
        return np.array((x * wide + dx, y * tall, z * wide))
    return warp


def bent(species, form, seed, warp):
    global WARP
    WARP = warp
    try: return SPECIES[species](form, seed)
    finally: WARP = None


def join(t, other):
    """Two builds from one root: wood wins over leaves."""
    for p, k in other.vox.items():
        if k in WOOD or p not in t.vox:
            t.vox[p] = k
            if p in other.axis: t.axis[p] = other.axis[p]
    for p, q in other.link.items(): t.link[p] |= q
    t.bark |= other.bark
    return t.finish()


def turned(p):
    x, y, z = p
    return np.array((-x, y, -z))


def variant(species, habit, seed):
    form = "mature"; plain = SPECIES[species](form, seed); H = max(p[1] for p in plain.vox) + 1
    if habit == "tall": return bent(species, form, seed, bend(wide=.8, tall=min(1.2, (plain.max_height - 2) / H)))
    if habit == "broad": return bent(species, form, seed, bend(wide=1.3, tall=.8))
    if habit == "leaning": return bent(species, form, seed, bend(y0=1, lean=min(.3, 6 / H), height=H))
    if habit == "crooked": return bent(species, form, seed, bend(y0=1, sway=max(1.0, min(1.7, H * .1)), height=H * .8))
    # forked: two leaders that part a third of the way up. clump: two smaller stems from the ground.
    y0, lean, wide, tall = (H * .22, .55, .62, 1.0) if habit == "forked" else (0.0, .34, .72, .8)
    warp = bend(y0=y0, lean=min(lean, 9 / H), height=H, wide=wide, tall=tall)
    other = bent(species, form, seed + 50, lambda p: turned(warp(turned(turned(p)))))
    return join(bent(species, form, seed, warp), other)


_OAK, _CONIFER, _SHRUB = ("broad", "crooked", "forked"), ("tall", "leaning", "forked"), ("broad", "leaning", "clump")
SHAPES = {
    "live_oak": _OAK, "coast_live_oak": _OAK, "sessile_oak": _OAK, "post_oak": _OAK, "blackjack_oak": _OAK,
    "european_beech": ("tall", "leaning", "forked"), "cedar_elm": ("tall", "crooked", "forked"),
    "plains_cottonwood": ("broad", "leaning", "forked"), "bur_oak": ("broad", "crooked", "forked"),
    "silver_fir": _CONIFER, "rocky_subalpine_fir": _CONIFER, "loblolly_pine": _CONIFER, "longleaf_pine": _CONIFER,
    "yellowstone_lodgepole": _CONIFER, "fraser_fir": _CONIFER,
    "sugar_maple": ("tall", "broad", "forked"), "american_beech": ("broad", "leaning", "clump"),
    "tulip_tree": ("tall", "leaning", "forked"), "flowering_dogwood": _SHRUB, "chestnut_oak": _OAK,
    "wolf_white_oak": ("leaning", "crooked", "forked"), "pitch_pine": ("leaning", "crooked", "forked"),
    "american_sycamore": ("broad", "leaning", "forked"), "bald_cypress": _CONIFER, "eastern_red_cedar": ("tall", "broad", "leaning"),
    "western_white_pine": _CONIFER,
    "ashe_juniper": _SHRUB, "brush_mesquite": _SHRUB, "huisache": _SHRUB, "sabal_palm": ("tall", "leaning", "crooked"),
    "ozark_shortleaf_pine": _CONIFER, "eastern_redbud": _SHRUB, "bluff_cedar": ("leaning", "crooked", "forked"),
    "northern_red_maple": ("broad", "leaning", "clump"), "northern_paper_birch": ("leaning", "crooked", "clump"),
    "northern_black_cherry": ("leaning", "crooked", "forked"), "acadian_red_spruce": _CONIFER, "atlantic_white_cedar": _CONIFER,
    "bear_oak": _SHRUB,
    "eastern_white_pine": ("leaning", "broad", "forked"), "red_pine": _CONIFER, "jack_pine": ("leaning", "crooked", "forked"),
    "black_spruce": ("tall", "leaning", "crooked"),
    "engelmann_spruce": _CONIFER, "ponderosa_pine": ("tall", "leaning", "forked"), "rocky_mountain_aspen": ("tall", "leaning", "crooked"),
    "pinyon_pine": _SHRUB, "utah_juniper": _SHRUB,
    "yellowstone_lodgepole": _CONIFER, "bald_cypress": _CONIFER, "eastern_red_cedar": ("tall", "broad", "leaning"),
    "ashe_juniper": _SHRUB, "brush_mesquite": _SHRUB,
    "water_tupelo": ("tall", "leaning", "clump"), "slash_pine": _CONIFER, "red_mangrove": _SHRUB, "ghost_cypress": _CONIFER,
    "saw_palmetto": _SHRUB, "cabbage_palm": ("tall", "leaning", "crooked"),
    "mossy_live_oak": _OAK, "mossy_cypress": _CONIFER, "huisache": _SHRUB, "sabal_palm": ("tall", "leaning", "crooked"),
    "coast_redwood": ("tall", "leaning", "forked"), "giant_sequoia": ("tall", "broad", "forked"), "sugar_pine": _CONIFER,
    "bristlecone_pine": ("leaning", "crooked", "clump"), "joshua_tree": ("tall", "leaning", "clump"),
    "blue_oak": _OAK, "valley_oak": _OAK, "monterey_cypress": ("broad", "crooked", "forked"), "manzanita": _SHRUB,
    "coast_douglas_fir": ("tall", "leaning", "forked"), "western_hemlock": _CONIFER, "western_red_cedar": ("tall", "broad", "forked"),
    "sitka_spruce": _CONIFER, "bigleaf_maple": _OAK, "red_alder": ("tall", "leaning", "crooked"), "oregon_white_oak": _OAK,
    "western_larch": ("tall", "leaning", "crooked"), "interior_douglas_fir": _CONIFER,
}


# ---- Northern Mexico (ecoregions 324, 326, 327, 426, 427, 431, 432, 435, 436, 545, 544, 556, 607) -----------------------
def arm(t, y, ang, out, up, kind="cactus"):
    """A cactus arm: leaves the stem, elbows and rises. Returns its tip."""
    e = (int(round(math.cos(ang) * out)), y, int(round(math.sin(ang) * out)))
    t.path((0, y, 0), e, kind)
    return t.path(e, (e[0], y + up, e[2]), kind)


def cardon(form, seed):
    """Pachycereus pringlei. The giant of Baja: a short thick trunk and many upright arms rising together, to twice a
    saguaro's bulk. Young ones are single columns."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, n = {"young": (5, 0), "mature": (10, 4), "old": (13, 7)}[form]; H += int(r.integers(0, 2)); a0 = r.uniform(0, 6.28)
    t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3); y = 2 + int(r.integers(0, 3))
        arm(t, y, a, 2 if i % 2 else 3, max(2, H - y - 1 - int(r.integers(0, 4))))
    return t.finish()


def saguaro(form, seed):
    """Carnegiea gigantea. One tall ribbed column; arms leave it a third to half way up at different heights, elbow close
    to the stem and rise beside it. Young ones have none, and some old ones never grow any."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H = {"young": 4, "mature": 9, "old": 12}[form] + int(r.integers(0, 3)); a = r.uniform(0, 6.28)
    n = 0 if form == "young" else int(r.integers(1, 4)) if form == "mature" else int(r.integers(3, 6))
    t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    for i in range(n):
        y = int(H * r.uniform(.3, .52)); a += 2 * math.pi / n + r.uniform(-.4, .4) if n > 1 else 0
        arm(t, y, a, 1 if n < 3 and r.random() < .5 else 2, max(1, int((H - y) * r.uniform(.35, .85))))
    return t.finish()


def organ_pipe(form, seed):
    """Stenocereus thurberi. Many slender stems from the ground, no trunk, curving out and then straight up."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    H, n = {"young": (3, 3), "mature": (6, 5), "old": (8, 7)}[form]; a0 = r.uniform(0, 6.28)
    t.path((0, 0, 0), (0, H - 1, 0), "cactus")
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3)
        arm(t, 0, a, 2 + (i % 2) * int(form != "young"), max(2, H - 1 - int(r.integers(0, 3))))
    return t.finish()


def garambullo(form, seed):
    """Myrtillocactus geometrizans. A short woody trunk under a dense candelabra of curved blue-green arms."""
    t = Tree("minecraft:oak_log", "elysium_flora:thin_oak_log", "minecraft:oak_leaves", seed); r = t.rng
    stem, up, n = {"young": (1, 1, 3), "mature": (2, 3, 5), "old": (2, 4, 7)}[form]; a0 = r.uniform(0, 6.28)
    t.path((0, 0, 0), (0, stem + up, 0), "cactus")
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3)
        arm(t, stem, a, 1 + i % 2, max(1, up - int(r.integers(0, 2))))
    return t.finish()


def boojum(form, seed):
    """Fouquieria columnaris (cirio). One pale tapering pole, far taller than wide, bristling with short twigs, often
    bent or split near the top, with a tuft of yellow flowers."""
    t = Tree("minecraft:stripped_birch_log", "elysium_flora:thin_stripped_birch_log", "minecraft:mangrove_leaves", seed); r = t.rng
    H = {"young": 6, "mature": 13, "old": 18}[form] + int(r.integers(0, 3)); a = r.uniform(0, 6.28)
    trunk(t, max(3, int(H * .45)))
    bendx, bendz = math.cos(a) * r.uniform(0, 2.4), math.sin(a) * r.uniform(0, 2.4)
    top = t.path((0, max(3, int(H * .45)) - 1, 0), (bendx, H - 1, bendz), "thin")
    for y in range(3, H - 2, 2):                       # short stiff side twigs all the way up
        f = y / H; cx, cz = (bendx * max(0, f - .45) / .55, bendz * max(0, f - .45) / .55)
        b = a + y * 1.9
        q = t.path((cx, y, cz), (cx + math.cos(b), y, cz + math.sin(b)), "thin")
        if noise(q, seed) < .45: t.leaves(q, 1.0, hole=.5)
    if form == "old": t.path((bendx * .5, int(H * .7), bendz * .5), (bendx - math.cos(a) * 2, H - 3, bendz - math.sin(a) * 2), "thin")
    t.leaves((top[0], top[1] + 1, top[2]), 1.5, squash=1, hole=.2)
    for y in range(top[1] + 1, top[1] + 3): t.vox[(top[0], y, top[2])] = "leaf"; t.alt[(top[0], y, top[2])] = YELLOW
    return t.finish()


def elephant_tree(form, seed):
    """Pachycormus discolor. A grossly swollen pale trunk that splits low into crooked tapering limbs, with a few small
    leaves: broader than tall."""
    t = Tree("minecraft:birch_log", "elysium_flora:thin_stripped_birch_log", "minecraft:acacia_leaves", seed); r = t.rng
    H, n, L = {"young": (2, 3, 2), "mature": (3, 4, 4), "old": (3, 5, 5)}[form]; a0 = r.uniform(0, 6.28)
    trunk(t, H, thick=0 if form == "young" else 3)
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.4, .4)
        pts = limb(t, H - 1 - i % 2, a, L * r.uniform(.7, 1.1), 2 + int(r.integers(0, 2)))
        t.leaves(pts[-1], 1.4, squash=1.6, hole=.45)
    return t.finish()


def mexican_fan_palm(form, seed):
    """Washingtonia robusta. A very tall slender bare trunk, a small round head of fans and a skirt of dead ones."""
    t = Tree("minecraft:jungle_log", "elysium_flora:thin_jungle_log", "minecraft:jungle_leaves", seed); r = t.rng
    H = {"young": 7, "mature": 14, "old": 20}[form] + int(r.integers(0, 3)); trunk(t, H); a0 = r.uniform(0, 6.28)
    for ring, (n, up, out) in enumerate([(5, 2, 1), (6, 0, 2), (5, -1, 2)]):
        for i in range(n):
            a = a0 + (i + ring * .5) * 2 * math.pi / n
            e = (math.cos(a) * out, H - 1 + up, math.sin(a) * out); t.path((0, H - 1, 0), e, "thin")
            t.leaves(e, 1.4, squash=1.6, hole=0)
    for y in range(H - 5, H - 1):                       # the skirt
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            p = (dx, y, dz)
            if p not in t.vox and (abs(dx) + abs(dz) == 1 or y > H - 4) and noise(p, seed) < .8: t.vox[p] = "leaf"; t.alt[p] = "biomesoplenty:dead_leaves"
    t.leaves((0, H + 1, 0), 1.6, hole=0)
    return t.finish()


def palma_china(form, seed):
    """Yucca filifera. The giant tree yucca of the plateau: a thick trunk that forks into a few heavy arms, each ending in
    a shaggy ball of dagger leaves, sometimes with a hanging white flower spike."""
    t = Tree("terrestria:yucca_palm_log", "elysium_flora:thin_jungle_log", "terrestria:yucca_palm_leaves", seed); r = t.rng
    H, n, L = {"young": (3, 1, 0), "mature": (5, 4, 3), "old": (6, 7, 4)}[form]; a0 = r.uniform(0, 6.28)
    trunk(t, H, thick=3 if form == "old" else 0)
    if n == 1: t.leaves((0, H, 0), 1.8, squash=1, hole=.15); return t.finish()
    for i in range(n):
        a = a0 + i * 2 * math.pi / n + r.uniform(-.3, .3)
        pts = limb(t, H - 1, a, L * r.uniform(.6, 1.0), 2 + int(r.integers(0, 3)), thin_from=1)
        x, y, z = pts[-1]; t.leaves((x, y + 1, z), 1.8, squash=1.1, hole=.32)
    return t.finish()


def quiote(form, seed):
    """The flowering stalk of a mountain agave (Agave salmiana and kin): a bare mast with tiers of yellow flower heads."""
    t = Tree("minecraft:stripped_jungle_log", "elysium_flora:thin_jungle_log", YELLOW, seed); r = t.rng
    H = {"young": 4, "mature": 7, "old": 9}[form] + int(r.integers(0, 2)); t.log((0, 0, 0))
    t.path((0, 0, 0), (0, H, 0), "thin"); a = r.uniform(0, 6.28)
    if form != "young":
        for i in range(4):
            y = H - 1 - i; b = a + i * 2.4; L = 1 if i % 2 else 2
            q = t.path((0, y, 0), (math.cos(b) * L, y, math.sin(b) * L), "thin")
            t.leaves((q[0], q[1] + 1, q[2]), 1.0, squash=1.4, hole=.1)
    t.leaves((0, H + 1, 0), 1.0, hole=0)
    return t.finish()


SPECIES.update({f.__name__: f for f in (cardon, saguaro, organ_pipe, garambullo, boojum, elephant_tree, mexican_fan_palm, palma_china, quiote)})
SHAPES_NORTH_MEXICO = {"cardon": ("tall", "broad", "clump"), "saguaro": ("tall", "broad", "clump"), "organ_pipe": ("tall", "broad", "leaning"), "garambullo": ("broad", "leaning", "tall"),
                       "boojum": ("tall", "leaning", "crooked"), "elephant_tree": ("broad", "leaning", "crooked"),
                       "mexican_fan_palm": ("tall", "leaning", "crooked"), "palma_china": ("tall", "broad", "leaning")}


# ---- structure NBT ---------------------------------------------------------------------------------------------------
def _s(v): b = v.encode(); return struct.pack(">H", len(b)) + b
def _tag(v):
    if isinstance(v, int): return 3, struct.pack(">i", v)
    if isinstance(v, str): return 8, _s(v)
    if isinstance(v, dict):
        out = b""
        for k, x in v.items(): i, b = _tag(x); out += bytes([i]) + _s(k) + b
        return 10, out + b"\0"
    items = [_tag(x) for x in v]; return 9, bytes([items[0][0] if items else 0]) + struct.pack(">i", len(items)) + b"".join(b for _, b in items)


def write_nbt(t, path):
    """Centred on the trunk (odd, square footprint), since the vanilla `template` feature centres templates by size."""
    R = max(max(abs(p[0]), abs(p[2])) for p in t.vox); H = max(p[1] for p in t.vox) + 1; pal, blocks = {}, []
    for p in sorted(t.vox, key=lambda p: (t.vox[p] == "leaf", p[1], p[2], p[0])):
        name, props = t.state(p); key = (name, tuple(sorted(props.items()))); i = pal.setdefault(key, len(pal))
        blocks.append({"pos": [p[0] + R, p[1], p[2] + R], "state": i})
    root = {"DataVersion": DATA_VERSION, "size": [2 * R + 1, H, 2 * R + 1], "entities": [],
            "palette": [{"Name": n, "Properties": dict(pr)} for n, pr in pal], "blocks": blocks}
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with gzip.GzipFile(path, "wb", mtime=0) as f: f.write(b"\x0a\0\0" + _tag(root)[1])


DATA_VERSION = 4903   # 26.2


SHAPES.update(SHAPES_NORTH_MEXICO)

# ---- central and southern Mexico: one module per group of regions (trees_mexico_*.py) -----------------------------
for _f in sorted(Path(__file__).resolve().parent.glob("trees_mexico_*.py")):
    _m = importlib.import_module(_f.stem)
    SPECIES.update({f.__name__: f for f in _m.TREES}); SHAPES.update(_m.SHAPES)


def models(species):
    for sp in species:
        for form in FORMS:
            for n in range(3): yield sp, form, n, SPECIES[sp](form, 100 * FORMS.index(form) + n + 1)
        for habit in SHAPES.get(sp, ()):
            for n in range(2): yield sp, habit, n, variant(sp, habit, 401 + n)
        if sp in ACCENTS:
            for n in range(2): yield sp, "rare", n, rare(sp, 301 + n)


if __name__ == "__main__":
    here = Path(__file__).resolve().parent
    ap = argparse.ArgumentParser(); ap.add_argument("--species", default=",".join(SPECIES)); a = ap.parse_args()
    out, table = here.parent / "src/main/resources/data/elysium_flora/structure/tree", here / "tree_models.json"
    info = json.loads(table.read_text()) if table.exists() else {}
    for sp in a.species.split(","): info[sp] = {}
    for sp, form, n, t in models(a.species.split(",")):
        write_nbt(t, out / sp / f"{form}_{n}.nbt"); info[sp][f"{form}_{n}"] = s = t.stats(); print(sp, form, n, s)
    table.write_text(json.dumps(info, indent=1) + "\n")
