#!/usr/bin/env python3
"""Play the survival test on a dedicated server: a new world, then a restart on it.

usage: run.py [--out DIR] [--mods JAR ...] [--packs ZIP_OR_DIR ...] [--boots play,reload] [--files DIR] [--limit SECONDS]

--mods   extra mod jars; --packs datapacks for the world; --files a folder copied into the server directory (configs).
Tiles come from EARTH_TILES (default /mnt/project-files/earth-1to1/tiles). The generator needs the content mods and the
pack's settings, so give it assemble.py's server/mods and server/files.
"""
import argparse, os, pathlib, shutil, subprocess, sys, time

HERE = pathlib.Path(__file__).resolve().parent
MC = pathlib.Path("/opt/mc")
FAPI = MC / "cache/fabric-api-0.161.0+26.2.jar"
OURS = [HERE.parent / "chunks3/.build/chunks3.jar", HERE / ".build/earthgen.jar", HERE / ".build/elysium_earth.jar", HERE / ".build/earthtest.jar"]
BAD = ("Mixin apply", "MixinApplyError", "InvalidInjectionException", "@Mixin target", "Exception", "Incompatible mods", "/ERROR]")


def jars(folder):
    return [str(p) for p in sorted(folder.rglob("*.jar"))]


ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("--out", default="/tmp/earth")
ap.add_argument("--mods", nargs="*", default=[])
ap.add_argument("--packs", nargs="*", default=[])
ap.add_argument("--files")
ap.add_argument("--boots", default="play,reload")
ap.add_argument("--limit", type=int, default=600)
ap.add_argument("--port", default="25590")
a = ap.parse_args()
out = pathlib.Path(a.out)
server = out / "server"
boots = a.boots.split(",")
if "play" in boots:
    shutil.rmtree(server, ignore_errors=True)
(server / "mods").mkdir(parents=True, exist_ok=True)
for old in (server / "mods").glob("*.jar"):
    old.unlink()
for m in [FAPI, *OURS, *a.mods]:
    shutil.copy(m, server / "mods")
if a.files:
    shutil.copytree(a.files, server, dirs_exist_ok=True)
for p in map(pathlib.Path, a.packs):
    packs = server / "world/datapacks"
    packs.mkdir(parents=True, exist_ok=True)
    shutil.copytree(p, packs / p.name, dirs_exist_ok=True) if p.is_dir() else shutil.copy(p, packs)
(server / "eula.txt").write_text("eula=true\n")
(server / "server.properties").write_text(
    f"online-mode=false\nlevel-name=world\nlevel-seed=elysium\nserver-port={a.port}\nserver-ip=127.0.0.1\nview-distance={os.environ.get("EARTH_VIEW", "8")}\n"
    "simulation-distance=6\nspawn-protection=0\npause-when-empty-seconds=-1\nmax-tick-time=-1\nfunction-permission-level=4\nallow-flight=true\n")
bundle = MC / "bundle/META-INF"
classpath = ":".join(jars(MC / "libs") + jars(bundle / "libraries"))
tiles = os.environ.get("EARTH_TILES", "/mnt/project-files/earth-1to1/tiles")
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
ok = True
for boot in boots:
    log, start = out / f"{boot}.log", time.time()
    with open(log, "w") as f:
        p = subprocess.Popen(["/opt/jdk25/lib/jvm/bin/java", f"-Xmx{os.environ.get('EARTH_HEAP', '5G')}", *os.environ.get("EARTH_JVM", "").split(), f"-Delysium.earth.tiles={tiles}", f"-Dearthtest={boot}",
                              f"-Dfabric.gameJarPath={bundle / 'versions/26.2/server-26.2.jar'}", "-cp", classpath,
                              "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"],
                             cwd=server, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env)
        try:
            code = p.wait(a.limit)
        except subprocess.TimeoutExpired:
            p.kill(); p.wait(); code = "timeout"
    lines = log.read_text(errors="replace").splitlines()
    print(f"== {boot}: exit {code} after {time.time() - start:.0f} s, {log}")
    print("\n".join(l[l.index("[earthtest]") + 12:] for l in lines if "[earthtest]" in l))
    noise = ("Unable to read config entry", "recipe/uncraft", "yggdrasil", "publickeys", "UnknownHostException", "Error loading class", "was not found")
    bad = [l for l in lines if any(b in l for b in BAD) and "[earthtest]" not in l and not any(n in l for n in noise)]
    print(f"   {len(bad)} suspicious log lines")
    print("\n".join("   " + l[:260] for l in bad[:int(os.environ.get('SHOW', 15))]))
    ok &= any("RESULT PASS" in l for l in lines)
sys.exit(0 if ok else 1)
