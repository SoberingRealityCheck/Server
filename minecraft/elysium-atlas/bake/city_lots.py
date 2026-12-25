"""Lots, ruin jobs and the ruin pack for city bakes (used by bake_city.py).

  segment   one lot per real building: small neighbours merge until they are worth a ruin, long ones are cut
  Jobs      collects ruins to build, drops duplicates, builds them on every core and caches each one on disk
  pack      structures.pak: all of a city's ruins in one file, about 14x smaller than vanilla structure .nbt

structures.pak is the ruins' records back to back; city.json gives each template "off" and "len". A record is a zlib
stream, little-endian: u16 nx, ny, nz; u16 palette size; per entry u16 length + "minecraft:name[prop=value,...]";
u8 bytes per cell (1 or 2); cells in y, z, x order (x fastest), 0 = structure void, else palette index + 1;
u32 block entity count, each u16 x, y, z, u32 length, uncompressed NBT compound payload.
"""
import hashlib, heapq, io, json, math, os, struct, sys, zlib
import numpy as np
from scipy import ndimage as ndi

HERE = os.path.dirname(os.path.abspath(__file__))
RUINS = os.environ.get("ELYSIUM_RUINS") or "/mnt/project-files/ruins"
MIN_LOT, GOOD_LOT, MAX_SIDE = 20, 110, 44      # cells, cells, blocks


def paths():
    for p in (HERE, os.path.join(RUINS, "code")):
        if p not in sys.path: sys.path.insert(0, p)


