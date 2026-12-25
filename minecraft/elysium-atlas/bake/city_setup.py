"""Work out everything a city bake needs from its name: centre, core size, street bearing, landmarks, looks.

    python3 city_setup.py "Chicago" --work DIR [--country US] [--lonlat LON LAT] [--core-m M]

Writes DIR/city.json (for bake_city.py) and DIR/profile.json (a small 15 m window world with this city's lens, for
bake_atlas.py --profile DIR/profile.json), and downloads the map data into DIR/overture. Nothing is typed in per
city; anything it gets wrong can be fixed by hand in DIR/override.json, which is merged over city.json last.

  where      cities/gazetteer.json.gz (name, country, downtown point, population; from Overture and Natural Earth)
  centre     the point with the most building volume around it, near the gazetteer point (the old centre, not
             always today's): tall volume counts extra, and distance counts against (Gaussian, 2.5 km)
  core       5 km radius for 5 M people and more, 3 km from 1 M, else 1.5 km (override with --core-m)
  bearing    the length-weighted peak of road directions folded to 90 degrees, so the main grid runs along blocks
  landmarks  the named buildings known in the most languages, then by mapped 3D detail, height and civic class
  style      cities/styles.json by country, for buildings with no mapped colour, material or roof
  climate    decay profile (temperate, wet, arid, cold) from the atlas climate at the city
"""
import argparse, gzip, json, math, os, re, subprocess, sys, unicodedata
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
EXP = os.environ.get("ELYSIUM_WORLDGEN_EXPERIMENTS") or "/mnt/project-files/worldgen-experiments"
M_DEG = 111320.0
CIVIC = {"cathedral": 6, "church": 2, "mosque": 3, "temple": 3, "synagogue": 2, "shrine": 2, "stadium": 4, "train_station": 4,
         "museum": 3, "palace": 5, "castle": 5, "government": 2, "university": 1, "monastery": 3, "library": 2, "chapel": 1}
TOWER_BANDS = {"glass": ["polished_deepslate", "light_gray_concrete", "deepslate_tiles", "polished_deepslate"]}


def slug(s):
    s = unicodedata.normalize("NFKD", s).encode("ascii", "ignore").decode().lower()
    return re.sub(r"[^a-z0-9]+", "_", s).strip("_")


def gazetteer(refresh=False):
    """Every mapped city or town of 100,000 people and more: cities/gazetteer.json.gz, built once from Overture divisions
    (OSM place nodes, which sit downtown; Natural Earth points can be 10 km off) and committed, so names always resolve
    the same way. metro is Natural Earth's metropolitan population when it has the same place."""
    p = os.path.join(HERE, "cities", "gazetteer.json.gz")
    if os.path.exists(p) and not refresh: return json.load(gzip.open(p, "rt"))
    import pyarrow.dataset as ds, pyarrow.compute as pc, shapely
    import heights as HT, fetch_overture as FO
    t = ds.dataset(f"overturemaps-us-west-2/release/{FO.newest_release()}/theme=divisions/type=division/", filesystem=HT.s3(), format="parquet").to_table(
        filter=(pc.field("subtype") == "locality") & (pc.field("population") >= 100000), columns=["id", "names", "country", "population", "geometry"]).to_pylist()
    ne = [(q["longitude"], q["latitude"], int(q["pop_max"] or 0), {slug(q["name"]), slug(q["nameascii"] or "")}) for q in
          (f["properties"] for f in json.load(open(os.path.join(EXP, "data", "naturalearth", "pp.geojson")))["features"])]
    out = []
    for r in t:
        c = shapely.from_wkb(r["geometry"]); en = dict(r["names"]["common"] or []).get("en") or r["names"]["primary"]
        g = {"name": en, "local": r["names"]["primary"], "slug": slug(en) or slug(r["names"]["primary"]), "country": r["country"], "lon": round(c.x, 5), "lat": round(c.y, 5),
             "pop": int(r["population"]), "langs": len(r["names"]["common"] or [])}
        g["metro"] = max([m for x, y, m, n in ne if g["slug"] in n and abs(y - c.y) < 0.3 and abs(x - c.x) * math.cos(math.radians(c.y)) < 0.3] + [g["pop"]])
        out.append(g)
    out.sort(key=lambda g: (-g["metro"], g["slug"], g["lon"]))
    with open(p, "wb") as f, gzip.GzipFile(fileobj=f, mode="wb", mtime=0) as z: z.write(json.dumps(out, ensure_ascii=False).encode())
    return out


