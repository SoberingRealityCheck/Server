"""Bake a list of cities from their names, unattended.

    python3 city_batch.py --work DIR "Chicago" "Paris,FR" "Lagos"
    python3 city_batch.py --work DIR --list cities.txt        # one "Name" or "Name,CC" per line, # comments

Each city goes through setup (city_setup.py), terrain (bake_atlas.py), landmarks (city_assets.py), city (bake_city.py)
and checks (city_check.py) in DIR/<name>/, with a log per step. A finished step is skipped next time unless the bake
code or that city's settings changed, so an interrupted run picks up where it stopped: just run the command again.
A failed step is retried once; a city that runs out of memory or fails a check with a known remedy is rebuilt once with
a changed core size. One city failing does not stop the others. DIR/report.md says what passed and what needs a person.

Cities run one at a time: a 5 km core peaks near 4.5 GB of memory in two of the steps.
"""
import argparse, glob, hashlib, json, os, shutil, subprocess, sys, time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import city_setup as CS
import city_check


def code_stamp():
    h = hashlib.sha1()
    for p in sorted(glob.glob(os.path.join(HERE, "*.py")) + glob.glob(os.path.join(HERE, "cities", "*"))):
        if os.path.isfile(p) and os.path.basename(p) not in ("city_batch.py", "city_check.py"): h.update(open(p, "rb").read())
    return h.hexdigest()


def run(step, cmd, d, key, env=None):
    """Run one step unless it already succeeded with the same key. Returns "" or what went wrong."""
    done, log = os.path.join(d, f".{step}.done"), os.path.join(d, f"{step}.log")
    if os.path.exists(done) and open(done).read() == key: return ""
    for attempt in (1, 2):
        t = time.time()
        print(f"  {step}" + (" (retry)" if attempt == 2 else ""), end=" ", flush=True)
        with open(log, "w") as f: r = subprocess.run(cmd, stdout=f, stderr=subprocess.STDOUT, env={**os.environ, **(env or {})})
        print(f"{time.time() - t:.0f}s" + ("" if r.returncode == 0 else f" FAILED ({r.returncode})"), flush=True)
        if r.returncode == 0:
            open(done, "w").write(key); return ""
        tail = open(log, errors="replace").read()[-2000:]
        if r.returncode in (-9, 137) or "MemoryError" in tail: return "out of memory"
    lines = tail.strip().splitlines()
    return f"{step} failed: {lines[-1] if lines else r.returncode}"


def bake(name, country, d, tiles, core, stamp):
    py, script = sys.executable, lambda s: os.path.join(HERE, s)
    ov, atlas, lib = os.path.join(d, "overture"), os.path.join(d, "atlas"), os.path.join(d, "lib")
    cj, pj = os.path.join(d, "city.json"), os.path.join(d, "profile.json")
    override = os.path.join(d, "override.json")
    key = stamp + f"|{name}|{country}|{core}|" + (open(override).read() if os.path.exists(override) else "")
    cmd = [py, script("city_setup.py"), name, "--work", d, "--tiles", tiles] + (["--country", country] if country else []) + (["--core-m", str(core)] if core else [])
    err = run("setup", cmd, d, key)
    if err: return err
    key = stamp + open(cj).read() + open(pj).read()
    ram = {"ELYSIUM_TILE_RAM": os.environ.get("ELYSIUM_TILE_RAM", "6000")}
    if not os.path.exists(os.path.join(d, ".atlas.done")) or open(os.path.join(d, ".atlas.done")).read() != key:
        shutil.rmtree(atlas, ignore_errors=True)
    if not os.path.exists(os.path.join(d, ".landmarks.done")) or open(os.path.join(d, ".landmarks.done")).read() != key:
        shutil.rmtree(lib, ignore_errors=True)      # city_assets adds to a library, so an old pick would stay in
    for step, cmd in (("aerial", [py, script("city_aerial.py"), ov, "--city", cj]),
                      ("lidar", [py, script("city_lidar.py"), ov, "--city", cj]),
                      ("atlas", [py, script("bake_atlas.py"), atlas, tiles, "--profile", pj]),
                      ("landmarks", [py, script("city_assets.py"), lib, "--lc", "unused", "--only", "landmarks", "--overture", ov, "--city", cj, "--profile", pj]),
                      ("city", [py, script("bake_city.py"), atlas, lib, tiles, "--city", cj, "--profile", pj, "--overture", ov, "--png", os.path.join(d, "plan.png")])):
        err = run(step, cmd, d, key, ram)
        if err: return err
    return ""


def one(line, work, tiles, stamp):
    name, _, country = (x.strip() for x in line.partition(","))
    d = os.path.join(work, CS.slug(name) + (f"_{country.lower()}" if country else "")); os.makedirs(d, exist_ok=True)
    core, out = None, {"city": line, "dir": d}
    t = time.time()
    for attempt in (1, 2):
        try:
            err = bake(name, country, d, tiles, core, stamp)
            res = None if err else city_check.main(d)
        except (Exception, SystemExit) as e:      # a broken output must not stop the other cities
            err, res = f"{type(e).__name__}: {e}", None
        used = json.load(open(os.path.join(d, "city.json")))["core_m"] if os.path.exists(os.path.join(d, "city.json")) else None
        smaller = (core or used or 5000.0) * 0.7
        new = smaller if err == "out of memory" else (res or {}).get("fix", {}).get("core_m")
        out.update(error=err, check=res, core_m=used, rebuilt=attempt == 2)
        if attempt == 2 or not new: break
        print(f"  rebuilding with a {new / 1000:.1f} km core", flush=True); core = round(new)
    out["minutes"] = round((time.time() - t) / 60, 1)
    out["verdict"] = "error" if out["error"] else out["check"]["verdict"]
    return out


def report(rows, work):
    json.dump(rows, open(os.path.join(work, "report.json"), "w"), indent=1, ensure_ascii=False)
    md = ["| City | Verdict | Core | Buildings | Minutes | Needs attention |", "|---|---|---|---|---|---|"]
    for r in rows:
        c = r.get("check") or {}
        lots = next((x["value"] for x in c.get("checks", []) if x["name"] == "buildings placed"), "")
        notes = r["error"] or "; ".join(f"{x['name']} {x['value']} ({x['why']})" for x in c.get("checks", []) if x["level"] != "pass")
        md.append(f"| {r['city']} | {r['verdict']} | {(r['core_m'] or 0) / 1000:g} km | {lots} | {r['minutes']} | {notes.replace('|', '/')} |")
    open(os.path.join(work, "report.md"), "w").write("\n".join(md) + "\n")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cities", nargs="*"); ap.add_argument("--work", required=True); ap.add_argument("--list")
    ap.add_argument("--tiles", help="Terrarium tile cache (default WORK/tiles)")
    a = ap.parse_args()
    names = list(a.cities)
    if a.list: names += [s for s in (l.split("#")[0].strip() for l in open(a.list)) if s]
    if not names: ap.error("no cities")
    os.makedirs(a.work, exist_ok=True)
    tiles, stamp, rows = a.tiles or os.path.join(a.work, "tiles"), code_stamp(), []
    for i, line in enumerate(names):
        print(f"[{i + 1}/{len(names)}] {line}", flush=True)
        rows.append(one(line, a.work, tiles, stamp))
        report(rows, a.work)
    print(open(os.path.join(a.work, "report.md")).read())
    sys.exit(any(r["verdict"] in ("error", "fail") for r in rows))


if __name__ == "__main__":
    main()
