#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# ///
"""Deploy and use the terrain tile service. See README.md.

    python3 earth.py deploy [--placeholder]    build the tile program's image and deploy
    python3 earth.py status                    counts, containers, what is stored
    python3 earth.py test                      try every route (makes 51 ocean tiles, then deletes them)
    python3 earth.py get 0/-1673_-902.elt [--out FILE]
    python3 earth.py get data/PATH --out FILE
    python3 earth.py put-dir DIR data/PREFIX   upload a folder (or: put-dir DIR tiles/v1)
    python3 earth.py purge tiles/v1/PREFIX     delete everything that starts with it
    python3 earth.py stop                      stop the containers (a cold cache; they restart by themselves)

Cloudflare's API key works as in ../job.py. The service's own tokens and address
are in a private folder, never in this repo: EARTH_PRIVATE.

Some machines (cloud threads) cannot reach the public address. Everything here
still works there: it goes through Cloudflare's API, only slower.
"""
import argparse, functools, hashlib, json, os, secrets, struct, subprocess, sys, tempfile, threading, time
import urllib.error, urllib.parse, urllib.request, uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from job import API, ENDED, TOKEN, account, api  # noqa: E402

NAME = "elysium-earth"      # Worker and bucket
WORKFLOW = "elysium-earth-admin"
PRIVATE = Path(os.environ.get("EARTH_PRIVATE", "/mnt/project-files/earth-1to1/private"))
CRATE = HERE.parent.parent / "minecraft" / "elysium-tiles"
CA = Path("/root/.ccr/ca-bundle.crt")      # present in cloud threads
WORKER_LIMIT = 95_000_000      # a Worker takes at most 100 MB per request
API_GAP = 0.4      # seconds between uploads by API: all threads share 1200 calls per 5 minutes

acct = functools.cache(account)


def private(name: str) -> str:
    try:
        return (PRIVATE / name).read_text().strip()
    except FileNotFoundError:
        raise SystemExit(f"{PRIVATE / name} is missing: set EARTH_PRIVATE, or deploy first")


def send(url: str, token: str, data: bytes | None = None, method: str = "GET") -> bytes:
    """One request, waiting out limits and passing trouble."""
    req = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": f"Bearer {token}", "Content-Type": "application/octet-stream", "User-Agent": "elysium-earth"})
    for wait in (5, 20, 60, 120, 0):
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            # A long Retry-After is the daily limit: waiting does not help.
            if (e.code != 429 and e.code < 500) or not wait or int(e.headers.get("Retry-After") or 0) > 300:
                raise
        except urllib.error.URLError:
            if not wait:
                raise
        time.sleep(wait)
    raise AssertionError


def explain(e: urllib.error.HTTPError) -> SystemExit:
    return SystemExit(f"{e.code}: {e.read().decode(errors='replace')[:500]}")


@functools.cache
def reachable() -> bool:
    """Can this machine reach the public address?"""
    try:
        urllib.request.urlopen(private("url.txt"), timeout=10)
    except urllib.error.HTTPError as e:
        return e.code == 401
    except OSError:
        return False
    return False


def objects() -> str:
    return f"/accounts/{acct()}/r2/buckets/{NAME}/objects"


def object_url(key: str) -> str:
    return f"{API}{objects()}/{urllib.parse.quote(key, safe='')}"


def listing(prefix: str) -> dict[str, dict]:
    found, cursor = {}, ""
    while True:
        query = urllib.parse.urlencode({"prefix": prefix, "per_page": 1000, **({"cursor": cursor} if cursor else {})})
        page = json.loads(send(f"{API}{objects()}?{query}", TOKEN))
        found |= {o["key"]: o for o in page["result"]}
        info = page.get("result_info") or {}
        cursor = info.get("cursor")
        if not cursor or not info.get("is_truncated"):
            return found


def admin(op: str, **more):
    """Run an operation inside the Worker, started through Cloudflare's API."""
    job = f"{op}-{uuid.uuid4().hex[:12]}"
    at = f"/accounts/{acct()}/workflows/{WORKFLOW}/instances"
    api(at, {"instance_id": job, "params": {"op": op, "origin": private("url.txt"), **more}})
    while (r := api(f"{at}/{job}"))["status"] not in ENDED:
        time.sleep(3)
    if r["status"] != "complete":
        raise SystemExit(f"{op} failed: {json.dumps(r.get('error'))}")
    out = r["output"]
    while isinstance(out, str):
        out = json.loads(out)
    return out


