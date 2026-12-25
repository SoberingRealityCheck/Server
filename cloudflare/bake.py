#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# ///
"""Bake an atlas, or cities, on Cloudflare.

    uv run bake.py atlas PROFILE --out DIR [--code ELYSIUM_ATLAS] [--fresh]     PROFILE: a name, or a .json file
    uv run bake.py city "Chicago" "Paris,FR" --out DIR      each on its own machine
    uv run bake.py fetch JOB_ID --out DIR                   download a finished job again
    uv run bake.py data                                     collect the image's inputs, before a deploy

It sends the bake/ and variants/ folders of ELYSIUM_ATLAS (default: this repo's
minecraft/elysium-atlas) as they are on disk, so nothing has to be committed or
deployed to try a change. Results stay on R2 for a week.

An atlas bake reuses every piece that has not changed since an earlier bake, by
any thread, and says which pieces it had to bake. --fresh bakes everything.
"""
import argparse, gzip, hashlib, io, shutil, subprocess, sys, tarfile, time, urllib.error, urllib.request, zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.parse import quote

import job
from job import FILES_BUCKET as BUCKET

HERE = Path(__file__).resolve().parent
FILES = Path("/mnt/project-files")
ECOREGIONS = "https://storage.googleapis.com/teow2016/Ecoregions2017.zip"
# What each kind of bake asks for. maxMinutes is a stop, not a guess: Cloudflare's
# machines differ, and the same atlas took 3 times as long on the slowest one seen.
SIZE = {"atlas": {"vcpu": 8, "memoryMib": 24576, "diskMb": 30000, "maxMinutes": 120},
        "city": {"vcpu": 4, "memoryMib": 16384, "diskMb": 20000, "maxMinutes": 40}}


def r2(acct: str, key: str, data: bytes | None = None) -> bytes:
    url = f"{job.API}/accounts/{acct}/r2/buckets/{BUCKET}/objects/{quote(key, safe='')}"
    req = urllib.request.Request(url, data=data, method="GET" if data is None else "PUT",
                                 headers={"Authorization": f"Bearer {job.TOKEN}", "Content-Type": "application/octet-stream"})
    for wait in (5, 20, 60, 120, 0):
        try:
            with urllib.request.urlopen(req, timeout=600) as r:
                return r.read()
        except (urllib.error.URLError, ConnectionError, TimeoutError) as e:
            temporary = not isinstance(e, urllib.error.HTTPError) or e.code == 429 or e.code >= 500
            if not (temporary and wait):
                raise SystemExit(f"R2 failed for {key}: {e}")
            time.sleep(wait)
    raise AssertionError


def pack(code: Path, extra: dict[str, Path] = {}) -> bytes:
    """The bake code as a tar file that is the same bytes for the same files."""
    def clean(i: tarfile.TarInfo) -> tarfile.TarInfo | None:
        i.mtime = i.uid = i.gid = 0
        i.uname = i.gname = ""
        return None if "__pycache__" in i.name else i

    raw = io.BytesIO()
    with tarfile.open(fileobj=raw, mode="w") as t:
        for folder in ("bake", "variants"):
            if not (code / folder).is_dir():
                raise SystemExit(f"{code} has no {folder}/")
            t.add(code / folder, arcname=f"elysium-atlas/{folder}", filter=clean)
        for name, path in extra.items():
            t.add(path, arcname=f"elysium-atlas/{name}", filter=clean)
    return gzip.compress(raw.getvalue(), mtime=0)


