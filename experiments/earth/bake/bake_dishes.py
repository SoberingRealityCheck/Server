"""Lists the old world's radio dishes for the 1:1 generator (gen/EarthDishes.java).

usage: python3 bake_dishes.py OUT.tsv ROWS.pickle        needs numpy, shapely, pyproj, pyarrow, remotezip

Joins three sources: bake/dishes.tsv (the great ones, by hand), the surveyed stations of the VLA and the VLBA (the antenna
files of NRAO's CASA, read out of its data package on PyPI), and earth stations of three dishes or more mapped in OpenStreetMap
(ODbL, via Overture Maps, whose newest infrastructure files are read into ROWS.pickle, or back from it where it is there).

OUT: site, kind, x, z, metres across (0 where no source says), latitude. Kind `pad` is a VLA station that stood empty.
"""
import math, os, pathlib, pickle, sys
import pyproj, shapely

FRAME = "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84"     # elysium-tiles/FORMAT.md; z = -northing
CASA = "https://files.pythonhosted.org/packages/36/08/128213d83d7a0b160ad1420378e1fc9ba70ec0fbec303e08a681a712bcd2/casadata-2025.9.22-py3-none-any.whl"
BOX = (-178, 7, -48, 80)
# How the VLA's 27 dishes stood when the age ended: C, the second closest of its four layouts, arms of some three kilometres.
STOOD = "c"
to = pyproj.Transformer.from_crs("EPSG:4326", FRAME, always_xy=True)
geo = pyproj.Transformer.from_crs("+proj=geocent +ellps=WGS84", "EPSG:4326", always_xy=True)


def stations():
    from remotezip import RemoteZip
    with RemoteZip(CASA) as z:
        def read(name):
            out = {}
            for line in z.read(f"casadata/__data__/alma/simmos/{name}.cfg").decode().splitlines():
                f = line.split()
                if len(f) >= 5 and not line.startswith("#"):
                    lon, lat, _ = geo.transform(*map(float, f[:3])); out[f[4]] = (lat, lon)
            return out
        return {c: read("vla." + c) for c in "abcd"}, read("vlba")


def mapped(path):
    """Every dish on the map: (lat, lon)."""
    if os.path.exists(path): return pickle.load(open(path, "rb"))
    from concurrent.futures import ThreadPoolExecutor
    import pyarrow as pa, pyarrow.compute as pc, pyarrow.fs as pfs, pyarrow.parquet as pq
    fs = pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)
    root = "overturemaps-us-west-2/release"
    release = sorted(os.path.basename(f.path) for f in fs.get_file_info(pfs.FileSelector(root)))[-1]

    def one(path):
        out = []
        with fs.open_input_file(path) as h:
            p = pq.ParquetFile(h); m = p.metadata; at = {m.schema.column(i).path: i for i in range(m.num_columns)}
            for g in range(m.num_row_groups):
                s = lambda k: m.row_group(g).column(at["bbox." + k]).statistics
                if s("xmin").min > BOX[2] or s("xmax").max < BOX[0] or s("ymax").max < BOX[1] or s("ymin").min > BOX[3]: continue
                mask = pc.is_in(p.read_row_group(g, columns=["class"])["class"], value_set=pa.array(["communication_tower", "radar"]))
                if not pc.any(mask).as_py(): continue
                for q in p.read_row_group(g, columns=["geometry", "source_tags"]).filter(mask).to_pylist():
                    if dict(q["source_tags"] or []).get("tower:construction") == "dish":
                        c = shapely.from_wkb(q["geometry"]).centroid
                        if BOX[0] < c.x < BOX[2] and BOX[1] < c.y < BOX[3]: out.append((c.y, c.x))
        return out
    files = [f.path for f in fs.get_file_info(pfs.FileSelector(f"{root}/{release}/theme=base/type=infrastructure")) if f.size > 1000]
    with ThreadPoolExecutor(8) as pool: rows = [r for some in pool.map(one, files) for r in some]
    pickle.dump(rows, open(path, "wb"))
    return rows


def main():
    rows = []

    def add(site, kind, lat, lon, across):
        x, n = to.transform(lon, lat)
        rows.append((site, kind, round(x), round(-n), across, round(lat, 2)))
    for line in open(pathlib.Path(__file__).with_name("dishes.tsv")):
        if line.startswith("#") or not line.strip(): continue
        site, kind, lat, lon, across, _ = line.rstrip("\n").split("\t")
        add(site, kind, float(lat), float(lon), int(across))
    vla, vlba = stations()
    for name, (lat, lon) in sorted({k: v for c in vla.values() for k, v in c.items()}.items()):
        add("vla_" + name[0].lower(), "altaz" if name in vla[STOOD] else "pad", lat, lon, 25)
    for name, (lat, lon) in vlba.items():
        # Fort Davis has had its three dishes since before this list (the atlas mod's sites.json).
        if name != "FD": add("vlba_" + name.lower(), "altaz", lat, lon, 25)
    great = [(r[2], r[3]) for r in rows]
    dishes = []
    for lat, lon in mapped(sys.argv[2]):
        x, n = to.transform(lon, lat)
        if all(math.hypot(x - gx, -n - gz) > 3000 for gx, gz in great): dishes.append((lat, lon, x, -n))
    left, found = sorted(dishes), 0
    while left:
        group = [left.pop(0)]
        for g in group:
            near = [d for d in left if math.hypot(d[2] - g[2], d[3] - g[3]) < 900]
            for d in near: left.remove(d)
            group += near
        if len(group) < 3: continue
        found += 1
        for lat, lon, _, _ in group: add(f"station{found}", "altaz", lat, lon, 0)
    with open(sys.argv[1], "w") as f:
        f.write("# made by bake/bake_dishes.py: site, kind, x, z, metres across, latitude. Partly (c) OpenStreetMap contributors, ODbL\n")
        for r in rows: f.write("\t".join(map(str, r)) + "\n")
    print(len(rows), "rows,", sum(r[1] != "pad" for r in rows), "dishes,", found, "earth stations")


if __name__ == "__main__": main()
