#!/usr/bin/env python3
"""Lay out our full pack for the 1:1 world, from a built client .mrpack, as folders that run.py can use.

usage: assemble.py PACK.mrpack OUT [--shader ILLUMINATE.zip] [--intel-shader INTELLUMINATE.zip] [--client-mod JAR ...] [--create DIR] [--sounds ZIP] [--client-only]
--shader      an Illuminate newer than the pack's, set up for 1 m a block (0.7.21 or later)
--intel-shader  the small shader for Macs with an Intel chip, which can't run Illuminate. It lies beside Illuminate to be picked
              in the game; Illuminate stays the one in use
--client-mod  mods to add on the client only, such as minecraft/client-overrides/mods/elysium_grass.jar from its branch
--sounds      the machine creatures' sounds from minecraft/tools/machine_sounds.py (holds game audio: never in the repository)
--create      adds Create, the airships, their Matcha metals and our own mods built on Create (minecraft/create-mods); without it the pack has none of them. A world made with it
              needs it from then on. DIR holds the files of CREATE below; the art is private, so none are in this repository
Writes OUT/server/{mods,files,packs} and OUT/client/{mods,files}. Mods that minecraft/build.py has downloaded already are
linked from its cache; others go to OUT/cache.
Build ../chunks3 and this folder first (build.py in each).
"""
import argparse, concurrent.futures, hashlib, json, os, pathlib, shutil, subprocess, sys, zipfile

import yaml

REPO = pathlib.Path(__file__).resolve().parents[2]
# Not in the 1:1 pack: Distant Horizons and its add-ons (Chunks3 draws the far terrain, and they crashed Clay's Mac with
# GLA), C2ME and Chunksmith (they drive vanilla chunk generation), RoadWeaver (plans roads on vanilla terrain).
# Clay cut Waystones (with its library Shogi), Traveler's Backpack and the block tooltip Jade on 2026-12-26.
LEFT_OUT = ("distanthorizons", "dh-emissive", "seedgen", "ssdh", "c2me", "chunksmith", "roadweaver",
            "waystones", "shogi", "travelersbackpack", "jade")
# File name pattern: where it goes. The two packs are named to load after Matcha's, whose recipes and art they change.
CREATE = {
    "create-fly-*.jar": "mods",
    "create-aeronautics-4in1-*.jar": "mods",
    "create-aeronautics-bundled-*.jar": "aeronautics-assets",  # the official jar: the port reads its art from here
    "create-matcha-data.zip": "data",
    "create-matcha-art.zip": "art",
}


def wanted(name):
    return not any(k in name.lower() for k in LEFT_OUT)


ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("pack", type=pathlib.Path)
ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--shader", type=pathlib.Path)
ap.add_argument("--intel-shader", type=pathlib.Path)
ap.add_argument("--client-mod", type=pathlib.Path, nargs="*", default=[])
ap.add_argument("--create", type=pathlib.Path)
ap.add_argument("--sounds", type=pathlib.Path)
ap.add_argument("--client-only", action="store_true")
a = ap.parse_args()
pack, out = a.pack, a.out
create = {}
for pattern in CREATE if a.create else ():
    found = list(a.create.glob(pattern))
    if len(found) != 1:
        ap.error(f"--create needs one {pattern} in {a.create}, found {len(found)}")
    create[pattern] = found[0]
raw, cache = out / "raw", out / "cache"
for d in (raw, out / "server", out / "client"):
    shutil.rmtree(d, ignore_errors=True)
cache.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(pack) as z:
    z.extractall(raw)
files = [f for f in json.loads((raw / "modrinth.index.json").read_text())["files"] if wanted(f["path"])]
# Mods that pack.yaml has gained since the pack file was built.
known = {pathlib.Path(f["path"]).name for f in files}
for mod in yaml.safe_load((REPO / "minecraft/pack.yaml").read_text())["mods"]:
    if mod["file"] not in known and wanted(mod["file"]):
        print("not in the pack file, added:", mod["file"])
        other = {"client": "server", "server": "client"}.get(mod["env"])
        files.append({"path": "mods/" + mod["file"], "hashes": {"sha512": mod["sha512"]}, "downloads": [mod["url"]],
                      "env": {other: "unsupported"} if other else {}})


