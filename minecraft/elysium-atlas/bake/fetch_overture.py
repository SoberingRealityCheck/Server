"""Fetch a city's real roads, parks and building heights from Overture Maps (open data on AWS S3, no account).

    python3 fetch_overture.py --bbox LON0 LAT0 LON1 LAT1 --out DIR [--release 2026-12-16.0]

Writes DIR/roads.json.gz, DIR/parks.json.gz, DIR/piers.json.gz, DIR/stations.json.gz,
DIR/buildings.npz. bake_city.py reads them with --overture DIR.
Needs pyarrow and shapely. Reads only the row groups whose bbox stats overlap the box (NYC: ~45 s, ~60 MB).

Licences: Overture transportation and land use are ODbL (OpenStreetMap-derived); buildings are ODbL/CDLA mixed.
The pack is private, so this is a courtesy note: credit "Overture Maps Foundation, OpenStreetMap contributors".

roads.json.gz  list of {"c": class, "n": name or null, "f": ["is_bridge"|"is_tunnel"], "l": level, "p": [[lon, lat], ...]}
               road classes motorway..residential (no service roads or footways), plus rail class "subway"
parks.json.gz  list of {"c": class, "n": name, "p": [[[lon, lat], ...], ...]} (outer rings), area >= 4000 m2
piers.json.gz  list of {"t": "poly"|"line", "p": [[lon, lat], ...]}
landmarks.json.gz (with --city) list of {"name", "building", "parts": [{"rings", "min_h", "h", "roof", "roof_h", "material", "colour"}]}
stations.json.gz  list of {"n": name, "p": [lon, lat]} (subway stations)
water.json.gz  list of {"c": subtype, "p": [outer ring, hole, ...]}, area >= 600 m2
buildings.npz  lon, lat (centroid), area_m2, height_m (NaN if unknown; num_floors * 3.5 where only floors known)
footprints.parquet, parts.parquet   Overture buildings and building parts (geometry WKB, heights, facade), for realbuild
"""
import argparse, gzip, json, os, time
import numpy as np

ROADS = {"motorway", "trunk", "primary", "secondary", "tertiary", "residential", "unclassified", "living_street", "pedestrian"}
PARKS = {("park", "park"), ("park", "village_green"), ("cemetery", "cemetery"), ("protected", "nature_reserve"),
         ("recreation", "recreation_ground"), ("agriculture", "meadow"), ("managed", "grass")}


