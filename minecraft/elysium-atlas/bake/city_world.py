"""One world holding several cities, baked from their names.

    python3 city_world.py --work DIR --base profiles/window-texas-all.json "Dallas,US" "Fort Worth,US" "Houston,US"
    python3 city_world.py --work DIR --base profiles/window-texas-all.json --list cities/worlds/texas.txt

DIR/<city>/     what city_setup.py wrote for that city (city.json, map data, ruin library, plan.png, check.json)
DIR/profile.json  the base profile with one lens patch and one detail box per city (rings fitted so close pairs do
                  not overlap: citypatch.fit)
DIR/report.md   one line per city: core, ring, buildings, what needs a person
DIR/shots/      a render-service job per city (skyline, from above, street): render.py run DIR/shots/<city>.json
DIR/atlas/      the atlas (terrain, water, regions), with each city's plan in atlas/cities/<city>/ (copy it to
                config/elysium_atlas)

--base gives the scale, the L0 map and any other detail boxes. Its patches for listed cities are replaced and its
others are kept (the Grand Canyon's lens), so name every city the world should hold. L0 grows to take in a city outside it. Each city gets roof colours from aerial photos
(city_aerial.py) and roof shapes from public lidar (city_lidar.py). The atlas is baked on Cloudflare (../../../cloudflare/bake.py), water and regions included; with
--terrain-only it is baked here without them. Rerunning resumes: finished steps are skipped unless the bake code,
a city's settings or the profile changed.
"""
import argparse, glob, gzip, json, os, shutil, struct, subprocess, sys
import numpy as np
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import city_batch as CB, city_check, city_setup as CS, citypatch


def setup(line, work, tiles, stamp):
    name, _, country = (x.strip() for x in line.partition(","))
    d = os.path.join(work, CS.slug(name)); os.makedirs(d, exist_ok=True)
    o = os.path.join(d, "override.json")
    key = stamp + line + (open(o).read() if os.path.exists(o) else "")
    cmd = [sys.executable, os.path.join(HERE, "city_setup.py"), name, "--work", d, "--tiles", tiles] + (["--country", country] if country else [])
    err = CB.run("setup", cmd, d, key)
    if err: raise SystemExit(f"{line}: {err}")
    return d


def combine(base, cities):
    """base profile + each city's own patch and detail box (from the profile.json city_setup.py wrote)."""
    p = json.load(open(base)); patches, boxes = [], []
    for d in cities:
        own = json.load(open(os.path.join(d, "profile.json")))
        patches.append({**own["city_patches"][0], "blend": "turn"}); box = dict(own["levels"][1]); boxes.append(box)
    names = {s["name"] for s in patches}      # a base patch that is not a listed city (a canyon lens) stays
    patches += [s for s in p.get("city_patches") or [] if s["name"] not in names]
    outer = citypatch.fit(patches, p["metres_per_block"])
    ext = list(p["extent"])
    for s, box in zip(patches, boxes):     # room around each city: its own box and a margin of open land
        x0, x1, y0, y1 = box["extent"]
        ext = [min(ext[0], x0 - 0.3), max(ext[1], x1 + 0.3), min(ext[2], y0 - 0.3), max(ext[3], y1 + 0.3)]
    l0 = {**p["levels"][0], "extent": ext}
    for i, box in enumerate(boxes): box["name"] = f"C{i}"       # short names: levels are folders in the atlas
    p.update(name=p["name"] + "-cities", extent=ext, levels=[l0, *p["levels"][1:], *boxes], city_patches=patches,
             atlas_version=p["atlas_version"].rsplit("-", 1)[0] + "-cities-1")
    return p, outer


