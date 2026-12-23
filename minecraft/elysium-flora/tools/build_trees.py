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
import argparse, collections, gzip, json, math, os, struct
from pathlib import Path
import numpy as np

MAX_REACH, MAX_HEIGHT = 15, 34
DIRS = {"east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0), "south": (0, 0, 1), "north": (0, 0, -1)}


def noise(p, s):
    n = (p[0] * 73856093) ^ (p[1] * 19349663) ^ (p[2] * 83492791) ^ (s * 2654435761)
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFFFF) / 0x1000000


class Tree:
    def __init__(self, log, thin, leaves, seed):
        self.bark, self.wood = set(), log.replace("_log", "_wood")   # bark on all faces: limbs, roots and buttresses show no cut ends
        self.blocks_of = {"log": log, "thin": thin, "leaf": leaves}
        self.vox, self.axis, self.link = {}, {}, collections.defaultdict(set)
        self.seed, self.rng = seed, np.random.default_rng(seed)

    def log(self, p, axis="y"):
        self.vox[p] = "log"; self.axis[p] = axis

    def path(self, a, b, kind):
        """6-connected run of wood from a to b; returns its last block."""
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
        R = math.ceil(r); c = [int(round(v)) for v in c]
        for x in range(-R, R + 1):
            for y in range(-R, R + 1):
                for z in range(-R, R + 1):
                    if x * x + (y * squash) ** 2 + z * z <= r * r:
                        p = (c[0] + x, c[1] + y, c[2] + z)
                        if p not in self.vox and p[1] > 0 and noise(p, self.seed) >= hole: self.vox[p] = "leaf"

    def finish(self):
        for p in [p for p in self.vox if max(abs(p[0]), abs(p[2])) > MAX_REACH or p[1] >= MAX_HEIGHT]: del self.vox[p]
        near = lambda p: [(p[0] + d[0], p[1] + d[1], p[2] + d[2]) for d in DIRS.values()]
        seen, todo = {(0, 0, 0)}, [(0, 0, 0)]                       # wood joined to the trunk base
        while todo:
            for q in near(todo.pop()):
                if q not in seen and self.vox.get(q) in ("log", "thin"): seen.add(q); todo.append(q)
        for p in [p for p, k in self.vox.items() if k != "leaf" and p not in seen]: del self.vox[p]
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
        if k == "log": return self.wood if p in self.bark else self.blocks_of["log"], {"axis": self.axis[p]}
        if k == "leaf": return self.blocks_of["leaf"], {"distance": str(self.dist[p]), "persistent": "false", "waterlogged": "false"}
        joined = {}
        for name, d in DIRS.items():
            q = (p[0] + d[0], p[1] + d[1], p[2] + d[2])
            joined[name] = "true" if q in self.link[p] and self.vox.get(q) in ("log", "thin") else "false"
        return self.blocks_of["thin"], {**joined, "waterlogged": "false"}

    def stats(self):
        V = self.vox; crown = {(p[0], p[2]) for p, k in V.items() if k == "leaf"}
        xs, ys, zs = zip(*V)
        return {"height": max(ys) + 1, "width": max(max(xs) - min(xs), max(zs) - min(zs)) + 1, "leaves": sum(k == "leaf" for k in V.values()),
                "wood": sum(k != "leaf" for k in V.values()), "crown_area": len(crown), "clear_trunk": min(p[1] for p, k in V.items() if k == "leaf")}


# ---- shared parts --------------------------------------------------------------------------------------------------
def trunk(t, h, thick=0, flare=0):
    """1x1 trunk, or a plus-shaped one below `thick`; `flare` adds root buttresses."""
    for y in range(h): t.log((0, y, 0))
    for i, (dx, dz) in enumerate([(1, 0), (0, 1), (-1, 0), (0, -1)]):
        top = max(0, thick - int(t.rng.integers(0, 3)) - i) if thick else 0
        for y in range(top): t.log((dx, y, dz)); t.bark.add((dx, y, dz))
        if flare and noise((dx, 0, dz), t.seed) < .8:
            q = (dx * (2 if top else 1), 0, dz * (2 if top else 1)); t.log(q); t.bark.add(q)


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
    H, base, R = {"young": (13, 3, 3.4), "mature": (25, 10, 5.4), "old": (30, 11, 7.6)}[form]
    H += int(r.integers(-1, 2)); trunk(t, H - 4, thick=9 if form == "old" else 0, flare=form != "young")
    n = {"young": 7, "mature": 12, "old": 16}[form]; a0 = r.uniform(0, 6.28)
    for i in range(n):
        f = i / (n - 1); y = base + f * (H - 6 - base); prof = math.sin(math.pi * (.22 + .70 * f)) ** .7
        L = R * prof * r.uniform(.8, 1.05); pts = limb(t, y, a0 + i * 2.4, L, 2.2 + L * .55)
        t.leaves(pts[3], r.uniform(2.1, 2.7) if form != "young" else 1.9); t.leaves(pts[2], 2.0 if form != "young" else 1.6)
    t.path((0, H - 5, 0), (0, H - 2, 0), "thin"); t.leaves((0, H - 2, 0), 2.4); t.leaves((0, H - 4, 0), 2.6)
    return t.finish()


def silver_fir(form, seed):
    """Abies alba. Straight pole with level whorls. Young: a cone to the ground. Old: a flattened top, bare lower trunk."""
    t = Tree("minecraft:spruce_log", "elysium_flora:thin_spruce_log", "biomesoplenty:fir_leaves", seed); r = t.rng
    H, base, R = {"young": (14, 1, 3.2), "mature": (28, 5, 4.4), "old": (32, 11, 5.0)}[form]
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
    H, base, R = {"young": (11, 4, 3.4), "mature": (19, 6, 7.2), "old": (22, 6, 10.0)}[form]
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


SPECIES = {f.__name__: f for f in (european_beech, silver_fir, sessile_oak)}
FORMS = ("young", "mature", "old")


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


def models(species):
    for sp in species:
        for form in FORMS:
            for n in range(3): yield sp, form, n, SPECIES[sp](form, 100 * FORMS.index(form) + n + 1)


if __name__ == "__main__":
    here = Path(__file__).resolve().parent
    ap = argparse.ArgumentParser(); ap.add_argument("--species", default=",".join(SPECIES)); a = ap.parse_args()
    out, table = here.parent / "src/main/resources/data/elysium_flora/structure/tree", here / "tree_models.json"
    info = json.loads(table.read_text()) if table.exists() else {}
    for sp in a.species.split(","): info[sp] = {}
    for sp, form, n, t in models(a.species.split(",")):
        write_nbt(t, out / sp / f"{form}_{n}.nbt"); info[sp][f"{form}_{n}"] = s = t.stats(); print(sp, form, n, s)
    table.write_text(json.dumps(info, indent=1) + "\n")