def newest_release(fs=None):
    """Overture deletes releases after about 60 days, so an unattended bake asks which ones exist."""
    import pyarrow.fs as pfs
    fs = fs or pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)
    return sorted(os.path.basename(f.path) for f in fs.get_file_info(pfs.FileSelector("overturemaps-us-west-2/release")))[-1]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--bbox", nargs=4, type=float, required=True); ap.add_argument("--out", required=True)
    ap.add_argument("--release", default="2026-12-16.0", help="a release id, or \"newest\"")
    ap.add_argument("--city", help="city file whose \"landmarks\" names get their 3D building parts in landmarks.json.gz")
    a = ap.parse_args()
    if a.release == "newest": a.release = newest_release()
    import pyarrow as pa, pyarrow.fs as pfs, pyarrow.dataset as ds, pyarrow.compute as pc
    import shapely
    os.makedirs(a.out, exist_ok=True)
    fs = pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)
    root = f"overturemaps-us-west-2/release/{a.release}/"
    x0, y0, x1, y1 = a.bbox
    box = (pc.field("bbox", "xmax") > x0) & (pc.field("bbox", "xmin") < x1) & (pc.field("bbox", "ymax") > y0) & (pc.field("bbox", "ymin") < y1)

    def table(theme, typ, cols):
        t = time.time()
        tab = ds.dataset(root + f"theme={theme}/type={typ}/", filesystem=fs, format="parquet").to_table(filter=box, columns=cols)
        print(f"{typ}: {tab.num_rows} rows in {time.time() - t:.0f} s", flush=True)
        return tab

    # roads (+ subway rail)
    t = table("transportation", "segment", ["geometry", "subtype", "class", "names", "road_flags", "rail_flags", "level_rules"]).to_pylist()
    roads = []
    for r in t:
        st, cls = r["subtype"], r["class"]
        if not ((st == "road" and cls in ROADS) or (st == "rail" and cls == "subway")): continue
        flags = set()
        for f in (r.get("road_flags") or []) + (r.get("rail_flags") or []):
            if not f["between"] or f["between"][1] - f["between"][0] > 0.5: flags |= set(f["values"])
        lv = 0
        for l in r.get("level_rules") or []:
            if not l["between"] or l["between"][1] - l["between"][0] > 0.5: lv = l["value"]
        xy = shapely.get_coordinates(shapely.from_wkb(r["geometry"]))
        roads.append({"c": cls if st == "road" else "subway", "n": (r["names"] or {}).get("primary"),
                      "f": sorted(flags & {"is_bridge", "is_tunnel"}), "l": lv, "p": np.round(xy, 6).tolist()})
    with gzip.open(os.path.join(a.out, "roads.json.gz"), "wt") as f: json.dump(roads, f)
    # parks
    t = table("base", "land_use", ["geometry", "subtype", "class", "names"]).to_pylist()
    parks = []
    lat0 = (y0 + y1) / 2; m_per_deg2 = 111320.0 ** 2 * np.cos(np.radians(lat0))
    for r in t:
        if (r["subtype"], r["class"]) not in PARKS: continue
        g = shapely.from_wkb(r["geometry"])
        if g.area * m_per_deg2 < 4000: continue
        polys = list(g.geoms) if g.geom_type == "MultiPolygon" else [g] if g.geom_type == "Polygon" else []
        rings = [np.round(np.asarray(p.simplify(2e-5).exterior.coords), 6).tolist() for p in polys]
        if rings: parks.append({"c": r["class"], "n": (r["names"] or {}).get("primary"), "p": rings})
    with gzip.open(os.path.join(a.out, "parks.json.gz"), "wt") as f: json.dump(parks, f)
    # piers (polygons or lines)
    t = table("base", "infrastructure", ["geometry", "subtype", "class", "names"]).to_pylist()
    piers, stations = [], []
    for r in t:
        if r["class"] == "subway_station":
            c = shapely.get_coordinates(shapely.centroid(shapely.from_wkb(r["geometry"])))[0]
            stations.append({"n": (r["names"] or {}).get("primary"), "p": [round(float(c[0]), 6), round(float(c[1]), 6)]})
            continue
        if r["class"] != "pier": continue
        g = shapely.from_wkb(r["geometry"])
        geoms = list(g.geoms) if g.geom_type.startswith("Multi") else [g]
        for q in geoms:
            if q.geom_type == "Polygon": piers.append({"t": "poly", "p": np.round(np.asarray(q.exterior.coords), 6).tolist()})
            elif q.geom_type == "LineString": piers.append({"t": "line", "p": np.round(np.asarray(q.coords), 6).tolist()})
    with gzip.open(os.path.join(a.out, "piers.json.gz"), "wt") as f: json.dump(piers, f)
    with gzip.open(os.path.join(a.out, "stations.json.gz"), "wt") as f: json.dump(stations, f)
    # water polygons (rivers, lakes, docks, sea), clipped to the box
    t = table("base", "water", ["geometry", "subtype", "class", "is_intermittent"]).to_pylist()
    water = []
    for r in t:
        if r["is_intermittent"] or r["subtype"] in ("spring", "wastewater", "physical") or r["class"] in ("swimming_pool", "fountain", "basin"): continue
        g = shapely.from_wkb(r["geometry"])
        if g.geom_type not in ("Polygon", "MultiPolygon"): continue
        g = shapely.clip_by_rect(shapely.make_valid(g), x0 - 0.01, y0 - 0.01, x1 + 0.01, y1 + 0.01)
        for q in getattr(g, "geoms", [g]):
            if q.geom_type != "Polygon" or q.area * m_per_deg2 < 600: continue
            water.append({"c": r["subtype"], "p": [np.round(np.asarray(k.coords), 6).tolist() for k in (q.exterior, *q.interiors)]})
    with gzip.open(os.path.join(a.out, "water.json.gz"), "wt") as f: json.dump(water, f)
    # buildings
    t = table("buildings", "building", ["id", "geometry", "names", "height", "num_floors", "min_height", "roof_shape", "roof_height",
                                         "roof_color", "facade_color", "facade_material", "class", "subtype", "has_parts", "is_underground"])
    t = t.filter(pc.fill_null(pc.invert(t["is_underground"]), True))
    # name_langs: how many languages the name is mapped in, a good stand-in for how famous a building is
    nl = [((v or {}).get("primary"), len((v or {}).get("common") or ())) for v in t["names"].to_pylist()]
    t = t.set_column(t.column_names.index("names"), "name", pa.array([v[0] for v in nl], pa.string()))
    t = t.append_column("name_langs", pa.array([v[1] for v in nl], pa.int32()))
    g = shapely.from_wkb(t.column("geometry").to_numpy(zero_copy_only=False))
    c = shapely.get_coordinates(shapely.centroid(g))
    h = np.array([np.nan if v is None else v for v in t.column("height").to_pylist()], np.float32)
    nf = np.array([np.nan if v is None else v for v in t.column("num_floors").to_pylist()], np.float32)
    h = np.where(np.isnan(h), nf * 3.5, h)
    np.savez_compressed(os.path.join(a.out, "buildings.npz"), lon=c[:, 0], lat=c[:, 1],
                        area_m2=(shapely.area(g) * m_per_deg2).astype(np.float32), height_m=h)
    # footprints for realbuild (bake_city --real-buildings): every building and building part, as parquet
    import pyarrow.parquet as pq
    pq.write_table(t, os.path.join(a.out, "footprints.parquet"))
    pq.write_table(table("buildings", "building_part", ["id", "geometry", "height", "num_floors", "min_height", "roof_shape",
                                                         "roof_height", "roof_color", "facade_color", "facade_material", "building_id"]),
                   os.path.join(a.out, "parts.parquet"))
    # landmarks: named buildings and their 3D parts (footprint, min/max height, roof shape, materials)
    if a.city:
        names = {l["name"] for l in json.load(open(a.city)).get("landmarks", [])}
        bt = table("buildings", "building", ["id", "geometry", "height", "min_height", "names", "roof_shape", "roof_height", "facade_material", "facade_color"]).to_pylist()
        hits = {}
        for r in bt:
            n = (r["names"] or {}).get("primary")
            if n in names and (n not in hits or (r["height"] or 0) > (hits[n]["height"] or 0)): hits[n] = r
        pt = table("buildings", "building_part", ["geometry", "height", "min_height", "building_id", "roof_shape", "roof_height", "facade_material", "facade_color"]).to_pylist()
        parts = {}
        ids = {r["id"] for r in hits.values()}
        for p in pt:
            if p["building_id"] in ids: parts.setdefault(p["building_id"], []).append(p)
        def rings(wkb):
            g = shapely.from_wkb(wkb)
            return [np.round(np.asarray(q.exterior.coords), 7).tolist() for q in (g.geoms if g.geom_type == "MultiPolygon" else [g])]
        def item(r):
            return {"rings": rings(r["geometry"]), "min_h": r["min_height"] or 0.0, "h": r["height"], "roof": r["roof_shape"], "roof_h": r["roof_height"],
                    "material": r["facade_material"], "colour": r["facade_color"]}
        out = [{"name": n, "building": item(r), "parts": [item(p) for p in parts.get(r["id"], []) if p["height"]]} for n, r in hits.items()]
        with gzip.open(os.path.join(a.out, "landmarks.json.gz"), "wt") as f: json.dump(out, f)
        print(f"landmarks: {sorted(hits)} missing {sorted(names - set(hits))}", flush=True)
    json.dump({"release": a.release, "bbox": a.bbox}, open(os.path.join(a.out, "source.json"), "w"))
    print(f"wrote {a.out}: {len(roads)} roads, {len(parks)} parks, {len(h)} buildings ({np.isfinite(h).mean():.0%} with height)")


if __name__ == "__main__":
    main()
