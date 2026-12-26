"""Optional step: small streams for a baked atlas, carved by the mod's Creeks class.

usage: python3 bake_creeks.py ATLAS_DIR HYDRO_NPZ [--box X0 Z0 X1 Z1] [--qmin M3S] [--cell BLOCKS]
       python3 bake_creeks.py --repack ATLAS_DIR      (old raw tiles to the packed form)

Writes ATLAS/creeks/<tx>_<tz>.bin.gz and touches nothing else: delete the directory to remove the creeks.
Water levels are baked and never rise downstream. A creek drains a shallow hollow by cutting its rim; a hollow deeper
than BREACH stays undrained and the mod leaves the creek dry across it.
The whole window is routed at once on the atlas's own heights (so there are no seams between pieces): every cell
drains down the steepest route out of the window (priority flood), and carries the runoff of everything above it,
taken from the 5 km hydrology grid (real climate). A creek is wherever the discharge reaches --qmin.
Limits: rivers entering the window bring no water into this pass; city patches are left dry; inside a city lens the
catchment areas are distorted.
Needs numpy and numba.
"""
import argparse, glob, gzip, json, math, os, struct, sys, time
import numpy as np
from numba import njit

BREACH = 2                                  # deepest hollow a creek drains by cutting its rim, blocks
VALLEY_REACH = 20                           # blocks past the water that a valley can lower; must match Creeks.java
TILE, SEG_FLOATS = 1024, 8                  # must match Creeks.java
NODE = 6.0                                  # blocks between nodes of a creek line
HW_MIN, HW_MAX = 0.7, 3.5                   # half widths in blocks: 1-2 blocks at the head, 7 at most
EE = (1.340264, -0.081106, 0.000893, 0.003796)


def cr_weights(t):
    t2, t3 = t * t, t * t * t
    return [(-t3 + 2 * t2 - t) / 2, (3 * t3 - 5 * t2 + 2) / 2, (-3 * t3 + 4 * t2 + t) / 2, (t3 - t2) / 2]


def heights(A, man, x0, z0, nx, nz, cell):
    """Atlas height at the centre of every flow cell: the finest level that covers it."""
    T = man["tile_size"]; H = np.full((nz, nx), np.nan, np.float32)
    for lv in sorted(man["levels"], key=lambda l: -l["cell"]):
        c = lv["cell"]; d = f"{A}/{lv['dir']}"
        files = [tuple(map(int, os.path.basename(p).split(".")[0].split("_"))) for p in glob.glob(f"{d}/*.bin.gz")]
        if not files: continue
        tx0, tz0 = min(f[0] for f in files), min(f[1] for f in files)
        w, h = (max(f[0] for f in files) - tx0 + 1) * T, (max(f[1] for f in files) - tz0 + 1) * T
        g = np.full((h, w), np.nan, np.float32)
        for tx, tz in files:
            a = np.frombuffer(gzip.open(f"{d}/{tx}_{tz}.bin.gz").read()[8:8 + 2 * T * T], "<i2").reshape(T, T) / 8.0
            g[(tz - tz0) * T:(tz - tz0 + 1) * T, (tx - tx0) * T:(tx - tx0 + 1) * T] = a
        u = (x0 + cell * (np.arange(nx) + 0.5)) / c - 0.5 - tx0 * T
        cols = np.flatnonzero((u >= 0) & (u <= w - 1))
        if not len(cols): continue
        iu = np.floor(u[cols]).astype(int); wu = cr_weights((u[cols] - iu).astype(np.float32))
        for r0 in range(0, nz, 512):
            v = (z0 + cell * (np.arange(r0, min(nz, r0 + 512)) + 0.5)) / c - 0.5 - tz0 * T
            rows = np.flatnonzero((v >= 0) & (v <= h - 1))
            if not len(rows): continue
            iv = np.floor(v[rows]).astype(int); wv = cr_weights((v[rows] - iv).astype(np.float32))
            s = 0
            for b in range(4):
                gr = g[np.clip(iv + b - 1, 0, h - 1)]
                part = sum(gr[:, np.clip(iu + a - 1, 0, w - 1)] * wu[a] for a in range(4))
                s = s + part * wv[b][:, None]
            old = H[np.ix_(r0 + rows, cols)]
            H[np.ix_(r0 + rows, cols)] = np.where(np.isnan(s), old, s)
    return H