def worker(path: str, method: str = "GET", data: bytes | None = None, write: bool = False) -> bytes:
    return send(private("url.txt") + path, private("write-token.txt" if write else "token.txt"), data, method)


# ---- commands ----

def tokens() -> dict[str, str]:
    """The service's two tokens, made on the first deploy."""
    if not PRIVATE.parent.is_dir():
        raise SystemExit(f"{PRIVATE.parent} does not exist: set EARTH_PRIVATE")
    PRIVATE.mkdir(exist_ok=True)
    files = {"EARTH_TOKEN": PRIVATE / "token.txt", "EARTH_WRITE_TOKEN": PRIVATE / "write-token.txt"}
    if not all(f.exists() for f in files.values()):
        if NAME in {s["id"] for s in api(f"/accounts/{acct()}/workers/scripts")}:
            raise SystemExit(f"The service exists but its tokens are not in {PRIVATE}. New ones would lock out its users; "
                             "restore them, or write new ones there yourself.")
        for f in files.values():
            f.write_text(secrets.token_urlsafe(32) + "\n")
            f.chmod(0o600)
    return {k: f.read_text().strip() for k, f in files.items()}


def build(maker: str) -> None:
    if subprocess.run(["docker", "info"], capture_output=True).returncode:
        raise SystemExit("Docker is not running. In a cloud thread: (dockerd > /tmp/dockerd.log 2>&1 &)")
    cmd = ["docker", "build", "-t", "elysium-earth-server", "--build-context", f"crate={CRATE}", "--build-arg", f"MAKER={maker}"]
    if CA.exists() and (proxy := os.environ.get("HTTPS_PROXY")):
        cmd += ["--network=host", "--secret", f"id=ca,src={CA}", "--build-arg", f"https_proxy={proxy}"]
    subprocess.run([*cmd, str(HERE / "container")], check=True, env={**os.environ, "DOCKER_BUILDKIT": "1"})


def deploy(maker: str) -> None:
    keys, tag = tokens(), uuid.uuid4().hex[:8]
    buckets = f"/accounts/{acct()}/r2/buckets"
    if NAME not in {b["name"] for b in api(f"{buckets}?name_contains={NAME}")["buckets"]}:
        api(buckets, {"name": NAME, "locationHint": "wnam"})
    build(maker)
    if not (HERE / "node_modules").exists():
        subprocess.run(["npm", "ci"], cwd=HERE, check=True)
    env = {**os.environ, "CLOUDFLARE_API_TOKEN": TOKEN, "CLOUDFLARE_ACCOUNT_ID": acct(), "WRANGLER_SEND_METRICS": "false"}
    with tempfile.NamedTemporaryFile("w", suffix=".json") as f:      # readable by this user only
        json.dump(keys, f)
        f.flush()
        subprocess.run(["npx", "wrangler", "deploy", "--var", f"MAKER:{maker}", "--var", f"BUILD:{tag}", "--secrets-file", f.name], cwd=HERE, env=env, check=True)
    sub = api(f"/accounts/{acct()}/workers/subdomain")["subdomain"]
    (PRIVATE / "url.txt").write_text(f"https://{NAME}.{sub}.workers.dev\n")
    print("replacing running containers", flush=True)
    for _ in range(20):
        # Null at first, while Cloudflare still runs the version before.
        fresh = admin("renew", build=tag)
        if fresh and all(fresh):
            break
        time.sleep(5)
    else:
        raise SystemExit("Deployed, but some containers still run the build before. Look at: earth.py status")
    print(f"build {tag} is live")
    if maker == "rust":
        print("fake tiles deleted:", admin("purge", prefix="tiles/placeholder/")["deleted"])


def status() -> None:
    print(json.dumps(json.loads(worker("/stats")) if reachable() else admin("stats"), indent=2))
    usage = api(f"/accounts/{acct()}/r2/buckets/{NAME}/usage")
    print(f"stored (Cloudflare counts this late): {usage['objectCount']} files, {int(usage['payloadSize']) / 1e9:.3f} GB")


