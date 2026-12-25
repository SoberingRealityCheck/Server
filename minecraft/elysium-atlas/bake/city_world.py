"""One world holding several cities, baked from their names.

    python3 city_world.py --work DIR --base profiles/window-texas-all.json "Dallas,US" "Fort Worth,US" "Houston,US"

DIR/<city>/     what city_setup.py wrote for that city (city.json, map data, ruin library, plan.png, check.json)
DIR/profile.json  the base profile with one lens patch and one detail box per city (rings fitted so close pairs do
                  not overlap: citypatch.fit)
DIR/atlas/      the atlas, with each city's plan in atlas/cities/<city>/ (copy it to config/elysium_atlas)

--base gives the scale, the L0 map and any other detail boxes; its own city patches are dropped, so name every city
the world should hold. L0 grows to take in a city outside it. Water and regions are baked on DIR/atlas afterwards
with --profile DIR/profile.json, like any atlas. Rerunning resumes: finished steps are skipped unless the bake code,
a city's settings or the profile changed.
"""
import argparse, json, os, shutil, subprocess, sys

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


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cities", nargs="+"); ap.add_argument("--work", required=True); ap.add_argument("--base", required=True)
    ap.add_argument("--tiles", help="Terrarium tile cache (default WORK/tiles)")
    a = ap.parse_args()
    os.makedirs(a.work, exist_ok=True)
    tiles, stamp = a.tiles or os.path.join(a.work, "tiles"), CB.code_stamp()
    dirs = []
    for line in a.cities:
        print(line, flush=True); dirs.append(setup(line, a.work, tiles, stamp))
    prof, outer = combine(a.base, dirs)
    pj = os.path.join(a.work, "profile.json"); json.dump(prof, open(pj, "w"), indent=1)
    for s in prof["city_patches"]:
        print(f"  {s['name']}: core {s['inner_m'] / 1000:g} km, ring to {outer[s['name']] / 1000:.0f} km, squash {s['anisotropy']:.1f}:1", flush=True)
    folds = folding(pj)
    if folds: raise SystemExit(f"the map folds at {folds}: shrink those cores")

    py, script = sys.executable, lambda s: os.path.join(HERE, s)
    atlas = os.path.join(a.work, "atlas"); ram = {"ELYSIUM_TILE_RAM": os.environ.get("ELYSIUM_TILE_RAM", "6000")}
    # the terrain depends only on the profile and the terrain code: correcting a city's colours must not rebake it
    key = open(pj).read() + "".join(open(script(m)).read() for m in ("bake_atlas.py", "citypatch.py", "placement.py")); done = os.path.join(a.work, ".atlas.done")
    if not os.path.exists(done) or open(done).read() != key: shutil.rmtree(atlas, ignore_errors=True)
    print("atlas", flush=True)
    err = CB.run("atlas", [py, script("bake_atlas.py"), atlas, tiles, "--profile", pj], a.work, key, ram)
    if err: raise SystemExit(err)

    failed = []
    for d in dirs:
        slug, ov, lib, cj = os.path.basename(d), os.path.join(d, "overture"), os.path.join(d, "lib"), os.path.join(d, "city.json")
        out = os.path.join(atlas, "cities", slug); key = stamp + open(cj).read() + open(pj).read()
        if not os.path.exists(os.path.join(out, "city.json")) and os.path.exists(os.path.join(d, ".city.done")): os.remove(os.path.join(d, ".city.done"))
        print(slug, flush=True)
        for step, cmd in (("landmarks", [py, script("city_assets.py"), lib, "--lc", "unused", "--only", "landmarks", "--overture", ov, "--city", cj, "--profile", pj]),
                          ("city", [py, script("bake_city.py"), atlas, lib, tiles, "--city", cj, "--profile", pj, "--overture", ov, "--out", out, "--png", os.path.join(d, "plan.png")])):
            err = CB.run(step, cmd, d, key, ram)
            if err:
                failed.append(f"{slug}: {err}"); break
        else:
            r = city_check.main(d, out)
            notes = "; ".join(f"{c['name']} {c['value']}" for c in r["checks"] if c["level"] != "pass")
            print(f"  {r['verdict']} {notes}", flush=True)
    if failed: raise SystemExit("\n".join(failed))


def folding(pj):
    """Names of patches whose map folds (needs the profile's projection, which bake_atlas reads at import)."""
    code = ("import sys, bake_atlas as BA; print(' '.join(n for n, (lo, hi) in BA._PATCHES.check().items() if lo <= 0))")
    r = subprocess.run([sys.executable, "-c", code, "--profile", pj], cwd=HERE, capture_output=True, text=True, check=True)
    return r.stdout.split()


if __name__ == "__main__":
    main()