def flat_cells(H, block=32, rough=2.5):
    """Cells in country whose height varies little: a standard deviation of at most rough blocks over squares of
    block cells, taking the middle value of the nine squares around so that one bank or bluff does not decide."""
    nz, nx = H.shape
    rows, cols = np.arange(0, nz, block), np.arange(0, nx, block)
    sums = lambda a: np.add.reduceat(np.add.reduceat(a, rows, 0, dtype=np.float64), cols, 1)
    count = sums(np.ones_like(H, dtype=np.uint8))
    mean = sums(H) / count
    dev = np.sqrt(np.maximum(sums(H.astype(np.float64) ** 2) / count - mean ** 2, 0))
    p = np.pad(dev, 1, mode="edge")
    around = np.stack([p[i:i + dev.shape[0], j:j + dev.shape[1]] for i in range(3) for j in range(3)])
    flat = np.median(around, axis=0) <= rough
    return np.repeat(np.repeat(flat, block, 0)[:nz], block, 1)[:, :nx]


@njit(cache=False)
def flood(H, wander, flat, nz, nx):
    """Priority flood from the window edge: raises hollows in H to their spill height, and returns each cell's receiver
    and the cells in the order they drained. Elsewhere hollows are crossed by the shortest way. On flat land that draws
    ruler-straight parallel creeks, so there cells of nearly equal height are taken in the order of wander (0..1)."""
    n = nz * nx
    rec = np.full(n, -1, np.int32); order = np.empty(n, np.int32); seen = np.zeros(n, np.bool_)
    hk = np.empty(n, np.float32); hv = np.empty(n, np.int32); size = 0
    pit = np.empty(n, np.int32); ph = 0; pt = 0          # cells inside a hollow: plain queue, no heap

    def push(k, v, size):
        i = size
        while i > 0:
            p = (i - 1) >> 1
            if hk[p] <= k: break
            hk[i] = hk[p]; hv[i] = hv[p]; i = p
        hk[i] = k; hv[i] = v
        return size + 1

    for c in range(n):
        r = c // nx; k = c % nx
        if r == 0 or r == nz - 1 or k == 0 or k == nx - 1:
            seen[c] = True; size = push(H[c], c, size)
    m = 0
    while size > 0 or pt > ph:
        if pt > ph:
            c = pit[ph]; ph += 1
        else:
            c = hv[0]; size -= 1
            k_ = hk[size]; v_ = hv[size]; i = 0
            while True:
                ch = 2 * i + 1
                if ch >= size: break
                if ch + 1 < size and hk[ch + 1] < hk[ch]: ch += 1
                if hk[ch] >= k_: break
                hk[i] = hk[ch]; hv[i] = hv[ch]; i = ch
            hk[i] = k_; hv[i] = v_
        order[m] = c; m += 1
        r = c // nx; k = c % nx
        level = H[c]
        for dr in range(-1, 2):
            for dk in range(-1, 2):
                rr = r + dr; kk = k + dk
                if rr < 0 or rr >= nz or kk < 0 or kk >= nx: continue
                d = rr * nx + kk
                if seen[d]: continue
                seen[d] = True; rec[d] = c
                if not flat[d] and H[d] <= level:
                    H[d] = level; pit[pt] = d; pt += 1
                else:
                    if H[d] < level: H[d] = level
                    size = push(H[d] + (np.float32(0.05) * wander[d] if flat[d] else np.float32(0.0)), d, size)
    return rec, order


@njit(cache=False)
def accumulate(q, rec, order):
    for i in range(len(order) - 1, -1, -1):
        c = order[i]
        if rec[c] >= 0: q[rec[c]] += q[c]


@njit(cache=False)
def running_min(m, rec, order, wet):
    """Lowest ground met on the way down to each creek cell, so water levels can only fall downstream."""
    for i in range(len(order) - 1, -1, -1):
        c = order[i]; r = rec[c]
        if wet[c] and r >= 0 and m[c] < m[r]: m[r] = m[c]