def find(name, country=None):
    """Most populous place with this name (accents and case ignored; English or local)."""
    c = [g for g in gazetteer() if (g["slug"] == slug(name) or g["local"] == name) and (not country or g["country"] == country)]
    if not c: raise SystemExit(f"{name}: not in cities/gazetteer.json.gz (100,000 people and more); pass --lonlat")
    return max(c, key=lambda g: g["metro"])


def core_m(pop):
    return 5000.0 if pop >= 5e6 else 3000.0 if pop >= 1e6 else 1500.0


def box(lon, lat, r):
    d = r / M_DEG; e = d / math.cos(math.radians(lat))
    return [lon - e, lat - d, lon + e, lat + d]


def find_centre(lon, lat, R, release, search=5000.0):
    """Peak of building volume smoothed at core scale. Reads only box and height columns, so it is quick."""
    import pyarrow.dataset as ds, pyarrow.compute as pc
    from scipy import ndimage as ndi
    import heights as HT
    x0, y0, x1, y1 = box(lon, lat, search + R); F = lambda k: pc.field("bbox", k)
    t = ds.dataset(f"overturemaps-us-west-2/release/{release}/theme=buildings/type=building/", filesystem=HT.s3(), format="parquet").to_table(
        filter=(F("xmax") > x0) & (F("xmin") < x1) & (F("ymax") > y0) & (F("ymin") < y1), columns=["bbox", "height", "num_floors"])
    if t.num_rows < 50: return lon, lat, t.num_rows
    b = t["bbox"].combine_chunks(); q = {k: pc.struct_field(b, k).to_numpy() for k in ("xmin", "ymin", "xmax", "ymax")}
    kx = M_DEG * math.cos(math.radians(lat))
    x = ((q["xmin"] + q["xmax"]) / 2 - lon) * kx; y = ((q["ymin"] + q["ymax"]) / 2 - lat) * M_DEG
    h = t["height"].to_numpy(zero_copy_only=False).astype(float); f = t["num_floors"].to_numpy(zero_copy_only=False).astype(float)
    h = np.clip(np.where(np.isfinite(h), h, np.where(np.isfinite(f), f * 3.5, 9.0)), 3, 400)
    a = (q["xmax"] - q["xmin"]) * kx * (q["ymax"] - q["ymin"]) * M_DEG * 0.6
    c = 250.0; n = int(2 * (search + R) / c)
    v, _, _ = np.histogram2d(y, x, bins=n, range=[[-(search + R), search + R]] * 2, weights=np.minimum(a, 2e4) * h ** 1.5)
    s = ndi.gaussian_filter(v, R / 2.5 / c, mode="constant")
    g = (np.arange(n) + 0.5) * c - (search + R); d = np.hypot(g[:, None], g[None, :])
    s = np.where(d > search, -1, s * np.exp(-0.5 * (d / 2500.0) ** 2)); i, j = np.unravel_index(np.argmax(s), s.shape)
    return lon + g[j] / kx, lat + g[i] / M_DEG, t.num_rows


def bearing(roads, lon, lat, R):
    """(degrees clockwise from north in (-45, 45], share of street length within 6 degrees of the grid)."""
    ang, w = [], []; kx = M_DEG * math.cos(math.radians(lat))
    for r in roads:
        if r["c"] in ("subway", "motorway"): continue
        p = (np.asarray(r["p"]) - (lon, lat)) * (kx, M_DEG); d = np.diff(p, axis=0); m = (p[1:] + p[:-1]) / 2
        L = np.hypot(d[:, 0], d[:, 1]); k = (np.hypot(m[:, 0], m[:, 1]) < R) & (L > 5)
        ang.append(np.degrees(np.arctan2(d[k, 0], d[k, 1])) % 90); w.append(L[k])
    if not ang or not sum(len(a) for a in ang): return 0.0, 0.0
    a = np.concatenate(ang); w = np.concatenate(w)
    c = np.arange(0, 90, 0.5); off = lambda t: np.abs((a - t + 45) % 90 - 45)
    b = float(c[np.argmax([(w * np.exp(-(off(t) / 2.5) ** 2)).sum() for t in c])])
    return (b - 90 if b > 45 else b), float(w[off(b) < 6].sum() / w.sum())


