#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# ///
"""Take screenshots of the pack on Cloudflare. See README.md.

    python3 render.py run JOB.json [--out DIR]   submit, wait, download
    python3 render.py get JOB_ID [--out DIR]     fetch an earlier job's results
    python3 render.py pack NAME FILE.mrpack      publish a base pack
    python3 render.py packs                      list them
    python3 render.py deploy                     only after changing this folder

In a cloud thread the key is never visible: the environment's network adds it
to requests for api.cloudflare.com. Elsewhere set CLOUDFLARE_API_TOKEN.
"""
import argparse
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

API = "https://api.cloudflare.com/client/v4"
# Who goes first when jobs wait for a machine; unlisted labels go last (8).
PRIORITY = {"server-check": 1, "landforms": 2, "speed": 3, "priority": 4, "gaps": 4, "variation": 5, "ships": 6, "gunbot": 7}
HERE = Path(__file__).resolve().parent
TOKEN = os.environ.get("CLOUDFLARE_API_TOKEN") or "cfut_placeholder"
BUCKET, WORKFLOW = "elysium-render", "elysium-render-job"
CA = Path("/root/.ccr/ca-bundle.crt")  # present in cloud threads


def request(path: str, data: bytes | None = None, method: str | None = None, kind: str = "application/json") -> bytes:
    req = urllib.request.Request(API + path, data=data, method=method,
                                 headers={"Authorization": f"Bearer {TOKEN}", "Content-Type": kind})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=600) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if (e.code < 500 and e.code != 429) or attempt == 3:
                raise
            if e.code == 429:  # all threads share one limit on API calls
                time.sleep(20)
        except urllib.error.URLError:
            if attempt == 3:
                raise
        time.sleep(2 ** attempt)
    raise AssertionError


def api(path: str, body: dict | None = None, method: str | None = None):
    try:
        return json.loads(request(path, json.dumps(body).encode() if body is not None else None, method))["result"]
    except urllib.error.HTTPError as e:
        raise SystemExit(f"Cloudflare answered {e.code} for {path.split('?')[0]}: {e.read().decode(errors='replace')[:500]}")


_account = None


def account() -> str:
    global _account
    if not _account:
        _account = os.environ.get("CLOUDFLARE_ACCOUNT_ID") or api("/accounts")[0]["id"]
    return _account


def obj(key: str) -> str:
    return f"/accounts/{account()}/r2/buckets/{BUCKET}/objects/{urllib.parse.quote(key, safe='')}"


def upload(key: str, data: bytes) -> None:
    if len(data) > 300_000_000:
        raise SystemExit(f"{key} is {len(data) / 1e6:.0f} MB; the API takes at most 300 MB")
    request(obj(key), data, "PUT", "application/octet-stream")


def download(key: str) -> bytes | None:
    try:
        return request(obj(key))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise


def overlay(files: dict, base: Path) -> bytes:
    """Zip {path in the game folder: local file or folder}. Relative sources are from the job file."""
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED, compresslevel=1) as z:
        for dest, src in files.items():
            src = (base / src).resolve()
            if src.is_dir():
                for p in sorted(src.rglob("*")):
                    if p.is_file():
                        z.write(p, f"{dest.rstrip('/')}/{p.relative_to(src).as_posix()}")
            elif src.is_file():
                z.write(src, dest)
            else:
                raise SystemExit(f"files: {src} does not exist")
    return buf.getvalue()


EARTH_TILES = Path("/mnt/project-files/earth-1to1/tiles")
# How far from the camera the engine reads each tile level, in blocks (chunks3 Far.java, detail 11).
EARTH_REACH = {0: 768, 1: 3072, 2: 12288, 3: 49152, 4: 98304}


EARTH_BUCKET = EARTH_WORKER = "elysium-earth"  # the tile service, ../earth


def fetch_tile(name: str) -> Path:
    """A tile the folder lacks, from the tile service, which makes it on the first request.

    This goes through Cloudflare's API, because cloud threads cannot reach the service's own address.
    """
    path = Path.home() / ".cache/elysium-render/tiles" / name
    if path.exists():
        return path
    bucket = f"/accounts/{account()}/r2/buckets/{EARTH_BUCKET}/objects/"

    def stored(key: str) -> bytes | None:
        try:
            return request(bucket + urllib.parse.quote(key, safe=""))
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
            raise

    data = stored(f"tiles/v1/{name}")
    if data is None:
        at = f"/accounts/{account()}/workflows/{EARTH_WORKER}-admin/instances"
        origin = (EARTH_TILES.parent / "private/url.txt").read_text().strip()
        for attempt in range(4):
            job = f"tile-{uuid.uuid4().hex[:12]}"
            api(at, {"instance_id": job, "params": {"op": "tile", "origin": origin, "path": name}})
            while (run := api(f"{at}/{job}"))["status"] not in {"complete", "errored", "terminated"}:
                time.sleep(4)
            made = run.get("output") or {}
            while isinstance(made, str):
                made = json.loads(made)
            if made.get("status") == 200:
                data = stored(made["key"])
                break
            if made.get("status") not in (None, 429, 502, 503):
                break
            time.sleep(10 * 2 ** attempt)
        if data is None:  # never leave it out: the generator would draw open sea there
            raise SystemExit(f"the tile service did not give {name}: {made.get('status')} {made.get('message', '')}")
    path.parent.mkdir(parents=True, exist_ok=True)
    part = path.with_suffix(f".{uuid.uuid4().hex[:6]}")
    part.write_bytes(data)
    part.replace(path)
    return path


