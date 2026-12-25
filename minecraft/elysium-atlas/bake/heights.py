"""Fill missing building heights, so a city never bakes at one flat default height.

    python3 heights.py OVERTURE_DIR            (rewrites footprints.parquet and buildings.npz in place)

Sources, best first. Each building records which one it got in the column height_src:
  overture  measured or mapped height in Overture (OSM, city lidar)
  floors    Overture floor count x 3.5 m
  gba       GlobalBuildingAtlas LoD1 (TU Munich 2025, satellite-derived, global), calibrated to this city
  area      nothing known: median of the known heights around it, scaled by footprint area

GBA misses many towers (measured 2026-12-23: a real 150 m tower reads 60-100 m, 7 m in Lagos) and its bias differs
by city (GBA 15 m is 10 m in Toronto, 28 m in Seoul). Towers are mostly mapped in Overture, which wins; the rest is
calibrated per city: a monotone curve through the buildings that have both, blended with the default curve below
when the city has few such pairs. heights.json holds the counts, the curve and a hold-out error, which
city_check.py grades.

GBA: https://source.coop/tge-labs/globalbuildingatlas-lod1 (CC BY-NC 4.0 / ODbL by source; private pack).
"""
import json, math, os, sys, time
import numpy as np

GBA = "us-west-2.opendata.source.coop/tge-labs/globalbuildingatlas-lod1/"
# default GBA -> real curve (metres): per knot, the median over 12 cities (Chicago, Paris, Tokyo, Shanghai, Sao Paulo,
# Moscow, Houston, London, Seoul, Rome, Toronto, Singapore; 258k building pairs) of the city's median real height
KNOT = np.array([2.0, 6.0, 10.0, 15.0, 22.0, 40.0, 65.0, 100.0, 160.0])
REAL = np.array([3.7, 7.2, 10.2, 14.0, 22.8, 39.6, 57.0, 105.0, 155.0])


def s3():
    import pyarrow.fs as pfs
    return pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=os.environ.get("HTTPS_PROXY") or None)


def tile_name(x, y):
    f = lambda v, p, n, w: f"{p if v >= 0 else n}{abs(v):0{w}d}"
    return f"{f(x, 'e', 'w', 3)}_{f(y + 5, 'n', 's', 2)}_{f(x + 5, 'e', 'w', 3)}_{f(y, 'n', 's', 2)}.parquet"


def fetch_gba(bbox):
    """(geometry array, heights) of every GBA building touching the box; empty where GBA has no tile."""
    import pyarrow.parquet as pq, pyarrow.compute as pc, shapely
    x0, y0, x1, y1 = bbox; fs = s3(); G, H = [], []
    for tx in range(math.floor(x0 / 5) * 5, math.floor(x1 / 5) * 5 + 1, 5):
        for ty in range(math.floor(y0 / 5) * 5, math.floor(y1 / 5) * 5 + 1, 5):
            try:
                f = pq.ParquetFile(GBA + tile_name(tx, ty), filesystem=fs)
            except FileNotFoundError:
                continue
            md = f.metadata; col = {md.row_group(0).column(j).path_in_schema: j for j in range(md.num_columns)} if md.num_row_groups else {}
            def hit(i):
                r = md.row_group(i); st = lambda k: r.column(col["bbox." + k]).statistics
                return st("xmin").min <= x1 and st("xmax").max >= x0 and st("ymin").min <= y1 and st("ymax").max >= y0
            rg = [i for i in range(md.num_row_groups) if hit(i)]
            if not rg: continue
            t = f.read_row_groups(rg, columns=["height", "bbox", "geometry"])
            b = t["bbox"].combine_chunks(); q = {k: pc.struct_field(b, k).to_numpy() for k in ("xmin", "ymin", "xmax", "ymax")}
            t = t.filter((q["xmin"] < x1) & (q["xmax"] > x0) & (q["ymin"] < y1) & (q["ymax"] > y0))
            G.append(shapely.from_wkb(t["geometry"].to_numpy())); H.append(t["height"].to_numpy())
    if not G: return np.array([], object), np.array([])
    return np.concatenate(G), np.concatenate(H)


def curve(g, h):
    """Monotone GBA -> real curve at KNOT: the default, pulled toward this city's medians by how many pairs each knot has."""
    out = REAL.copy(); lk = np.log(KNOT)
    for i, k in enumerate(lk):
        near = np.abs(np.log(np.maximum(g, 1.0)) - k) < 0.3
        n = int(near.sum())
        if n >= 5:
            w = n / (n + 30.0)
            out[i] = math.exp((1 - w) * math.log(REAL[i]) + w * math.log(max(float(np.median(h[near])), 2.5)))
    return np.maximum.accumulate(out)


def apply_curve(c, g):
    return np.exp(np.interp(np.log(np.maximum(g, 1.0)), np.log(KNOT), np.log(c)))


def area_guess(xy, area, known, h):
    """Median known height of the 25 nearest known buildings, times (area / their median area) ^ 0.15."""
    from scipy.spatial import cKDTree
    out = np.full(len(xy), 8.0)
    if known.sum() < 10: return out
    k = min(25, int(known.sum())); _, ix = cKDTree(xy[known]).query(xy, k=k)
    hk, ak = h[known], np.maximum(area[known], 1.0)
    return np.median(hk[ix], axis=1) * np.clip((np.maximum(area, 1.0) / np.median(ak[ix], axis=1)) ** 0.15, 0.6, 1.8)