def fetch(acct: str, job_id: str, info: dict, out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    tar = out / f".{job_id}.tar"
    whole = hashlib.sha256()
    with tar.open("wb") as f:
        for n in range(info["parts"]):
            data = r2(acct, f"out/{job_id}/{n:03d}")
            whole.update(data)
            f.write(data)
    if whole.hexdigest() != info["sha256"]:
        raise SystemExit(f"{job_id}: the download does not match what the container sent")
    with tarfile.open(tar) as t:
        t.extractall(out, filter="data")
    tar.unlink()


def bake(acct: str, kind: str, code: str, what: str, out: Path, *flags: str) -> bool:
    job_id = job.start(acct, {"image": "bake", "cmd": ["python3", "/job/bake_job.py", kind, code, what, *flags], **SIZE[kind]})
    print(f"{what}: started {job_id}", flush=True)
    end = job.wait(acct, job_id)
    info = end.get("result")
    if end.get("exitCode") != 0 or not info:
        print(f"{what}: failed. {end.get('reason') or end.get('error') or ''}\n{end.get('log', '')[-3000:]}", flush=True)
        return False
    fetch(acct, job_id, info, out)
    print(f"{what}: {info['seconds']} s on {info['cores']} cores, {info['bytes'] / 1e6:.0f} MB, steps {info['steps']}, "
          f"largest process {info['largest_process_gib']} GiB -> {out}", flush=True)
    if "baked" in info:
        print(f"{what}: {len(info['reused'])} pieces reused; baked: {' '.join(info['baked']) or 'nothing'}", flush=True)
    return True


def data() -> None:
    """The inputs that rarely change go into the image, so a bake does not wait for them."""
    exp, to = FILES / "worldgen-experiments", HERE / "container/build/bake-data"
    shutil.rmtree(to, ignore_errors=True)
    for src, dst in ((exp / "globe/biome_v2_global.json", "exp/globe"), (exp / "globe/biome_v2_global_10m.npz", "exp/globe"),
                     (exp / "globe/resolve_biome_10m.npy", "exp/globe"), (exp / "atlas/hydro_v2_5km_warm.npz", "exp/atlas"),
                     (exp / "data/naturalearth/pp.geojson", "exp/data/naturalearth"),
                     *((p, "ne") for p in sorted((FILES / "atlas-mod/bake/ne").glob("*.geojson")))):
        (to / dst).mkdir(parents=True, exist_ok=True)
        shutil.copy(src, to / dst)
    shutil.copytree(FILES / "ruins/code", to / "ruins/code", ignore=shutil.ignore_patterns("__pycache__"))
    with urllib.request.urlopen(ECOREGIONS, timeout=600) as r:
        zipfile.ZipFile(io.BytesIO(r.read())).extractall(to / "exp/eco")
    wheels = HERE / "container/build/wheels"
    shutil.rmtree(wheels, ignore_errors=True)
    subprocess.run([sys.executable, "-m", "pip", "download", "-q", "--only-binary=:all:", "--python-version", "3.13",
                    "--platform", "manylinux_2_28_x86_64", "--platform", "manylinux2014_x86_64", "--platform", "manylinux_2_27_x86_64",
                    "-d", str(wheels), "-r", str(HERE / "container/requirements-bake.txt")], check=True)
    print(f"{to}: {sum(p.stat().st_size for p in to.rglob('*') if p.is_file()) / 1e6:.0f} MB")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="do", required=True)
    for kind, many in (("atlas", None), ("city", "+")):
        p = sub.add_parser(kind)
        p.add_argument("what", nargs=many)
        p.add_argument("--out", type=Path, required=True)
        p.add_argument("--code", type=Path, default=HERE.parent / "minecraft/elysium-atlas")
        if kind == "atlas":
            p.add_argument("--fresh", action="store_true")
    p = sub.add_parser("fetch")
    p.add_argument("job")
    p.add_argument("--out", type=Path, required=True)
    sub.add_parser("data")
    a = ap.parse_args()

    if a.do == "data":
        data()
        return 0
    acct = job.account()
    if a.do == "fetch":
        info = job.wait(acct, a.job).get("result") or sys.exit(f"{a.job} has no result")
        fetch(acct, a.job, info, a.out)
        return 0
    if a.do == "atlas" and "--jobs" not in (a.code / "bake/bake_atlas.py").read_text():
        raise SystemExit("This bake_atlas.py has no --jobs option; merge the branch that adds it first")
    extra = {}
    if a.do == "atlas" and a.what.endswith(".json") and Path(a.what).is_file():    # a profile that is not in the code
        extra = {"bake/profiles/job.json": Path(a.what)}
        a.what = "profiles/job.json"
    blob = pack(a.code, extra)
    code = f"{hashlib.sha256(blob).hexdigest()[:16]}.tar.gz"
    r2(acct, f"in/{code}", blob)
    if a.do == "atlas":
        return 0 if bake(acct, "atlas", code, a.what, a.out, *(["fresh"] if a.fresh else [])) else 1
    with ThreadPoolExecutor(len(a.what)) as ex:
        ok = list(ex.map(lambda c: bake(acct, "city", code, c, a.out / c.split(",")[0].lower().replace(" ", "_")), a.what))
    return 0 if all(ok) else 1


if __name__ == "__main__":
    sys.exit(main())