SIDES = ("client",) if a.client_only else ("server", "client")


def link(source, target):
    """A hard link where it can be, so that a mod is on the disk once."""
    target.unlink(missing_ok=True)
    try:
        os.link(source, target)
    except OSError:
        shutil.copy(source, target)


def intact(file, f):
    if "fileSize" in f:
        return file.is_file() and file.stat().st_size == f["fileSize"]
    return file.is_file() and hashlib.sha512(file.read_bytes()).hexdigest() == f["hashes"]["sha512"]


def fetch(f):
    built = REPO / "minecraft/.cache" / f["hashes"]["sha512"][:16] / pathlib.Path(f["path"]).name
    if intact(built, f):
        return built
    target = cache / pathlib.Path(f["path"]).name
    if not intact(target, f):
        subprocess.run(["curl", "-sSfL", "--retry", "3", "-o", str(target), f["downloads"][0]], check=True)
        if not intact(target, f):
            sys.exit(f"{target.name} is not the file the pack names")
    return target


with concurrent.futures.ThreadPoolExecutor(6) as pool:
    got = list(pool.map(fetch, files))
for side in SIDES:
    mods, rest = out / side / "mods", out / side / "files"
    mods.mkdir(parents=True)
    rest.mkdir()
    for f, path in zip(files, got):
        if f.get("env", {}).get(side) == "unsupported":
            continue
        if f["path"].startswith("mods/"):
            link(path, mods / pathlib.Path(f["path"]).name.replace(" ", "_"))
        else:
            (rest / f["path"]).parent.mkdir(parents=True, exist_ok=True)
            link(path, rest / f["path"])
    for layer in ("overrides", f"{side}-overrides"):
        if (raw / layer).is_dir():
            shutil.copytree(raw / layer, rest, dirs_exist_ok=True)
    # The repository's own settings over the pack file's, which may be older.
    for layer in ("overrides", "client-overrides") if side == "client" else ("overrides",):
        if (REPO / "minecraft" / layer / "config").is_dir():
            shutil.copytree(REPO / "minecraft" / layer / "config", rest / "config", dirs_exist_ok=True)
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
if "server" in SIDES:
    shutil.copytree(raw / "client-overrides/global_packs/required_data", out / "server/packs")
    # Voice chat opens its own UDP port; -1 shares the game's number, so two test servers can run at once.
    (out / "server/files/config/voicechat").mkdir(parents=True, exist_ok=True)
    (out / "server/files/config/voicechat/voicechat-server.properties").write_text("port=-1\n")
# Our own datapacks as this checkout has them: the pack file only has those it was built with.
for packs in [out / side / kind for side, kind in (("server", "packs"), ("client", "files/global_packs/required_data")) if side in SIDES]:
    shutil.copytree(REPO / "minecraft/server-overrides/world/datapacks", packs, dirs_exist_ok=True, ignore=shutil.ignore_patterns(".gitkeep"))
# not in git: it holds art that may not be passed on (see minecraft/pack.yaml)
for jar, folder in (("elysium_north", "elysium-north"), ("elysium_netherlife", "elysium-netherlife")):
    if not (REPO / f"minecraft/overrides/mods/{jar}.jar").is_file():
        sys.exit(f"minecraft/overrides/mods/{jar}.jar is missing: copy it from the project folder or run minecraft/{folder}/build.sh")
# Our own mods as this checkout has them, which may be newer than the pack's, and the 1:1 world itself. The atlas mod holds
# the generator's plants and rules, so clients need it too.
def ours(side):
    return [j for layer in ("overrides", f"{side}-overrides") for j in (REPO / "minecraft" / layer / "mods").glob("*.jar") if wanted(j.name)] + (
        [REPO / "minecraft/server-overrides/mods/elysium_atlas.jar"] if side == "client" else [])


