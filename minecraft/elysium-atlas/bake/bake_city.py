"""Bake a city plan for the elysium_atlas city layer: streets, parks, lots (which ruin goes where), subway.

    python3 bake_city.py ATLAS_DIR LIBRARY_DIR TILE_CACHE --profile NAME --city cities/new_york.json [--png out.png]

Reads the baked atlas (ATLAS_DIR, for ground heights), the ruin library (LIBRARY_DIR from city_assets.py) and
Terrarium tiles (pre-rise ground, to tell old land from river). Writes ATLAS_DIR/city/:

  city.json                 name, bounds, tile size, template table, credits, stats
  structures/<id>.nbt       the library's ruins that the plan uses
  tiles/<tx>_<tz>.bin.gz    512 x 512 blocks, row-major (z then x), little-endian:
      b"ECTY", u16 version (1), u16 size
      u8 kind[size*size]      0 none, 1 road, 2 lot, 3 yard (rubble ground inside a block), 4 park, 5 broadway
      u8 ground[size*size]    city ground Y + 64 (0 = not in the city)
      u8 subway[size*size]    0 none, 1 tunnel, 2 station, 3 stair; bits 4-5 = stair facing (0 N, 1 E, 2 S, 3 W)
      u8 subfloor[size*size]  subway floor Y + 64 (stairs: this column's step Y + 64)
      u32 lot count, then per lot: i32 x0, i32 z0, i32 x1, i32 z1 (inclusive world box), u16 template, u8 rotation,
          u8 flags (1 = drowned), i16 base Y (template ground layer lands here), i32 seed
    A lot is stored in every tile it touches.

Layout (Manhattan): real major avenues and streets at their true positions in the city patch (patch grid frame:
avenues run along z), Broadway from the 1811-plan-breaking diagonal, parks from corners or centre + size, the old
city south of Houston as smaller irregular blocks. Other land in the patch's inner disc gets a generic grid whose
lots thin out with distance. Lots: towers where the district allows and a footprint fits, then 32x32 and 16x16
buildings filling each block from its corner, leftovers become yards. Everything is deterministic in the seed.
"""
import argparse, gzip, json, math, os, shutil, struct, sys, zlib
import numpy as np
from scipy import ndimage as ndi

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bake_atlas as BA  # noqa: E402  (profile chosen by --profile, read at import)

TILE = 512
SEA = BA.SEA_Y


def h32(*a):
    return zlib.crc32("|".join(map(str, a)).encode())


def h01(*a):
    return h32(*a) / 2**32


class Frame:
    """lon/lat <-> blocks through the profile's (patched) projection."""
    def __init__(self, patch):
        self.p = patch; self.k = patch["inner_mpb"]

    def blk(self, lon, lat):
        x, y = BA.ee_fwd(np.atleast_1d(np.asarray(lon, np.float64)), np.atleast_1d(np.asarray(lat, np.float64)))
        return x / BA.MPB, -y / BA.MPB

    def b1(self, lon, lat):
        x, z = self.blk(lon, lat); return float(x[0]), float(z[0])


