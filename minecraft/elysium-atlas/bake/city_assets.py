"""Build the ruin library a city plan draws from: decayed .nbt buildings plus library.json.

    python3 city_assets.py OUT_DIR --lc LC_ASSETS [--ruins RUINS_DIR] [--seeds 2] [--only lc|towers|narrow|landmarks]

OUT_DIR/structures/<id>.nbt   decayed building, ground floor at local y = ground_y, cellars below it
OUT_DIR/library.json          one entry per building: id, size [x, y, z], ground_y, floors, kind, source

Sources (all procedural; nothing hand-built):
  lc      Lost Cities building assets (MIT, McJtyMods/LostCities 26.2_fabric): single 16x16 buildings at several
          floor counts, and the 2x2 multibuildings (32x32). Assembled with the ruins pipeline's lc_import logic.
  towers  Big Lost City skyscrapers and halls (CC0 per its jar) and VISTA01 towers (Clay's world save, credit
          milkshake_mp3 pending confirmation), already extracted in RUINS_DIR/sources.
  landmarks  real NYC landmarks extruded from Overture 3D building parts (landmarks.py), anchored at their real
          position; needs --overture, --city, --profile.
Every building goes through decay.py (temperate profile, no sea: the mod floods drowned lots at placement).
The ruins pipeline code is imported from RUINS_DIR/code (default /mnt/project-files/ruins).
"""
import argparse, json, os, sys, time, zlib
import numpy as np

RUINS = os.environ.get("ELYSIUM_RUINS") or "/mnt/project-files/ruins"


def lc_building(A, name, floors, cellars, seed, style="standard"):
    """One Lost Cities building (or a multibuilding) as a Volume, ground floor at y = cellars * FLOOR."""
    from volume import Volume, parse_state
    from decay import hash01
    from lc_import import entry_blocks, pick_part, FLOOR
    if name in A.multi:
        grid = A.multi[name]["buildings"]; nx, nz = len(grid), len(grid[0])
    else:
        grid = [[name]]; nx = nz = 1
    gy = cellars * FLOOR
    H = gy + floors * FLOOR + 6
    v = Volume((nx * 16, H, nz * 16), 4903)
    v.idx[...] = v.pid("minecraft:air")
    pal = A.style_palette(style, seed)
    cache = {}

    def state_id(c, local, pname):
        key = (c, pname if local else None)
        if key not in cache:
            e = (local or {}).get(c) or pal.get(c) or {"block": "minecraft:air"}
            bl = entry_blocks(e, {**pal, **(local or {})}, A.variants)
            ids = np.concatenate([np.full(n, v.pid(*parse_state(s)), np.uint16) for s, n in bl])
            cache[key] = np.resize(ids, 128)
        return cache[key]

    def place_part(pname, ox, oy, oz, overlay=False):
        p = A.parts.get(pname.split(":")[-1])
        if p is None: return
        local = {e["char"]: e for e in p.get("palette", {}).get("palette", [])} if "palette" in p else None
        for y, rows in enumerate(p["slices"]):
            wy = oy + y
            if not 0 <= wy < H: continue
            for z, row in enumerate(rows):
                for x, c in enumerate(row):
                    if overlay and c == " ": continue
                    ids = state_id(c, local, pname)
                    v.idx[ox + x, wy, oz + z] = ids[int(hash01(ox + x, wy, oz + z, seed, 901) * 128)]

    for i in range(nx):
        for k in range(nz):
            b = A.buildings[grid[i][k]]
            for f in range(-cellars, floors):
                part = pick_part(b, f, floors, cellars, hash01(i, f, k, seed, 904))
                if part: place_part(part, i * 16, gy + f * FLOOR, k * 16)
                if b.get("parts2"):
                    p2 = pick_part({"parts": b["parts2"]}, f, floors, cellars, hash01(i, f, k, seed, 905))
                    if p2: place_part(p2, i * 16, gy + f * FLOOR, k * 16, overlay=True)
    v.upgrade(force=True)
    return v, gy


LANDMARK_COLLAPSE = 0.7   # share of a normal ruin's collapse (Clay, 2026-12-24); a city file's "collapse" overrides it


def decay(v, gy, seed, profile="temperate", preweathered=False, collapse=None):
    import decay as D
    cfg = dict(D.DEFAULTS)
    if preweathered:
        cfg["keep_moss"] = 1
        collapse = D.PREWEATHERED if collapse is None else collapse
    if collapse is not None:
        for k in D.COLLAPSE: cfg[k] = cfg[k] * collapse
    dec = D.Decayer(v, seed, gy, None, profile, cfg, False, False)
    return dec.run()


