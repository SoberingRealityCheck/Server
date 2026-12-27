#!/usr/bin/env python3
"""Look for blocks and plants that nothing holds up, in land as it is generated. No player and no picture is needed.

usage: floating.py LAYOUT [--seed TEXT ...] [--regions N] [--places FILE.json] [--at NAME,X,Z[,CUBES] ...] [--tiles CONFIG.json]
                   [--only WHAT ...] [--engine CHUNKS3.jar] [--out DIR] [--report OUT.jsonl ...]
LAYOUT     what experiments/playable/assemble.py wrote; the 1:1 jars are taken fresh from .build and ../chunks3/.build
--seed     world seeds to look at, one after another (default elysium)
--regions  so many random places in every ecoregion of North America
--places   a list as gen/Floating.java reads it: places, or gates, courts, sites, roads and structures near a point
--tiles    config/earth_tiles.json of the tile service (never committed)
--engine   another build of the engine, to compare with
--map      print every floating piece layer by layer into OUT/SEED/log.txt
--report   only sums up results written before
What the words mean is in gen/Floating.java. "deep" is more than 6 blocks under the ground's surface.
"""
import argparse, collections, gzip, json, math, os, pathlib, random, shutil, subprocess, sys, time

HERE = pathlib.Path(__file__).resolve().parent
EARTH, EXP = HERE.parent, HERE.parents[1]
MC, JAVA = pathlib.Path("/opt/mc"), "/opt/jdk25/lib/jvm/bin/java"
ORDER = ("adrift", "corner", "unsupported", "half", "chain", "misplaced", "falls", "untested")


def to_block(lon, lat):
    """WorldFrame.toBlock: the shared Lambert frame."""
    f = 1 / 298.257223563
    e = math.sqrt(f * (2 - f))
    m = lambda p: math.cos(p) / math.sqrt(1 - (e * math.sin(p)) ** 2)
    t = lambda p: math.tan(math.pi / 4 - p / 2) / ((1 - e * math.sin(p)) / (1 + e * math.sin(p))) ** (e / 2)
    p1, p2 = math.radians(30), math.radians(50)
    n = math.log(m(p1) / m(p2)) / math.log(t(p1) / t(p2))
    c = 6378137 * m(p1) / (n * t(p1) ** n)
    r, a = c * t(math.radians(lat)) ** n, n * math.radians(math.remainder(lon + 100, 360))
    return int(r * math.sin(a)), int(r * math.cos(a) - c * t(math.radians(40)) ** n)