def wander_noise(x0, z0, nx, nz, cell):
    """Smooth random field, 0 to 1. Across a filled flat every way out is equally good, and taking cells in scan order
    draws ruler-straight parallel creeks; taking them in the order of this field makes them wander and join. Keyed to
    world position, so a re-bake gives the same creeks."""
    out = np.zeros((nz, nx), np.float32)
    for wave, amp in ((48.0, 0.5), (16.0, 0.5)):
        u = (x0 + cell * (np.arange(nx) + 0.5)) / wave; v = (z0 + cell * (np.arange(nz) + 0.5)) / wave
        iu = np.floor(u).astype(np.int64); iv = np.floor(v).astype(np.int64)
        gx = np.arange(iu[0], iu[-1] + 2); gz = np.arange(iv[0], iv[-1] + 2)
        h = (gx[None, :] * 374761393 + gz[:, None] * 668265263 + int(wave)) & 0x7fffffff
        h = ((h ^ (h >> 13)) * 1274126177) & 0x7fffffff
        g = ((h >> 7) % 4096).astype(np.float32) / 4095
        fu = (u - iu).astype(np.float32); fv = (v - iv).astype(np.float32)[:, None]
        fu = fu * fu * (3 - 2 * fu); fv = fv * fv * (3 - 2 * fv)
        i = iu - gx[0]; j = iv - gz[0]
        for r0 in range(0, nz, 512):
            jj = j[r0:r0 + 512]; w = fv[r0:r0 + 512]
            top = g[np.ix_(jj, i)] * (1 - fu) + g[np.ix_(jj, i + 1)] * fu
            bot = g[np.ix_(jj + 1, i)] * (1 - fu) + g[np.ix_(jj + 1, i + 1)] * fu
            out[r0:r0 + 512] += amp * (top * (1 - w) + bot * w)
    return out