def fill(d, bbox=None, gba=True):
    import pyarrow as pa, pyarrow.parquet as pq, shapely
    p = os.path.join(d, "footprints.parquet"); t = pq.read_table(p)
    if "height_src" in t.column_names:      # already filled: start again from the raw values
        t = t.set_column(t.column_names.index("height"), "height", t["height_raw"]).drop_columns(["height_raw", "height_src"])
    raw = t["height"].to_numpy(zero_copy_only=False).astype(float)
    nf = t["num_floors"].to_numpy(zero_copy_only=False).astype(float)
    g = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    c = shapely.get_coordinates(shapely.centroid(g)); la0 = float(np.median(c[:, 1])) if len(c) else 0.0
    xy = c * [111320.0 * math.cos(math.radians(la0)), 111320.0]
    area = shapely.area(g) * 111320.0 ** 2 * math.cos(math.radians(la0))
    ok = lambda v: np.isfinite(v) & (v > 1.5) & (v < 900)
    h = np.where(ok(raw), raw, np.nan); src = np.where(ok(raw), "overture", "").astype(object)
    m = np.isnan(h) & ok(nf * 3.5); h[m] = nf[m] * 3.5; src[m] = "floors"
    known = np.isfinite(h); stats = {"buildings": len(h), "overture": float((src == "overture").mean()), "floors": float((src == "floors").mean())}
    gb = np.full(len(h), np.nan); cv = REAL
    if gba and len(h):
        t0 = time.time()
        if bbox is None:
            b = shapely.total_bounds(g); bbox = [float(q) for q in b]
        gg, gh = fetch_gba(bbox)
        if len(gg):
            i, j = shapely.STRtree(gg).query(shapely.point_on_surface(g), predicate="within"); gb[i] = gh[j]; gb[~ok(gb)] = np.nan
        both = known & np.isfinite(gb)
        rng = np.random.default_rng(1); test = both & (rng.random(len(h)) < 0.2); train = both & ~test
        cv = curve(gb[both], h[both])
        if test.sum() >= 20:
            e = np.abs(np.log(apply_curve(curve(gb[train], h[train]), gb[test]) / h[test]))
            stats["holdout_pairs"] = int(test.sum()); stats["holdout_median_factor"] = float(np.exp(np.median(e)))
        m = ~known & np.isfinite(gb); h[m] = apply_curve(cv, gb[m]); src[m] = "gba"
        stats["gba_seconds"] = round(time.time() - t0, 1)
    m = np.isnan(h)
    if m.any(): h[m] = area_guess(xy, area, ~m, np.nan_to_num(h))[m]; src[m] = "area"
    stats["gba"] = float((src == "gba").mean()); stats["area"] = float((src == "area").mean())
    stats["calibration_pairs"] = int((known & np.isfinite(gb)).sum()); stats["curve"] = {"gba_m": KNOT.tolist(), "real_m": [round(float(v), 1) for v in cv]}
    q = np.percentile(h, [10, 50, 90, 99]) if len(h) else [0] * 4
    stats["height_percentiles_m"] = [round(float(v), 1) for v in q]; stats["tallest_m"] = round(float(h.max()), 1) if len(h) else 0
    t = t.append_column("height_raw", t["height"]).set_column(t.column_names.index("height"), "height", pa.array(h, pa.float64()))
    t = t.append_column("height_src", pa.array(src.tolist(), pa.string()))
    pq.write_table(t, p + ".part"); os.replace(p + ".part", p)
    np.savez_compressed(os.path.join(d, "buildings.npz"), lon=c[:, 0], lat=c[:, 1], area_m2=area.astype(np.float32), height_m=h.astype(np.float32))
    json.dump(stats, open(os.path.join(d, "heights.json"), "w"), indent=1)
    print("heights:", ", ".join(f"{k} {stats[k]:.0%}" for k in ("overture", "floors", "gba", "area")), "| p10/50/90/99", stats["height_percentiles_m"],
          "| hold-out factor", round(stats.get("holdout_median_factor", float("nan")), 2), flush=True)
    return stats


def sanity(d, named=None):
    """Heights no building can have, mapped or estimated; safe to run again. named: {building name: metres}."""
    import pyarrow as pa, pyarrow.parquet as pq, shapely
    p = os.path.join(d, "footprints.parquet"); t = pq.read_table(p)
    h = np.array(t["height"].to_pylist(), float); nf = np.array([v or 0 for v in t["num_floors"].to_pylist()], float)
    g = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    la = shapely.get_coordinates(shapely.centroid(g))[:, 1]
    area = shapely.area(g) * 111320.0 ** 2 * np.cos(np.radians(la))
    src = np.array(t["height_src"].to_pylist(), object)
    # a storey is never under 2.2 m: the floor count is right and the height is a podium's or a typo
    low = (nf >= 5) & (nf < 150) & (h < 2.2 * nf); h[low] = 3.5 * nf[low]
    # an estimated needle is a neighbouring tower bleeding onto a small footprint
    needle = ((src == "gba") | (src == "area")) & (h > 40) & (h > 4 * np.sqrt(area)); h[needle] = 12.0
    src[low] = "floors"; src[needle] = "capped"
    for i, n in enumerate(t["name"].to_pylist()):
        if n in (named or {}): h[i] = named[n]; src[i] = "fix"
    for k, v in (("height", pa.array(h, pa.float64())), ("height_src", pa.array(src.tolist(), pa.string()))):
        t = t.set_column(t.column_names.index(k), k, v)
    pq.write_table(t, p + ".part"); os.replace(p + ".part", p)
    print(f"height checks: {int(low.sum())} too low for their floors, {int(needle.sum())} needles", flush=True)


if __name__ == "__main__":
    fill(sys.argv[1])