def trim_top(v):
    """Drop empty (air or void) layers above the highest built block."""
    import blocks as B
    built = v.table(lambda n, p: B.category(n) != "air", void=False)[v.idx]
    ys = np.nonzero(built.any(axis=(0, 2)))[0]
    if len(ys) and ys[-1] + 2 < v.idx.shape[1]:
        v.idx = v.idx[:, :ys[-1] + 2, :]
        v.block_nbt = {k: t for k, t in v.block_nbt.items() if k[1] < ys[-1] + 2}
    return v


def narrow(v, cut=(5, 11)):
    """10x10 version of a 16x16 Lost Cities building: drop the middle 6 columns both ways (rooms shrink, walls and
    stair cores at the edges stay), for small real blocks (Lower Manhattan, rotated grids) where 16 does not fit."""
    nx, _, nz = v.idx.shape
    keep_x = [i for i in range(nx) if not cut[0] <= i < cut[1]]; keep_z = [i for i in range(nz) if not cut[0] <= i < cut[1]]
    mx = {o: n for n, o in enumerate(keep_x)}; mz = {o: n for n, o in enumerate(keep_z)}
    v.idx = v.idx[keep_x][:, :, keep_z]
    v.block_nbt = {(mx[x], y, mz[z]): t for (x, y, z), t in v.block_nbt.items() if x in mx and z in mz}
    return v


