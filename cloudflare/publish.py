#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# dependencies = ["cryptography"]
# ///
"""Deploy the pack download page and publish client packs on it.

    uv run publish.py pack PACK.mrpack --version V --signature list.sig   make this the pack friends download
    uv run publish.py status                         current pack, downloads and wrong passwords today
    uv run publish.py withdraw                       take the packs off the page
    uv run publish.py deploy                         deploy the page
    uv run publish.py password                       set a new friends' password (it asks for it)
    uv run publish.py owner-password                 set the one that opens /requests
    uv run publish.py drop-old-update-keys           end the update keys of earlier packs now, not after some weeks
    uv run publish.py allow                          put all approved players on the server's allowlist again
    uv run publish.py address NAME                   serve the page at this hostname

"pack" refuses unless the game server is running the world named by --version, so
the page always matches the server. A pack that can update (friend_pack.py --updates) also
puts its files there one by one, for installed packs to update from; only new ones are sent.
It needs the signature Clay made of its list (minecraft/elysium-update/sign.py). --world NAME checks for another world name, and
--any-world skips the check. A new password also ends every link already given out.
Uses the same key as job.py.
"""
import argparse, getpass, gzip, hashlib, json, os, re, secrets, subprocess, sys, time, urllib.parse, urllib.request, uuid, zipfile
from pathlib import Path

sys.path.insert(1, str(Path(__file__).resolve().parents[1] / "minecraft/elysium-update"))
from game import call as game
from job import API, ENDED, HERE, TOKEN, account, api

WORKER = BUCKET = "elysium-pack"
PIECE = 90 * 1024 * 1024      # R2 wants every piece but the last to be the same size


def admin(acct: str, order: dict) -> dict:
    path = f"/accounts/{acct}/workflows/elysium-pack-admin/instances"
    run = f"{order['op']}-{uuid.uuid4().hex[:12]}"
    api(path, {"instance_id": run, "params": order})
    while (r := api(f"{path}/{run}"))["status"] not in ENDED:
        time.sleep(2)
    if r["status"] != "complete":
        raise SystemExit(f"{order['op']} failed: {json.dumps(r.get('error'))}")
    out = r["output"]
    while isinstance(out, str):
        out = json.loads(out)
    return out


def put(acct: str, key: str, data: bytes) -> None:
    url = f"{API}/accounts/{acct}/r2/buckets/{BUCKET}/objects/{urllib.parse.quote(key)}"
    for wait in (5, 20, 60, 0):
        try:
            req = urllib.request.Request(url, data=data, method="PUT", headers={"Authorization": f"Bearer {TOKEN}", "Content-Type": "application/octet-stream"})
            with urllib.request.urlopen(req, timeout=600):
                return
        except OSError as e:
            if not wait:
                raise SystemExit(f"Could not upload {key}: {e}")
            time.sleep(wait)


def stored(acct: str) -> set[str]:
    """What the bucket holds under files/."""
    found, cursor = set(), ""
    while True:
        req = urllib.request.Request(f"{API}/accounts/{acct}/r2/buckets/{BUCKET}/objects?prefix=files/&per_page=1000{cursor}", headers={"Authorization": f"Bearer {TOKEN}"})
        with urllib.request.urlopen(req, timeout=60) as r:
            page = json.load(r)
        found |= {o["key"].removeprefix("files/") for o in page["result"]}
        info = page.get("result_info") or {}
        if not info.get("is_truncated"):
            return found
        cursor = "&cursor=" + urllib.parse.quote(info["cursor"])


def update(acct: str, path: Path, signature: str | None) -> dict | None:
    """Puts the pack's own files up one by one. None for a pack without a list."""
    lists = "overrides/config/elysium-update/"
    with zipfile.ZipFile(path) as z:
        if lists + "list.json" not in z.namelist():
            print("This pack has no list of its files, so installed packs can't update to it", file=sys.stderr)
            return None
        body = z.read(lists + "list.json")
        from signature import fits
        if not signature or not fits(body, signature):
            raise SystemExit("Installed packs would refuse this one: " + ("its signature doesn't fit its list or the mod's keys" if signature else "it needs --signature"))
        made = json.loads(body)
        packed = gzip.compress(body, 9, mtime=0)
        name = hashlib.sha256(packed).hexdigest()
        files = {name: len(packed)}
        there, sent = stored(acct), 0
        if name not in there:
            put(acct, f"files/{name}", packed)
        for f in made["files"]:
            if f.get("url") or f.get("inline") is not None:
                continue
            files[f["sha256"]] = f["size"]
            if f["sha256"] in there:
                continue
            data = z.read("overrides/" + f["path"])
            if hashlib.sha256(data).hexdigest() != f["sha256"]:
                raise SystemExit(f"{f['path']} isn't the file its list names")
            put(acct, f"files/{f['sha256']}", data)
            there.add(f["sha256"])
            sent += len(data)
        key = json.loads(z.read(lists + "page.json"))["key"]
        print(f"{len(files)} files for updates, {sent / 1e6:.0f} MB of them new", file=sys.stderr)
        return {"serial": made["serial"], "list": name, "signature": signature, "key": hashlib.sha256(key.encode()).hexdigest(), "files": files}


