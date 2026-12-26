#!/usr/bin/env python3
"""Lay out our full pack for the 1:1 world, from a built client .mrpack, as folders that run.py can use.

usage: assemble.py PACK.mrpack OUT [--shader ILLUMINATE.zip] [--client-mod JAR ...]
--shader      an Illuminate newer than the pack's, set up for 1 m a block (0.7.21 or later)
--client-mod  mods to add on the client only, such as minecraft/client-overrides/mods/elysium_grass.jar from its branch
Writes OUT/server/{mods,files,packs} and OUT/client/{mods,files}. Downloads go to OUT/cache.
Build ../chunks3 and this folder first (build.py in each).
"""
import argparse, concurrent.futures, json, pathlib, shutil, subprocess, zipfile

REPO = pathlib.Path(__file__).resolve().parents[2]
# Not in the 1:1 pack: Distant Horizons and its add-ons (Chunks3 draws the far terrain, and they crashed Clay's Mac with
# GLA), C2ME and Chunksmith (they drive vanilla chunk generation), RoadWeaver (plans roads on vanilla terrain).
LEFT_OUT = ("distanthorizons", "dh-emissive", "seedgen", "ssdh", "c2me", "chunksmith", "roadweaver")


def wanted(name):
    return not any(k in name.lower() for k in LEFT_OUT)


ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("pack", type=pathlib.Path)
ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--shader", type=pathlib.Path)
ap.add_argument("--client-mod", type=pathlib.Path, nargs="*", default=[])
a = ap.parse_args()
pack, out = a.pack, a.out
raw, cache = out / "raw", out / "cache"
for d in (raw, out / "server", out / "client"):
    shutil.rmtree(d, ignore_errors=True)
cache.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(pack) as z:
    z.extractall(raw)
files = [f for f in json.loads((raw / "modrinth.index.json").read_text())["files"] if wanted(f["path"])]


def fetch(f):
    target = cache / pathlib.Path(f["path"]).name
    if not target.exists() or target.stat().st_size != f["fileSize"]:
        subprocess.run(["curl", "-sSfL", "--retry", "3", "-o", str(target), f["downloads"][0]], check=True)
    return target


with concurrent.futures.ThreadPoolExecutor(6) as pool:
    got = list(pool.map(fetch, files))
for side in ("server", "client"):
    mods, rest = out / side / "mods", out / side / "files"
    mods.mkdir(parents=True)
    rest.mkdir()
    for f, path in zip(files, got):
        if f.get("env", {}).get(side) == "unsupported":
            continue
        if f["path"].startswith("mods/"):
            shutil.copy(path, mods / path.name.replace(" ", "_"))
        else:
            (rest / f["path"]).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(path, rest / f["path"])
    for layer in ("overrides", f"{side}-overrides"):
        if (raw / layer).is_dir():
            shutil.copytree(raw / layer, rest, dirs_exist_ok=True)
    if side == "server":
        # A client pack has no server overrides: take them from the repository.
        shutil.copytree(REPO / "minecraft/server-overrides", rest, dirs_exist_ok=True, ignore=shutil.ignore_patterns("world", "elysium_atlas.jar", "DistantHorizons.toml", "tectonic.json"))
    for jar in (rest / "mods").glob("*.jar"):
        if wanted(jar.name):
            shutil.move(jar, mods / jar.name)
    shutil.rmtree(rest / "mods")
    for gone in list(rest.rglob("*")):
        if gone.is_file() and not wanted(gone.name):
            gone.unlink()
shutil.copytree(raw / "client-overrides/global_packs/required_data", out / "server/packs")
# Voice chat opens its own UDP port; -1 shares the game's number, so two test servers can run at once.
(out / "server/files/config/voicechat").mkdir(parents=True, exist_ok=True)
(out / "server/files/config/voicechat/voicechat-server.properties").write_text("port=-1\n")
# Our own mods as this checkout has them, which may be newer than the pack's, and the 1:1 world itself. The atlas mod holds
# the generator's plants and rules, so clients need it too.
ours = {j.name: j for layer in ("server-overrides", "overrides", "client-overrides") for j in (REPO / "minecraft" / layer / "mods").glob("*.jar") if wanted(j.name)}
world = [REPO / "experiments" / j for j in ("chunks3/.build/chunks3.jar", "playable/.build/earthgen.jar", "playable/.build/elysium_earth.jar")]
for side in ("server", "client"):
    mods = out / side / "mods"
    for name, jar in ours.items():
        if (mods / name).exists() or name == "elysium_atlas.jar":
            shutil.copy(jar, mods / name)
    for jar in world:
        if jar.exists():
            shutil.copy(jar, mods / jar.name)
        else:
            print("not built, so not in", side, "mods:", jar)
for jar in a.client_mod:
    shutil.copy(jar, out / "client/mods" / jar.name)
if a.shader:
    packs = out / "client/files/shaderpacks"
    for old in packs.glob("Illuminate-*"):
        old.unlink()
    shutil.copy(a.shader, packs / a.shader.name)
    (packs / f"{a.shader.name}.txt").write_text("ILL_WORLD_METRES_PER_BLOCK=1\nILL_EARTH_FRAME=0\n")
    iris = out / "client/files/config/iris.properties"
    iris.write_text("".join(f"shaderPack={a.shader.name}\n" if l.startswith("shaderPack=") else l + "\n" for l in iris.read_text().splitlines()))
for side in ("server", "client"):
    print(side, len(list((out / side / "mods").glob("*.jar"))), "mods")