TOWERS = [
    # id, file under RUINS/sources, ground_y (local), preweathered, kind
    ("blc_tall_skyscraper", "big-lost-city/jar/data/big_lost_city/structure/tall_skyscraper.nbt", None, True, "tower"),
    ("blc_red_skyscraper", "big-lost-city/jar/data/big_lost_city/structure/red_skyscraper.nbt", None, True, "tower"),
    ("blc_black_skyscraper", "big-lost-city/jar/data/big_lost_city/structure/black_skyscraper.nbt", None, True, "tower"),
    ("blc_ruined_skyscraper", "big-lost-city/jar/data/big_lost_city/structure/ruined_skyscraper.nbt", None, True, "tower"),
    ("blc_house1", "big-lost-city/jar/data/big_lost_city/structure/house1.nbt", None, True, "low"),
    ("blc_house3", "big-lost-city/jar/data/big_lost_city/structure/house3lt.nbt", None, True, "low"),
    ("blc_store1", "big-lost-city/jar/data/big_lost_city/structure/store1.nbt", None, True, "low"),
    ("blc_warehouse", "big-lost-city/jar/data/big_lost_city/structure/warehouse.nbt", None, True, "low"),
    ("blc_power_plant", "big-lost-city/jar/data/big_lost_city/structure/power_plant.nbt", None, True, "landmark"),
]
VISTA = ["a01", "a02", "a03", "a04", "a06", "a08", "a09", "a11", "a12"]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("out"); ap.add_argument("--lc", required=True, help="LostCities data/lostcities/lostcities")
    ap.add_argument("--ruins", default=RUINS); ap.add_argument("--seeds", type=int, default=2)
    ap.add_argument("--only", choices=["lc", "towers", "narrow", "landmarks"])
    ap.add_argument("--overture", help="landmarks: fetch_overture.py output dir (landmarks.json.gz)")
    ap.add_argument("--city", help="landmarks: city file (\"landmarks\" entries: scale, bands, solid, decay)")
    ap.add_argument("--profile", help="landmarks: bake profile (projection and city patch)")
    a = ap.parse_args()
    sys.path.insert(0, os.path.join(a.ruins, "code"))
    from volume import Volume
    from lc_import import Assets
    sd = os.path.join(a.out, "structures"); os.makedirs(sd, exist_ok=True)
    libp = os.path.join(a.out, "library.json")
    lib = {e["id"]: e for e in json.load(open(libp))["buildings"]} if os.path.exists(libp) else {}

    def save(bid, v, gy, floors, kind, source, stats, t0):
        v.save_nbt(os.path.join(sd, bid + ".nbt"))
        lib[bid] = {"id": bid, "size": [int(s) for s in v.idx.shape], "ground_y": int(gy), "floors": floors,
                    "kind": kind, "source": source}
        print(f"{bid}: {v.idx.shape} gy {gy} {time.time() - t0:.1f} s chests {stats.get('chests', 0)}", flush=True)

    if a.only in (None, "lc"):
        A = Assets(a.lc)
        singles = [f"building{i}" for i in range(1, 9) if f"building{i}" in A.buildings]
        multis = [m for m in ("center", "library", "shopping", "town") if m in A.multi]
        for name in singles:
            b = A.buildings[name]; lo, hi = b.get("minfloors", 2), b.get("maxfloors", 20)
            for floors in sorted({max(lo, min(hi, f)) for f in (3, 5, 8, 12, 16, 22)}):
                for s in range(a.seeds):
                    t0 = time.time(); seed = zlib.crc32(f"{name}|{floors}|{s}".encode()) & 0xffff
                    v, gy = lc_building(A, name, floors, 1 + s % 2, seed)
                    st = decay(v, gy, seed); trim_top(v)
                    kind = "single_tall" if floors >= 12 else "single"
                    save(f"lc_{name}_f{floors}_s{s}", v, gy, floors, kind, "Lost Cities (MIT)", st, t0)
        for name in multis:
            for floors in (2, 4, 7):
                for s in range(a.seeds):
                    t0 = time.time(); seed = zlib.crc32(f"{name}|{floors}|{s}|multi".encode()) & 0xffff
                    v, gy = lc_building(A, name, floors, 1, seed)
                    st = decay(v, gy, seed); trim_top(v)
                    save(f"lc_{name}_f{floors}_s{s}", v, gy, floors, "multi", "Lost Cities (MIT)", st, t0)
    if a.only in (None, "narrow"):
        A = Assets(a.lc)
        for name in [f"building{i}" for i in range(1, 9) if f"building{i}" in A.buildings]:
            b = A.buildings[name]; lo, hi = b.get("minfloors", 2), b.get("maxfloors", 20)
            for floors in sorted({max(lo, min(hi, f)) for f in (3, 5, 8, 12)}):
                t0 = time.time(); seed = zlib.crc32(f"{name}|{floors}|narrow".encode()) & 0xffff
                v, gy = lc_building(A, name, floors, 1, seed)
                narrow(v)
                st = decay(v, gy, seed); trim_top(v)
                save(f"lc_{name}_f{floors}_n", v, gy, floors, "narrow", "Lost Cities (MIT)", st, t0)
    if a.only == "landmarks":
        import gzip
        sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
        import bake_atlas as BA   # reads --profile from argv
        import landmarks as LM
        import city_lots as CL
        from volume import VOID
        cfgs = {c["name"]: c for c in json.load(open(a.city)).get("landmarks", [])}
        def blk(lon, lat):
            x, y = BA.ee_fwd(np.asarray(lon, np.float64), np.asarray(lat, np.float64)); return x / BA.MPB, -y / BA.MPB
        C = json.load(open(a.city))
        mpb = next(p["inner_mpb"] for p in BA.P["city_patches"] if p["name"] == C["patch"])
        for L in json.load(gzip.open(os.path.join(a.overture, "landmarks.json.gz"), "rt")):
            cfg = cfgs[L["name"]]; t0 = time.time()
            lab, names, anchor, gy, anchor_local = LM.build(L, cfg, blk, mpb)
            v = Volume(lab.shape, 4903)
            air = v.pid("minecraft:air")
            lut = np.array([VOID, air] + [v.pid("minecraft:" + n) for n in names], np.uint16)
            v.idx = lut[lab]
            seed = zlib.crc32(L["name"].encode()) & 0xffff
            panes = CL.panes_of(v)
            st = decay(v, gy, seed, collapse=cfg.get("collapse", LANDMARK_COLLAPSE)) if cfg.get("decay", True) else {}
            CL.glaze(v, panes)
            trim_top(v)
            bid = "lm_" + "".join(ch if ch.isalnum() else "_" for ch in L["name"].lower()).strip("_")
            save(bid, v, gy, None, "landmark_real", "Overture Maps 3D buildings (OSM contributors, ODbL)", st, t0)
            lib[bid].update({"name": L["name"], "anchor": anchor, "anchor_local": anchor_local})
    if a.only in (None, "towers"):
        import decay as D
        src = os.path.join(a.ruins, "sources")
        for bid, rel, gy, pre, kind in TOWERS:
            for s in range(a.seeds if kind == "tower" else 1):
                t0 = time.time(); v = Volume.load(os.path.join(src, rel))
                g = gy if gy is not None else D.auto_ground(v)
                st = decay(v, g, 7 + s, preweathered=pre); trim_top(v)
                save(f"{bid}_s{s}", v, g, None, kind, "Big Lost City (CC0)", st, t0)
        for area in VISTA:
            p = os.path.join(src, "vista01", "pipeline", f"vista01_{area}_decayed.nbt")
            if not os.path.exists(p): continue
            t0 = time.time(); v = Volume.load(p); g = D.auto_ground(v); trim_top(v)
            save(f"vista01_{area}", v, g, None, "tower", "VISTA01 (Clay's world save; author to confirm)", {}, t0)
    json.dump({"format": 1, "buildings": sorted(lib.values(), key=lambda e: e["id"])}, open(libp, "w"), indent=1)
    print(len(lib), "buildings")


if __name__ == "__main__":
    main()