def publish(acct: str, path: Path, version: str, world: str | None, signature: str | None = None, hold: Path | None = None) -> dict:
    if not re.fullmatch(r"[A-Za-z0-9._-]{1,40}", version):
        raise SystemExit("A version is letters, digits, dots, dashes and underscores")
    if world:
        live = game(acct, "status", []).get("world")
        if live != world:
            raise SystemExit(f"The server runs {live}, not {world}. Deploy the server first, or see --help.")
    files = update(acct, path, signature)
    upload, whole, size, pieces = uuid.uuid4().hex[:12], hashlib.sha256(), 0, 0
    with path.open("rb") as f:
        while data := f.read(PIECE):
            whole.update(data)
            size += len(data)
            put(acct, f"upload/{upload}/{pieces}", data)
            pieces += 1
            print(f"{size / 1e6:.0f} MB sent", file=sys.stderr, flush=True)
    if hold:
        print("uploaded; waiting for the server", file=sys.stderr, flush=True)
        while not hold.exists():
            time.sleep(1)
    return admin(acct, {"op": "publish", "upload": upload, "pieces": pieces, "version": version, "world": world or "",
                        "file": f"elysium-{version}.mrpack", "size": size, "sha256": whole.hexdigest(),
                        **({"update": files} if files else {})})


def secret(acct: str, name: str, value: str) -> None:
    api(f"/accounts/{acct}/workers/scripts/{WORKER}/secrets", {"name": name, "text": value, "type": "secret_text"}, "PUT")


def deploy(acct: str) -> int:
    buckets = f"/accounts/{acct}/r2/buckets"
    if BUCKET not in {b["name"] for b in api(f"{buckets}?name_contains={BUCKET}")["buckets"]}:
        api(buckets, {"name": BUCKET})
    env = {**os.environ, "CLOUDFLARE_API_TOKEN": TOKEN, "CLOUDFLARE_ACCOUNT_ID": acct, "WRANGLER_SEND_METRICS": "false"}
    code = subprocess.run(["npx", "wrangler", "deploy"], cwd=HERE / "pack", env=env).returncode
    if code == 0 and "LINK_KEY" not in {s["name"] for s in api(f"/accounts/{acct}/workers/scripts/{WORKER}/secrets")}:
        secret(acct, "LINK_KEY", secrets.token_hex(32))
    return code


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="op", required=True)
    for op in ("status", "withdraw", "deploy", "password", "owner-password", "allow", "drop-old-update-keys"):
        sub.add_parser(op)
    sub.add_parser("address").add_argument("name")
    one = sub.add_parser("pack")
    one.add_argument("file", type=Path)
    one.add_argument("--version", required=True)
    one.add_argument("--signature", type=Path)
    one.add_argument("--world")
    one.add_argument("--any-world", action="store_true")
    one.add_argument("--hold", type=Path, help="upload now, but show the pack only once this file exists")
    a = p.parse_args()
    acct = account()
    if a.op == "deploy":
        return deploy(acct)
    if a.op in ("password", "owner-password"):
        word = (getpass.getpass("New password: ") if sys.stdin.isatty() else sys.stdin.readline()).strip()
        if len(word) < 12:
            raise SystemExit("Use at least 12 characters; a few random words are easy to pass on")
        secret(acct, "PASSWORD" if a.op == "password" else "OWNER_PASSWORD", word)
        print("Set")
        return 0
    if a.op == "address":
        zones = [z for z in api("/zones?per_page=50") if a.name == z["name"] or a.name.endswith("." + z["name"])]
        if not zones:
            raise SystemExit(f"No zone on this account holds {a.name}")
        # Without the override flags, Cloudflare refuses a name that is already in use.
        api(f"/accounts/{acct}/workers/domains", {"hostname": a.name, "service": WORKER, "zone_id": zones[0]["id"], "environment": "production"}, "PUT")
        print(f"https://{a.name}")
        return 0
    if a.op == "pack":
        out = publish(acct, a.file, a.version, None if a.any_world else a.world or a.version, a.signature.read_text().strip() if a.signature else None, a.hold)
    else:
        out = admin(acct, {"op": a.op})
    print(json.dumps(out, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