def bake_atlas(work, pj, tiles, ram, cloud):
    """DIR/atlas from the combined profile. Rebakes when the profile or anything the atlas is made from changes."""
    atlas, done = os.path.join(work, "atlas"), os.path.join(work, ".atlas.done")
    code = ["bake_atlas.py", "citypatch.py", "placement.py", "treeline.py", "autofine.py"]
    if cloud: code += ["bake_water.py", "bake_streams.py", "tile_water.py", "bake_regions.py", "bake_detail.py", "../variants/regions.py"]
    # a city's colours or buildings are not in the key: correcting them must not rebake the terrain
    key = ("cloud" if cloud else "terrain") + open(pj).read() + "".join(open(os.path.join(HERE, m)).read() for m in code)
    if not os.path.exists(done) or open(done).read() != key: shutil.rmtree(atlas, ignore_errors=True)
    print("atlas", flush=True)
    if cloud:                        # bake.py writes OUT/atlas
        cmd = ["uv", "run", os.path.join(HERE, "../../../cloudflare/bake.py"), "atlas", os.path.abspath(pj), "--out", os.path.abspath(work)]
    else:
        cmd = [sys.executable, os.path.join(HERE, "bake_atlas.py"), atlas, tiles, "--profile", pj]
    err = CB.run("atlas", cmd, work, key, ram)
    if err: raise SystemExit(err)
    return atlas


def scans(d):
    """Roof colours from aerial photos and roof shapes from lidar over the city's core. They depend on where the city
    is, not on the rest of the bake code. Returns what went wrong, if anything: the bake then keeps the map's values."""
    c = json.load(open(os.path.join(d, "city.json"))); ov, cj = os.path.join(d, "overture"), os.path.join(d, "city.json")
    wrong = []
    for step, sources in (("aerial", ("city_aerial.py",)), ("lidar", ("city_lidar.py", "cities/lidar_states.json"))):
        key = json.dumps([c["centre"], c["core_m"]]) + "".join(open(os.path.join(HERE, m)).read() for m in sources)
        err = CB.run(step, [sys.executable, os.path.join(HERE, f"city_{step}.py"), ov, "--city", cj], d, key)
        if err: wrong.append(err)
    return "; ".join(wrong)


