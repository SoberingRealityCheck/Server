#!/usr/bin/env python3
"""Store a changed copy of a save, for a server that is asleep.

    put_save.py BASE DIR          what would be sent
    put_save.py BASE DIR --send   send it, and print the new save's name for "game.py adopt NAME BASE"

BASE is the save the copy was made from (manifests/... in "game.py saves"). DIR holds the whole copy as the server has it: DIR/world.
Only files that differ are sent. Nothing changes for the server until the new save is adopted, and BASE stays as it was.
Prints the files that are new, changed or gone: look at them before sending.
"""
import argparse, hashlib, json, pathlib, re, sys, threading, time, urllib.error, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor

from job import HERE, TOKEN, account

# As in container/supervisor.py: what a save leaves out, and how a file is cut.
SKIPPED = re.compile(r"(^|/)session\.lock$|^world/datapacks/")
CHUNK = 64 * 2**20
PACE = 0.45  # Cloudflare allows 1200 calls per 5 minutes for the whole account

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("base")
ap.add_argument("dir", type=pathlib.Path)
ap.add_argument("--send", action="store_true")
a = ap.parse_args()

world = re.search(r'"WORLD_NAME": "([^"]+)"', (HERE / "game" / "wrangler.jsonc").read_text())[1]
bucket = f"https://api.cloudflare.com/client/v4/accounts/{account()}/r2/buckets/elysium-game-saves/objects/"
lock, following = threading.Lock(), [0.0]


def store(key, body=None):
    for wait in (5, 20, 60, 120, 300, 0):
        with lock:
            turn = max(time.time(), following[0])
            following[0] = turn + PACE
        time.sleep(max(0, turn - time.time()))
        request = urllib.request.Request(bucket + urllib.parse.quote(f"{world}/{key}", safe=""), data=body, method="GET" if body is None else "PUT",
                                         headers={"Authorization": f"Bearer {TOKEN}", "Content-Type": "application/octet-stream"})
        try:
            with urllib.request.urlopen(request, timeout=300) as r:
                return r.read()
        except (urllib.error.URLError, OSError) as e:
            if not wait or isinstance(e, urllib.error.HTTPError) and e.code < 500 and e.code != 429:
                raise
        time.sleep(wait)


def cut(path):
    with path.open("rb") as f:
        while data := f.read(CHUNK):
            yield hashlib.sha256(data).hexdigest(), data


old = json.loads(store(a.base))["files"]
if not (a.dir / "world" / "level.dat").exists():
    sys.exit("DIR/world/level.dat is missing: DIR must hold the world folder")
paths = {p.relative_to(a.dir).as_posix(): p for p in (a.dir / "world").rglob("*") if p.is_file()}
paths = {n: p for n, p in paths.items() if not SKIPPED.search(n)}
files = {n: {"size": p.stat().st_size, "chunks": [d for d, _ in cut(p)]} for n, p in sorted(paths.items())}
# The server saves files outside the world too (none so far): the copy need not have them.
files.update({n: f for n, f in old.items() if not n.startswith("world/")})
new, gone = sorted(files.keys() - old.keys()), sorted(old.keys() - files.keys())
changed = [n for n in files if n in old and files[n]["chunks"] != old[n]["chunks"]]
for title, names in (("new", new), ("gone", gone), ("changed", changed)):
    print(f"{len(names)} {title}")
    print("".join(f"    {n}\n" for n in names[:20]) + (f"    and {len(names) - 20} more\n" if len(names) > 20 else ""), end="")
known = {c for f in old.values() for c in f["chunks"]}
send = {d: n for n in new + changed for d in files[n]["chunks"] if d not in known}
print(f"{len(send)} pieces to send, {sum(files[n]['size'] for n in new + changed) / 1e6:.1f} MB")
if not a.send:
    sys.exit()


def put(item):
    digest, name = item
    data = next(data for d, data in cut(paths[name]) if d == digest)
    store("blobs/" + digest, data)
    if hashlib.sha256(store("blobs/" + digest)).hexdigest() != digest:
        raise SystemExit(f"{name} did not arrive whole")


with ThreadPoolExecutor(4) as pool:
    list(pool.map(put, send.items()))
key = f"manifests/{time.strftime('%Y-%m-%dT%H-%M-%S', time.gmtime())}-000Z-made.json"
body = json.dumps({"files": files}).encode()
store(key, body)
if store(key) != body:
    sys.exit("the list did not arrive whole")
print(key)