def earth_tiles(job: dict, base: Path) -> dict[str, str]:
    """The elevation and land cover tiles a 1:1 job's cameras can see, as overlay files."""
    earth = {} if job["earth"] is True else job["earth"]
    root = (base / earth.get("tiles", EARTH_TILES)).resolve()
    names = set()
    for shot in job["shots"]:
        for level, reach in EARTH_REACH.items():
            size = 512 * 4 ** level
            reach += 40 * 4 ** level  # slopes and river banks look a little past the edge
            for tx in range(int((shot["x"] - reach) // size), int((shot["x"] + reach) // size) + 1):
                for tz in range(int((shot["z"] - reach) // size), int((shot["z"] + reach) // size) + 1):
                    # Land cover starts at level 2.
                    names |= {f"{level}/{tx}_{tz}.{kind}" for kind in (("elt", "elc") if level >= 2 else ("elt",))}
    files = {f"tiles/{n}": str(root / n) for n in names if (root / n).exists()}
    if missing := sorted(n for n in names if f"tiles/{n}" not in files):
        print(f"fetching {len(missing)} of {len(names)} map tiles from the tile service", file=sys.stderr, flush=True)
        with ThreadPoolExecutor(6) as pool:
            files |= {f"tiles/{n}": str(p) for n, p in zip(missing, pool.map(fetch_tile, missing))}
    return files


def prepare(job_file: Path) -> tuple[str, dict, bytes | None, dict]:
    """A job file as the service takes it: id, job, zipped files, and the queue's settings."""
    job = json.loads(job_file.read_text())
    known = {"pack", "files", "remove", "seed", "level_type", "shader", "shader_options", "dh", "dh_wait_s", "far", "earth", "shot_timeout_s",
             "commands", "time", "survey", "shots", "size", "load_radius", "settle_frames", "max_minutes", "vcpu", "fresh_world", "label"}
    if extra := set(job) - known:
        raise SystemExit(f"unknown job fields: {sorted(extra)}")
    if not job.get("shots") and not job.get("survey"):
        raise SystemExit("the job needs 'shots' or 'survey'")
    job_id = f"job-{time.strftime('%m%d-%H%M%S', time.gmtime())}-{uuid.uuid4().hex[:4]}"
    job.setdefault("max_minutes", 60 if job.get("far") else 22 if job.get("shader") or job.get("dh") else 18)
    if job.get("far"):
        # Far land sharpens over about three minutes of loading, shared by all the shots.
        job.setdefault("dh_wait_s", max(90, 240 // max(1, len(job.get("shots") or []))))
    if job.get("earth"):
        if job.get("survey") or job.get("far") or job.get("dh"):
            raise SystemExit("1:1 jobs take 'shots', and draw their own far land: leave out survey, far and dh")
        job.setdefault("pack", "earth")
        if isinstance(shader := job.get("shader"), str) and f"shaderpacks/{shader}.txt" not in job.get("files", {}):
            # Without these, Illuminate takes the world for the old 15 m one and draws its clouds at ground height.
            job["shader_options"] = {"ILL_WORLD_METRES_PER_BLOCK": "1", "ILL_EARTH_FRAME": "0"} | job.get("shader_options", {})
        job["files"] = job.get("files", {}) | earth_tiles(job, job_file.parent)
    data = None
    if files := job.pop("files", None):
        job["overlay"] = f"in/{job_id}/overlay.zip"
        data = overlay(files, job_file.parent)
    params = {"maxMinutes": job["max_minutes"], "priority": PRIORITY.get(job.get("label"), 8)}
    if "vcpu" in job:
        params["vcpu"] = job.pop("vcpu")
    return job_id, job, data, params


def submit(job_file: Path) -> str:
    job_id, job, data, params = prepare(job_file)
    if data is not None:
        upload(job["overlay"], data)
    upload(f"in/{job_id}/job.json", json.dumps(job).encode())
    api(f"/accounts/{account()}/workflows/{WORKFLOW}/instances", {"instance_id": job_id, "params": params})
    return job_id


def run_here(job_file: Path, out: Path | None) -> int:
    """The same job on this machine: no queue, no core-minutes. Needs what the image has, see README.md."""
    job_id, job, data, _ = prepare(job_file)
    out = (out or Path("renders") / job_id).resolve()
    mc = Path("/opt/mc")
    if not (mc / "minecraft-client.jar").exists():
        raise SystemExit("run `bash /mnt/project-files/render-loop/mc-cache/setup.sh` first")
    if not job.get("earth") and not (mc / "camera.jar").exists():
        raise SystemExit("--local takes 1:1 jobs; others also need /opt/mc/camera.jar")
    store = Path.home() / ".cache/elysium-render"
    pack = store / "packs" / f"{job.get('pack', 'standard')}.mrpack"
    # Always the current one: a pack can be replaced under the same name.
    content = download(f"packs/{pack.name}")
    if content is None:
        raise SystemExit(f"no pack named {pack.stem!r}")
    pack.parent.mkdir(parents=True, exist_ok=True)
    pack.write_bytes(content)
    given = store / "in" / job_id
    given.mkdir(parents=True)
    (given / "job.json").write_text(json.dumps(job))
    if data is not None:
        (given / "overlay.zip").write_bytes(data)
    env = {k: v for k, v in os.environ.items() if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS")}
    with tempfile.TemporaryDirectory() as work:
        code = subprocess.run([sys.executable, str(HERE / "image/runner.py")],
                              env=env | {"STORE_DIR": str(store), "JOB_ID": job_id, "WORK_DIR": work}).returncode
    out.mkdir(parents=True, exist_ok=True)
    shutil.copytree(store / "out" / job_id, out, dirs_exist_ok=True)
    shutil.rmtree(store / "out" / job_id)
    shutil.rmtree(given)
    print(f"results in {out}/ (contact.jpg first; server.log and client.log if it failed)")
    return code


def fetch_results(job_id: str, out: Path) -> dict | None:
    data = download(f"out/{job_id}/result.json")
    if data is None:
        return None
    result = json.loads(data)
    out.mkdir(parents=True, exist_ok=True)
    (out / "result.json").write_bytes(data)
    for name in result["files"]:
        if not re.fullmatch(r"(screenshots/)?[^/\\]+", name) or name.startswith("."):
            raise SystemExit(f"unexpected result name {name!r}")
        content = download(f"out/{job_id}/{name}")
        if content is not None:
            (out / name).parent.mkdir(parents=True, exist_ok=True)
            (out / name).write_bytes(content)
    return result


def get(job_id: str, out: Path | None, wait: bool) -> int:
    out = out or Path("renders") / job_id
    last = None
    while True:
        r = api(f"/accounts/{account()}/workflows/{WORKFLOW}/instances/{job_id}")
        if r["status"] in {"complete", "errored", "terminated"} or not wait:
            break
        if r["status"] != last:
            print(f"{time.strftime('%H:%M:%S')} {r['status']}", file=sys.stderr, flush=True)
            last = r["status"]
        time.sleep(15)
    run = r.get("output")
    run = json.loads(run) if isinstance(run, str) else run
    if run and run.get("state") == "refused":
        # Cloudflare calls this "complete", because the workflow itself ended normally.
        print(f"REFUSED: {job_id} never ran and has no pictures. Reason: {run.get('reason', 'none given')}")
        if "core-minutes" in str(run.get("reason")):
            print("The daily limit resets at 00:00 UTC. Refused jobs are not kept: submit it again then.")
        return 2
    result = fetch_results(job_id, out)
    print(json.dumps({"job": job_id, "workflow": r["status"], "run": run, "error": r.get("error")}, indent=1))
    if result is None:
        print("no results yet" if r["status"] not in {"complete", "errored", "terminated"} else "the job produced no results")
        return 1
    print(json.dumps({k: result[k] for k in ("ok", "error", "missing", "seconds", "world_reused", "far_land", "timings_s") if k in result}, indent=1))
    print(f"results in {out}/ (contact.jpg first; server.log and client.log if it failed)")
    return 0 if result["ok"] else 1


def prefetch(pack: Path) -> None:
    """Bake the pack's mods and loader into the image, so jobs need not download them."""
    sys.path.insert(0, str(HERE / "image"))
    import runner

    shutil.rmtree(runner.CACHE, ignore_errors=True)
    deps = json.loads(zipfile.ZipFile(pack).read("modrinth.index.json"))["dependencies"]
    runner.loader_libs(deps["fabric-loader"], deps["minecraft"])
    with tempfile.TemporaryDirectory() as tmp:
        for side, skip in (("server", runner.SERVER_SKIP), ("client", runner.NO_PICTURE)):
            runner.install(pack, Path(tmp) / side, side, skip)


def build_base() -> None:
    """Assemble the image's build context from /opt/mc and build the base image."""
    mc, jdk = Path("/opt/mc"), Path("/opt/jdk25")
    if not (mc / "minecraft-client.jar").exists():
        raise SystemExit("run `bash /mnt/project-files/render-loop/mc-cache/setup.sh` first")
    ctx = HERE / "image" / "build"
    shutil.rmtree(ctx, ignore_errors=True)
    shutil.copytree(jdk, ctx / "jdk25", symlinks=True, ignore=shutil.ignore_patterns("pkg-*", "info-*", "*.conda", "metadata.json"))
    keep = ["assets", "bundle", "cache", "clientlibs", "libs", "fapi", "loader", "minecraft-client.jar", "compile.cp", "compile-client.cp"]
    (ctx / "mc").mkdir()
    for name in keep:
        src = mc / name
        if src.is_dir():
            shutil.copytree(src, ctx / "mc" / name)
        elif src.exists():
            shutil.copy2(src, ctx / "mc" / name)
    shutil.copytree(HERE / "image" / "camera", ctx / "camera")
    cmd = ["docker", "build", "-t", "elysium-render-base", "-f", str(HERE / "image" / "Dockerfile.base")]
    env = {**os.environ, "DOCKER_BUILDKIT": "1"}
    if CA.exists() and (proxy := os.environ.get("HTTPS_PROXY")):
        cmd += ["--network=host", "--secret", f"id=ca,src={CA}", "--build-arg", f"https_proxy={proxy}"]
    subprocess.run(cmd + [str(ctx)], check=True, env=env)


def deploy(pack: Path | None) -> None:
    buckets = api(f"/accounts/{account()}/r2/buckets")["buckets"]
    if BUCKET not in [b["name"] for b in buckets]:
        api(f"/accounts/{account()}/r2/buckets", {"name": BUCKET})

    def expire(prefix: str, days: int) -> dict:
        return {"id": prefix.strip("/"), "enabled": True, "conditions": {"prefix": prefix},
                "deleteObjectsTransition": {"condition": {"type": "Age", "maxAge": days * 86400}}}

    api(f"/accounts/{account()}/r2/buckets/{BUCKET}/lifecycle", {"rules": [expire("out/", 14), expire("in/", 7), expire("cache/", 7)]}, "PUT")
    if pack:
        prefetch(pack)
    build_base()
    env = {**os.environ, "CLOUDFLARE_API_TOKEN": TOKEN, "CLOUDFLARE_ACCOUNT_ID": account(), "WRANGLER_SEND_METRICS": "false"}
    if not (HERE.parent / "node_modules").exists():
        subprocess.run(["npm", "ci"], cwd=HERE.parent, check=True)
    subprocess.run(["npx", "wrangler", "deploy", "--config", str(HERE / "wrangler.jsonc")], cwd=HERE.parent, env=env, check=True)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="do", required=True)
    run = sub.add_parser("run")
    run.add_argument("job", type=Path)
    run.add_argument("--out", type=Path)
    run.add_argument("--no-wait", action="store_true")
    run.add_argument("--local", action="store_true", help="run on this machine instead of Cloudflare")
    g = sub.add_parser("get")
    g.add_argument("job")
    g.add_argument("--out", type=Path)
    p = sub.add_parser("pack")
    p.add_argument("name")
    p.add_argument("file", type=Path)
    sub.add_parser("packs")
    sub.add_parser("deploy").add_argument("--prefetch", type=Path, help="bake this pack's mods into the image")
    a = ap.parse_args()

    if a.do == "run" and a.local:
        return run_here(a.job, a.out)
    if a.do == "run":
        job_id = submit(a.job)
        print(f"started {job_id}", file=sys.stderr, flush=True)
        return 0 if a.no_wait else get(job_id, a.out, wait=True)
    if a.do == "get":
        return get(a.job, a.out, wait=False)
    if a.do == "pack":
        if not re.fullmatch(r"[A-Za-z0-9._-]+", a.name):
            raise SystemExit("pack names are letters, digits, . _ -")
        upload(f"packs/{a.name}.mrpack", a.file.read_bytes())
        print(f"published {a.name}")
    elif a.do == "packs":
        for o in api(f"/accounts/{account()}/r2/buckets/{BUCKET}/objects?prefix=packs%2F"):
            print(f"{o['key'][6:-7]:24} {o['size'] / 1e6:7.1f} MB  {o['last_modified'][:16]}")
    elif a.do == "deploy":
        deploy(a.prefetch)
    return 0


if __name__ == "__main__":
    sys.exit(main())