def region_places(count, seed):
    import numpy as np
    pick, cells = random.Random(seed), collections.defaultdict(list)
    for file in sorted((EARTH / "data/ecoregions").glob("*.gz")):
        ix, iy = map(int, file.stem.split("_"))
        raster = np.frombuffer(gzip.decompress(file.read_bytes()), "<u2")
        side = int(len(raster) ** 0.5)
        per = side * 36 // 360
        for i in np.random.default_rng(1).choice(len(raster), 60000, replace=False):
            lon, lat = -180 + (ix * side + i % side + 0.5) / per, 90 - (iy * side + i // side + 0.5) / per
            if raster[i] and -170 < lon < -52 and 7 < lat < 75:
                cells[int(raster[i])].append((lon, lat))
    known = json.loads((EARTH / "data/regions.json").read_text())["units"]
    return [[f"{r}.{k}", *to_block(*at)] for r in sorted(cells) if str(r) in known for k, at in enumerate(pick.sample(cells[r], min(count, len(cells[r]))))]


def look(a, seed, places):
    out = pathlib.Path(a.out).resolve() / seed
    shutil.rmtree(out, ignore_errors=True)
    server = out / "server"
    shutil.copytree(a.layout / "server/files", server)
    shutil.copytree(a.layout / "server/mods", server / "mods")
    for jar in (a.engine or EXP / "chunks3/.build/chunks3.jar", EXP / "playable/.build/earthgen.jar", EXP / "playable/.build/elysium_earth.jar"):
        shutil.copy(jar, server / "mods" / (jar.name if jar != a.engine else "chunks3.jar"))
    shutil.copytree(a.layout / "server/packs", server / "world/datapacks", dirs_exist_ok=True)
    if a.tiles:
        shutil.copy(a.tiles, server / "config/earth_tiles.json")
    (server / "eula.txt").write_text("eula=true\n")
    (server / "server.properties").write_text(f"online-mode=false\nlevel-seed={seed}\nserver-port={a.port}\nserver-ip=127.0.0.1\nmax-tick-time=-1\n")
    (out / "places.json").write_text(json.dumps(places))
    jars = [str(p) for d in (MC / "libs", MC / "bundle/META-INF/libraries") for p in sorted(d.rglob("*.jar"))]
    result, log, start = out / "floating.jsonl", out / "log.txt", time.time()
    tiles = os.environ.get("EARTH_TILES") or pathlib.Path.home() / ".cache/earth_tiles"
    pathlib.Path(tiles).mkdir(parents=True, exist_ok=True)
    with open(log, "w") as f:
        subprocess.run([JAVA, f"-Xmx{os.environ.get('EARTH_HEAP', '8G')}", f"-Delysium.earth.tiles={tiles}", f"-Delysium.earth.floating={out / 'places.json'};{result}",
                        f"-Delysium.earth.floating.map={str(a.map).lower()}",
                        f"-Dfabric.gameJarPath={MC / 'bundle/META-INF/versions/26.2/server-26.2.jar'}", "-cp", ":".join(jars),
                        "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"], cwd=server, stdout=f, stderr=subprocess.STDOUT,
                       stdin=subprocess.DEVNULL, env=dict(os.environ, JAVA_TOOL_OPTIONS=""), timeout=a.limit)
    if not result.exists():
        sys.exit(f"nothing was written; see {log}")
    print(f"seed {seed}: {len(result.read_text().splitlines())} places in {time.time() - start:.0f} s, {result}")
    return result


def report(files, only):
    rows = [dict(json.loads(line), seed=pathlib.Path(f).parent.name) for f in files for line in open(f)]
    for r in rows:
        if "error" in r:
            print("ERROR", r["place"], r["x"], r["z"], r["error"][:200])
    print(f"{len(rows)} places")
    for what in [p + w for p in ("", "deep ") for w in ORDER]:
        if only and what not in only:
            continue
        blocks, where, some = collections.Counter(), collections.defaultdict(set), collections.defaultdict(list)
        for r in rows:
            for name, n in r.get(what, {}).items():
                blocks[name] += n
                where[name].add((r["place"], r["seed"]))
            for line in r.get(what + "_at", []):
                some[line.split(" ")[0]].append(f"{r['place']}/{r['seed']}: {line}")
        if blocks:
            print(f"\n## {what}: {sum(blocks.values())} at {len(set().union(*where.values()))} places")
        for name, n in blocks.most_common(40):
            print(f"  {n:6} {name}, {len(where[name])} places; e.g. " + " | ".join(some[name][:: max(1, len(some[name]) // 2)][:2]))


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("layout", type=pathlib.Path, nargs="?")
    p.add_argument("--seed", nargs="*", default=["elysium"])
    p.add_argument("--regions", type=int, default=0)
    p.add_argument("--places", type=pathlib.Path)
    p.add_argument("--at", nargs="*", default=[])
    p.add_argument("--tiles", type=pathlib.Path)
    p.add_argument("--engine", type=pathlib.Path)
    p.add_argument("--only", nargs="*")
    p.add_argument("--map", action="store_true")
    p.add_argument("--out", default="/tmp/floating")
    p.add_argument("--port", default="25591")
    p.add_argument("--limit", type=int, default=3000)
    p.add_argument("--report", nargs="*")
    a = p.parse_args()
    if a.report:
        return report(a.report, a.only)
    places = json.loads(a.places.read_text()) if a.places else []
    places += [[n, *map(int, rest)] for n, *rest in (one.split(",") for one in a.at)]
    results = [look(a, seed, places + (region_places(a.regions, seed) if a.regions else [])) for seed in a.seed]
    report(results, a.only)


if __name__ == "__main__":
    main()
