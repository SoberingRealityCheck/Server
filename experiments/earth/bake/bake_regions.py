"""Ecoregion data for the 1:1 generator: a 1/120 degree ecoregion raster and one lookup table per ecoregion.

  data/ecoregions/{ix}_{iy}.gz   1200x1200 little-endian u16, 10x10 degrees; ix = floor((lon+180)/10), iy = floor((90-lat)/10);
                                 row 0 north, column 0 west. RESOLVE ECO_ID, 0 = sea or none, 65535 = rock and ice far from any
                                 ecoregion. Tiles without land are absent. Ids above 1000 are pieces cut out of an ecoregion
                                 because they have their own profile or variants (PIECES below).
  data/regions.json              see units() for the fields.

Usage: python3 bake_regions.py ECOREGIONS_SHP [--part tiles|units] [--jars DIR]
Needs numpy scipy rasterio pyshp pyyaml. The climate grids are read from the worldgen experiments folder (--exp).
Ecoregions2017.shp: https://storage.googleapis.com/teow2016/Ecoregions2017.zip, RESOLVE, CC BY 4.0.
"""
import argparse, glob, gzip, json, multiprocessing, os, struct, sys, time
import numpy as np
from scipy import ndimage as ndi

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ATLAS = os.path.join(REPO, "minecraft", "elysium-atlas")
sys.path[:0] = [os.path.join(ATLAS, "bake"), os.path.join(ATLAS, "variants")]
import regions as R                                      # variants/regions.py
import placement, treeline
from placement import Placement, FORMATION_COVER

OUT = os.path.join(HERE, "..", "data")
N, PER_DEG = 1200, 120
GROW = 5            # cells: coastal land the polygons miss takes the nearest ecoregion
ROCK, ROCK_REACH = 65535, 60     # rock and ice within this many cells (about 55 km) of an ecoregion joins it
MARGIN = ROCK_REACH + 1
LAPSE = -6.5e-3     # C per m, as in bake_atlas
RELIEF = [60.0, 400.0, 1500.0]   # m, window relief classes
ELEV_STEP, LAT_STEP = 100, 2
EXTRA_TOP = 1200    # m above the highest 10' mean: real summits stand well above a cell mean

# id -> (ecoregion, unit name in variants.json, profile id, boxes [lon0, lat0, lon1, lat1])
PIECES = {k: (c["of"], f"eco:{k}", k, c["box"]) for k, c in R.CARVE.items()}
PIECES[1399] = (399, "eco:399:florida_peninsula", 1399, [[-83.6, -90, 180, 30.3]])
PIECES[1689] = (689, "eco:689:eastern_alps", 689, [[10.0, -90, 180, 90]])
UNIT_NAME = {689: "eco:689:western_alps"}

# ---------------------------------------------------------------- raster
_polys = None

def load_polygons(shp):
    """[(bbox, geometry, id)], one per single polygon, so a tile only draws what touches it."""
    import shapefile
    out = []
    for sr in shapefile.Reader(shp, encoding="latin-1").iterShapeRecords():
        eid = int(sr.record["ECO_ID"])
        if eid < 0: continue
        g = sr.shape.__geo_interface__
        for rings in (g["coordinates"] if g["type"] == "MultiPolygon" else [g["coordinates"]]):
            a = [np.asarray(r, np.float64) for r in rings]
            lo, hi = a[0].min(0), a[0].max(0)
            out.append(((lo[0], lo[1], hi[0], hi[1]), a, eid if eid else ROCK))
    return out

