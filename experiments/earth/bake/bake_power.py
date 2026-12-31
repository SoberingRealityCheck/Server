"""Pack the wind turbines and solar farms of North America for the 1:1 generator (gen/EarthPower.java).

usage: python3 bake_power.py OUT.gz [--keep ROWS.pickle]
Reads Overture Maps' newest infrastructure files from their public bucket (about two minutes); --keep stores what was read,
or reads it back where the file is there. needs numpy, shapely, pyproj, pyarrow

OUT.gz, gzip, big endian: i32 turbines, then their x, z (i32 each, all x first), hub height and rotor in metres (u8 each,
0 where the map does not say); i32 solar farms, and for each i32 rings, and for each ring i32 points and i32 x, z of each. A
place is in a farm when it is in an odd number of its rings.

Data: OpenStreetMap contributors (ODbL), via the Overture Maps Foundation.
"""
import gzip, os, pickle, re, struct, sys
from concurrent.futures import ThreadPoolExecutor
import numpy as np, pyarrow as pa, pyarrow.compute as pc, pyarrow.fs as pfs, pyarrow.parquet as pq, pyproj, shapely

FRAME = "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84"     # elysium-tiles/FORMAT.md; z = -northing
BUCKET = "overturemaps-us-west-2/release"
BOX = (-178, 7, -30, 80)
LEAST = 6000            # square metres of a solar farm
TAGS = ("plant", "generator", "rotor", "height")


def read():
    fs = pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)
    release = sorted(os.path.basename(f.path) for f in fs.get_file_info(pfs.FileSelector(BUCKET)))[-1]
    files = [f.path for f in fs.get_file_info(pfs.FileSelector(f"{BUCKET}/{release}/theme=base/type=infrastructure")) if f.size > 1000]

    def one(path):
        out = []
        with fs.open_input_file(path) as h:
            p = pq.ParquetFile(h); m = p.metadata; at = {m.schema.column(i).path: i for i in range(m.num_columns)}
            for g in range(m.num_row_groups):
                s = lambda k: m.row_group(g).column(at["bbox." + k]).statistics
                if s("xmin").min > BOX[2] or s("xmax").max < BOX[0] or s("ymax").max < BOX[1] or s("ymin").min > BOX[3]: continue
                t = p.read_row_group(g, columns=["class"])
                mask = pc.is_in(t["class"], value_set=pa.array(["generator", "plant"]))
                if not pc.any(mask).as_py(): continue
                for q in p.read_row_group(g, columns=["geometry", "class", "source_tags", "bbox"]).filter(mask).to_pylist():
                    b, tags = q["bbox"], {k: v for k, v in (q["source_tags"] or []) if k.startswith(TAGS)}
                    source = tags.get("generator:source", "") + tags.get("plant:source", "")
                    # Roofs with a few panels are far more numerous than farms.
                    if "wind" in source or "solar" in source and (b["xmax"] - b["xmin"]) * (b["ymax"] - b["ymin"]) > 4e-7:
                        out.append({"class": q["class"], "geometry": q["geometry"], "source_tags": tags})
        return out
    with ThreadPoolExecutor(6) as pool: return [r for rows in pool.map(one, files) for r in rows]


def number(text, unit=1.0):
    m = re.match(r"\s*([\d.]+)\s*([a-zA-Z']*)", text or "")
    if not m or m[1].count(".") > 1 or m[1] == ".": return 0
    return float(m[1]) * {"kW": 0.001, "KW": 0.001, "W": 1e-6, "ft": 0.3048, "'": 0.3048}.get(m[2], unit)


def main():
    out, keep = sys.argv[1], sys.argv[3] if len(sys.argv) > 3 else None
    if keep and os.path.exists(keep): rows = pickle.load(open(keep, "rb"))
    else:
        rows = read()
        if keep: pickle.dump(rows, open(keep, "wb"))
    to = pyproj.Transformer.from_crs("EPSG:4326", FRAME, always_xy=True)

    def flat(g): return shapely.transform(g, lambda c: np.column_stack(to.transform(c[:, 0], c[:, 1])) * [1, -1])
    turbines, fields = set(), []
    for r in rows:
        tags = r["source_tags"]
        if r["class"] == "generator" and "wind" in tags.get("generator:source", ""):
            power, hub, rotor, high = (number(tags.get(k)) for k in ("generator:output:electricity", "height:hub", "rotor:diameter", "height"))
            if 0 < power < 0.09 or 0 < high < 25 or 0 < hub < 20 or 0 < rotor < 15: continue
            rotor = rotor or (0 if not 0 < power < 20 else min(200, 76 * (power / 1.5) ** 0.62))
            hub = hub or (max(20, high - rotor / 2) if high > 25 and rotor else 0)
            p = flat(shapely.from_wkb(r["geometry"]).centroid)
            turbines.add((round(p.x), round(p.y), min(250, round(hub)), min(250, round(rotor))))
        elif "solar" in tags.get("plant:source", "") + tags.get("generator:source", "") and tags.get("generator:place") != "roof":
            g = shapely.make_valid(flat(shapely.from_wkb(r["geometry"])))
            if g.area > 0: fields.append(g)
    # Many farms are drawn row by row, or by the block: rows closer than a lane make one field.
    whole = shapely.union_all([g.buffer(7, join_style="mitre") for g in fields]).buffer(-7, join_style="mitre")
    farms = [g for g in shapely.get_parts(whole.simplify(4)) if g.geom_type == "Polygon" and g.area >= LEAST]
    turbines = sorted(turbines, key=lambda t: (t[0] // 4096, t[1] // 4096, t))
    a = np.array(turbines)
    with gzip.GzipFile(out, "wb", 9, mtime=0) as f:
        f.write(struct.pack(">i", len(a)) + a[:, 0].astype(">i4").tobytes() + a[:, 1].astype(">i4").tobytes() + a[:, 2].astype(np.uint8).tobytes() + a[:, 3].astype(np.uint8).tobytes())
        f.write(struct.pack(">i", len(farms)))
        for g in sorted(farms, key=lambda g: (g.bounds[0] // 4096, g.bounds[1] // 4096, g.bounds)):
            rings = [g.exterior] + [h for h in g.interiors if shapely.Polygon(h).area > 400]
            f.write(struct.pack(">i", len(rings)))
            for ring in rings:
                c = np.rint(shapely.get_coordinates(ring)[:-1]).astype(">i4")
                f.write(struct.pack(">i", len(c)) + c.tobytes())
    print(f"{len(a)} turbines ({(a[:, 2] > 0).mean():.0%} with a height, {(a[:, 3] > 0).mean():.0%} with a rotor), {len(farms)} solar farms of {sum(g.area for g in farms) / 1e6:.0f} km2, {os.path.getsize(out)} bytes")


if __name__ == "__main__": main()
