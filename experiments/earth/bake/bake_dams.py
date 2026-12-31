"""Pack the larger dams of North America for the 1:1 generator (gen/EarthDams.java).

usage: python3 bake_dams.py OUT.gz [--keep ROWS.pickle]
Reads Overture Maps' newest infrastructure files as bake_power.py does (about two minutes); --keep stores what was read, or
reads it back. The terrain survey holds the dams themselves; this says where to look for one, along which line.

OUT.gz, gzip, big endian: i32 dams, and for each u8 stuff (0 unknown, 1 concrete or masonry, 2 earth), u8 how far to either
side of its line the crest may lie in metres, i32 points and i32 x, z of each.

Data: OpenStreetMap contributors (ODbL), via the Overture Maps Foundation.
"""
import gzip, os, pickle, struct, sys
from concurrent.futures import ThreadPoolExecutor
import numpy as np, pyarrow as pa, pyarrow.compute as pc, pyarrow.fs as pfs, pyarrow.parquet as pq, pyproj, shapely
from bake_power import BOX, BUCKET, FRAME

HARD, SOFT = {"concrete", "stone", "rock", "reinforced_concrete", "masonry", "brick"}, {"soil", "earth", "dirt", "wood", "wood;soil", "gravel", "ground"}
SHORT, LONG = 90, 1600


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
                mask = pc.equal(p.read_row_group(g, columns=["class"])["class"], "dam")
                if pc.any(mask).as_py(): out += p.read_row_group(g, columns=["geometry", "names", "height", "source_tags"]).filter(mask).to_pylist()
        return out
    with ThreadPoolExecutor(6) as pool: return [r for rows in pool.map(one, files) for r in rows]


def middle(g):
    """The line down the middle of a footprint, by cuts across its long side, and half its greatest width."""
    c = shapely.get_coordinates(g.minimum_rotated_rectangle)[:4]; e = c[1] - c[0], c[2] - c[1]
    u = e[0] if np.hypot(*e[0]) > np.hypot(*e[1]) else e[1]; long = np.hypot(*u); u = u / long; v = np.array([-u[1], u[0]])
    o = c.mean(0); reach = np.hypot(*(e[0] + e[1])); points, half = [], 0
    for t in np.arange(-long / 2 + 3, long / 2 - 2, 8):
        cut = shapely.LineString([o + t * u - reach * v, o + t * u + reach * v]).intersection(g)
        parts = [p for p in shapely.get_parts(cut) if p.length > 0]
        if parts: p = max(parts, key=lambda p: p.length); points.append(shapely.get_coordinates(p.centroid)[0]); half = max(half, p.length / 2)
    return np.array(points), half


def main():
    out, keep = sys.argv[1], sys.argv[3] if len(sys.argv) > 3 else None
    if keep and os.path.exists(keep): rows = pickle.load(open(keep, "rb"))
    else:
        rows = read()
        if keep: pickle.dump(rows, open(keep, "wb"))
    to = pyproj.Transformer.from_crs("EPSG:4326", FRAME, always_xy=True)
    dams = []
    for r in rows:
        tags = dict(r["source_tags"] or []); stuff = 1 if tags.get("material") in HARD else 2 if tags.get("material") in SOFT else 0
        # Named and in the national inventory, or marked as something out of the common: the rest are farm ponds.
        if not (stuff == 1 or "wiki" in str(tags) or (r["names"] or {}).get("primary") and "ref:US:NID" in tags): continue
        g = shapely.transform(shapely.from_wkb(r["geometry"]), lambda c: np.column_stack(to.transform(c[:, 0], c[:, 1])) * [1, -1])
        if g.geom_type == "MultiPolygon": g = max(shapely.get_parts(g), key=lambda p: p.area)
        if g.geom_type == "Polygon": line, half = middle(shapely.make_valid(g).buffer(0)) if g.area > 50 else ([], 0)
        elif g.geom_type == "LineString": line, half = shapely.get_coordinates(g), 6
        else: continue
        if len(line) < 2: continue
        line = shapely.LineString(line).simplify(1.5)
        if SHORT <= line.length <= LONG: dams.append((line, min(120, round(half)), stuff))
    # Mapped twice, as a line and as a shape: the one that is known better stays.
    dams.sort(key=lambda d: (d[2] != 1, -d[0].length)); tree, kept = shapely.STRtree([d[0].centroid for d in dams]), []
    for i, d in enumerate(dams):
        if not any(j < i and d[0].distance(dams[j][0]) < 25 for j in tree.query(d[0].buffer(300))): kept.append(d)
    kept.sort(key=lambda d: (d[0].bounds[0] // 4096, d[0].bounds[1] // 4096, d[0].bounds))
    with gzip.GzipFile(out, "wb", 9, mtime=0) as f:
        f.write(struct.pack(">i", len(kept)))
        for line, half, stuff in kept:
            c = np.rint(shapely.get_coordinates(line)).astype(">i4"); f.write(struct.pack(">BBi", stuff, half, len(c)) + c.tobytes())
    print(f"{len(kept)} dams, {sum(d[2] == 1 for d in kept)} of concrete or masonry, {os.path.getsize(out) / 1e6:.2f} MB")


if __name__ == "__main__": main()