def load_level(atlas, name, cell):
    """Whole level as a float grid of Y (from the tiles), with its first cell index (i0, j0)."""
    d = os.path.join(atlas, name); tiles = {}
    for f in os.listdir(d):
        tx, tz = map(int, f.split(".")[0].split("_"))
        raw = gzip.open(os.path.join(d, f)).read()
        n = struct.unpack("<H", raw[6:8])[0]
        h = np.frombuffer(raw[8:8 + 2 * n * n], "<i2").reshape(n, n)
        tiles[(tx, tz)] = h
    txs = [k[0] for k in tiles]; tzs = [k[1] for k in tiles]; n = BA.TILE
    g = np.full(((max(tzs) - min(tzs) + 1) * n, (max(txs) - min(txs) + 1) * n), -32768, np.int16)
    for (tx, tz), h in tiles.items():
        g[(tz - min(tzs)) * n:(tz - min(tzs) + 1) * n, (tx - min(txs)) * n:(tx - min(txs) + 1) * n] = h
    return g.astype(np.float64) / 8, min(txs) * n, min(tzs) * n


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("atlas"); ap.add_argument("library"); ap.add_argument("cache")
    ap.add_argument("--city", required=True); ap.add_argument("--png"); ap.add_argument("--seed", type=int, default=1)
    a = ap.parse_args()
    C = json.load(open(a.city))
    patch = next(s for s in BA.P["city_patches"] if s["name"] == C["patch"])
    F = Frame(patch); k = patch["inner_mpb"]
    # ---- city box: the patch's inner disc (blocks)
    cx, cz = F.b1(*patch["lonlat"]); R = patch["inner_m"] / k
    X0, Z0 = int(math.floor((cx - R) / TILE)) * TILE, int(math.floor((cz - R) / TILE)) * TILE
    X1, Z1 = int(math.ceil((cx + R) / TILE)) * TILE, int(math.ceil((cz + R) / TILE)) * TILE
    W, H = X1 - X0, Z1 - Z0
    print(f"city box x {X0}..{X1} z {Z0}..{Z1} ({W}x{H} blocks)", flush=True)
    xs = np.arange(X0, X1) + 0.5; zs = np.arange(Z0, Z1) + 0.5
    XB, ZB = np.meshgrid(xs, zs)
    inner = np.hypot(XB - cx, ZB - cz) < R * 0.985
    # ---- ground: atlas Y at block resolution (L1 where it covers, as the mod samples it)
    lv = {l["name"]: l for l in BA.LEVELS}
    g1, i0, j0 = load_level(a.atlas, "L1", lv["L1"]["cell"])
    Y = BA.cr_sample(g1, i0, j0, lv["L1"]["cell"], XB, ZB)
    # ---- pre-rise ground (old land vs river), Terrarium at the L1 zoom
    lon, lat, _ = BA.ee_inv(XB * BA.MPB, -ZB * BA.MPB)
    zold = BA.terrarium(lon, lat, lv["L1"]["zoom"], a.cache).astype(np.float64)
    old_land = ndi.binary_opening(zold > 0.3, iterations=2)
    # Manhattan: the old-land component holding Times Square (thin fills and bridges cut by the opening)
    from matplotlib.path import Path
    tx_, tz_ = F.b1(-73.9855, 40.758)
    mp = np.array([F.b1(*q) for q in C["manhattan_polygon"]])
    man = Path(mp).contains_points(np.c_[XB.ravel(), ZB.ravel()]).reshape(H, W) & old_land & inner
    print("Manhattan area", int(man.sum()), "blocks", flush=True)
    G = C["grid"]; wd = G["widths_blocks"]
    x5, z59 = F.b1(*G["fifth_at_59th"])
    ft = 0.3048 / k
    ave_x = {n: x5 + v * ft for n, v in G["avenues_ft"].items()}
    st_z = lambda n: z59 - (n - 59) * G["street_pitch_ft"] * ft
    kind = np.zeros((H, W), np.uint8)
    road = np.zeros((H, W), bool)
    # ---- Manhattan grid
    zN, zS = st_z(G["grid_north_street"]) - 8, st_z(G["grid_south_street"]) + 3
    oc = np.array([F.b1(*p) for p in C["old_city"]["polygon"]])
    old_city = Path(oc).contains_points(np.c_[XB.ravel(), ZB.ravel()]).reshape(H, W) & man
    grid_area = man & ~old_city & (ZB > zN)
    for n in G["kept_avenues"]:
        w = wd["wide_avenue"] if n in G["wide_avenues"] else wd["avenue"]
        road |= grid_area & (np.abs(XB - ave_x[n]) < w / 2)
    for n in G["kept_streets"]:
        w = wd["wide_street"] if n in G["wide_streets"] else wd["street"]
        road |= grid_area & (np.abs(ZB - st_z(n)) < w / 2)
    # Old city: irregular blocks (jittered grid, offsets per row and column)
    def jitter_grid(mask, px, pz, wroad, salt):
        r = np.zeros(mask.shape, bool)
        xs0 = np.arange(X0 - px, X1 + px, px); zs0 = np.arange(Z0 - pz, Z1 + pz, pz)
        for i, x in enumerate(xs0):
            xj = x + (h01(salt, "x", i) - 0.5) * px * 0.5
            # a street that runs only part of the way: irregular lengths
            z_a = Z0 + h01(salt, "xa", i) * H * 0.3; z_b = Z1 - h01(salt, "xb", i) * H * 0.3
            r |= mask & (np.abs(XB - xj) < wroad / 2) & (ZB > z_a) & (ZB < z_b)
        for j, z in enumerate(zs0):
            zj = z + (h01(salt, "z", j) - 0.5) * pz * 0.5
            r |= mask & (np.abs(ZB - zj) < wroad / 2)
        return r
    road |= jitter_grid(old_city, 27, 22, wd["street"], "old")
    # Broadway
    bw = np.array([F.b1(*p) for p in C["broadway"]])
    broadway = np.zeros((H, W), bool)
    for (ax_, az_), (bx_, bz_) in zip(bw[:-1], bw[1:]):
        vx, vz = bx_ - ax_, bz_ - az_; L2 = vx * vx + vz * vz
        x0, x1 = int(min(ax_, bx_) - 6 - X0), int(max(ax_, bx_) + 6 - X0); z0, z1 = int(min(az_, bz_) - 6 - Z0), int(max(az_, bz_) + 6 - Z0)
        sl = (slice(max(z0, 0), min(z1, H)), slice(max(x0, 0), min(x1, W)))
        t = np.clip(((XB[sl] - ax_) * vx + (ZB[sl] - az_) * vz) / L2, 0, 1)
        d = np.hypot(XB[sl] - (ax_ + t * vx), ZB[sl] - (az_ + t * vz))
        broadway[sl] |= d < wd["broadway"] / 2
    broadway &= man
    # Outer land: generic grid, density falls with distance from Midtown
    outer = inner & old_land & ~man
    ob = C["outer"]
    road |= jitter_grid(outer, int(ob["block_m"][0] / k), int(ob["block_m"][1] / k), wd["street"], "outer")
    # ---- parks
    park = np.zeros((H, W), bool)
    for p in C["parks"]:
        if "corners" in p:
            poly = np.array([F.b1(*c) for c in p["corners"]])
            park |= Path(poly).contains_points(np.c_[XB.ravel(), ZB.ravel()]).reshape(H, W)
        elif "line" in p:
            pts = np.array([F.b1(*c) for c in p["line"]]); hw = p["width_m"] / k / 2
            for (ax_, az_), (bx_, bz_) in zip(pts[:-1], pts[1:]):
                vx, vz = bx_ - ax_, bz_ - az_; L2 = vx * vx + vz * vz
                t = np.clip(((XB - ax_) * vx + (ZB - az_) * vz) / L2, 0, 1)
                park |= np.hypot(XB - (ax_ + t * vx), ZB - (az_ + t * vz)) < hw
        else:
            px_, pz_ = F.b1(*p["centre"]); sx, sz = p["size_m"][0] / k / 2, p["size_m"][1] / k / 2
            park |= (np.abs(XB - px_) < sx) & (np.abs(ZB - pz_) < sz)
    park &= inner & old_land
    # ---- ground for the plan: atlas Y, smoothed a little; water depth limit for building
    Gs = ndi.gaussian_filter(Y, 2.0)
    depth = SEA - Gs
    citymask = inner & (man | outer) & (Gs > SEA - 14)
    road &= citymask; broadway &= citymask
    kind[citymask] = 3
    kind[park & citymask] = 4
    kind[road & ~park] = 1
    kind[broadway] = 5
    # ---- districts
    def district(xb, zb):
        lon_, lat_ = BA.ee_inv(np.array([xb * BA.MPB]), np.array([-zb * BA.MPB]))[:2]
        best = None
        for d in C["districts"]:
            if d.get("old_city"):
                if old_city[int(zb - Z0), int(xb - X0)]: return d
                continue
            if "box_streets" in d:
                s0, s1 = d["box_streets"]; a0, a1 = d["box_avenues"]
                xa, xb_ = sorted((ave_x[a0], ave_x[a1]))
                if man[int(zb - Z0), int(xb - X0)] and st_z(s1) <= zb <= st_z(s0) and xa - 4 <= xb <= xb_ + 4:
                    return d
            else:
                px_, pz_ = F.b1(*d["centre"])
                if math.hypot(xb - px_, zb - pz_) < d["radius_m"] / k: return d
        return None
    # ---- library
    lib = json.load(open(os.path.join(a.library, "library.json")))["buildings"]
    by_kind = {}
    for e in lib: by_kind.setdefault(e["kind"], []).append(e)
    singles = by_kind.get("single", []) + by_kind.get("single_tall", [])
    towers = by_kind.get("tower", [])
    multis = by_kind.get("multi", [])
    lows = by_kind.get("low", [])
    used = {}
    def tidx(e):
        if e["id"] not in used: used[e["id"]] = len(used)
        return used[e["id"]]
    # ---- lots
    free = (kind == 3)
    blocks_lab, nb = ndi.label(free)
    objs = ndi.find_objects(blocks_lab)
    lots = []
    occ = np.zeros((H, W), bool)
    cen = np.array(F.b1(-73.9855, 40.758))
    for bi, sl in enumerate(objs):
        if sl is None: continue
        m = (blocks_lab[sl] == bi + 1)
        if m.sum() < 120: continue
        zz, xx = sl[0].start, sl[1].start
        ccx, ccz = X0 + xx + m.shape[1] / 2, Z0 + zz + m.shape[0] / 2
        d = district(ccx, ccz)
        if d is None:
            if not outer[zz + m.shape[0] // 2, xx + m.shape[1] // 2] and not man[zz + m.shape[0] // 2, xx + m.shape[1] // 2]:
                continue
            dist = math.hypot(ccx - cen[0], ccz - cen[1]) * k
            dens = np.clip((ob["density_zero_m"] - dist) / (ob["density_zero_m"] - ob["density_full_m"]), 0, 1)
            d = {"name": "outer", "floors": ob["floors"], "towers": 0.0, "density": float(dens)}
        dens = d.get("density", 1.0)
        mm = m.copy()
        # integral image for "rectangle all free"
        def fits(z0, x0, sz, sx):
            if z0 < 0 or x0 < 0 or z0 + sz > mm.shape[0] or x0 + sx > mm.shape[1]: return False
            return bool(mm[z0:z0 + sz, x0:x0 + sx].all())
        def place(e, z0, x0, rot, sz, sx, seed):
            gz = (zz + z0, zz + z0 + sz); gx = (xx + x0, xx + x0 + sx)
            gr = Gs[gz[0]:gz[1], gx[0]:gx[1]]
            if gr.max() - gr.min() > 7: return False
            base = int(round(float(np.median(gr))))
            mm[z0:z0 + sz, x0:x0 + sx] = False
            lots.append((X0 + gx[0], Z0 + gz[0], X0 + gx[1] - 1, Z0 + gz[1] - 1, tidx(e), rot, 1 if base < SEA else 0, base, seed))
            kind[gz[0]:gz[1], gx[0]:gx[1]] = 2
            return True
        def floors_pick(seed):
            lo, hi = d["floors"]; r = h01(seed, "fl") ** 1.4
            return lo + r * (hi - lo)
        # towers
        if towers and h01(a.seed, bi, "tw") < d.get("towers", 0):
            order = sorted(range(len(towers)), key=lambda i: h01(a.seed, bi, "tp", i))
            done = False
            for ti in order:
                e = towers[ti]; sx0, _, sz0 = e["size"]
                for rot in (0, 1):
                    sx, sz = (sx0, sz0) if rot == 0 else (sz0, sx0)
                    # anchor at the corner nearest the block's street frontage: try the four corners
                    for z0, x0 in ((0, 0), (0, mm.shape[1] - sx), (mm.shape[0] - sz, 0), (mm.shape[0] - sz, mm.shape[1] - sx)):
                        if fits(z0, x0, sz, sx) and place(e, z0, x0, rot + 2 * int(h01(a.seed, bi, "r2") * 2), sz, sx, h32(a.seed, bi, "t")):
                            done = True; break
                    if done: break
                if done: break
        # fill: 32x32 multis and 16x16 singles, scanning from the block's corner
        for z0 in range(0, mm.shape[0]):
            for x0 in range(0, mm.shape[1]):
                if not mm[z0, x0]: continue
                seed = h32(a.seed, X0 + xx + x0, Z0 + zz + z0)
                if h01(seed, "dens") > dens: mm[z0, x0] = False; continue
                f = floors_pick(seed)
                if multis and f < 9 and h01(seed, "mu") < 0.3 and fits(z0, x0, 32, 32):
                    cand = sorted(multis, key=lambda e: abs(e["floors"] - f) + h01(seed, e["id"]))
                    if place(cand[0], z0, x0, int(h01(seed, "rot") * 4), 32, 32, seed): continue
                if fits(z0, x0, 16, 16):
                    cand = [e for e in singles if e["floors"] <= max(f + 2, 3)] or singles
                    cand = sorted(cand, key=lambda e: abs(e["floors"] - f) + 2 * h01(seed, e["id"]))
                    if place(cand[0], z0, x0, int(h01(seed, "rot") * 4), 16, 16, seed): continue
                mm[z0, x0] = False
    print(f"{len(lots)} lots, {len(used)} templates", flush=True)
    # ---- subway
    sub = np.zeros((H, W), np.uint8); subf = np.zeros((H, W), np.int32)
    S = C["subway"]; depth_b = S["depth_blocks"]
    street_ground = ndi.gaussian_filter(np.where(citymask, Gs, SEA), 12)
    def line_cells(points, width):
        m = np.zeros((H, W), bool)
        for (ax_, az_), (bx_, bz_) in zip(points[:-1], points[1:]):
            vx, vz = bx_ - ax_, bz_ - az_; L2 = max(vx * vx + vz * vz, 1e-9)
            x0, x1 = int(min(ax_, bx_) - width - X0), int(max(ax_, bx_) + width - X0)
            z0, z1 = int(min(az_, bz_) - width - Z0), int(max(az_, bz_) + width - Z0)
            sl = (slice(max(z0, 0), min(z1, H)), slice(max(x0, 0), min(x1, W)))
            t = np.clip(((XB[sl] - ax_) * vx + (ZB[sl] - az_) * vz) / L2, 0, 1)
            m[sl] |= np.hypot(XB[sl] - (ax_ + t * vx), ZB[sl] - (az_ + t * vz)) < width / 2
        return m
    stations = []
    for ln in S["lines"]:
        if "avenue" in ln:
            s0, s1 = ln["streets"]; xa = ave_x[ln["avenue"]]
            if "broadway_from_street" in ln:
                sb = ln["broadway_from_street"]
                pts = [(xa, st_z(s0)), (xa, st_z(sb))]
                bwz = bw[bw[:, 1] < st_z(sb)]
                pts += [tuple(p) for p in bwz if p[1] > st_z(s1)]
            else:
                pts = [(xa, st_z(s0)), (xa, st_z(s1))]
            for n in S["station_streets"]:
                if s0 <= n <= s1:
                    zst = st_z(n)
                    # x of the line at this street
                    xl = xa
                    for (ax_, az_), (bx_, bz_) in zip(pts[:-1], pts[1:]):
                        if min(az_, bz_) <= zst <= max(az_, bz_) and az_ != bz_:
                            xl = ax_ + (zst - az_) / (bz_ - az_) * (bx_ - ax_)
                    stations.append(("ns", xl, zst))
        else:
            n = ln["street"]; zl = st_z(n); a0, a1 = ln["avenues"]
            pts = [(ave_x[a0], zl), (ave_x[a1], zl)]
        tun = line_cells(np.array(pts), 5) & man
        sub[tun & (sub == 0)] = 1
    for orient, xl, zl in stations:
        st_m = (np.abs(XB - xl) < 4.5) & (np.abs(ZB - zl) < 14) & man
        sub[st_m] = 2
        # two stairwells off the station's ends along the cross street, 2 wide, one block rise per block
        for sgn in (-1, 1):
            zc = zl
            for i in range(depth_b + 1):
                xcol = xl + sgn * (5 + i)
                for dz in (0, 1):
                    zi, xi = int(zc - Z0 + dz - 1), int(xcol - X0)
                    if 0 <= zi < H and 0 <= xi < W and man[zi, xi] and sub[zi, xi] == 0:
                        sub[zi, xi] = 3 | ((1 if sgn > 0 else 3) << 4)
                        subf[zi, xi] = i + 1   # rise above the station floor; replaced below
    floor_line = np.round(street_ground - depth_b).astype(np.int32)
    has = sub > 0
    rise = subf.copy()
    subf = np.where(has, floor_line, 0)
    stair = (sub & 0x0f) == 3
    subf[stair] = floor_line[stair] + rise[stair]
    # ---- write
    out = os.path.join(a.atlas, "city"); td = os.path.join(out, "tiles"); sdir = os.path.join(out, "structures")
    shutil.rmtree(out, ignore_errors=True); os.makedirs(td); os.makedirs(sdir)
    ground = np.where(citymask, np.clip(np.round(Gs) + 64, 1, 255), 0).astype(np.uint8)
    subfl = np.where(has, np.clip(subf + 64, 1, 255), 0).astype(np.uint8)
    L = np.array(lots, dtype=np.int64) if lots else np.zeros((0, 9), np.int64)
    ntiles = 0
    for tz in range(Z0 // TILE, Z1 // TILE):
        for tx in range(X0 // TILE, X1 // TILE):
            sl = (slice(tz * TILE - Z0, (tz + 1) * TILE - Z0), slice(tx * TILE - X0, (tx + 1) * TILE - X0))
            if not ground[sl].any(): continue
            bx0, bz0, bx1, bz1 = tx * TILE, tz * TILE, (tx + 1) * TILE - 1, (tz + 1) * TILE - 1
            sel = L[(L[:, 0] <= bx1) & (L[:, 2] >= bx0) & (L[:, 1] <= bz1) & (L[:, 3] >= bz0)] if len(L) else L
            buf = bytearray(b"ECTY" + struct.pack("<HH", 1, TILE))
            for arr in (kind, ground, sub, subfl): buf += arr[sl].astype(np.uint8).tobytes()
            buf += struct.pack("<I", len(sel))
            for r in sel:
                buf += struct.pack("<iiiiHBBhi", int(r[0]), int(r[1]), int(r[2]), int(r[3]), int(r[4]), int(r[5]), int(r[6]), int(r[7]), int(r[8]) - 2**31 if r[8] >= 2**31 else int(r[8]))
            with gzip.open(os.path.join(td, f"{tx}_{tz}.bin.gz"), "wb", compresslevel=6) as f: f.write(bytes(buf))
            ntiles += 1
    templates = [None] * len(used)
    byid = {e["id"]: e for e in lib}
    for bid, i in used.items():
        e = byid[bid]; templates[i] = {"id": bid, "size": e["size"], "ground_y": e["ground_y"], "source": e["source"]}
        shutil.copy(os.path.join(a.library, "structures", bid + ".nbt"), os.path.join(sdir, bid + ".nbt"))
    credits = sorted({e["source"] for e in templates})
    stats = {"lots": len(lots), "templates": len(templates), "tiles": ntiles, "stations": len(stations),
             "drowned_lots": int(sum(1 for l in lots if l[6] & 1)), "manhattan_blocks": int(man.sum())}
    json.dump({"format": 1, "name": C["name"], "tile_size": TILE, "bounds": [X0, Z0, X1, Z1], "sea_level_y": SEA,
               "templates": templates, "credits": credits, "stats": stats,
               "spawn_hint": {"x": int(round(tx_)), "z": int(round(tz_))}}, open(os.path.join(out, "city.json"), "w"), indent=1)
    print("wrote", out, stats, flush=True)
    if a.png:
        from PIL import Image
        img = np.zeros((H, W, 3), np.uint8)
        img[:] = (40, 60, 90)
        land = Gs >= SEA
        img[land] = (120, 130, 100)
        img[(Gs < SEA) & (Gs > SEA - 14)] = (70, 100, 130)
        img[kind == 3] = (150, 140, 120); img[kind == 4] = (60, 120, 60); img[kind == 1] = (210, 210, 200); img[kind == 5] = (250, 220, 120)
        for r in lots:
            e = templates[r[4]]
            hgt = e["size"][1] - e["ground_y"]
            c = np.clip(np.array([200, 120, 90]) - min(hgt, 160) * 0.8, 20, 255)
            if r[6] & 1: c = np.array([60, 140, 170]) - min(hgt, 160) * 0.3
            sl = (slice(r[1] - Z0, r[3] - Z0 + 1), slice(r[0] - X0, r[2] - X0 + 1))
            img[sl] = c.astype(np.uint8)
            img[r[1] - Z0, r[0] - X0:r[2] - X0 + 1] = (30, 30, 30); img[r[1] - Z0:r[3] - Z0 + 1, r[0] - X0] = (30, 30, 30)
        img[(sub & 15) == 1] = (200, 40, 200); img[(sub & 15) == 2] = (255, 0, 255); img[(sub & 15) == 3] = (255, 120, 255)
        Image.fromarray(img).save(a.png)


if __name__ == "__main__":
    main()
