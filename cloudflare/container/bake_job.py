"""Runs inside the bake container: fetch the bake code, bake, send the result to R2.

    bake_job.py atlas CODE PROFILE [fresh]    a whole atlas, without its cities
    bake_job.py city CODE "Name,CC"           one city (city_batch.py)

Pieces of an atlas that have not changed since an earlier bake come from R2
(bake/pieces.py). "fresh" bakes everything and stores nothing.

The steps and their order are those of a bake by hand. Two things differ, and
neither changes the output: bake_atlas.py uses every core, and the water and
region steps, which do not read each other's results, run at the same time.
"""
import hashlib, json, os, resource, shutil, subprocess, sys, tarfile, threading, time, urllib.request
from pathlib import Path

FILES = "http://files.internal"      # the Files entrypoint in src/index.ts
DATA, WORK = Path("/data"), Path("/work")
CODE = WORK / "elysium-atlas"
PART = 48 * 2**20                    # bytes per upload
SCRATCH = ("_l0_cache.npz", "_regions_preview.npy", "_pieces.json")   # bake leftovers the mod does not read
steps: dict[str, float] = {}
pieces: dict[str, list[str]] = {}    # which pieces were reused, and which baked


def run(name: str, script: str, *args, **env) -> None:
    started = time.time()
    subprocess.run([sys.executable, "-u", script, *map(str, args)], cwd=CODE / "bake", check=True, env={**os.environ, **env})
    steps[name] = round(time.time() - started)
    print(f"== {name}: {steps[name]} s", flush=True)


def together(*jobs) -> None:
    """Run functions at the same time; fail if any of them failed."""
    errors = []

    def guard(job):
        try:
            job()
        except Exception as e:
            errors.append(e)

    threads = [threading.Thread(target=guard, args=(j,)) for j in jobs]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    if errors:
        raise errors[0]


def atlas(profile: str) -> Path:
    out, side = WORK / "atlas", WORK / "regions"
    os.environ["ELYSIUM_PROFILE"] = profile
    run("terrain", "bake_atlas.py", out, WORK / "tiles", "--profile", profile, "--jobs", os.cpu_count())

    # The region step gets its own atlas.json, because both steps rewrite that file.
    side.mkdir()
    for p in out.iterdir():
        if p.is_dir():
            (side / p.name).symlink_to(p)
    for name in ("atlas.json", "_pieces.json"):
        if (out / name).exists():
            shutil.copy(out / name, side)
    b = json.loads((out / "atlas.json").read_text())["bounds_blocks"]
    box = ",".join(str(b[k]) for k in ("xmin", "zmin", "xmax", "zmax"))
    together(lambda: run("water", "bake_water.py", out, DATA / "ne", DATA / "exp/atlas/hydro_v2_5km_warm.npz", STREAMS_BBOX=box),
             lambda: run("regions", "bake_regions.py", side, DATA / "exp/eco/Ecoregions2017.shp", "../variants"))
    shutil.copy(side / "regions.bin.gz", out)
    m = json.loads((out / "atlas.json").read_text())
    m["regions"] = json.loads((side / "atlas.json").read_text())["regions"]
    (out / "atlas.json").write_text(json.dumps(m, indent=1))
    run("detail", "bake_detail.py", out)
    if (out / "_pieces.json").exists():
        logs = [json.loads((d / "_pieces.json").read_text()) for d in (out, side)]
        for k in ("reused", "baked"):
            pieces[k] = logs[0][k] + [n for n in logs[1][k] if n == "regions"]
    for name in SCRATCH:
        (out / name).unlink(missing_ok=True)
    return out


def city(name: str) -> Path:
    out = WORK / "city"
    try:
        run("city", "city_batch.py", "--work", out, "--tiles", WORK / "tiles", name)
    except subprocess.CalledProcessError:
        # A city that fails its checks is still worth looking at; its report says why.
        for log in out.glob("*/*.log"):
            print(f"-- {log.name}\n{log.read_text(errors='replace')[-1500:]}")
        if not (out / "report.json").exists():
            raise
    return out


def send(folder: Path) -> dict:
    """Upload a folder as numbered pieces of one tar file."""
    tar = WORK / "result.tar"
    with tarfile.open(tar, "w") as t:      # the tiles inside are already compressed
        t.add(folder, arcname=folder.name)
    parts, whole = 0, hashlib.sha256()
    with tar.open("rb") as f:
        while data := f.read(PART):
            whole.update(data)
            req = urllib.request.Request(f"{FILES}/out/{parts:03d}", data=data, method="PUT")
            with urllib.request.urlopen(req, timeout=300):
                parts += 1
    return {"parts": parts, "bytes": tar.stat().st_size, "sha256": whole.hexdigest()}


def main() -> None:
    kind, code, what = sys.argv[1:4]
    started = time.time()
    WORK.mkdir(exist_ok=True)
    with urllib.request.urlopen(f"{FILES}/in/{code}", timeout=300) as r, tarfile.open(fileobj=r, mode="r|gz") as t:
        t.extractall(WORK, filter="data")
    # Writable, because the bake caches grids next to its inputs.
    shutil.copytree(DATA / "exp", WORK / "exp", ignore=shutil.ignore_patterns("eco"))
    os.environ.update(ELYSIUM_WORLDGEN_EXPERIMENTS=str(WORK / "exp"), ELYSIUM_RUINS=str(DATA / "ruins"),
                      ELYSIUM_ECOREGIONS_SHP=str(DATA / "exp/eco/Ecoregions2017.shp"))
    if kind == "atlas" and "fresh" not in sys.argv[4:]:
        os.environ["ELYSIUM_PIECES"] = f"{FILES}/pieces"
    out = {"atlas": atlas, "city": city}[kind](what)
    sent = send(out)
    peak = resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss / 2**20
    result = {"kind": kind, "what": what, "steps": steps, **pieces, "seconds": round(time.time() - started),
              "largest_process_gib": round(peak, 1), "cores": os.cpu_count(), **sent}
    Path("/job/result.json").write_text(json.dumps(result))


if __name__ == "__main__":
    main()