def river_cells(atlas, x0, z0, nx, nz, cell):
    """Flow cells inside an atlas river channel: creeks end there."""
    mask = np.zeros((nz, nx), np.bool_)
    for f in glob.glob(f"{atlas}/water/*.bin.gz"):
        b = gzip.open(f).read()
        _, ns, rc = struct.unpack_from("<iii", b)
        for s in np.frombuffer(b, "<f4", rc * 9, 12).reshape(-1, 9):
            hw = max(float(max(s[6], s[7])), cell)
            n = int(math.hypot(s[2] - s[0], s[3] - s[1]) / (cell / 2)) + 2
            for t in np.linspace(0, 1, n):
                x, z = s[0] + t * (s[2] - s[0]), s[1] + t * (s[3] - s[1])
                i0, i1 = max(int((x - hw - x0) // cell), 0), min(int((x + hw - x0) // cell) + 1, nx)
                j0, j1 = max(int((z - hw - z0) // cell), 0), min(int((z + hw - z0) // cell) + 1, nz)
                if i0 < i1 and j0 < j1: mask[j0:j1, i0:i1] = True
    return mask


@njit(cache=False)
def spill_height(F, rec, order):
    """In place: the highest ground between each cell and the window edge along its route, the height water standing
    there would have to reach to get out. It only falls downstream."""
    for i in range(len(order)):
        c = order[i]; r = rec[c]
        if r >= 0 and F[r] > F[c]: F[c] = F[r]


def runoff_field(man, hydro, x0, z0, nx, nz, cell):
    """Runoff (m3/s per km2) for each flow cell, from mean upstream discharge per area on the 5 km grid."""
    Q, A = hydro["Q"], hydro["A"]; r = Q / np.maximum(A, 1)
    k = 3   # 7x7 median-free box mean, to lose the 5 km steps
    p = np.pad(r, k, mode="edge").cumsum(0).cumsum(1); p = np.pad(p, ((1, 0), (1, 0))); s = 2 * k + 1
    r = (p[s:, s:] - p[:-s, s:] - p[s:, :-s] + p[:-s, :-s]) / s ** 2
    mpb = man["metres_per_block"]
    XM = math.radians(179.999) * 6371.0088 / (math.sqrt(3) / 2 * EE[0])
    th = math.asin(math.sqrt(3) / 2)
    YM = 6371.0088 * th * (EE[0] + EE[1] * th ** 2 + th ** 6 * (EE[2] + EE[3] * th ** 2))
    i = (((x0 + cell * (np.arange(nx) + 0.5)) * mpb / 1000 + XM) / 5).astype(int)
    j = ((YM + (z0 + cell * (np.arange(nz) + 0.5)) * mpb / 1000) / 5).astype(int)
    return r[np.ix_(np.clip(j, 0, r.shape[0] - 1), np.clip(i, 0, r.shape[1] - 1))].astype(np.float32)


def chaikin(c, n=2):
    for _ in range(n):
        if len(c) < 3: break
        q = 0.75 * c[:-1] + 0.25 * c[1:]; r = 0.25 * c[:-1] + 0.75 * c[1:]
        mid = np.empty((2 * len(q), 2)); mid[0::2] = q; mid[1::2] = r
        c = np.vstack([c[:1], mid, c[-1:]])
    return c


def route(a, man, hydro, box):
    """Every creek segment of one box, routed on its own (8 floats per segment)."""
    t0 = time.time(); cell = a.cell
    bx0, bz0, bx1, bz1 = box
    x0, z0 = int(bx0) // cell * cell, int(bz0) // cell * cell
    nx, nz = int(bx1 - x0) // cell, int(bz1 - z0) // cell
    H = heights(a.atlas, man, x0, z0, nx, nz, cell)
    missing = np.isnan(H); H[missing] = man["sea_level_y"] - 48
    sea = (H < man["sea_level_y"]).ravel()
    print(f"creeks: {nx} x {nz} cells of {cell} blocks, heights read ({time.time() - t0:.0f} s)", flush=True)
    routing = H.ravel().copy()                   # flood() fills the hollows of this copy
    wander = wander_noise(x0, z0, nx, nz, cell).ravel()
    flat = flat_cells(H).ravel()
    print(f"creeks: {100 * flat.mean():.0f}% of the window is flat")
    rec, order = flood(routing, wander, flat, nz, nx)
    del routing, wander, flat
    km2 = (cell * man["metres_per_block"] / 1000) ** 2
    q = (runoff_field(man, hydro, x0, z0, nx, nz, cell) * np.float32(km2)).ravel()
    q[sea] = 0
    river = river_cells(a.atlas, x0, z0, nx, nz, cell).ravel()
    onward = rec.copy()
    rec[river] = -1                              # what reaches a river stays in the river
    accumulate(q, rec, order)
    wet = (q >= a.qmin) & ~sea & ~river
    # no creeks through baked cities (their ruins are placed on their own ground)
    for f in glob.glob(f"{a.atlas}/city*/**/city.json", recursive=True):
        c = json.load(open(f)); bb = c.get("bounds") or c.get("bbox")
        if not bb: print(f"creeks: no bounds in {f}; not masked"); continue
        m = VALLEY_REACH + 8                                    # so that no valley reaches into the city
        i0, j0 = int(bb[0] - m - x0) // cell, int(bb[1] - m - z0) // cell
        i1, j1 = int(bb[2] + m - x0) // cell + 1, int(bb[3] + m - z0) // cell + 1
        wet.reshape(nz, nx)[max(j0, 0):max(j1, 0), max(i0, 0):max(i1, 0)] = False
    ground = H.ravel(); del H, sea
    low = ground.copy(); running_min(low, onward, order, wet | river)
    filled = ground.copy(); spill_height(filled, onward, order)
    del order
    # Follow the filled surface, dipping at most BREACH below it: one deep hollow must not drag the whole creek
    # downstream of it into a trench. Both terms only fall downstream, so their maximum does too.
    np.maximum(low, filled - BREACH, out=low)
    del filled
    cells = np.flatnonzero(wet)
    print(f"creeks: {100 * np.mean(low[cells] - ground[cells] > 3):.1f}% of creek cells are in deep hollows (gaps)")
    down = rec[cells]; indeg = np.bincount(down[down >= 0], minlength=nz * nx).astype(np.int8)
    print(f"creeks: routed, {len(cells)} creek cells ({time.time() - t0:.0f} s)", flush=True)

    def centre(ids):
        return np.column_stack([x0 + cell * (ids % nx + 0.5), z0 + cell * (ids // nx + 0.5)]).astype(float)

    del ground
    blocks, block, used = [], np.empty((1 << 20, SEG_FLOATS), np.float32), 0     # every segment, 32 bytes each
    for s in cells[indeg[cells] != 1]:          # heads and junctions
        path = [s]; cur = s
        while True:
            nxt = rec[cur]
            if nxt < 0 or not wet[nxt]: break
            path.append(nxt); cur = nxt
            if indeg[nxt] != 1: break
        if nxt >= 0 and river[nxt]:              # run on into the channel, so the two waters meet
            for _ in range(3):
                if nxt < 0 or not river[nxt]: break
                path.append(nxt); nxt = onward[nxt]
        if len(path) < 2: continue
        ids = np.array(path)
        keep = ids[::2] if (len(ids) - 1) % 2 == 0 else np.append(ids[::2], ids[-1])   # drop the 8-direction staircase
        c = chaikin(centre(keep), 3)
        L = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(c, axis=0).T))])
        if L[-1] <= 0: continue
        at = np.linspace(0, L[-1], max(2, int(L[-1] / NODE) + 1))
        c = np.column_stack([np.interp(at, L, c[:, 0]), np.interp(at, L, c[:, 1])])
        flow = np.where(river[ids], q[s], q[ids])
        flow = np.maximum.accumulate(flow)          # river cells hold no flow of their own
        hw = np.clip(0.5 + 2.5 * np.sqrt(np.interp(at / L[-1], np.linspace(0, 1, len(ids)), flow)), HW_MIN, HW_MAX)
        # two below the atlas ground: the generator's own relief sits within about two blocks of it
        level = np.floor(np.interp(at / L[-1], np.linspace(0, 1, len(ids)), low[ids])) - 2
        # to a quarter block (widths to 1/16): the files shrink to about half
        c = np.round(c * 4) / 4; hw = np.round(hw * 16) / 16
        n = len(c) - 1
        if used + n > len(block):
            blocks.append(block[:used]); block, used = np.empty((max(1 << 20, n), SEG_FLOATS), np.float32), 0
        block[used:used + n] = np.column_stack([c[:-1], c[1:], hw[:-1], hw[1:], level[:-1], level[1:]])
        used += n
    blocks.append(block[:used])
    return np.concatenate(blocks)

PACKED = 0x324B4345                           # "ECK2"; must match Creeks.java
SCALE = np.array([4, 4, 4, 4, 16, 16, 1, 1], np.float32)


def encode(segs):
    """A tile's segments as bytes. Exact, and about a quarter the size after gzip: the coordinates are whole quarter
    blocks, and a segment mostly starts where the one before it ended, so differences are small. Layout: magic, count,
    then 8 columns of zigzag int32, each split into its 4 byte planes."""
    q = np.rint(segs * SCALE).astype(np.int64)
    assert np.array_equal(q.astype(np.float32) / SCALE, segs), "creek values are not on the grid"
    x0, z0, x1, z1, h0, h1, l0, l1 = q.T
    def step(start, end): return start - np.r_[0, end[:-1]]
    cols = [step(x0, x1), step(z0, z1), x1 - x0, z1 - z0, step(h0, h1), h1 - h0, step(l0, l1), l1 - l0]
    out = [struct.pack("<ii", PACKED, len(segs))]
    for c in cols:
        out.append(((c << 1) ^ (c >> 63)).astype("<u4").view(np.uint8).reshape(-1, 4).T.tobytes())
    return b"".join(out)


def repack(atlas):
    """Rewrite an atlas's creek tiles from the old raw floats to the packed form."""
    before = after = 0
    for f in glob.glob(f"{atlas}/creeks/*.bin.gz"):
        raw = gzip.open(f).read()
        if raw[:4] == struct.pack("<i", PACKED): continue
        before += os.path.getsize(f)
        with gzip.GzipFile(f, "wb", compresslevel=6, mtime=0) as fh:
            fh.write(encode(np.frombuffer(raw, "<f4").reshape(-1, SEG_FLOATS)))
        after += os.path.getsize(f)
    print(f"creeks: repacked {before / 1e6:.1f} MB to {after / 1e6:.1f} MB")


def main():
    if sys.argv[1:2] == ["--repack"]: return repack(sys.argv[2])
    ap = argparse.ArgumentParser()
    ap.add_argument("atlas"); ap.add_argument("hydro")
    ap.add_argument("--box", type=int, nargs=4); ap.add_argument("--qmin", type=float, default=0.02)
    ap.add_argument("--cell", type=int, default=8)
    ap.add_argument("--valleys", type=float, default=14, metavar="DEPTH",
                    help="also shape valleys: the ground may stand at most DEPTH blocks above the water at the far edge "
                         "of the valley, less nearer the creek (default 14; 0 = off)")
    ap.add_argument("--piece-cells", type=float, default=200e6, metavar="N",
                    help="route the window in west-to-east pieces of about N flow cells, to fit in memory (about 40 bytes each)")
    ap.add_argument("--margin", type=int, default=512, metavar="CELLS",
                    help="how far past its own strip a piece is routed, so that neighbouring pieces agree")
    a = ap.parse_args(); t0 = time.time()
    man = json.load(open(f"{a.atlas}/atlas.json")); cell = a.cell
    b = man["bounds_blocks"]
    bx0, bz0, bx1, bz1 = a.box or (b["xmin"], b["zmin"], b["xmax"], b["zmax"])
    hydro = np.load(a.hydro)
    # piece edges on whole flat_cells() blocks, so that neighbours see the same flat country
    step = 32 * cell
    left, right = int(bx0) // cell * cell, int(bx1)
    n = max(1, math.ceil((right - left) / cell * ((bz1 - bz0) / cell) / a.piece_cells))
    cuts = [left] + [left + (right - left) * i // n // step * step for i in range(1, n)] + [right]
    parts = []
    for i, (w, e) in enumerate(zip(cuts, cuts[1:])):
        west = left if i == 0 else max(left, (w - a.margin * cell) // step * step)
        segs = route(a, man, hydro, (west, bz0, min(right, e + a.margin * cell) if i < n - 1 else right, bz1))
        if n > 1:                               # keep the lines that start in this piece's own strip
            segs = segs[(segs[:, 0] >= (w if i else -np.inf)) & (segs[:, 0] < (e if i < n - 1 else np.inf))]
            print(f"creeks: piece {i + 1} of {n} done ({time.time() - t0:.0f} s)", flush=True)
        parts.append(segs)
    segs = np.concatenate(parts); del parts
    count = len(segs)
    # a segment goes into every tile its creek or valley can reach (at most two each way)
    reach = HW_MAX + 2 + VALLEY_REACH
    lo = ((np.minimum(segs[:, :2], segs[:, 2:4]) - reach) // TILE).astype(np.int32)
    hi = ((np.maximum(segs[:, :2], segs[:, 2:4]) + reach) // TILE).astype(np.int32)
    keys, ids = [], []
    for dx in (0, 1):
        for dz in (0, 1):
            i = np.flatnonzero((lo[:, 0] + dx <= hi[:, 0]) & (lo[:, 1] + dz <= hi[:, 1]))
            keys.append((lo[i, 0] + dx).astype(np.int64) * (1 << 32) + (lo[i, 1].astype(np.int64) + dz + (1 << 31)))
            ids.append(i.astype(np.int32))
    keys = np.concatenate(keys); ids = np.concatenate(ids)
    by = np.lexsort((ids, keys)); keys, ids = keys[by], ids[by]
    starts = np.flatnonzero(np.r_[True, keys[1:] != keys[:-1]])
    out = f"{a.atlas}/creeks"; os.makedirs(out, exist_ok=True)
    for f in glob.glob(f"{out}/*.bin.gz"): os.remove(f)
    if os.path.exists(f"{out}/valleys"): os.remove(f"{out}/valleys")
    if a.valleys > 0:
        with open(f"{out}/valleys", "w") as fh: fh.write(f"{a.valleys}\n")
    size = 0
    for s0, s1 in zip(starts, np.r_[starts[1:], len(keys)]):
        tx, tz = int(keys[s0] >> 32), int(keys[s0] & 0xffffffff) - (1 << 31)
        p = f"{out}/{tx}_{tz}.bin.gz"
        with gzip.GzipFile(p, "wb", compresslevel=6, mtime=0) as fh: fh.write(encode(segs[ids[s0:s1]].astype("<f4")))
        size += os.path.getsize(p)
    print(f"creeks: {count} segments in {len(starts)} tiles, {size / 1e6:.1f} MB ({time.time() - t0:.0f} s)")


if __name__ == "__main__":
    main()
