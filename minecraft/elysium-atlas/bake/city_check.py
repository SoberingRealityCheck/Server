"""Grade a baked city without anyone looking at it.

    python3 city_check.py WORK            # WORK as written by city_batch.py: city.json, overture/, atlas/city/

Prints one line per check and writes WORK/check.json: {"verdict": "pass" | "warn" | "fail", "checks": [...], "fix": {...}}.
"fail" means the city is not usable as it is; "warn" means it loads but something is weaker than in the cities we have
looked at. "fix" holds settings city_batch.py can change and retry with (only core_m so far); every other problem is
flagged for a person. The limits are set from New York and Chicago, so revisit them as more kinds of city pass.
"""
import gzip, json, os, sys
import numpy as np
from scipy import ndimage as ndi

ROAD_KINDS = (1, 5, 6)      # road, broadway, bridge (City.java)


def grid(city_dir, meta):
    """The kind of every column in the city, stitched from the tiles."""
    x0, z0, x1, z1 = meta["bounds"]; n = meta["tile_size"]
    kind = np.zeros((z1 - z0, x1 - x0), np.uint8)
    for tx in range(x0 // n, x1 // n):
        for tz in range(z0 // n, z1 // n):
            p = os.path.join(city_dir, "tiles", f"{tx}_{tz}.bin.gz")
            if os.path.exists(p):
                kind[tz * n - z0:tz * n - z0 + n, tx * n - x0:tx * n - x0 + n] = np.frombuffer(gzip.open(p).read(8 + n * n), np.uint8, n * n, 8).reshape(n, n)   # 8-byte header
    return kind


def connected_roads(kind):
    """Share of road columns, inside the middle of the city, that are on the biggest connected piece."""
    h, w = kind.shape
    road = np.isin(kind[h // 8:-h // 8, w // 8:-w // 8], ROAD_KINDS)
    lab, n = ndi.label(road, structure=np.ones((3, 3)))
    return float(np.bincount(lab.ravel())[1:].max() / road.sum()) if n else 0.0


def main(work, plan=None):
    meta = json.load(open(os.path.join(plan or os.path.join(work, "atlas", "city"), "city.json")))
    city = json.load(open(os.path.join(work, "city.json")))
    hj = json.load(open(os.path.join(work, "overture", "heights.json")))
    s, checks, fix = meta["stats"], [], {}

    def check(name, value, ok, warn=None, why=""):
        """ok(value) passes; otherwise warn(value) is a warning and anything else a failure."""
        level = "pass" if ok(value) else "warn" if warn is None or warn(value) else "fail"
        checks.append({"name": name, "value": round(value, 3) if isinstance(value, float) else value, "level": level, "why": why if level != "pass" else ""})
        return level

    lots = s["lots"]
    if check("buildings placed", lots, lambda v: v >= 1500, lambda v: v >= 300, "few buildings: core too small, centre misplaced or poorly mapped") == "fail" and city["core_m"] < 5000:
        fix["core_m"] = min(5000.0, city["core_m"] * 1.6)
    check("mapped building area kept", s["building_cells_in_lots"] / max(1, s["building_cells"]), lambda v: v >= 0.85, lambda v: v >= 0.6, "many real footprints got no lot")
    check("ruins that failed to build", s["failed_ruins"] / max(1, lots), lambda v: v <= 0.002, lambda v: v <= 0.02, "see the bake log")
    check("empty ruins", s["empty_ruins"] / max(1, lots), lambda v: v <= 0.02, lambda v: v <= 0.1, "decay removed whole buildings")
    check("lots dropped as too steep", s["steep_dropped"] / max(1, lots + s["steep_dropped"]), lambda v: v <= 0.05, lambda v: v <= 0.25, "hilly city: terraces needed")
    check("columns clipped by world height", s["ground_clipped"], lambda v: v == 0, lambda v: v < 2000, "ground does not fit under the height limit")
    road = s["kind_share"].get("road", 0.0)
    check("road share", road, lambda v: 0.08 <= v <= 0.45, lambda v: 0.03 <= v <= 0.6, "roads missing or swallowing the blocks")
    check("streets connected", connected_roads(grid(plan or os.path.join(work, "atlas", "city"), meta)), lambda v: v >= 0.8, lambda v: v >= 0.4, "street network broken up")
    check("inland water share", s["kind_share"].get("river", 0.0), lambda v: v <= 0.6, lambda v: v <= 0.8, "mostly water: move the centre (override.json)")
    check("drowned by the sea rise", s.get("drowned_share", 0.0), lambda v: v <= 0.5, lambda v: True, "low-lying city: most of it is under water at the profile's sea level")
    check("stepped water levels", s["steps"], lambda v: v <= 6, None, "rivers change level often")
    check("heights that are area guesses", float(hj.get("area", 0.0)), lambda v: v <= 0.05, lambda v: v <= 0.3, "skyline is mostly invented")
    check("height dataset error factor", float(hj.get("holdout_median_factor") or 1.0), lambda v: v <= 1.45, lambda v: v <= 1.8, "estimated heights are rough here")
    check("landmarks placed", s["landmarks"], lambda v: v >= 3, None, "little 3-D landmark data")
    lid = s.get("lidar")
    if lid and lid["tall_compared"]:       # towers the lidar contradicts keep their map outline: newer, or mapped wrong
        check("towers matching the lidar", lid["tall_within_10pct"] / lid["tall_compared"], lambda v: v >= 0.6, lambda v: True, "lidar older than the towers, or map heights wrong")
    check("buildings shaped by lidar", lid["lidar_shape"] if lid else 0, lambda v: v > 0, lambda v: True, "no lidar here: towers are plain extrusions")
    mb = s["pak_bytes"] / 1e6
    if check("city file size (MB)", mb, lambda v: v <= 60, lambda v: v <= 120, "large for a modpack") == "fail":
        fix["core_m"] = city["core_m"] * 0.7
    levels = {c["level"] for c in checks}
    verdict = "fail" if "fail" in levels else "warn" if "warn" in levels else "pass"
    out = {"verdict": verdict, "checks": checks, "fix": fix}
    json.dump(out, open(os.path.join(work, "check.json"), "w"), indent=1)
    for c in checks: print(f"{c['level']:4}  {c['name']}: {c['value']}  {c['why']}")
    print(f"verdict: {verdict}" + (f", retry with {fix}" if fix else ""))
    return out


if __name__ == "__main__":
    main(sys.argv[1])