def towers(out):
    """How the tallest buildings compare with their mapped heights, from the lidar record in the city's plan."""
    r = (json.load(open(os.path.join(out, "city.json"))).get("stats") or {}).get("lidar")
    if not r: return "no lidar"
    top = ", ".join(f"{t['lidar_m']}/{t['map_m']} m" for t in r["tallest_checked"][:3])
    return f"{r['tall_within_10pct']} of {r['tall_compared']} within 10% (tallest, lidar/map: {top})"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cities", nargs="*"); ap.add_argument("--list", help='file with one "Name,CC" per line, # comments')
    ap.add_argument("--work", required=True); ap.add_argument("--base", required=True)
    ap.add_argument("--tiles", help="Terrarium tile cache (default WORK/tiles)")
    ap.add_argument("--terrain-only", action="store_true", help="bake the atlas here, without water and regions")
    a = ap.parse_args()
    if a.list: a.cities += [s for s in (l.split("#")[0].strip() for l in open(a.list)) if s]
    if not a.cities: ap.error("no cities")
    os.makedirs(a.work, exist_ok=True)
    tiles, stamp = a.tiles or os.path.join(a.work, "tiles"), CB.code_stamp()
    dirs = []
    for line in a.cities:
        print(line, flush=True); dirs.append(setup(line, a.work, tiles, stamp))
    prof, outer = combine(a.base, dirs)
    pj = os.path.join(a.work, "profile.json"); json.dump(prof, open(pj, "w"), indent=1)
    for d, s in zip(dirs, prof["city_patches"]):      # a core the fit shrank is the city's core from here on
        cj = os.path.join(d, "city.json"); c = json.load(open(cj))
        if abs(c["core_m"] - s["inner_m"]) > 1:
            c["core_m"] = round(s["inner_m"]); json.dump(c, open(cj, "w"), indent=1, ensure_ascii=False)
        print(f"  {s['name']}: core {s['inner_m'] / 1000:g} km, ring to {outer[s['name']] / 1000:.0f} km, squash {s['anisotropy']:.1f}:1", flush=True)
    folds = folding(pj)
    if folds: raise SystemExit(f"the map folds at {folds}: shrink those cores")

    py, script = sys.executable, lambda s: os.path.join(HERE, s)
    ram = {"ELYSIUM_TILE_RAM": os.environ.get("ELYSIUM_TILE_RAM", "6000")}
    with ThreadPoolExecutor(3) as pool:          # lidar is mostly downloading: run it beside the atlas
        found = [pool.submit(scans, d) for d in dirs]
        atlas = bake_atlas(a.work, pj, tiles, ram, not a.terrain_only)
        for d, scan in zip(dirs, found):
            if scan.result(): print(f"  {os.path.basename(d)}: {scan.result()} (map values used)", flush=True)

    failed, rows = [], []
    for d, patch in zip(dirs, prof["city_patches"]):
        slug, ov, lib, cj = os.path.basename(d), os.path.join(d, "overture"), os.path.join(d, "lib"), os.path.join(d, "city.json")
        done = "".join(open(f).read() for f in (os.path.join(d, f".{s}.done") for s in ("aerial", "lidar")) if os.path.exists(f))
        out = os.path.join(atlas, "cities", slug); key = stamp + open(cj).read() + open(pj).read() + done
        if not os.path.exists(os.path.join(out, "city.json")) and os.path.exists(os.path.join(d, ".city.done")): os.remove(os.path.join(d, ".city.done"))
        print(slug, flush=True)
        for step, cmd in (("landmarks", [py, script("city_assets.py"), lib, "--lc", "unused", "--only", "landmarks", "--overture", ov, "--city", cj, "--profile", pj]),
                          ("city", [py, script("bake_city.py"), atlas, lib, tiles, "--city", cj, "--profile", pj, "--overture", ov, "--out", out, "--png", os.path.join(d, "plan.png")])):
            err = CB.run(step, cmd, d, key, ram)
            if err:
                failed.append(f"{slug}: {err}"); rows.append((patch, "error", "", "", err)); break
        else:
            r = city_check.main(d, out)
            notes = "; ".join(f"{c['name']} {c['value']}" for c in r["checks"] if c["level"] != "pass")
            print(f"  {r['verdict']} {notes}", flush=True)
            lots = next(c["value"] for c in r["checks"] if c["name"] == "buildings placed")
            rows.append((patch, r["verdict"], lots, towers(out), notes))
            shots(a.work, slug, out)
    md = ["| City | Verdict | Core | Ring to | Buildings | Tall buildings | Needs attention |", "|---|---|---|---|---|---|---|"]
    md += [f"| {p['name']} | {v} | {p['inner_m'] / 1000:.1f} km | {outer[p['name']] / 1000:.0f} km | {n} | {t} | {note} |" for p, v, n, t, note in rows]
    open(os.path.join(a.work, "report.md"), "w").write("\n".join(md) + "\n")
    if failed: raise SystemExit("\n".join(failed))


def lots_of(plan):
    """(x0, z0, x1, z1, height, ground y) of every lot in a city's plan."""
    m = json.load(open(os.path.join(plan, "city.json"))); lots = []
    for f in glob.glob(os.path.join(plan, "tiles", "*.bin.gz")):
        b = gzip.open(f).read(); n = struct.unpack_from("<H", b, 6)[0]; at = 8 + 4 * n * n
        for i in range(struct.unpack_from("<I", b, at)[0]):
            x0, z0, x1, z1, t, _, _, base, _ = struct.unpack_from("<iiiiHBBhi", b, at + 4 + 26 * i)
            s = m["templates"][t]; lots.append((x0, z0, x1, z1, s["size"][1] - s["ground_y"], base))
    return lots