def climate(lon, lat):
    d = np.load(os.path.join(EXP, "globe", "biome_v2_global_10m.npz")); r, c = int((90 - lat) * 6), int((lon + 180) * 6) % 2160
    w = (slice(max(r - 2, 0), r + 3), slice(max(c - 2, 0), c + 3)); land = d["biome"][w] != 255
    if not land.any(): return "temperate", {}
    v = {k: float(np.nanmedian(d[k][w][land].astype(float))) for k in ("MI", "MAT", "Tcold")}
    p = "arid" if v["MI"] < 0.35 else "wet" if v["MAT"] > 21 and v["MI"] > 0.8 else "cold" if v["MAT"] < 1 else "temperate"
    return p, {k: round(q, 2) for k, q in v.items()}


def pick_landmarks(d, lon, lat, R, n, looks={}, must=()):
    """Named buildings ranked by fame (languages the name is mapped in), 3D parts, height and civic class. Names in
    must (the city's fix file) go first and skip the filters; they are still dropped if outside the core.
    Returns (city.json entries, records)."""
    import pyarrow.parquet as pq, pyarrow.compute as pc, shapely
    t = pq.read_table(os.path.join(d, "footprints.parquet")); t = t.filter(pc.is_valid(t["name"]))
    if not t.num_rows: return [], []
    pt = pq.read_table(os.path.join(d, "parts.parquet")); pt = pt.filter(pc.is_valid(pt["height"]))
    parts = {}
    for i, b in enumerate(pt["building_id"].to_pylist()): parts.setdefault(b, []).append(i)
    g = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False)); c = shapely.get_coordinates(shapely.centroid(g))
    kx = M_DEG * math.cos(math.radians(lat)); r = np.hypot((c[:, 0] - lon) * kx, (c[:, 1] - lat) * M_DEG)
    ext = shapely.bounds(g); ex = np.maximum((ext[:, 2] - ext[:, 0]) * kx, (ext[:, 3] - ext[:, 1]) * M_DEG)
    area = shapely.area(g) * kx * M_DEG; rows = t.to_pylist(); cand = []; tall = {}
    part_h = pt["height"].to_pylist()
    for i, q in enumerate(rows):
        wanted = q["name"] in must
        if r[i] > R * 0.95 or (not wanted and (ex[i] > 350 or area[i] < 150)): continue
        mine = parts.get(q["id"], []); np_ = len(mine); civ = CIVIC.get(q["class"], 0)
        # a tower mapped as parts can sit on a footprint that only carries the height of its low wings (UT Tower, Austin)
        top = max([part_h[k] for k in mine] + [0])
        h = max(q["height"] or 0, top)
        if top > 50 and h > 2.5 * top: h = top      # footprint height typed in feet (One Kansas City Place, 654)
        lang = q["name_langs"] or 0
        if not wanted and np_ < 3 and h < 100 and civ < 3 and lang < 5: continue
        cand.append((3 * math.log2(1 + lang) + 1.5 * math.log2(1 + np_) + h / 60 + (civ if np_ or area[i] > 1500 else civ / 2) + (1000 + h if wanted else 0), i))      # of two with a wanted name, the taller
        tall[i] = h
    cand.sort(key=lambda v: (-v[0], rows[v[1]]["id"])); seen, cfg, rec = set(), [], []
    def rings(w):
        q = shapely.from_wkb(w); return [np.round(np.asarray(p.exterior.coords), 7).tolist() for p in (q.geoms if q.geom_type == "MultiPolygon" else [q])]
    def item(q):
        return {"rings": rings(q["geometry"]), "min_h": q["min_height"] or 0.0, "h": q["height"], "roof": q["roof_shape"], "roof_h": q["roof_height"],
                "material": q["facade_material"], "colour": q["facade_color"]}
    import realbuild as RB
    for s, i in cand:
        q = rows[i]
        if q["name"] in seen: continue
        seen.add(q["name"]); ps = pt.take(np.array(parts.get(q["id"], []), np.int64)).to_pylist()
        col = q["facade_color"] or next((p["facade_color"] for p in ps if p["facade_color"]), None)
        mat = (q["facade_material"] or next((p["facade_material"] for p in ps if p["facade_material"]), None) or ("stone" if CIVIC.get(q["class"]) else "")).lower()
        if q["name"] in looks: col, mat = None, "glass" if "glass" in looks[q["name"]] else mat
        walls, trim = RB.palette({"colour": col, "material": mat}, int(q["id"].replace("-", "")[:8], 16), tall[i] or 20)
        cfg.append({"name": q["name"], "score": round(s, 1), "height_m": round(tall[i], 1), "parts": len(ps),
                    "bands": [[0, 9999, TOWER_BANDS["glass"] if walls == "glass" else list(dict.fromkeys(walls + [walls[0], trim]))]]})
        if walls == "glass": cfg[-1]["glass"] = RB.tint({"colour": col, "look": looks.get(q["name"])}, int(q["id"].replace("-", "")[:8], 16))
        # parts that stop far below the building are only its podium: use the outline, at its full height
        if ps and tall[i] > 60 and max(part_h[k] for k in parts[q["id"]]) < 0.6 * tall[i]: ps = []
        rec.append({"name": q["name"], "building": item(q), "parts": [item(p) for p in ps]})
        if len(cfg) >= n: break
    return cfg, rec