# ---- one lot per building
def segment(idx, height, free):
    """idx: [z, x] building number per cell (0 none); free: cells a lot may use. Returns a label grid (0 none)."""
    ids = np.where(free, idx, 0)
    # a building cut apart by a street becomes one piece per side
    u = np.unique(ids[ids > 0])
    if not len(u): return np.zeros_like(ids)
    lab = np.zeros(ids.shape, np.int32); n = 0
    # connected pieces of equal id: label where neighbours share the id
    same_x = (ids[:, 1:] == ids[:, :-1]) & (ids[:, 1:] > 0); same_z = (ids[1:] == ids[:-1]) & (ids[1:] > 0)
    from scipy.sparse import coo_matrix
    from scipy.sparse.csgraph import connected_components
    num = np.arange(ids.size).reshape(ids.shape)
    a = np.concatenate([num[:, 1:][same_x], num[1:][same_z]]); b = np.concatenate([num[:, :-1][same_x], num[:-1][same_z]])
    _, cc = connected_components(coo_matrix((np.ones(len(a), np.int8), (a, b)), shape=(ids.size, ids.size)), directed=False)
    cc = cc.reshape(ids.shape); keep = ids > 0
    _, inv = np.unique(cc[keep], return_inverse=True); lab[keep] = inv + 1; n = int(lab.max())
    area = np.bincount(lab.ravel(), minlength=n + 1).astype(np.int64)
    h = np.zeros(n + 1); s = np.bincount(lab.ravel(), weights=np.where(keep, height, 0).ravel(), minlength=n + 1); h[1:] = s[1:] / np.maximum(area[1:], 1)
    bb = np.zeros((n + 1, 4), np.int32)
    for i, o in enumerate(ndi.find_objects(lab)): bb[i + 1] = (o[0].start, o[0].stop, o[1].start, o[1].stop)
    # shared borders, touching or with one cell between
    nb = [dict() for _ in range(n + 1)]
    for d in (1, 2):
        for p, q, mid in ((lab[:, d:], lab[:, :-d], free[:, 1:-1] if d == 2 else None), (lab[d:], lab[:-d], free[1:-1] if d == 2 else None)):
            m = (p != q) & (p > 0) & (q > 0)
            if mid is not None: m &= mid
            e, c = np.unique(np.stack([np.minimum(p[m], q[m]), np.maximum(p[m], q[m])], 1), axis=0, return_counts=True)
            for (i, j), k in zip(e.tolist(), c.tolist()): nb[i][j] = nb[i].get(j, 0) + k; nb[j][i] = nb[j].get(i, 0) + k
    par = list(range(n + 1))
    def root(i):
        while par[i] != i: par[i] = par[par[i]]; i = par[i]
        return i
    heap = [(int(area[i]), i) for i in range(1, n + 1) if area[i] < GOOD_LOT]; heapq.heapify(heap)
    while heap:
        ar, i = heapq.heappop(heap)
        if root(i) != i or ar != area[i]: continue
        best, bs = 0, 0.0; merged = {}
        for j, k in nb[i].items():
            j = root(j)
            if j != i: merged[j] = merged.get(j, 0) + k
        nb[i] = merged
        for j, k in merged.items():
            side = max(max(bb[i, 1], bb[j, 1]) - min(bb[i, 0], bb[j, 0]), max(bb[i, 3], bb[j, 3]) - min(bb[i, 2], bb[j, 2]))
            if side > 30: continue
            s = k / (1 + abs(h[i] - h[j]) / 8) / (1 + area[j] / 300)
            if s > bs: best, bs = j, s
        if not best: continue
        h[best] = (h[best] * area[best] + h[i] * area[i]) / (area[best] + area[i]); area[best] += area[i]; par[i] = best
        bb[best] = (min(bb[i, 0], bb[best, 0]), max(bb[i, 1], bb[best, 1]), min(bb[i, 2], bb[best, 2]), max(bb[i, 3], bb[best, 3]))
        for j, k in merged.items():
            if j != best: nb[best][j] = nb[best].get(j, 0) + k; nb[j][best] = nb[j].get(best, 0) + k
        nb[i] = {}
        if area[best] < GOOD_LOT: heapq.heappush(heap, (int(area[best]), best))
    lut = np.array([root(i) if area[root(i)] >= MIN_LOT else 0 for i in range(n + 1)], np.int32); lab = lut[lab]
    # cut long buildings into pieces of at most MAX_SIDE
    nxt = n + 1
    for i in np.unique(lab[lab > 0]).tolist():
        z0, z1, x0, x1 = bb[i]; cz, cx = -(-(z1 - z0) // MAX_SIDE), -(-(x1 - x0) // MAX_SIDE)
        if cz * cx == 1: continue
        w = lab[z0:z1, x0:x1]; m = w == i; zz, xx = np.nonzero(m)
        part = (zz * cz // (z1 - z0)) * cx + xx * cx // (x1 - x0)
        w[zz, xx] = nxt + part; nxt += cz * cx
    c = np.bincount(lab.ravel()); lab[c[lab] < MIN_LOT] = 0
    return lab


# ---- ruins
# Nothing about wear is set per city: it is drawn from seeded fields over the map and from the building itself.
WEAR = (0.5, 0.75, 1.0, 1.35, 1.8)      # times the usual collapse
GROWTH = (0.5, 1.0, 1.7)                # times the climate's moss, vines, plants and trees
GLASS = (0.015, 0.05, 0.14)            # share of glass patches left; averages about 0.07, Clay's "scattered scraps"


def surroundings(x, z):
    """(wear, growth) of the neighbourhood at block x, z: smooth fields a few hundred metres across, with a finer
    ripple so a street is not uniform. Some quarters are far more ruined or overgrown than the next."""
    paths()
    from decay import value_noise
    n = lambda scale, salt: float(value_noise(x, 0, z, scale, 1, salt))
    wear = 0.5 * 3.6 ** n(160, 61) * (0.85 + 0.3 * n(45, 62))
    growth = 0.5 * 3.4 ** n(120, 63) * (0.85 + 0.3 * n(35, 64))
    return wear, growth


def condition(hm, info, seed, pos):
    """This building's (wear, growth, glass share): its neighbourhood, its kind and its own luck, in steps so that
    alike small houses can still share a ruin."""
    import random
    r = random.Random(seed)
    wear, growth = surroundings(*pos) if pos else (1.0, 1.0)
    use = (info.get("cls") or "").lower()
    if use in ("industrial", "warehouse", "garage", "garages", "shed", "retail", "supermarket"): wear *= 1.25    # light sheds go first
    elif use in ("church", "cathedral", "civic", "government", "library", "university"): wear *= 0.8             # built to last
    wear *= r.uniform(0.75, 1.3); growth *= r.uniform(0.75, 1.3)
    glass = 1 + (wear < 0.8) - (wear > 1.3)                         # sheltered quarters keep more panes
    if r.random() < 0.15: glass = min(2, max(0, glass + r.choice((-1, 1))))
    near = lambda v, steps: min(steps, key=lambda q: abs(math.log(v / q)))
    return near(wear, WEAR), near(growth, GROWTH), GLASS[glass]


def pack_volume(v):
    from volume import VOID, state_str
    v.compact(); a = v.idx; q = np.where(a == VOID, 0, a.astype(np.uint32) + 1).transpose(1, 2, 0)
    wide = len(v.palette) > 254; out = io.BytesIO(); out.write(struct.pack("<HHHH", *a.shape, len(v.palette)))
    for n, p in v.palette:
        s = state_str(n, p).encode(); out.write(struct.pack("<H", len(s)) + s)
    out.write(bytes([2 if wide else 1])); out.write(q.astype("<u2" if wide else np.uint8).tobytes())
    out.write(struct.pack("<I", len(v.block_nbt)))
    for (x, y, z), t in sorted(v.block_nbt.items(), key=lambda e: e[0]):
        b = io.BytesIO(); t.write(b); b = b.getvalue(); out.write(struct.pack("<HHHI", x, y, z, len(b)) + b)
    return zlib.compress(out.getvalue(), 9)


def unpack_nbt(src, dst):
    """A cached record as a vanilla structure .nbt (authored cities still ship those)."""
    from volume import Volume, VOID, parse_state
    import nbtlib
    b = io.BytesIO(zlib.decompress(open(src, "rb").read())); rd = lambda f: struct.unpack(f, b.read(struct.calcsize(f)))
    nx, ny, nz, n = rd("<HHHH"); v = Volume((nx, ny, nz), 4903)
    lut = np.array([VOID] + [v.pid(*parse_state(b.read(rd("<H")[0]).decode())) for _ in range(n)], np.uint16)
    w = b.read(1)[0]; a = np.frombuffer(b.read(nx * ny * nz * w), np.uint8 if w == 1 else "<u2").reshape(ny, nz, nx); v.idx = lut[a].transpose(2, 0, 1).copy()
    for _ in range(rd("<I")[0]):
        x, y, z, ln = rd("<HHHI"); v.block_nbt[(x, y, z)] = nbtlib.Compound.parse(io.BytesIO(b.read(ln)))
    v.save_nbt(dst)


def panes_of(v):
    """Where the glass is before decay: (cell -> index into the returned block list, 0 = none)."""
    out = np.zeros(v.idx.shape, np.uint8); blocks = []
    for i, (n, p) in enumerate(v.palette):
        if n.endswith("stained_glass"): blocks.append((n, p)); out[v.idx == i] = len(blocks)
    return out, blocks


def glaze(v, panes):
    """Decay treats glass as perishable and takes all of it (from the palette too). Put back each pane of
    panes_of that is still empty and touches something left standing."""
    from volume import VOID
    where, blocks = panes
    if not blocks: return
    air = [i for i, (n, _) in enumerate(v.palette) if n == "minecraft:air"]
    solid = np.pad((v.idx != VOID) & ~np.isin(v.idx, air), 1)
    held = np.zeros_like(solid)
    for ax in range(3):
        for d in (1, -1): held |= np.roll(solid, d, ax)
    empty = held[1:-1, 1:-1, 1:-1] & np.isin(v.idx, air)
    for i, (n, p) in enumerate(blocks):
        m = empty & (where == i + 1)
        if m.any(): k = v.pid(n, dict(p)); v.idx[m] = k


def _build(job):
    path, hm, info, seed, front, true_scale, standing, climate, style, (wear, growth, glass) = job
    paths()
    import realbuild as RB, decay as D, city_assets as CA
    from volume import Volume, VOID, parse_state
    RB.STYLE = style
    RB.GLASS_SHARE = glass
    lab, names, gy = RB.build(hm, info, seed, front, true_scale=true_scale, crown_loss=standing)
    v = Volume(lab.shape, 4903)
    lut = np.array([VOID, v.pid("minecraft:air")] + [v.pid(*parse_state(s)) for s in names], np.uint16); v.idx = lut[lab]
    cfg = dict(D.DEFAULTS)
    # standing towers keep more; decay.py's skyline and load paths already take the ragged tops
    for k in D.COLLAPSE: cfg[k] = cfg[k] * (min(0.5 * wear, 0.8) if standing else wear)
    cfg["rubble"] = D.DEFAULTS["rubble"] * (0.6 + 0.8 * ((seed >> 3) % 97) / 96)
    lab_solid = int((v.idx > 1).sum() - (v.idx == VOID).sum())
    panes = panes_of(v)
    dec = D.Decayer(v, seed & 0xffff, gy, None, climate, cfg, False, False)
    grow = dict(dec.prof)
    for k in ("moss_top", "vine", "cover_moss", "plant_p", "trees", "lichen"): grow[k] = min(0.9, grow[k] * growth)
    dec.prof = grow
    dec.run(); glaze(v, panes); CA.trim_top(v)
    air = {i for i, (n, _) in enumerate(v.palette) if n == "minecraft:air"}
    left = int(((v.idx != VOID) & ~np.isin(v.idx, list(air))).sum())
    meta = {"size": [int(q) for q in v.idx.shape], "ground_y": gy, "blocks": left, "built": lab_solid}
    with open(path + ".part", "wb") as f: f.write(pack_volume(v))
    os.replace(path + ".part", path)
    with open(path + ".json.part", "w") as f: json.dump(meta, f)
    os.replace(path + ".json.part", path + ".json")
    return path


class Jobs:
    """Ruins to build. The cache folder is named after the code and settings, so a code change rebuilds and an
    interrupted bake carries on where it stopped."""
    def __init__(self, cache, name, climate="temperate", style=None, style_name="", rb_style="standing", true_scale=True):
        paths(); import realbuild, decay, blocks
        h = hashlib.sha256()
        for m in (realbuild, decay, blocks): h.update(open(m.__file__, "rb").read())
        h.update(open(os.path.abspath(__file__), "rb").read()); h.update(json.dumps([climate, style, rb_style, true_scale], sort_keys=True).encode())
        self.dir = os.path.join(cache, f"ruins_{name}_{h.hexdigest()[:10]}"); os.makedirs(self.dir, exist_ok=True)
        self.climate, self.style, self.rb_style, self.true_scale = climate, style or {}, rb_style, true_scale
        self.jobs = {}; self.shared = 0

    def add(self, bid, hm, info, seed, front, pos=None):
        """hm [x, z] metres; pos: the lot's block (x, z), for its neighbourhood. Returns the ruin's id: small plain houses share one of a few variants."""
        area = int((hm > 0).sum()); top = float(hm.max())
        state = condition(hm, info, seed, pos)
        if area < 170 and top <= 14 and area > 0.7 * hm.size and self.true_scale:
            s = max(1, int(round(float(np.median(hm[hm > 0])) / 4))); mat = (info.get("colour") or "", info.get("material") or "", info.get("roof") or "")
            if info.get("roof_colour"):      # by the block it becomes, so near colours still share a ruin
                paths(); from realbuild import nearest_pair
                mat += (nearest_pair(info["roof_colour"])[0],)
            nx, nz = hm.shape; var = seed % 6
            bid = f"house_{nx}x{nz}_{s}_{front}_{hashlib.md5(repr(mat).encode()).hexdigest()[:4]}_{var}"
            bid += f"_w{WEAR.index(state[0])}{GROWTH.index(state[1])}{GLASS.index(state[2])}"
            hm = np.full((nx, nz), s * 4.0); seed = zlib.crc32(bid.encode()); info = {k: info.get(k) for k in ("colour", "material", "roof", "roof_colour", "look")}
            self.shared += bid in self.jobs
        else:                     # the heights are part of the ruin, so a new source rebuilds it
            bid += "_" + hashlib.md5(np.ascontiguousarray(hm, np.float32).tobytes()).hexdigest()[:6]
        if info.get("look"):      # hand-set looks are not in the cache folder's hash, so they go in the name
            bid += "_" + hashlib.md5(json.dumps(info["look"], sort_keys=True).encode()).hexdigest()[:6]
        standing = self.rb_style == "standing" and float(hm.max()) > 50
        if bid not in self.jobs:
            self.jobs[bid] = (os.path.join(self.dir, bid + ".bin"), hm.astype(np.float32), info, seed, front, self.true_scale, standing, self.climate, self.style, state)
        return bid

    def run(self, workers=None):
        """Build what is missing; {id: meta}. A ruin that fails is reported and left out, not fatal."""
        from concurrent.futures import ProcessPoolExecutor, as_completed
        import multiprocessing as mp, time
        todo = [(b, j) for b, j in self.jobs.items() if not os.path.exists(j[0] + ".json")]; t0 = time.time(); bad = {}
        print(f"ruins: {len(self.jobs)} ({self.shared} more lots reuse one), {len(todo)} to build", flush=True)
        todo.sort(key=lambda e: -e[1][1].size * float(e[1][1].max()))
        if todo:
            with ProcessPoolExecutor(workers or os.cpu_count(), mp_context=mp.get_context("spawn")) as ex:
                fs = {ex.submit(_build, j): b for b, j in todo}
                for i, f in enumerate(as_completed(fs)):
                    if f.exception(): bad[fs[f]] = repr(f.exception())
                    if (i + 1) % 2000 == 0: print(f"  {i + 1} built, {time.time() - t0:.0f} s", flush=True)
            print(f"  {len(todo)} built in {time.time() - t0:.0f} s, {len(bad)} failed", flush=True)
        for b, e in list(bad.items())[:5]: print("  failed", b, e, flush=True)
        return {b: json.load(open(j[0] + ".json")) for b, j in self.jobs.items() if b not in bad}, bad


def write_pack(out, items):
    """items: [(template dict, record bytes)]; writes structures.pak and sets off/len on each template."""
    off = 0
    with open(os.path.join(out, "structures.pak"), "wb") as f:
        for t, b in items:
            t["off"], t["len"] = off, len(b); f.write(b); off += len(b)
    return off