def downtown(plan):
    """(x, z, ground y) of a city's tallest cluster of lots."""
    lots = [((x0 + x1) // 2, (z0 + z1) // 2, h, base) for x0, z0, x1, z1, h, base in lots_of(plan)]
    tall = np.array(sorted(lots, key=lambda v: -v[2])[:400], float)
    score = [(tall[:, 2] ** 2 * np.exp(-((tall[:, 0] - x) ** 2 + (tall[:, 1] - z) ** 2) / 90 ** 2)).sum() for x, z, _, _ in tall]
    x, z, _, y = tall[int(np.argmax(score))]
    return int(x), int(z), int(y)


def street_spot(plan, x, z, reach=96):
    """(x, z, y to stand at, yaw) near a point: on a road, looking along the longest open run of road from there, so
    the street view is down a street and not into a wall."""
    m = json.load(open(os.path.join(plan, "city.json"))); n = m["tile_size"]; side = 2 * reach + 1
    road = np.zeros((side, side), bool); high = np.zeros((side, side), int); x0, z0 = x - reach, z - reach
    for tx in range(x0 // n, (x + reach) // n + 1):
        for tz in range(z0 // n, (z + reach) // n + 1):
            f = os.path.join(plan, "tiles", f"{tx}_{tz}.bin.gz")
            if not os.path.exists(f): continue
            a = np.frombuffer(gzip.open(f).read(), np.uint8, 2 * n * n, 8).reshape(2, n, n)
            ax, bx = max(x0, tx * n), min(x + reach + 1, (tx + 1) * n)
            az, bz = max(z0, tz * n), min(z + reach + 1, (tz + 1) * n)
            road[az - z0:bz - z0, ax - x0:bx - x0] = a[0, az - tz * n:bz - tz * n, ax - tx * n:bx - tx * n] == 1
            high[az - z0:bz - z0, ax - x0:bx - x0] = a[1, az - tz * n:bz - tz * n, ax - tx * n:bx - tx * n]
    inner = road.copy()                      # stand and look two cells clear of the kerb
    for axis in (0, 1):
        for d in (-1, 1): inner &= np.roll(road, d, axis)
    best = None
    # rows of the turned array are the direction looked along: north (-z), west (-x), south (+z), east (+x)
    for k, yaw in enumerate((180, 90, 0, -90)):
        turned = np.rot90(inner, -k)
        run = np.zeros(turned.shape, int)
        for row in range(1, side): run[row] = np.where(turned[row - 1], run[row - 1] + 1, 0)
        run = np.rot90(np.where(turned, run, -1), k)
        zz, xx = np.nonzero(run >= 0)
        if not len(zz): continue
        score = np.minimum(run[zz, xx], 60) - 0.25 * np.hypot(xx - reach, zz - reach)
        i = int(np.argmax(score))
        hit = (float(score[i]), int(x0 + xx[i]), int(z0 + zz[i]), int(high[zz[i], xx[i]]) - m.get("y_offset", 64) + 1, yaw)
        best = max(best or hit, hit)
    return best[1:] if best else (x, z, None, 180)


def shots(work, slug, plan):
    """A render-service job with the three views every city is reviewed by. "pack" is left to the caller."""
    x, z, g = downtown(plan)
    sx, sz, sy, yaw = street_spot(plan, x, z)
    # stay under the vanilla clouds (y 192) where the ground is low; a high city (Denver) is filmed from above them
    high = lambda dy: g + dy if g > 110 else min(g + dy, 188)
    lots = np.array(lots_of(plan))
    def clear(px, pz, y):        # never inside a building: go over any roof within a few blocks of the camera
        near = (lots[:, 0] - 6 <= px) & (px <= lots[:, 2] + 6) & (lots[:, 1] - 6 <= pz) & (pz <= lots[:, 3] + 6)
        return int(max([y, *(lots[near, 4] + lots[near, 5] + 6)]))
    job = {"max_minutes": 30, "shots": [
        {"name": f"{slug}_skyline", "x": x + 120, "z": z + 170, "y": clear(x + 120, z + 170, high(70)), "look": [x, g + 45, z]},
        {"name": f"{slug}_above", "x": x - 90, "z": z - 90, "y": clear(x - 90, z - 90, high(105)), "look": [x, g, z]},
        {"name": f"{slug}_street", "x": sx + 0.5, "z": sz + 0.5, "y": sy or g + 3, "yaw": yaw, "pitch": -14}]}
    os.makedirs(os.path.join(work, "shots"), exist_ok=True)
    json.dump(job, open(os.path.join(work, "shots", slug + ".json"), "w"), indent=1)


def folding(pj):
    """Names of patches whose map folds (needs the profile's projection, which bake_atlas reads at import)."""
    code = ("import sys, bake_atlas as BA; print(' '.join(n for n, (lo, hi) in BA._PATCHES.check().items() if lo <= 0))")
    r = subprocess.run([sys.executable, "-c", code, "--profile", pj], cwd=HERE, capture_output=True, text=True, check=True)
    return r.stdout.split()


if __name__ == "__main__":
    main()