def datum(lon, lat, R, tiles, rise=12.0):
    """(city level in metres after the sea rise, its Y on the globe) for inland cities, else (0, None): near the coast
    the ground has to meet the sea, so it keeps counting from sea level."""
    os.environ.setdefault("ELYSIUM_PROFILE", "dev-globe"); import bake_atlas as BA
    os.makedirs(tiles, exist_ok=True); x0, y0, x1, y1 = box(lon, lat, R); LO, LA = np.meshgrid(np.linspace(x0, x1, 120), np.linspace(y0, y1, 120))
    z = BA.terrarium(LO, LA, 12, tiles) - rise; lo = float(np.percentile(z, 5))
    if lo < 40: return 0.0, None, z
    return round(lo, 1), round(63.5 + 1.5 * lo / 15.0, 1), z


def profile(name, lon, lat, b, R, spawn, dat=(0.0, None)):
    """A window world around one lens: 15 m globe, 2.5 m core (Clay, 2026-12-22)."""
    def ext(r): x0, y0, x1, y1 = box(lon, lat, r); return [round(q, 4) for q in (x0, x1, y0, y1)]
    outer = 20 * R
    p = {"name": name, "notes": "Written by city_setup.py. Lens settings follow dev-window-nyc-lens.", "atlas_version": f"window-{name}-1", "metres_per_block": 15.0,
            "sea_level_y": 63, "min_y": -64, "max_y": 768, "sea_rise_m": 12.0,
            "vertical": {"e_low": 1.5, "e_high": 1.0, "cut_m": 12000.0, "ocean_depth_blocks": 48.0, "top_knee": 660.0, "top_span": 100.0},
            "tile": 256, "extent": ext(outer * 0.75),
            "city_patches": [{"name": name, "lonlat": [round(lon, 5), round(lat, 5)], "grid_bearing_deg": round(b, 1), "inner_m": R, "outer_m": outer, "inner_mpb": 2.5,
                              "ring": "lens", "anisotropy": 3.0, "ramp": 0.25, "vertical_land": 0.5, "vertical_sea": 1.0, "sea_cap_blocks": 24.0}],
            "levels": [{"name": "L0", "cell_m": 480.0, "zoom": 8, "extent": ext(outer * 0.75), "feather_cells": 24},
                       {"name": "L1", "cell_m": 60.0, "zoom": 13, "extent": ext(R * 3.0), "feather_cells": 64}],
            "spawn_lonlat": [round(q, 5) for q in spawn]}
    if dat[1] is not None: p["city_patches"][0].update({"datum_m": dat[0], "datum_y": dat[1]})
    return p


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("name"); ap.add_argument("--work", required=True); ap.add_argument("--country"); ap.add_argument("--tiles", help="Terrarium tile cache")
    ap.add_argument("--lonlat", nargs=2, type=float); ap.add_argument("--core-m", type=float); ap.add_argument("--release", default="newest")
    a = ap.parse_args()
    sys.path.insert(0, HERE); import heights as HT, fetch_overture as FO
    os.makedirs(a.work, exist_ok=True); ov = os.path.join(a.work, "overture"); src = os.path.join(ov, "source.json")
    if a.lonlat: g = {"name": a.name, "slug": slug(a.name), "country": a.country or "", "lon": a.lonlat[0], "lat": a.lonlat[1], "metro": 0}
    else: g = find(a.name, a.country)
    fix_path = os.path.join(HERE, "cities", f"{g['slug']}.fix.json")      # committed hand corrections for one city
    fix = json.load(open(fix_path)) if os.path.exists(fix_path) else {}
    if "lonlat" in fix: g = {**g, "lon": fix["lonlat"][0], "lat": fix["lonlat"][1]}   # the core is centred exactly here
    R = a.core_m or fix.get("core_m") or core_m(g["metro"]); cj = os.path.join(a.work, "centre.json"); key = [g["lon"], g["lat"], R]
    if os.path.exists(cj) and json.load(open(cj))["key"] == key: c = json.load(open(cj))
    else:
        rel = FO.newest_release() if a.release == "newest" else a.release
        lo, la, n = (*fix["lonlat"], 0) if "lonlat" in fix else find_centre(g["lon"], g["lat"], R, rel)
        c = {"key": key, "release": rel, "lonlat": [lo, la], "buildings_seen": n}; json.dump(c, open(cj, "w"))
    lon, lat = c["lonlat"]; bb = [round(v, 5) for v in box(lon, lat, R * 1.1 + 300)]
    if not (os.path.exists(src) and json.load(open(src))["bbox"] == bb):
        subprocess.run([sys.executable, os.path.join(HERE, "fetch_overture.py"), "--bbox", *map(str, bb), "--out", ov, "--release", c["release"]], check=True)
    hj = os.path.join(ov, "heights.json")
    if not os.path.exists(hj) or os.path.getmtime(hj) < os.path.getmtime(src): HT.fill(ov, bb)
    HT.sanity(ov, fix.get("heights"))
    roads = json.load(gzip.open(os.path.join(ov, "roads.json.gz"), "rt")); b, gridness = bearing(roads, lon, lat, R)
    st = json.load(open(os.path.join(HERE, "cities", "styles.json")))["styles"]
    style = next((k for k, v in st.items() if g["country"] in v["countries"]), "north_america"); prof, cl = climate(lon, lat)
    cfg, rec = pick_landmarks(ov, lon, lat, R, 12 if R >= 5000 else 8 if R >= 3000 else 5, fix.get("looks", {}), fix.get("landmarks", ()))
    with gzip.open(os.path.join(ov, "landmarks.json.gz"), "wt") as f: json.dump(rec, f)
    dat = datum(lon, lat, R, a.tiles or os.path.join(a.work, "tiles"))
    city = {"looks": fix.get("looks", {}), "name": g["slug"], "title": g["name"], "country": g["country"], "population": g["metro"], "patch": g["slug"], "streets": "overture",
            "centre": [lon, lat], "core_m": R, "grid_bearing_deg": round(b, 1), "gridness": round(gridness, 2), "moved_m": round(math.hypot((lon - g["lon"]) * M_DEG * math.cos(math.radians(lat)), (lat - g["lat"]) * M_DEG)),
            "style": style, "climate": prof, "climate_values": cl, "datum_m": dat[0], "drowned_share": round(float((dat[2] <= 0).mean()), 2), "outer": {"keep_minor": 1.0}, "subway": {"depth_blocks": 14, "source": "overture"},
            "parks": [], "districts": [], "landmarks": cfg}
    bands = fix.get("landmark_bands", {})
    for l in city["landmarks"]:
        if l["name"] in bands:
            l["bands"] = bands[l["name"]]; l.pop("glass", None)       # hand bands are stone unless a tint is given too
        if l["name"] in fix.get("landmark_glass", {}): l["glass"] = fix["landmark_glass"][l["name"]]
        l.update(fix.get("landmark_cfg", {}).get(l["name"], {}))      # collapse, solid, decay for one building
    o = os.path.join(a.work, "override.json")
    if os.path.exists(o): city.update(json.load(open(o)))
    json.dump(city, open(os.path.join(a.work, "city.json"), "w"), indent=1, ensure_ascii=False)
    json.dump(profile(g["slug"], lon, lat, city["grid_bearing_deg"], R, (lon, lat), dat), open(os.path.join(a.work, "profile.json"), "w"), indent=1)
    print(f"{g['name']} ({g['country']}): centre {lat:.4f}, {lon:.4f} (moved {city['moved_m']} m), core {R / 1000:g} km, bearing {b:.1f} (grid share {gridness:.0%}), "
          f"{style}, {prof}, landmarks: {', '.join(l['name'] for l in cfg)}", flush=True)


if __name__ == "__main__":
    main()
