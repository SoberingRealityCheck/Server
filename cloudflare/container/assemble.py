#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# ///
"""Lay out a ready-to-run Fabric server in container/build/ for the Dockerfile.

    uv run container/assemble.py --pack PLAY_PACK.mrpack --server-bundle SERVER.jar

--pack           a play pack from minecraft/tools/play_pack.py (it carries the
                 atlas data and level type, which dist/pack.mrpack does not)
--server-bundle  Mojang's server jar for the pack's Minecraft version

Every mod is downloaded once, checked against the pack's sha512, and baked into
the image, so a cold container start downloads nothing.
"""
import argparse, hashlib, io, json, shutil, urllib.parse, urllib.request, zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path, PurePosixPath

HERE = Path(__file__).resolve().parent
OUT = HERE / "build" / "server"
CACHE = HERE.parent / ".cache"
META = "https://meta.fabricmc.net/v2/versions/loader/{mc}/{loader}/server/json"


def fetch(url: str, algo: str, digest: str) -> bytes:
    cached = CACHE / digest
    if cached.exists():
        data = cached.read_bytes()
    else:
        with urllib.request.urlopen(url, timeout=120) as r:
            data = r.read()
    if hashlib.new(algo, data).hexdigest() != digest:
        raise SystemExit(f"{algo} mismatch: {url}")
    if not cached.exists():
        CACHE.mkdir(parents=True, exist_ok=True)
        cached.write_bytes(data)
    return data


def put(rel: str, data: bytes) -> None:
    p = PurePosixPath(rel)
    if p.is_absolute() or ".." in p.parts:
        raise SystemExit(f"unsafe path in pack: {rel}")
    dst = OUT / p
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(data)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pack", type=Path, required=True)
    ap.add_argument("--server-bundle", type=Path, required=True)
    a = ap.parse_args()

    shutil.rmtree(OUT, ignore_errors=True)
    pack = zipfile.ZipFile(a.pack)
    index = json.loads(pack.read("modrinth.index.json"))
    mc, loader = index["dependencies"]["minecraft"], index["dependencies"]["fabric-loader"]

    files = [f for f in index["files"] if f.get("env", {}).get("server", "required") != "unsupported"]
    with ThreadPoolExecutor(6) as pool:
        blobs = pool.map(lambda f: fetch(f["downloads"][0], "sha512", f["hashes"]["sha512"]), files)
        for f, data in zip(files, blobs):
            put(f["path"], data)

    # Later prefixes win, as in the .mrpack format.
    for prefix in ("overrides/", "server-overrides/"):
        for name in pack.namelist():
            if name.startswith(prefix) and not name.endswith("/"):
                put(name[len(prefix):], pack.read(name))

    # Fabric's launcher libraries, then the game jar and its libraries out of
    # Mojang's bundle (unpacked here so the first start does not have to).
    with urllib.request.urlopen(META.format(mc=mc, loader=loader), timeout=60) as r:
        profile = json.load(r)
    for lib in profile["libraries"]:
        group, artifact, version = lib["name"].split(":")
        path = f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.jar"
        url = lib["url"].rstrip("/") + "/" + urllib.parse.quote(path, safe="/")
        # Fabric's profile gives no hash for the loader itself; its Maven does.
        digest = lib.get("sha256") or urllib.request.urlopen(url + ".sha256", timeout=60).read().decode().strip()
        put(f"fabric/{artifact}-{version}.jar", fetch(url, "sha256", digest))

    bundle = zipfile.ZipFile(io.BytesIO(a.server_bundle.read_bytes()))
    for name in bundle.namelist():
        if name.startswith("META-INF/libraries/") and name.endswith(".jar"):
            put("libraries/" + name.rsplit("/", 1)[1], bundle.read(name))
        elif name == f"META-INF/versions/{mc}/server-{mc}.jar":
            put("server.jar", bundle.read(name))
    if not (OUT / "server.jar").exists():
        raise SystemExit(f"{a.server_bundle} is not the {mc} server")

    size = sum(p.stat().st_size for p in OUT.rglob("*") if p.is_file())
    print(f"{OUT}: Minecraft {mc}, Fabric {loader}, {len(files)} pack files, {size / 1e6:.0f} MB")


if __name__ == "__main__":
    main()