def get(path: str, out: Path | None) -> None:
    is_tile = not path.startswith("data/")
    try:
        if reachable():
            data = worker(f"/v1/{path}" if is_tile else "/" + urllib.parse.quote(path))
        else:
            key = path
            if is_tile:
                made = admin("tile", path=path)
                if made["status"] != 200:
                    raise SystemExit(f"{made['status']}: {made['message']}")
                key = made["key"]
            data = send(object_url(key), TOKEN)
    except urllib.error.HTTPError as e:
        raise explain(e)
    out = out or Path(path.replace("/", "_"))
    out.write_bytes(data)
    print(f"{out}: {len(data)} bytes")


def is_tile_file(name: str, data: bytes) -> bool:
    try:
        level, rest = name.split("/")
        name, ending = rest.split(".")
        tx, tz = name.split("_")
        return data[:4] == {"elt": b"ELT1", "elc": b"ELC1"}.get(ending) and (data[4], *struct.unpack("<ii", data[8:16])) == (int(level), int(tx), int(tz))
    except (ValueError, IndexError, struct.error):
        return False


def put_dir(folder: Path, dest: str, parallel: int) -> int:
    dest = dest.strip("/")
    if dest != "tiles/v1" and dest.split("/")[0] != "data":
        raise SystemExit("the destination is data/... or tiles/v1")
    files = sorted(p for p in folder.rglob("*") if p.is_file())
    there = listing(dest + "/")
    direct = reachable()
    if not direct:
        print(f"The public address is not reachable from here; using Cloudflare's API, about {1 / API_GAP:.1f} files a second", file=sys.stderr)
    turn, clock = threading.Lock(), [0.0]

    def pace() -> None:
        with turn:
            time.sleep(max(0.0, clock[0] + API_GAP - time.monotonic()))
            clock[0] = time.monotonic()

    def one(p: Path) -> str:
        name = p.relative_to(folder).as_posix()
        key, data = f"{dest}/{name}", p.read_bytes()
        if key in there and there[key].get("etag", "").strip('"') == hashlib.md5(data).hexdigest():
            return "same"
        if dest == "tiles/v1" and not is_tile_file(name, data):
            print(f"{name}: not a tile, or its header names another tile", file=sys.stderr)
            return "failed"
        try:
            if direct and len(data) < WORKER_LIMIT:
                worker("/" + urllib.parse.quote(key.replace("tiles/v1/", "v1/", 1) if dest == "tiles/v1" else key), "PUT", data, write=True)
            else:
                pace()
                send(object_url(key), TOKEN, data, "PUT")
        except OSError as e:
            print(f"{name}: {e}", file=sys.stderr)
            return "failed"
        return "uploaded"

    with ThreadPoolExecutor(parallel if direct else 4) as pool:
        done = list(pool.map(one, files))
    print({k: done.count(k) for k in ("uploaded", "same", "failed")})
    return 1 if "failed" in done else 0


def purge(prefix: str) -> None:
    if reachable():
        try:
            print(worker(f"/purge?prefix={urllib.parse.quote(prefix, safe='')}", "POST", b"", write=True).decode())
        except urllib.error.HTTPError as e:
            raise explain(e)
    else:
        print(json.dumps(admin("purge", prefix=prefix)))


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="do", required=True)
    sub.add_parser("deploy").add_argument("--placeholder", action="store_true", help="fake tiles, kept apart from real ones")
    for name in ("status", "test", "stop"):
        sub.add_parser(name)
    g = sub.add_parser("get")
    g.add_argument("path")
    g.add_argument("--out", type=Path)
    p = sub.add_parser("put-dir")
    p.add_argument("dir", type=Path)
    p.add_argument("dest")
    p.add_argument("--parallel", type=int, default=16)
    sub.add_parser("purge").add_argument("prefix")
    a = ap.parse_args()

    if a.do == "deploy":
        deploy("placeholder" if a.placeholder else "rust")
    elif a.do == "status":
        status()
    elif a.do == "get":
        get(a.path, a.out)
    elif a.do == "put-dir":
        return put_dir(a.dir, a.dest, a.parallel)
    elif a.do == "purge":
        purge(a.prefix)
    else:
        out = admin(a.do)
        for r in out.pop("results", []):
            print("ok  " if r.pop("ok") else "FAIL", r.pop("name"), "|", json.dumps(r))
        print(json.dumps(out))
        return 1 if out.get("failed") else 0
    return 0


if __name__ == "__main__":
    sys.exit(main())
