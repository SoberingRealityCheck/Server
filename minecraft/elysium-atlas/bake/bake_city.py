"""Bake a city plan for the elysium_atlas city layer: streets, parks, lots (which ruin goes where), subway.

    python3 bake_city.py ATLAS_DIR LIBRARY_DIR TILE_CACHE --profile NAME --city cities/new_york.json [--png out.png]

Reads the baked atlas (ATLAS_DIR, for ground heights), the ruin library (LIBRARY_DIR from city_assets.py) and
Terrarium tiles (pre-rise ground, to tell old land from river). Writes ATLAS_DIR/city/:

  city.json                 name, bounds, tile size, template table, credits, stats
  structures/<id>.nbt       the library's ruins that the plan uses
  tiles/<tx>_<tz>.bin.gz    512 x 512 blocks, row-major (z then x), little-endian:
      b"ECTY", u16 version (1), u16 size
      u8 kind[size*size]      0 none, 1 road, 2 lot, 3 yard (rubble ground inside a block), 4 park, 5 broadway,
                              6 bridge (ground = deck Y, sub = flags 1 edge 2 pier 4 gap 8 tower 16 stone
                              32 river below, its surface Y in subfloor),
                              7 pier (ground = sea level), 8 seawall (ground = quay Y),
                              9 inland water (ground = surface Y, sub = depth; 0 = stone sill at the disc's rim)
      u8 ground[size*size]    city ground Y + y_offset (city.json; 64 unless the city is high) (0 = not in the city)
      u8 subway[size*size]    0 none, 1 tunnel, 2 station, 3 stair; bits 4-5 = stair facing (0 N, 1 E, 2 S, 3 W)
      u8 subfloor[size*size]  subway floor Y + 64 (stairs: this column's step Y + 64)
      u32 lot count, then per lot: i32 x0, i32 z0, i32 x1, i32 z1 (inclusive world box), u16 template, u8 rotation,
          u8 flags (1 = drowned; bits 1-7 building use, see USES), i16 base Y (template ground layer lands here), i32 seed
    A lot is stored in every tile it touches.

Layout (Manhattan): real major avenues and streets at their true positions in the city patch (patch grid frame:
avenues run along z), Broadway from the 1811-plan-breaking diagonal, parks from corners or centre + size, the old
city south of Houston as smaller irregular blocks. Other land in the patch's inner disc gets a generic grid whose
lots thin out with distance. Lots: towers where the district allows and a footprint fits, then 32x32 and 16x16
buildings filling each block from its corner (10x10 cut-down ones where 16 does not fit), leftovers become yards. Everything is deterministic in the seed.

With --overture DIR (fetch_overture.py): the old city and the other boroughs use real roads (every major road;
minor streets kept whole by name with probability outer.keep_minor, so blocks are big enough for 16-block ruins),
real parks are added, building heights come from the real buildings around each lot (1 block = 1 m up), lot
density from the real built-up share, bridges that cross water become raised decks (towers from "bridges" in the
city file), real piers become half-sunk decks, and dry shores get a seawall.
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


class Footprints:
    """Real building footprints rasterised on the plan grid: per pixel the index of the tallest building over it
    and the height in metres (building parts raise it where Overture has setbacks)."""
    def __init__(self, d, F, X0, Z0, W, H, looks=None):
        import pyarrow.parquet as pq, shapely
        from rasterio import features
        t = pq.read_table(os.path.join(d, "footprints.parquet"),
                          columns=["geometry", "height", "num_floors", "facade_color", "facade_material", "class"] + [c for c in ("name", "id", "roof_shape", "roof_color") if c in pq.read_schema(os.path.join(d, "footprints.parquet")).names])
        g = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
        h = np.array([np.nan if v is None else v for v in t["height"].to_pylist()], float)
        nf = np.array([np.nan if v is None else v for v in t["num_floors"].to_pylist()], float)
        h = np.where(np.isfinite(h), h, nf * 3.5); h = np.where(np.isfinite(h), h, 10.0)
        def proj(xy):
            x, z = F.blk(xy[:, 0], xy[:, 1]); return np.c_[x - X0, z - Z0]
        g = shapely.transform(g, proj)
        self.hb = h
        order = np.argsort(h)                       # tallest drawn last wins
        ok = [i for i in order if g[i] is not None and not g[i].is_empty]
        self.idx = features.rasterize(((g[i], i + 1) for i in ok), out_shape=(H, W), fill=0, dtype="int32",
                                      all_touched=False)
        self.h = np.where(self.idx > 0, h[np.maximum(self.idx - 1, 0)], 0.0)
        pp = os.path.join(d, "parts.parquet")
        if os.path.exists(pp):
            pt = pq.read_table(pp, columns=["geometry", "height", "building_id"])
            pg = shapely.transform(shapely.from_wkb(pt["geometry"].to_numpy(zero_copy_only=False)), proj)
            ph = np.array([0.0 if v is None else v for v in pt["height"].to_pylist()], float)
            # parts that stop far below their building are only its podium, and would cut the tower down to it
            top = {}
            for b, v in zip(pt["building_id"].to_pylist(), ph): top[b] = max(top.get(b, 0.0), v)
            tall = dict(zip(t["id"].to_pylist(), h)) if "id" in t.column_names else {}
            ph = np.array([0.0 if top[b] < 0.6 * tall.get(b, 0.0) else v for b, v in zip(pt["building_id"].to_pylist(), ph)])
            po = np.argsort(ph)
            hp = features.rasterize(((pg[i], float(ph[i])) for i in po if ph[i] > 0 and pg[i] is not None),
                                    out_shape=(H, W), fill=0.0, dtype="float32")
            self.h = np.where(hp > 0, hp, self.h)       # a building's parts carry its setbacks
        import city_lidar                               # real roof shapes, where city_lidar.py found any
        mapped = np.array([v is not None for v in t["height"].to_pylist()]) | np.isfinite(nf)
        self.lidar = city_lidar.apply(d, F, X0, Z0, self.idx, self.h, np.where(mapped, h, np.nan))
        if self.lidar: print("lidar:", json.dumps({k: v for k, v in self.lidar.items() if k != "tallest_checked"}), flush=True)
        self.colour = t["facade_color"].to_pylist(); self.material = t["facade_material"].to_pylist(); self.cls = t["class"].to_pylist()
        self.name = t["name"].to_pylist() if "name" in t.column_names else None
        self.looks = looks or {}
        self.roof = t["roof_shape"].to_pylist() if "roof_shape" in t.column_names else None
        self.roof_colour = t["roof_color"].to_pylist() if "roof_color" in t.column_names else None
        aerial = os.path.join(d, "roofs.json")           # roof colours city_aerial.py measured; a mapped one wins
        if os.path.exists(aerial) and "id" in t.column_names:
            seen = json.load(open(aerial)); mine = self.roof_colour or [None] * len(h)
            self.roof_colour = [m or seen.get(b) for m, b in zip(mine, t["id"].to_pylist())]
        print(f"footprints: {len(ok)} buildings, {int((self.idx > 0).sum())} pixels", flush=True)

    def info(self, i):
        q = {"colour": self.colour[i], "material": self.material[i], "cls": self.cls[i]}
        if self.roof_colour: q["roof_colour"] = self.roof_colour[i]
        look = self.looks.get(self.name[i]) if self.name else None
        if look: q["look"] = look
        return q

    def info_auto(self, i, seed):
        """info() plus the roof. A building with no mapped colour borrows one from the city's own mapped buildings of
        its height band when there are enough of them, so a city keeps its real colours."""
        self.pool(); q = self.info(i); q["roof"] = self.roof[i] if self.roof else None; q["roof_colour"] = self.roof_colour[i] if self.roof_colour else None
        if not q["colour"] and not q["material"]:
            pool = self.pool().get(self.band[i], [])
            if len(pool) >= 60 and h01(seed, "hue") < 0.7: q["colour"] = pool[h32(seed, "pick") % len(pool)]
        return q

    def pool(self):
        if not hasattr(self, "_pool"):
            import re
            self.band = np.digitize(self.hb, (25, 110)); self._pool = {}
            for c, b in zip(self.colour, self.band):
                if c and re.fullmatch(r"#[0-9A-Fa-f]{6}", c): self._pool.setdefault(int(b), []).append(c)
            for i, c in enumerate(self.colour):
                if c and not re.fullmatch(r"#[0-9A-Fa-f]{6}", c): self.colour[i] = None
        return self._pool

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


def detail_level(lon, lat):
    """The detail level the mod samples at this point: finest cells first, then the later one in the profile."""
    hit = [(l["cell"], -i, l) for i, l in enumerate(BA.LEVELS[1:])
           if l["extent"][0] <= lon <= l["extent"][1] and l["extent"][2] <= lat <= l["extent"][3]]
    if not hit: raise SystemExit(f"no detail level covers {lat:.3f}, {lon:.3f}")
    return min(hit, key=lambda h: h[:2])[2]


SF = 1.0   # widths below are tuned at 7.5 m per block; main() sets SF = 7.5 / inner_mpb so they keep their metres
ROAD_W = {"motorway": 6, "trunk": 6, "primary": 5, "secondary": 5, "tertiary": 4,
          "residential": 3, "unclassified": 3, "living_street": 3, "pedestrian": 3}
MINOR = {"residential", "unclassified", "living_street", "pedestrian"}
PARK_CLASSES = {"park", "village_green", "cemetery", "nature_reserve", "recreation_ground"}


def densify(ring, step=0.0005):
    """Points at most `step` degrees apart. The lens is strongly curved, so a long straight edge (a clipped lake's side)
    must be projected point by point, not by its two ends."""
    import shapely
    r = np.asarray(ring, np.float64)
    return r if len(r) < 2 else shapely.get_coordinates(shapely.segmentize(shapely.linestrings(r), step))


class Overture:
    """Real roads, parks, bridges and building heights (fetch_overture.py output), in plan pixels (block - box origin)."""
    def __init__(self, d, F, X0, Z0, W, H):
        self.W, self.H = W, H
        roads = json.load(gzip.open(os.path.join(d, "roads.json.gz"), "rt"))
        n = [len(r["p"]) for r in roads]
        allp = np.array([q for r in roads for q in r["p"]], np.float64)
        x, z = F.blk(allp[:, 0], allp[:, 1])
        xy = np.c_[x - X0, z - Z0]
        self.lines = []
        i = 0
        for r, m in zip(roads, n):
            pts = xy[i:i + m]; i += m
            if ((pts[:, 0] < -50) | (pts[:, 0] > W + 50) | (pts[:, 1] < -50) | (pts[:, 1] > H + 50)).all(): continue
            key = r["n"] or f"{r['p'][0][0]:.4f},{r['p'][0][1]:.4f}"
            self.lines.append({"c": r["c"], "n": r["n"], "keep": h01("street", key), "bridge": "is_bridge" in r["f"],
                               "tunnel": "is_tunnel" in r["f"], "pts": pts})
        parks = json.load(gzip.open(os.path.join(d, "parks.json.gz"), "rt"))
        self.park_rings = []
        for p in parks:
            if p["c"] not in PARK_CLASSES: continue
            for ring in p["p"]:
                ring = densify(ring)
                x, z = F.blk(ring[:, 0], ring[:, 1])
                self.park_rings.append(np.c_[x - X0, z - Z0])
        self.subway = [l["pts"] for l in self.lines if l["c"] == "subway" and l["tunnel"]]
        self.stations = []
        sp = os.path.join(d, "stations.json.gz")
        if os.path.exists(sp):
            st = json.load(gzip.open(sp, "rt"))
            if st:
                q = np.array([s_["p"] for s_ in st], np.float64)
                x, z = F.blk(q[:, 0], q[:, 1])
                self.stations = [(n_["n"], float(a_ - X0), float(b_ - Z0)) for n_, a_, b_ in zip(st, x, z)]
        self.water_polys = None; wp = os.path.join(d, "water.json.gz")
        if os.path.exists(wp):
            self.water_polys = []
            for q in json.load(gzip.open(wp, "rt")):
                rr = []
                for ring in q["p"]:
                    ring = densify(ring); x, z = F.blk(ring[:, 0], ring[:, 1]); rr.append(np.c_[x - X0, z - Z0])
                self.water_polys.append(rr)
        self.pier_items = []
        pp = os.path.join(d, "piers.json.gz")
        for q in (json.load(gzip.open(pp, "rt")) if os.path.exists(pp) else []):
            ring = np.asarray(q["p"], np.float64)
            x, z = F.blk(ring[:, 0], ring[:, 1])
            self.pier_items.append((q["t"], np.c_[x - X0, z - Z0]))
        b = np.load(os.path.join(d, "buildings.npz"))
        ok = np.isfinite(b["height_m"]) & (b["height_m"] > 2)
        x, z = F.blk(b["lon"][ok], b["lat"][ok])
        xi, zi = np.floor(x - X0).astype(int), np.floor(z - Z0).astype(int)
        inb = (xi >= 0) & (xi < W) & (zi >= 0) & (zi < H)
        hr = np.zeros((H, W), np.float32)
        np.maximum.at(hr, (zi[inb], xi[inb]), b["height_m"][ok][inb])
        cov = np.zeros((H, W), np.float32)
        np.add.at(cov, (zi[inb], xi[inb]), b["area_m2"][ok][inb] / (F.k * F.k))
        # tallest real building within ~4 blocks (one 30 m neighbourhood) and built-up share within ~10 blocks
        self.height = ndi.maximum_filter(hr, size=9)
        self.cover = np.clip(ndi.uniform_filter(cov, size=21), 0, 1)
        print(f"overture: {len(self.lines)} road lines, {len(self.park_rings)} park rings, {int(inb.sum())} buildings with height", flush=True)

    def _draw(self, items):
        from PIL import Image, ImageDraw
        im = Image.new("L", (self.W, self.H), 0); dr = ImageDraw.Draw(im)
        for pts, w in items:
            p = [tuple(q) for q in pts]
            if len(p) > 1: dr.line(p, fill=255, width=w)
            if w >= 4:
                for q in p: dr.ellipse([q[0] - w / 2, q[1] - w / 2, q[0] + w / 2, q[1] + w / 2], fill=255)
        return np.asarray(im) > 0

    def roads(self, keep_minor, classes=None, minor=MINOR, width=None):
        """Road mask: every major road, minor streets kept whole by name with probability keep_minor (bigger blocks
        than the real ones, so 16-block ruins fit); tunnels left out."""
        items = []
        for l in self.lines:
            if l["c"] not in ROAD_W or l["tunnel"]: continue
            if classes and l["c"] not in classes: continue
            if l["c"] in minor and l["keep"] >= keep_minor: continue
            items.append((l["pts"], width or max(1, int(round(ROAD_W[l["c"]] * SF)))))
        return self._draw(items)

    def bridges(self):
        items = [(l["pts"], int(round((ROAD_W[l["c"]] + 2) * SF))) for l in self.lines
                 if l["bridge"] and l["c"] in ("motorway", "trunk", "primary", "secondary", "tertiary")]
        return self._draw(items)

    def water(self):
        """Water polygons (rivers, lakes, docks, sea) minus their islands, or None if the download has none."""
        from PIL import Image, ImageDraw
        if self.water_polys is None: return None
        out = np.zeros((self.H, self.W), bool)
        for rings in self.water_polys:
            lo, hi = rings[0].min(0), rings[0].max(0)
            x0, z0 = np.maximum(np.floor(lo).astype(int), 0); x1, z1 = min(int(hi[0]) + 2, self.W), min(int(hi[1]) + 2, self.H)
            if x1 <= x0 or z1 <= z0: continue
            im = Image.new("L", (int(x1 - x0), int(z1 - z0)), 0); dr = ImageDraw.Draw(im)
            for i, r in enumerate(rings):
                if len(r) >= 3: dr.polygon([(q[0] - x0, q[1] - z0) for q in r], fill=0 if i else 255)
            out[z0:z1, x0:x1] |= np.asarray(im) > 0
        return out

    def piers(self):
        from PIL import Image, ImageDraw
        im = Image.new("L", (self.W, self.H), 0); dr = ImageDraw.Draw(im)
        for t, r in self.pier_items:
            p = [tuple(q) for q in r]
            if t == "poly" and len(p) >= 3: dr.polygon(p, fill=255)
            elif len(p) > 1: dr.line(p, fill=255, width=int(round(3 * SF)))
        return np.asarray(im) > 0

    def parks(self):
        from PIL import Image, ImageDraw
        im = Image.new("L", (self.W, self.H), 0); dr = ImageDraw.Draw(im)
        for r in self.park_rings:
            if len(r) >= 3: dr.polygon([tuple(q) for q in r], fill=255)
        return np.asarray(im) > 0


def jitter_grid(mask, px, pz, wroad, salt, X0, Z0, X1, Z1, H, XB, ZB):
    """Old city without map data: irregular blocks (jittered grid, offsets per row and column)."""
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


def manhattan(C, F, k, OV, XB, ZB, X0, Z0, X1, Z1, W, H, inner, old_land):
    """New York's authored layout: the street grid by avenue offsets and street numbers, the old city and Broadway.
    Returns (Manhattan mask, old-city mask, roads, Broadway mask, avenue x by name, street z by number, Broadway points)."""
    from matplotlib.path import Path
    # Manhattan: the old-land component holding Times Square (thin fills and bridges cut by the opening)
    mp = np.array([F.b1(*q) for q in C["manhattan_polygon"]])
    man = Path(mp).contains_points(np.c_[XB.ravel(), ZB.ravel()]).reshape(H, W) & old_land & inner
    print("Manhattan area", int(man.sum()), "blocks", flush=True)
    G = C["grid"]; wd = {n_: v_ * SF for n_, v_ in G["widths_blocks"].items()}
    x5, z59 = F.b1(*G["fifth_at_59th"])
    ft = 0.3048 / k
    ave_x = {n: x5 + v * ft for n, v in G["avenues_ft"].items()}
    st_z = lambda n: z59 - (n - 59) * G["street_pitch_ft"] * ft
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
    if OV:
        road |= OV.roads(C["outer"].get("keep_minor_old_city", 0.3), minor=MINOR | {"secondary", "tertiary"}) & old_city
        road |= OV.roads(0.0, classes=("motorway", "trunk")) & grid_area
    else:
        road |= jitter_grid(old_city, int(27 * SF), int(22 * SF), wd["street"], "old", X0, Z0, X1, Z1, H, XB, ZB)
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
    return man, old_city, road, broadway, ave_x, st_z, bw


def weirs(level, m):
    """Largest one-cell step in river level: more than 1 would stand as a wall of water."""
    a = np.where(m, level, np.nan); q = [np.nanmax(np.abs(np.diff(a, axis=i))) if m.any() and np.isfinite(np.diff(a, axis=i)).any() else 0 for i in (0, 1)]
    return int(max(q))


# what a building was, for loot (city/Stashes.Use in the mod reads it from the lot's flag byte; 0 = not mapped)
USES = {1: ("house", "apartments", "residential", "detached", "semidetached_house", "terrace", "dormitory", "bungalow", "hotel"),
        2: ("retail", "supermarket", "kiosk", "commercial", "restaurant"),
        3: ("office",),
        4: ("hospital", "clinic"),
        5: ("school", "university", "college", "church", "cathedral", "civic", "government", "public", "library", "museum", "fire_station"),
        6: ("industrial", "warehouse", "garage", "garages", "factory", "shed", "hangar")}


def use_bits(cls):
    """A building class as the flag bits above the drowned bit."""
    cls = (cls or "").lower()
    return next((code << 1 for code, names in USES.items() if cls in names), 0)


def landmark_box(e, F):
    ax, az = F.b1(*e["anchor"]); sx, _, sz = e["size"]; ox, oz = e["anchor_local"]
    x0, z0 = int(round(ax - ox)), int(round(az - oz))
    return x0, z0, x0 + sx - 1, z0 + sz - 1


def noise(XB, ZB, scale, seed):
    """Smooth random field in -1..1 with features about scale blocks across, fixed to world coordinates."""
    u, v = (XB / scale).astype(np.float32), (ZB / scale).astype(np.float32)
    u0, v0 = math.floor(u.min()), math.floor(v.min())
    lat = np.random.default_rng([seed, int(scale), u0 & 0xffffff, v0 & 0xffffff]).uniform(-1, 1, (int(v.max() - v0) + 2, int(u.max() - u0) + 2)).astype(np.float32)
    return ndi.map_coordinates(lat, [v - v0, u - u0], order=1)


def ragged_disc(XB, ZB, cx, cz, R, depth, seed):
    """The city's footprint: its disc with a frayed rim. Bays reach in up to depth * R, fragments lie beyond them.
    Also returns how far inside the rim each column is, in units of R (negative outside)."""
    n = sum(a_ * noise(XB, ZB, s_, seed + i) for i, (s_, a_) in enumerate(((R / 5, 1.0), (R / 14, 0.55), (R / 40, 0.3), (7, 0.1))))
    d = np.hypot(XB - cx, ZB - cz).astype(np.float32) / R
    inside = 0.99 - depth * np.clip(0.5 + 0.9 * n, 0, 1) - d
    return inside > 0, inside


def thin_buildings(FP, inside, band, seed, XB, ZB):
    """Fewer buildings toward the rim: drop whole buildings, in clumps, more of them the closer they are to the edge."""
    ids = FP.idx.ravel(); n = int(ids.max()) + 1
    if n < 2: return 0
    cells = np.bincount(ids, minlength=n); at = np.maximum(cells, 1)
    mean = lambda a_: np.bincount(ids, weights=a_.ravel(), minlength=n) / at
    px, pz, depth_in = mean(XB), mean(ZB), mean(inside)
    luck = 0.5 + 0.55 * noise(px[None], pz[None], 60, seed + 9)[0] + 0.45 * (np.random.default_rng(seed).random(n) - 0.5)
    t = np.clip(depth_in / band, 0, 1); keep = (depth_in > 0) & (luck < t * t * (3 - 2 * t) * 1.3)
    keep[0] = False
    drop = ~keep[FP.idx]
    FP.idx[drop] = 0; FP.h[drop] = 0
    return int((~keep[1:] & (cells[1:] > 0)).sum())


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("atlas"); ap.add_argument("library"); ap.add_argument("cache")
    ap.add_argument("--city", required=True); ap.add_argument("--png"); ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--out", help="where the plan goes (default ATLAS_DIR/city; one world with several cities uses ATLAS_DIR/cities/NAME)")
    ap.add_argument("--overture", help="DIR from fetch_overture.py: real roads, parks, bridges and building heights")
    ap.add_argument("--real-buildings", nargs=4, type=float, metavar=("LON0", "LAT0", "LON1", "LAT1"),
                    help="city blocks inside this box get ruins shaped by their real buildings (realbuild.py; needs "
                         "--overture with footprints.parquet), instead of library ruins")
    ap.add_argument("--rb-style", choices=["ruin", "standing"],
                    help="ruin: heavy collapse everywhere; standing: buildings over 50 blocks keep walls and corners "
                         "(light decay) and lose upper floors instead. Default: ruin for authored cities, standing for city_setup.py ones")
    a = ap.parse_args()
    C = json.load(open(a.city))
    auto = C.get("streets") == "overture"     # city_setup.py cities: real streets, water and buildings everywhere, nothing authored
    if auto and not a.overture: ap.error("this city file needs --overture")
    patch = next(s for s in BA.P["city_patches"] if s["name"] == C["patch"])
    F = Frame(patch); k = patch["inner_mpb"]
    global SF
    SF = 7.5 / k
    lens = patch.get("ring") == "lens"     # true-scale city: real building heights, landmarks 1:1
    # ---- city box: the patch's inner disc (blocks)
    cx, cz = F.b1(*patch["lonlat"]); R = patch["inner_m"] / k
    X0, Z0 = int(math.floor((cx - R) / TILE)) * TILE, int(math.floor((cz - R) / TILE)) * TILE
    X1, Z1 = int(math.ceil((cx + R) / TILE)) * TILE, int(math.ceil((cz + R) / TILE)) * TILE
    W, H = X1 - X0, Z1 - Z0
    print(f"city box x {X0}..{X1} z {Z0}..{Z1} ({W}x{H} blocks)", flush=True)
    xs = np.arange(X0, X1) + 0.5; zs = np.arange(Z0, Z1) + 0.5
    XB, ZB = np.meshgrid(xs, zs)
    edge = C.get("edge", {})          # {"depth": how far bays cut in, "band": width of the thinning rim}, in city radii
    inner, inside = ragged_disc(XB, ZB, cx, cz, R, edge.get("depth", 0.18), a.seed)
    disc = np.hypot(XB - cx, ZB - cz) < R * 0.985      # rivers and lakes keep the full disc, so they are not cut off
    # ---- ground: atlas Y at block resolution (L1 where it covers, as the mod samples it)
    lv = detail_level(*(C["centre"] if auto else patch["lonlat"]))
    g1, i0, j0 = load_level(a.atlas, lv["name"], lv["cell"])
    Y = BA.cr_sample(g1, i0, j0, lv["cell"], XB, ZB)
    # ---- pre-rise ground (old land vs river), Terrarium at the L1 zoom
    lon, lat, _ = BA.ee_inv(XB * BA.MPB, -ZB * BA.MPB)
    zold = BA.terrarium(lon, lat, lv["zoom"], a.cache).astype(np.float64)
    old_land = ndi.binary_opening(zold > 0.3, iterations=2)
    OV = Overture(a.overture, F, X0, Z0, W, H) if a.overture else None
    FP = Footprints(a.overture, F, X0, Z0, W, H, C.get("looks")) if a.real_buildings or auto else None
    if FP is not None:
        print(f"ragged edge: {thin_buildings(FP, inside, edge.get('band', 0.12), a.seed, XB, ZB)} buildings dropped outside and along the rim", flush=True)
    hiwater = np.zeros((H, W), bool); level = np.zeros((H, W))
    if auto:
        wm = OV.water()
        if wm is not None: old_land = ~wm      # mapped water, so cities below sea level (Amsterdam, New Orleans) stay land
    from matplotlib.path import Path
    tx_, tz_ = F.b1(*(C["centre"] if auto else (-73.9855, 40.758)))
    man = np.zeros((H, W), bool); old_city = man; kind = np.zeros((H, W), np.uint8); road = np.zeros((H, W), bool); broadway = np.zeros((H, W), bool)
    if not auto:
        man, old_city, road, broadway, ave_x, st_z, bw = manhattan(C, F, k, OV, XB, ZB, X0, Z0, X1, Z1, W, H, inner, old_land)
    outer = inner & old_land & ~man
    ob = C["outer"]
    if auto:      # true street widths, but never through a real building: only the middle of a street may cut one
        road |= outer & ((OV.roads(ob.get("keep_minor", 1.0)) & (FP.idx == 0)) | OV.roads(ob.get("keep_minor", 1.0), width=2))
    elif OV:
        road |= OV.roads(ob.get("keep_minor", 0.45)) & outer
    else:
        road |= jitter_grid(outer, int(ob["block_m"][0] / k), int(ob["block_m"][1] / k), C["grid"]["widths_blocks"]["street"] * SF, "outer", X0, Z0, X1, Z1, H, XB, ZB)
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
    if OV: park |= OV.parks()
    park &= inner & old_land
    # ---- ground for the plan: atlas Y, smoothed a little; water depth limit for building
    Gs = ndi.gaussian_filter(Y, 2.0)
    depth = SEA - Gs
    citymask = inner & (man | outer) & (Gs > SEA - 14)
    if auto:
        # inland water (rivers, lakes above the risen sea): kind 9. Its surface follows the ground in whole-block steps, so
        # a river falls through the city as low weirs; banks are lifted to hold it, and the rim of the disc is a flush sill.
        # The level comes from the banks, not the water cells: the elevation data carries lake floors (Lake Michigan).
        wl, nw = ndi.label(disc & ~old_land)
        bank = ndi.binary_dilation(old_land, iterations=2)
        level = np.zeros((H, W))
        for li, sl in enumerate(ndi.find_objects(wl)):
            c_ = wl[sl] == li + 1
            if c_.sum() < 150: continue
            shore = c_ & bank[sl]
            g_ = Gs[sl][shore if shore.sum() >= 20 else c_]
            if np.median(g_) <= SEA + 0.5: continue               # the sea, or a river the risen sea has taken
            hiwater[sl] |= c_
            lo_, hi_ = np.percentile(g_, (15, 85))
            if hi_ - lo_ <= 3: level[sl][c_] = round(float(np.percentile(g_, 25)))
            else:
                num = ndi.gaussian_filter(np.where(shore, Gs[sl], 0), 24); den = ndi.gaussian_filter(shore.astype(float), 24)
                level[sl][c_] = np.where(den[c_] > 1e-4, np.round(num[c_] / np.maximum(den[c_], 1e-6) - 0.5), round(float(lo_)))
            level[sl][c_] = np.maximum(level[sl][c_], SEA)
        core = ndi.distance_transform_edt(hiwater) > 30       # lakes, not rivers: give their far side a ragged shore too
        if core.any():
            wide = hiwater & (ndi.distance_transform_edt(~core) <= 32)
            hiwater &= ~(wide & ~ragged_disc(XB, ZB, cx, cz, R, edge.get("depth", 0.18), a.seed + 20)[0])
        banks = ndi.binary_dilation(hiwater, iterations=5) & disc & ~citymask & ~hiwater       # hold the water past the frayed rim
        citymask |= banks; inner |= banks; kind[banks] = 3; Gs[banks] = np.maximum(Gs[banks], SEA)
        near = ndi.binary_dilation(hiwater, iterations=4) & citymask & ~hiwater
        Gs[near] = np.maximum(Gs[near], ndi.grey_dilation(np.where(hiwater, level, -1e9), size=9)[near] + 1)
        outer &= ~hiwater
    road &= citymask; broadway &= citymask
    kind[citymask] = 3
    kind[park & citymask] = 4
    kind[road & (~park | auto)] = 1            # real streets cross parks and creek greenbelts; dropping them cuts the city apart
    kind[broadway] = 5
    if auto:
        kind[hiwater] = 9; Gs[hiwater] = level[hiwater]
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
    narrows = by_kind.get("narrow", [])
    used = {}
    def tidx(e):
        if e["id"] not in used: used[e["id"]] = len(used)
        return used[e["id"]]
    # ---- real buildings (realbuild.py): ruins shaped by the real buildings on each lot, built together after planning
    nreal = 0; jobs = None; placed = {}
    if FP is not None:
        import city_lots as CL
        styles = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "cities", "styles.json")))["styles"]
        jobs = CL.Jobs(a.cache, BA.P["name"], C.get("climate", "temperate"), styles.get(C.get("style"), {}), C.get("style", ""),
                       a.rb_style or ("standing" if auto else "ruin"), lens)
        if a.real_buildings:
            lo0, la0, lo1, la1 = a.real_buildings      # the box's four corners, through the (rotated) projection
            cxz = np.array([F.b1(lo, la) for lo in (lo0, lo1) for la in (la0, la1)])
            rbx0, rbz0 = cxz.min(0); rbx1, rbz1 = cxz.max(0)
    def real_entry(bid):
        """Library entry for a ruin that Jobs builds later (size and ground are filled in then)."""
        if bid not in placed:
            placed[bid] = {"id": bid, "kind": "real", "source": "Overture Maps buildings (OSM contributors, ODbL; Esri/Microsoft/Google footprints CDLA)"}
            lib.append(placed[bid])
        return placed[bid]
    def real_box(x, z):
        return min(rbx0, rbx1) <= x <= max(rbx0, rbx1) and min(rbz0, rbz1) <= z <= max(rbz0, rbz1)
    def real_block(m, zz, xx, bi):
        """Cut a city block into strips along its long side (two rows if deep), one generated ruin per strip."""
        hz, wx = m.shape; long_x = wx >= hz
        L, D = (wx, hz) if long_x else (hz, wx)
        cuts = [0]
        while cuts[-1] < L:
            cuts.append(cuts[-1] + 12 + int(h01(a.seed, bi, len(cuts), "rw") * 5))
        cuts[-1] = L
        if len(cuts) > 2 and cuts[-1] - cuts[-2] < 8: cuts.pop(-2)
        # merge neighbouring strips when the same real building dominates both, or a tall one needs the width
        def dom_of(c0, c1):
            sl_ = (slice(zz, zz + hz), slice(xx + c0, xx + c1)) if long_x else (slice(zz + c0, zz + c1), slice(xx, xx + wx))
            ii = FP.idx[sl_][m[(slice(None), slice(c0, c1)) if long_x else (slice(c0, c1), slice(None))]]
            ii = ii[ii > 0]
            if not len(ii): return -1, 0.0
            u_, c_ = np.unique(ii, return_counts=True); dmn = int(u_[np.argmax(c_)])
            return dmn, float(FP.h[sl_].max())
        i = 0
        while i < len(cuts) - 2:
            d0, h0 = dom_of(cuts[i], cuts[i + 1]); d1, h1 = dom_of(cuts[i + 1], cuts[i + 2])
            if cuts[i + 2] - cuts[i] <= 36 and ((d0 == d1 and d0 > 0) or max(h0, h1) > 90):
                cuts.pop(i + 1)
            else:
                i += 1
        rows = [(0, D)] if D < 24 else [(0, D // 2), (D // 2, D)]
        n = 0
        for i in range(len(cuts) - 1):
            for r0, r1 in rows:
                if long_x: sl = (slice(r0, r1), slice(cuts[i], cuts[i + 1]))
                else: sl = (slice(cuts[i], cuts[i + 1]), slice(r0, r1))
                piece = np.zeros_like(m); piece[sl] = m[sl]
                if piece.sum() < 24: continue
                zs, xs = np.nonzero(piece)
                z0, z1, x0, x1 = zs.min(), zs.max() + 1, xs.min(), xs.max() + 1
                pm = piece[z0:z1, x0:x1]
                gz, gx = slice(zz + z0, zz + z1), slice(xx + x0, xx + x1)
                hmz = np.where(pm, FP.h[gz, gx], 0.0)
                if (hmz > 0).sum() < 6: continue
                gr = Gs[gz, gx][pm]
                if gr.max() - gr.min() > 7: continue
                base = int(round(float(np.median(gr))))
                ids = FP.idx[gz, gx][pm & (hmz > 0)] - 1
                u, c = np.unique(ids, return_counts=True)
                dom = int(u[np.argmax(c * np.sqrt(FP.h[gz, gx][pm & (hmz > 0)].max()))]) if len(u) else 0
                # street side: the edge with most road cells just outside it
                sides = {"z0": kind[max(zz + z0 - 1, 0), gx], "z1": kind[min(zz + z1, H - 1), gx],
                         "x0": kind[gz, max(xx + x0 - 1, 0)], "x1": kind[gz, min(xx + x1, W - 1)]}
                front = max(sides, key=lambda k_: int(np.isin(sides[k_], (1, 5)).sum()))
                seed = h32(a.seed, X0 + xx + x0, Z0 + zz + z0, "rb")
                bid = f"rb_{X0 + xx + x0}_{Z0 + zz + z0}"
                e = real_entry(jobs.add(bid, hmz.T, FP.info(dom), seed, front, (X0 + xx + x0, Z0 + zz + z0)))     # hm is [x, z]
                flags = (1 if base < SEA else 0) | use_bits(FP.info(dom)["cls"])
                lots.append((X0 + xx + x0, Z0 + zz + z0, X0 + xx + x1 - 1, Z0 + zz + z1 - 1, tidx(e), 0, flags, base, seed))
                kind[gz, gx][pm] = 2
                n += 1
        return n
    # ---- lots
    free = (kind == 3)
    lots = []; dropped = {"steep": 0}
    if auto:
        # landmarks first: their ground is taken
        for e in lib:
            if e.get("kind") == "landmark_real":
                lx0, lz0, lx1, lz1 = landmark_box(e, F)
                free[max(lz0 - Z0, 0):max(lz1 - Z0 + 1, 0), max(lx0 - X0, 0):max(lx1 - X0 + 1, 0)] &= FP.idx[max(lz0 - Z0, 0):max(lz1 - Z0 + 1, 0), max(lx0 - X0, 0):max(lx1 - X0 + 1, 0)] == 0
        seg = CL.segment(FP.idx, FP.h, free)
        for li, sl in enumerate(ndi.find_objects(seg)):
            if sl is None: continue
            pm = seg[sl] == li + 1; hmz = np.where(pm, FP.h[sl], 0.0); gr = Gs[sl][pm]
            if gr.max() - gr.min() > 14: dropped["steep"] += 1; continue
            z0, z1, x0, x1 = sl[0].start, sl[0].stop, sl[1].start, sl[1].stop
            base = int(round(float(np.median(gr))))
            u, c = np.unique(FP.idx[sl][pm], return_counts=True); dom = int(u[np.argmax(c)]) - 1
            sides = {"z0": kind[max(z0 - 2, 0), x0:x1], "z1": kind[min(z1 + 1, H - 1), x0:x1], "x0": kind[z0:z1, max(x0 - 2, 0)], "x1": kind[z0:z1, min(x1 + 1, W - 1)]}
            front = max(sides, key=lambda k_: int((sides[k_] == 1).sum()))
            seed = h32(a.seed, X0 + x0, Z0 + z0, "rb")
            e = real_entry(jobs.add(f"rb_{X0 + x0}_{Z0 + z0}_{li}", hmz.T, FP.info_auto(dom, seed), seed, front, (X0 + x0, Z0 + z0)))
            flags = (1 if base < SEA else 0) | use_bits(FP.info(dom)["cls"])
            lots.append((X0 + x0, Z0 + z0, X0 + x1 - 1, Z0 + z1 - 1, tidx(e), 0, flags, base, seed))
            kind[sl][pm] = 2; nreal += 1
        free[:] = False
    blocks_lab, nb = ndi.label(free)
    objs = ndi.find_objects(blocks_lab)
    cen = np.array((tx_, tz_))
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
            dens = 1.0 if OV else np.clip((ob["density_zero_m"] - dist) / (ob["density_zero_m"] - ob["density_full_m"]), 0, 1)
            d = {"name": "outer", "floors": ob["floors"], "towers": 0.0, "density": float(dens)}
        dens = d.get("density", 1.0)
        mm = m.copy()
        if FP is not None and real_box(ccx, ccz):
            nreal += real_block(m, zz, xx, bi)
            continue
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
        def floors_pick(seed, z0=0, x0=0):
            if OV:   # real height of the neighbourhood (1 block = 1 m up), in Lost Cities floors of ~6.2 blocks
                hm = float(OV.height[min(zz + z0 + 8, H - 1), min(xx + x0 + 8, W - 1)])
                return max(hm, 6.0) / 6.2 * (0.8 + 0.4 * h01(seed, "fj"))
            lo, hi = d["floors"]; r = h01(seed, "fl") ** 1.4
            return lo + r * (hi - lo)
        th = lambda e: e["size"][1] - e["ground_y"]
        if OV:
            tall = float(OV.height[zz:zz + m.shape[0], xx:xx + m.shape[1]][m].max())
            tw_p = 0.85 if tall >= 100 else 0.35 if tall >= 70 else 0.0
        else:
            tall, tw_p = 0.0, d.get("towers", 0)
        # towers
        if towers and h01(a.seed, bi, "tw") < tw_p:
            order = sorted(range(len(towers)), key=lambda i: (abs(th(towers[i]) - tall) / 40 if OV else 0) + h01(a.seed, bi, "tp", i))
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
                dc = dens if not OV else min(dens, float(np.clip(OV.cover[zz + z0, xx + x0] * 2.5, 0.1, 1.0)))
                if h01(seed, "dens") > dc: mm[z0, x0] = False; continue
                f = floors_pick(seed, z0, x0)
                if multis and f < 9 and h01(seed, "mu") < 0.3 and fits(z0, x0, 32, 32):
                    cand = sorted(multis, key=lambda e: abs(e["floors"] - f) + h01(seed, e["id"]))
                    if place(cand[0], z0, x0, int(h01(seed, "rot") * 4), 32, 32, seed): continue
                if fits(z0, x0, 16, 16):
                    cand = [e for e in singles if e["floors"] <= max(f + 2, 3)] or singles
                    cand = sorted(cand, key=lambda e: abs(e["floors"] - f) + 2 * h01(seed, e["id"]))
                    if place(cand[0], z0, x0, int(h01(seed, "rot") * 4), 16, 16, seed): continue
                if narrows and fits(z0, x0, 10, 10):
                    cand = sorted(narrows, key=lambda e: abs(e["floors"] - f) + 2 * h01(seed, e["id"]))
                    if place(cand[0], z0, x0, int(h01(seed, "rot") * 4), 10, 10, seed): continue
                mm[z0, x0] = False
    # ---- landmarks: library ruins built from real 3D buildings (city_assets --only landmarks), at their real place.
    # Lots they overlap are dropped (their ground goes back to yard).
    nland = 0
    for e in lib:
        if e.get("kind") != "landmark_real" or "anchor" not in e: continue
        lx0, lz0, lx1, lz1 = landmark_box(e, F)
        if not (X0 <= lx0 and lx1 < X1 and Z0 <= lz0 and lz1 < Z1): continue
        keep = lots if auto else []      # auto cities kept the landmark's own building free when cutting lots
        for l in () if auto else lots:
            if l[2] < lx0 or l[0] > lx1 or l[3] < lz0 or l[1] > lz1: keep.append(l)
            else:
                sl = (slice(l[1] - Z0, l[3] - Z0 + 1), slice(l[0] - X0, l[2] - X0 + 1)); kind[sl][kind[sl] == 2] = 3
        lots[:] = keep
        sl = (slice(lz0 - Z0, lz1 - Z0 + 1), slice(lx0 - X0, lx1 - X0 + 1))
        base = int(round(float(np.median(Gs[sl]))))
        if auto:      # its real footprint becomes the lot; the streets and neighbours in its box keep theirs
            fp = (FP.idx[sl] > 0) & (kind[sl] == 3); kind[sl][fp] = 2
        else: kind[sl][kind[sl] > 0] = 2
        lots.append((lx0, lz0, lx1, lz1, tidx(e), 0, 1 if base < SEA else 0, base, h32(a.seed, e["id"])))
        nland += 1
    print(f"{len(lots)} lots ({nreal} real), {len(used)} templates, {nland} landmarks", flush=True)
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
    if OV and OV.subway and S.get("source", "overture") == "overture":
        # real tunnels (Overture rail class subway, is_tunnel) under city land; a station box where a real station
        # sits on a tunnel; stairwells 2 wide, one block rise per block, toward the first street they reach
        from PIL import Image, ImageDraw
        im = Image.new("L", (W, H), 0); dr = ImageDraw.Draw(im)
        for pts in OV.subway: dr.line([tuple(q) for q in pts], fill=255, width=5)
        sub[(np.asarray(im) > 0) & citymask & inner] = 1
        for name_, sx, sz in OV.stations:
            xi, zi = int(sx), int(sz)
            if not (16 <= xi < W - 16 and 16 <= zi < H - 16): continue
            win = (slice(zi - 14, zi + 14), slice(xi - 14, xi + 14))
            near = sub[win] == 1
            if near.sum() < 20: continue
            stm = ndi.binary_dilation(near, iterations=2) & citymask[win] & (sub[win] != 3)
            sub[win][stm] = 2
            stations.append(("real", sx + X0, sz + Z0))
            zz_, xx_ = np.nonzero(stm); cx, cz = xx_.mean() + win[1].start, zz_.mean() + win[0].start
            dirs = sorted([(1, 0, 1), (-1, 0, 3), (0, 1, 2), (0, -1, 0)], key=lambda d_: h01(a.seed, xi, zi, *d_))
            for dx, dz, face in dirs:
                ext = ((xx_ + win[1].start - cx) * dx + (zz_ + win[0].start - cz) * dz).max()
                cells, ok = [], True
                for i in range(depth_b + 1):
                    for w_ in (0, 1):
                        px = int(round(cx + dx * (ext + 1 + i) + (dz != 0) * w_)); pz = int(round(cz + dz * (ext + 1 + i) + (dx != 0) * w_))
                        if not (0 <= px < W and 0 <= pz < H) or not citymask[pz, px] or sub[pz, px] != 0 or kind[pz, px] not in (1, 3, 5):
                            ok = False; break
                        cells.append((pz, px, i))
                    if not ok: break
                if not ok or kind[cells[-1][0], cells[-1][1]] not in (1, 5): continue
                for pz, px, i in cells:
                    sub[pz, px] = 3 | (face << 4); subf[pz, px] = i + 1
                break
        print(f"subway: {len(OV.subway)} real tunnel lines, {len(stations)} stations", flush=True)
    else:
        for ln in S.get("lines", []):     # a city_setup.py city with no mapped subway has none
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
    # ---- bridges: real bridge roads (Overture is_bridge) that cross water, as raised decks with piers, towers
    # and collapsed spans. kind 6; ground = deck Y; sub = flags (1 edge, 2 pier, 4 gap, 8 tower, 16 stone style)
    nbridge = 0
    if OV:
        bm = OV.bridges() & inner
        water = (Gs < SEA - 1) | hiwater
        river = ~old_land     # open water before the rise: a bridge must cross it, not just drowned streets
        lab, nl = ndi.label(bm)
        tw = []
        for b in C.get("bridges", []):
            for q in b["towers"]:
                tx_b, tz_b = F.b1(*q); tw.append((tx_b - X0, tz_b - Z0, b.get("style") == "stone", b.get("tower_h", 30)))
        for li, sl in enumerate(ndi.find_objects(lab)):
            if sl is None: continue
            comp = lab[sl] == li + 1
            wc = int((comp & river[sl]).sum())
            if wc < 150: continue
            g = Gs[sl]; wat = water[sl]
            landc = comp & ~wat
            seeds = landc & ndi.binary_dilation(road[sl] & ~comp, iterations=3)
            if not seeds.any(): seeds = landc
            if not seeds.any(): continue
            dist, idx = ndi.distance_transform_edt(~seeds, return_indices=True)
            hw = hiwater[sl]; hi = bool((comp & hw).any()); top_ = 28 if wc > 1500 else 10
            dk = np.minimum((float(np.median(g[landc])) if hi and landc.any() else SEA) + (min(top_, 14) if hi else top_), g[idx[0], idx[1]] + 1 + dist / 4.0)
            if hi: dk = np.maximum(dk, np.where(hw, g + 3, dk))      # clear of the river
            over = comp & ((dk >= g + 4) | wat) & (kind[sl] != 2)
            if auto:    # decks only over and beside water: mapped viaducts and stacked streets would become long red slabs
                over &= ndi.distance_transform_edt(~((river[sl] | hw) & comp)) <= 24
            ein = ndi.distance_transform_edt(np.pad(comp, 1))[1:-1, 1:-1]
            fl = np.zeros(comp.shape, np.uint8)
            fl[over & (ein <= 1.0)] |= 1
            fl[over & (dist % 32 < 2) & (ein >= 2)] |= 2
            seg = (dist // 32).astype(np.int64)
            gap_seg = np.array([h01(a.seed, "gap", li, int(v)) < 0.15 for v in range(int(seg.max()) + 1)])
            fl[over & gap_seg[seg] & (dist > 40) & (dist % 32 >= 2)] |= 4
            zz_, xx_ = np.mgrid[sl[0], sl[1]]
            for (tpx, tpz, stone, th_) in tw:
                near = over & (np.hypot(xx_ + 0.5 - tpx, zz_ + 0.5 - tpz) < 5)
                if near.sum() < 6: continue
                fl[near] = (fl[near] | 8 | (16 if stone else 0)) & 0xFB
                fl[over & (np.hypot(xx_ + 0.5 - tpx, zz_ + 0.5 - tpz) < 9)] &= 0xFB
                if stone: fl[over] |= 16
            if auto and wc > 1500 and dist[over].max() > 70:       # long crossings get a pair of towers near the thirds
                near = over & (np.abs(dist - 0.6 * dist[over].max()) < 2.5); stone = C.get("style") in ("northwest_europe", "eastern_europe") and h01(a.seed, "bs", li) < 0.4
                fl[near] = (fl[near] | 8 | (16 if stone else 0)) & 0xFB
                fl[over & (np.abs(dist - 0.6 * dist[over].max()) < 9)] &= 0xFB
                if stone: fl[over] |= 16
            under = over & hw; fl[under] |= 32; subf[sl][over] = 0; subf[sl][under] = level[sl][under]     # 32: river below, surface Y in subfloor
            kind[sl][over] = 6
            Gs[sl][over] = dk[over]
            sub[sl][over] = fl[over]
            has[sl][over] = False
            citymask[sl][over] = True
            nbridge += 1
        print(f"{nbridge} bridges", flush=True)
    if auto:      # river depth in the sub byte (0 at the rim: a sill that holds the water in); no subway under it
        riv = kind == 9; dep = np.clip(1 + ndi.distance_transform_edt(hiwater) / 3, 2, 7).astype(np.uint8)
        rim = riv & ndi.binary_dilation(~(citymask | hiwater), iterations=2); dep[rim] = 0
        sub[riv] = dep[riv]; has[riv] = False; citymask |= riv
    # ---- waterfront: a seawall ring where dry city meets open water; real piers (Overture) as half-sunk decks.
    # kind 7 pier (ground = sea level), kind 8 seawall (ground = the quay's Y)
    water_out = inner & ~citymask & (Gs < SEA)
    dry = citymask & (Gs >= SEA) & (kind >= 1) & (kind <= 5)
    wall = water_out & ndi.binary_dilation(dry, iterations=1)
    quay = ndi.grey_dilation(np.where(dry, Gs, -1e9), size=3)
    kind[wall] = 8; Gs[wall] = np.maximum(quay[wall], SEA); citymask[wall] = True
    npier = 0
    if OV:
        pm = OV.piers() & water_out & ~wall
        kind[pm] = 7; Gs[pm] = SEA; citymask[pm] = True; npier = int(ndi.label(pm)[1])
    print(f"seawall {int(wall.sum())} columns, {npier} piers", flush=True)
    # ---- write
    out = a.out or os.path.join(a.atlas, "city"); td = os.path.join(out, "tiles"); sdir = os.path.join(out, "structures")
    shutil.rmtree(out, ignore_errors=True); os.makedirs(td); os.makedirs(sdir)
    # bytes hold Y + off: 64 near sea level; an inland city's own offset, so high ground (Mexico City) fits
    off = 64; gv = np.round(Gs[citymask]) if citymask.any() else np.zeros(1)
    if auto and gv.max() + 64 > 250: off = 40 - int(np.percentile(gv, 1))
    clipped = int(((gv + off < 1) | (gv + off > 255)).sum())
    ground = np.where(citymask, np.clip(np.round(Gs) + off, 1, 255), 0).astype(np.uint8)
    low = (kind == 6) & (sub & 32 > 0)
    subfl = np.where(has | low, np.clip(subf + off, 1, 255), 0).astype(np.uint8)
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
    byid = {e["id"]: e for e in lib}; meta, bad = jobs.run() if jobs else ({}, {})
    if auto:
        items = []
        CL.paths(); from volume import Volume
        for bid, i in used.items():
            e = byid[bid]
            if bid in placed:
                if bid in bad: rec, e = None, {**e, "size": [1, 1, 1], "ground_y": 0}
                else: rec = open(os.path.join(jobs.dir, bid + ".bin"), "rb").read(); e = {**e, **meta[bid]}
            else: rec = CL.pack_volume(Volume.load(e.get("path") or os.path.join(a.library, "structures", bid + ".nbt")))
            if rec is None: rec = CL.pack_volume(Volume((1, 1, 1), 4903))      # a failed ruin leaves its lot empty
            templates[i] = {"id": bid, "size": e["size"], "ground_y": e["ground_y"], "source": e["source"]}; items.append((templates[i], rec))
        pak = CL.write_pack(out, items)
    else:
        pak = 0
        for bid, i in used.items():
            e = byid[bid]
            if bid in placed: e.update({q: meta[bid][q] for q in ("size", "ground_y")}); CL.unpack_nbt(os.path.join(jobs.dir, bid + ".bin"), os.path.join(sdir, bid + ".nbt"))
            else: shutil.copy(os.path.join(a.library, "structures", bid + ".nbt"), os.path.join(sdir, bid + ".nbt"))
            templates[i] = {"id": bid, "size": e["size"], "ground_y": e["ground_y"], "source": e["source"]}
    credits = sorted({e["source"] for e in templates})
    stats = {"lots": len(lots), "templates": len(templates), "tiles": ntiles, "stations": len(stations),
             "drowned_lots": int(sum(1 for l in lots if l[6] & 1)), "manhattan_blocks": int(man.sum()), "bridges": nbridge, "piers": npier, "seawall_columns": int(wall.sum()), "landmarks": nland, "real_lots": nreal}
    if auto:
        q = citymask & inner; bl = FP.idx > 0; ruins = [meta[b] for b in placed if b in meta]
        stats.update({"city_blocks": int(q.sum()), "disc_blocks": int(inner.sum()), "drowned_share": round(float((Gs[q & (kind != 6)] < SEA).mean()), 3),
                      "kind_share": {n_: round(float((kind[q] == v_).mean()), 3) for n_, v_ in (("road", 1), ("lot", 2), ("yard", 3), ("park", 4), ("bridge", 6), ("river", 9))},
                      "building_cells": int((bl & outer).sum()), "building_cells_in_lots": int((bl & (kind == 2)).sum()), "steep_dropped": dropped["steep"], "failed_ruins": len(bad),
                      "ruins_built": len(ruins), "empty_ruins": sum(1 for m_ in ruins if m_["blocks"] < 30), "pak_bytes": pak, "ground_clipped": clipped, "steps": weirs(level, hiwater)})
    if FP is not None and FP.lidar: stats["lidar"] = FP.lidar
    json.dump({"format": 1, "name": C["name"], "tile_size": TILE, "bounds": [X0, Z0, X1, Z1], "sea_level_y": SEA, "y_offset": off, **({"pack": "structures.pak"} if auto else {}),
               "templates": templates, "credits": credits, "stats": stats,
               "spawn_hint": {"x": int(round(tx_)), "z": int(round(tz_))}}, open(os.path.join(out, "city.json"), "w"), indent=1)
    print("wrote", out, {k: v for k, v in stats.items() if k != "lidar"}, flush=True)
    if a.png:
        from PIL import Image
        img = np.zeros((H, W, 3), np.uint8)
        img[:] = (40, 60, 90)
        land = Gs >= SEA
        img[land] = (120, 130, 100)
        img[(Gs < SEA) & (Gs > SEA - 14)] = (70, 100, 130)
        img[kind == 3] = (150, 140, 120); img[kind == 4] = (60, 120, 60); img[kind == 1] = (210, 210, 200); img[kind == 5] = (250, 220, 120); img[kind == 6] = (230, 90, 60); img[kind == 7] = (150, 110, 70); img[kind == 8] = (90, 90, 90); img[kind == 9] = (70, 130, 190)
        for r in lots:
            e = templates[r[4]]
            hgt = e["size"][1] - e["ground_y"]
            c = np.clip(np.array([200, 120, 90]) - min(hgt, 160) * 0.8, 20, 255)
            if r[6] & 1: c = np.array([60, 140, 170]) - min(hgt, 160) * 0.3
            sl = (slice(r[1] - Z0, r[3] - Z0 + 1), slice(r[0] - X0, r[2] - X0 + 1))
            if auto: img[sl][kind[sl] == 2] = np.clip(c * (0.85 + 0.3 * h01(r[4])), 0, 255).astype(np.uint8); continue
            img[sl] = c.astype(np.uint8)
            img[r[1] - Z0, r[0] - X0:r[2] - X0 + 1] = (30, 30, 30); img[r[1] - Z0:r[3] - Z0 + 1, r[0] - X0] = (30, 30, 30)
        nb = (kind != 6) & (kind != 9)
        img[nb & ((sub & 15) == 1)] = (200, 40, 200); img[nb & ((sub & 15) == 2)] = (255, 0, 255); img[nb & ((sub & 15) == 3)] = (255, 120, 255)
        img[(kind == 6) & (sub & 8 > 0)] = (255, 255, 255); img[(kind == 6) & (sub & 4 > 0)] = (40, 60, 90)
        Image.fromarray(img).save(a.png)


if __name__ == "__main__":
    main()