world = [REPO / "experiments" / j for j in ("chunks3/.build/chunks3.jar", "playable/.build/earthgen.jar", "playable/.build/elysium_earth.jar")]
for side in SIDES:
    mods = out / side / "mods"
    for jar in [*ours(side), *(sorted((REPO / "minecraft/create-mods").glob("*.jar")) if a.create else ())]:
        (mods / jar.name).unlink(missing_ok=True)
        shutil.copy(jar, mods / jar.name)
    # Mods of nothing but data and assets, which the pack zips up from their folders.
    for source in (REPO / "minecraft/local-mods").iterdir():
        if json.loads((source / "fabric.mod.json").read_text()).get("environment", "*") in ("*", side) and wanted(f"{source.name}.jar"):
            with zipfile.ZipFile(mods / f"{source.name}.jar", "w", zipfile.ZIP_DEFLATED) as jar:
                for file in sorted(source.rglob("*")):
                    if file.is_file():
                        jar.write(file, file.relative_to(source))
    for jar in world:
        if jar.exists():
            shutil.copy(jar, mods / jar.name)
        else:
            print("not built, so not in", side, "mods:", jar)
# Our own resource packs likewise: green conifer needles over Matcha's brown ones, for one.
for folder in ("global_packs/required_resources", "resourcepacks"):
    shutil.copytree(REPO / "minecraft/client-overrides" / folder, out / "client/files" / folder, dirs_exist_ok=True)
for jar in a.client_mod:
    shutil.copy(jar, out / "client/mods" / jar.name)
for pattern, file in create.items():
    kind = CREATE[pattern]
    client = out / "client/files"
    if kind == "mods":
        places = [out / side / "mods" for side in SIDES]
    elif kind == "data":
        places = [client / "global_packs/required_data"] + [out / "server/packs"] * ("server" in SIDES)
    else:
        places = [client / ("global_packs/required_resources" if kind == "art" else kind)]
    for place in places:
        place.mkdir(parents=True, exist_ok=True)
        shutil.copy(file, place / (f"z-{file.name}" if kind in ("data", "art") else file.name))
if a.sounds:
    # options.txt turns this pack on by this name.
    sounds = out / "client/files/resourcepacks"
    sounds.mkdir(parents=True, exist_ok=True)
    shutil.copy(a.sounds, sounds / "elysium-machine-sounds.zip")
if a.shader:
    packs = out / "client/files/shaderpacks"
    for old in packs.glob("Illuminate-*"):
        old.unlink()
    shutil.copy(a.shader, packs / a.shader.name)
    (packs / f"{a.shader.name}.txt").write_text("ILL_WORLD_METRES_PER_BLOCK=1\nILL_EARTH_FRAME=0\n")
    iris = out / "client/files/config/iris.properties"
    iris.write_text("".join(f"shaderPack={a.shader.name}\n" if l.startswith("shaderPack=") else l + "\n" for l in iris.read_text().splitlines()))
if a.intel_shader:
    # Always by this name: Iris keeps a player's choice and settings by the name of the file.
    packs = out / "client/files/shaderpacks"
    packs.mkdir(parents=True, exist_ok=True)
    shutil.copy(a.intel_shader, packs / "Intelluminate.zip")
# Wind grows with height, by a scale made for mountains 384 blocks high: here it would blow at full strength everywhere inland.
wind = out / "client/files/config/livingwind-clientedition-wind-fabric.json"
settings = json.loads(wind.read_text())
settings.update({"altitude.minimumY": 500, "altitude.maximumY": 4000})
wind.write_text(json.dumps(settings, indent=2) + "\n")
for side in SIDES:
    print(side, len(list((out / side / "mods").glob("*.jar"))), "mods")