def tile(key):
    from rasterio import features, transform
    ix, iy = key; W = N + 2 * MARGIN
    west, north = -180 + 10 * ix - MARGIN / PER_DEG, 90 - 10 * iy + MARGIN / PER_DEG
    east, south = west + W / PER_DEG, north - W / PER_DEG
    e = np.zeros((W, W), np.uint16)
    for shift in (-360, 0, 360):              # tiles at the date line see across it
        s = [({"type": "Polygon", "coordinates": a}, i) for (x0, y0, x1, y1), a, i in _polys
             if x0 + shift < east and x1 + shift > west and y0 < north and y1 > south]
        if s: e = features.rasterize(s, out=e, transform=transform.from_origin(west - shift, north, 1 / PER_DEG, 1 / PER_DEG))
    if not e.any(): return key, None
    lon = west + (np.arange(W) + 0.5) / PER_DEG; lat = north - (np.arange(W) + 0.5) / PER_DEG
    for new, (of, _, _, boxes) in PIECES.items():
        m = e == of
        if m.any():
            for x0, y0, x1, y1 in boxes: e[m & ((lon >= x0) & (lon < x1))[None, :] & ((lat >= y0) & (lat < y1))[:, None]] = new
    eco = (e > 0) & (e != ROCK)
    if eco.any() and (e == ROCK).any():
        d, idx = ndi.distance_transform_edt(~eco, return_indices=True)
        e = np.where((e == ROCK) & (d <= ROCK_REACH), e[tuple(idx)], e)
    d, idx = ndi.distance_transform_edt(e == 0, return_indices=True)
    e = np.where((e == 0) & (d <= GROW), e[tuple(idx)], e)[MARGIN:-MARGIN, MARGIN:-MARGIN]
    if not e.any(): return key, None
    raw = e.astype("<u2").tobytes()
    with open(os.path.join(OUT, "ecoregions", f"{ix}_{iy}.gz"), "wb") as f: f.write(gzip.compress(raw, 9, mtime=0))
    return key, int((e > 0).sum())

def tiles(shp):
    global _polys
    os.makedirs(os.path.join(OUT, "ecoregions"), exist_ok=True); t0 = time.time()
    _polys = load_polygons(shp); print(f"{len(_polys)} polygons, {time.time() - t0:.0f} s", flush=True)
    with multiprocessing.get_context("fork").Pool(4) as p:
        done = [k for k, n in p.imap_unordered(tile, [(x, y) for y in range(18) for x in range(36)]) if n]
    print(f"{len(done)} tiles, {time.time() - t0:.0f} s", flush=True)

def lookup(lon, lat):
    c, r = int((lon + 180) * PER_DEG), int((90 - lat) * PER_DEG)
    p = os.path.join(OUT, "ecoregions", f"{c // N}_{r // N}.gz")
    return int(np.frombuffer(gzip.open(p).read(), "<u2")[(r % N) * N + c % N]) if os.path.exists(p) else 0

# ---------------------------------------------------------------- climate per unit and latitude bin
def unit_cells():
    """unit id -> (10' rows, columns, fine cells of the unit in each)."""
    out = {}
    for f in glob.glob(os.path.join(OUT, "ecoregions", "*.gz")):
        ix, iy = map(int, os.path.basename(f)[:-3].split("_"))
        e = np.frombuffer(gzip.open(f).read(), "<u2").reshape(N, N); r, c = np.nonzero(e)
        k = e[r, c].astype(np.int64) << 32 | (iy * 60 + r // 20) << 16 | (ix * 60 + c // 20)
        for v, n in zip(*np.unique(k, return_counts=True)):
            out.setdefault(int(v >> 32), []).append((int(v >> 16 & 0xFFFF), int(v & 0xFFFF), int(n)))
    return {u: np.array(v) for u, v in out.items()}

class Climate:
    """The grids bake_atlas.Biomes uses, on the 10' grid, land filled over the sea the same way."""
    def __init__(self, exp):
        g = os.path.join(exp, "globe"); form = [b["id"] for b in json.load(open(os.path.join(g, "biome_v2_global.json")))["biomes"]]
        d = np.load(os.path.join(g, "biome_v2_global_10m.npz")); bio = d["biome"]
        idx = tuple(ndi.distance_transform_edt(bio == 255, return_distances=False, return_indices=True))
        self.g = {k: d[k][idx].astype(np.float32) for k in ("MI", "MAT", "Tcold", "Thot", "elev_wc", "dry_months", "med", "realm")}
        self.g["MI"] = np.log(np.maximum(self.g["MI"], 1e-3))        # averaged as a ratio: ice cells reach 1600
        self.g["base"] = ndi.uniform_filter(self.g["elev_wc"], 7, mode="wrap")
        self.g["fcover"] = np.array([FORMATION_COVER[f] for f in form] + [0.0] * (256 - len(form)), np.float32)[bio[idx]]
        self.g["pnv"] = np.load(os.path.join(g, "resolve_biome_10m.npy")).astype(np.float32)
    def mean(self, cells):
        r, c, n = cells.T; out = {}
        for k, a in self.g.items():
            v = a[r, c]
            if k in ("realm", "pnv"): u = np.unique(v); out[k] = int(u[np.argmax([n[v == x].sum() for x in u])])
            else: out[k] = float((v * n).sum() / n.sum())
        out["MI"] = float(np.exp(out["MI"])); out["med"] = out["med"] >= 0.5
        return out

def terms(place, cl, elev, relief, wet=False):
    """Placement inputs at real elevations (m) in one mean climate, as Biomes.assign makes them, on neither ridge nor hollow."""
    e = np.asarray(elev, np.float32); one = np.ones(e.shape, np.float32); dT = LAPSE * (e - cl["elev_wc"]); T = treeline.DEFAULTS
    drop = treeline.summit_drop(cl["Tcold"] + dT, e, cl["base"], T)
    trees = treeline.factor(cl["MAT"] + dT, cl["Thot"] + dT, 0 * one, 0 * one, 0 * one, T, drop)
    ct = place.cell_terms(cl["MAT"] + dT, cl["Thot"] + dT, cl["Tcold"] + dT, cl["MI"] * one, cl["dry_months"] * one, cl["fcover"] * one,
                          np.full(e.shape, cl["med"]), np.full(e.shape, cl["pnv"], np.uint8), trees)
    ct.update(relief=relief * one, zr=e, realm=np.full(e.shape, cl["realm"], np.uint8), xm=0 * one, ym=0 * one,
              coast=np.zeros(e.shape, bool), wet=np.full(e.shape, wet))
    return ct, trees

# ---------------------------------------------------------------- trees
def nbt(b):
    """A structure file as plain Python values."""
    p = 0
    def take(fmt):
        nonlocal p; v = struct.unpack_from(">" + fmt, b, p); p += struct.calcsize(">" + fmt); return v
    def text():
        nonlocal p; n, = take("H"); s = b[p:p + n].decode("utf-8", "replace"); p += n; return s
    def value(t):
        nonlocal p
        if t in (1, 2, 3, 4, 5, 6): return take("bhiqfd"[t - 1])[0]
        if t in (7, 11, 12): n, = take("i"); return list(take(f"{n}{ {7: 'b', 11: 'i', 12: 'q'}[t]}"))
        if t == 8: return text()
        if t == 9: k, n = take("bi"); return [value(k) for _ in range(n)]
        out = {}
        while (k := take("b")[0]): name = text(); out[name] = value(k)
        return out
    take("b"); text(); return value(10)

class Trees:
    def __init__(self, jars, client):
        import biome_variants as bv, db
        self.bv, self.db = bv, db
        self.src = bv.Sources(client, *jars, os.path.join(REPO, "minecraft", "overrides", "mods", "elysium_flora.jar"))
        self.leaves = bv.leaf_blocks(self.src); self.memo = {}
    def template(self, ident):
        """(height, {block: count}) of one tree template."""
        ns, path = ident.split(":")
        for z in reversed(self.src.z):
            try: t = nbt(gzip.decompress(z.read(f"data/{ns}/structure/{path}.nbt"))); break
            except KeyError: pass
        n = {}; pal = t.get("palette") or t["palettes"][0]
        ys = [b["pos"][1] for b in t["blocks"] if pal[b["state"]]["Name"] not in ("minecraft:air", "minecraft:structure_void", "minecraft:jigsaw")]
        for b in t["blocks"]: k = pal[b["state"]]["Name"]; n[k] = n.get(k, 0) + 1
        return max(ys) - min(ys) + 1, n
    def look(self, pid):
        """(main leaf block, or the trunk block of a leafless plant; typical height in blocks), None for a fallen log."""
        if pid not in self.memo: self.memo[pid] = self._look(pid)
        return self.memo[pid]
    def _look(self, pid):
        e = self.db.plants()[pid]; f = e["feature"] if e["kind"] != "ref" else self.src.get("configured_feature", e["feature"])
        c = f.get("config", {}); t = f["type"]
        if t == "minecraft:fallen_tree": return None
        if t == "minecraft:bamboo": return "minecraft:bamboo", 12
        if t.endswith(":template_tree"):
            hs, ws, n = [], [], {}
            for x in c["templates"]:
                h, blocks = self.template(x["data"]); hs.append(h); ws.append(x["weight"])
                for k, v in blocks.items(): n[k] = n.get(k, 0) + v * x["weight"]
            lv = {k: v for k, v in n.items() if k.endswith("_leaves")} or {k: v for k, v in n.items() if "air" not in k}
            return max(lv, key=lv.get), round(float(np.average(hs, weights=ws)))
        if "max_height" in c: h = (c["min_height"] + c["max_height"]) / 2
        else: tr = c["trunk_placer"]; h = tr["base_height"] + (tr.get("height_rand_a", 0) + tr.get("height_rand_b", 0)) / 2 + 1
        lv = sorted(self.leaves(pid), key=lambda b: ("dead" in b or "autumn" in b, b))
        return (lv[0] if lv else c["trunk_provider"]["state"]["Name"]), round(h)

# ---------------------------------------------------------------- units
def units(exp, jars, client):
    # one table stands for a whole unit, so the seeded noise that breaks up borders sits at its middle everywhere
    placement.value_noise = treeline.value_noise = lambda xm, ym, wave, seed: np.full(np.shape(xm), 0.5, np.float32)
    place = Placement(os.path.join(ATLAS, "bake", "data", "biome_traits.json")); clim = Climate(exp); T = Trees(jars, client); db = T.db; bv = T.bv
    res = os.path.join(ATLAS, "src", "main", "resources"); V = json.load(open(os.path.join(res, "elysium_atlas", "variants.json")))
    looks = json.load(open(os.path.join(res, "elysium_atlas", "ecoregions.json")))["ecoregions"]
    by = {(u, b): vid for vid, v in V["variants"].items() for u in v["regions"] for b in v.get("replaces", [v["parent"]])}
    biomes, index, cells, P, out, missing = [], {}, unit_cells(), db.plants(), {}, []
    def biome(unit, k):
        b = place.ids[k]; b = by.get((unit, b)) or V["fallbacks"].get(unit, {}).get(b) or b
        if b not in index: index[b] = len(biomes); biomes.append(b)
        return index[b]
    todo = {e: (UNIT_NAME.get(e, f"eco:{e}"), e) for e in db.ecoregions() if e not in PIECES}
    todo.update({k: (u, prof) for k, (_, u, prof, _) in PIECES.items()})
    names = json.load(open(os.path.join(ATLAS, "variants", "data", "ecoregions.json")))
    for uid, (unit, prof) in sorted(todo.items()):
        eco = db.ecoregions()[prof]
        if uid not in cells: missing.append(uid); continue
        cover = eco.get("tree_cover")
        if cover is None: cover = bv.TREE_COVER.get(int(names[str(prof)]["biome_num"]), 0.0) if str(prof) in names else 0.0
        s = db.surface(eco); soil = s and {"rock": s["rock"], "strata": s["strata"] or None, "strata_depth": s["strata_depth"], "outcrops": s["outcrops"],
                                          "soil": [{"block": b, "share": a} for b, a in s["soil"].items()], "top": s["top"], "subsoil": s["subsoil"]}
        nic = db.niches(eco); tint = looks.get(str(prof), {}).get("leaves", {}); trees = []
        for p, w in (eco.get("trees") or {}).items():
            l = T.look(p)
            if l and w > 0: trees.append({"name": P[p]["name"], "leaves": l[0], "weight": w, "height": l[1], "niche": nic.get(p),
                                          "colour": tint.get(l[0]) or P[p]["leaf"]})
        f = os.path.join(res, "data", "elysium", "worldgen", "configured_feature", "flora", str(prof), "trees.json"); land = None
        if os.path.exists(f):
            c = json.load(open(f))["config"]
            if c.get("landscape"): land = dict(c["landscape"], **({"patches": c["patches"]} if c.get("patches") else {}))
        cc = cells[uid]; lat = 90 - (cc[:, 0] + 0.5) / 6; b = np.floor(lat / LAT_STEP).astype(int); b0, b1 = b.min(), b.max()
        top = int(clim.g["elev_wc"][cc[:, 0], cc[:, 1]].max()) + EXTRA_TOP; elev = np.arange(0, top + ELEV_STEP, ELEV_STEP)
        have = np.unique(b); table, line = [], []
        for k in range(b0, b1 + 1):
            cl = clim.mean(cc[b == have[np.argmin(np.abs(have - k))]])
            table.append([[biome(unit, x) for x in place.pick(terms(place, cl, elev, r)[0])] for r in RELIEF])
            fine = np.arange(0, 9000, 10); bare = terms(place, cl, fine, 400)[1] < 0.5
            line.append(int(fine[np.argmax(bare)]) if bare.any() else None)
        cl = clim.mean(cc); low = np.percentile(clim.g["elev_wc"][cc[:, 0], cc[:, 1]], 10)
        ct = terms(place, cl, np.array([low]), 30.0, wet=True)[0]
        k = min(range(len(place.niches)), key=lambda i: place.scores(place.niches[i], ct)[0])
        wet = biome(unit, k) if place.scores(place.niches[k], ct)[0] < 500 else None
        out[str(uid)] = {"name": eco["name"], "tree_cover": cover, "soil": soil, "trees": trees, "landscape": land,
                         "biomes": {"lat0": int(b0) * LAT_STEP, "lat_step": LAT_STEP, "elev0": 0, "elev_step": ELEV_STEP, "table": table},
                         "wet": wet, "treeline_m": line}
    with open(os.path.join(OUT, "regions.json"), "w") as f:
        json.dump({"relief_m": RELIEF, "biomes": biomes, "units": out}, f, separators=(",", ":"))
    print(f"{len(out)} units, {len(biomes)} biomes; in the database but not on the raster: {missing}")

def check():
    d = json.load(open(os.path.join(OUT, "regions.json"))); B = d["biomes"]
    for lat, lon in ((43.74, -110.80), (35.78, -106.62), (35.8, -106.6), (29.95, -90.07)):
        u = lookup(lon, lat); print(f"\n{lat} {lon}: {u}"); x = d["units"].get(str(u))
        if not x: continue
        k = int((lat - x["biomes"]["lat0"]) // LAT_STEP); t = x["biomes"]["table"][k]
        print(x["name"], x["tree_cover"], "treeline", x["treeline_m"], "wet", x["wet"] is not None and B[x["wet"]], "\n", x["soil"])
        for tr in x["trees"]: print("  ", tr)
        print("  landscape", x["landscape"] and list(x["landscape"]))
        for e in range(0, len(t[0]), 5): print(f"  {e * 100:5d} m", *[B[t[r][e]].split("/")[-1] for r in range(3)], sep=" | ")

if __name__ == "__main__":
    a = argparse.ArgumentParser(); a.add_argument("shp"); a.add_argument("--part", choices=("tiles", "units", "check"))
    a.add_argument("--exp", default="/mnt/project-files/worldgen-experiments"); a.add_argument("--client", default="/opt/mc/minecraft-client.jar")
    a.add_argument("--jars", default="/opt/mc/cache"); a = a.parse_args()
    jars = [j for n in ("terrestria", "BiomesOPlenty", "WilderWild", "Terralith") for j in glob.glob(os.path.join(a.jars, n + "*.jar"))]
    if a.part in (None, "tiles"): tiles(a.shp)
    if a.part in (None, "units"): units(a.exp, jars, a.client)
    if a.part in (None, "check"): check()
