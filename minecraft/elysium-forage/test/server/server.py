#!/usr/bin/env python3
"""ThornsTest.java: a real client on a dedicated server, through thorny plants on foot and mounted.

usage: server.py LAYOUT OUT [--forage JAR] [--plants a,b] [--limit SECONDS]

LAYOUT is what experiments/playable/assemble.py wrote, client and server. Needs /opt/mc, Java 25 and xvfb; FABRIC_LOADER
names a loader jar (the pack wants 0.20.1). --plants air gives the speeds without any plants.
"""
import argparse, json, os, pathlib, re, shutil, signal, subprocess, sys, time

here = pathlib.Path(__file__).resolve().parent
mc, jdk = pathlib.Path("/opt/mc"), pathlib.Path("/opt/jdk25/lib/jvm/bin")
ap = argparse.ArgumentParser()
ap.add_argument("layout", type=pathlib.Path); ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--forage", type=pathlib.Path); ap.add_argument("--plants"); ap.add_argument("--limit", type=int, default=560); ap.add_argument("--port", default="25591")
a = ap.parse_args()
out = a.out.resolve()
shutil.rmtree(out, ignore_errors=True)
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="2")
for side in ("server", "client"):
    shutil.copytree(a.layout / side / "files", out / side, dirs_exist_ok=True)
    (out / side / "mods").mkdir(exist_ok=True)
    for j in (a.layout / side / "mods").glob("*.jar"):
        if not re.search("dynamic-fps|modernfix|^iris", j.name, re.I): shutil.copy(j, out / side / "mods")     # they sleep or stall in an unseen window
    if not list((out / side / "mods").glob("fabric-api*")): shutil.copy(next((mc / "cache").glob("fabric-api-*.jar")), out / side / "mods")
    if a.forage: shutil.copy(a.forage, out / side / "mods/elysium_forage.jar")
if (a.layout / "server/packs").exists(): shutil.copytree(a.layout / "server/packs", out / "server/world/datapacks", dirs_exist_ok=True)
classes = out / "classes"
classes.mkdir()
cp = ":".join([(mc / "compile-client.cp").read_text().strip(), *map(str, (out / "client/mods").glob("*.jar"))])
subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-Xlint:-classfile", "-nowarn", "-d", classes, "-cp", cp, here / "ThornsTest.java"], check=True, env=env)
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "thorns_test", "version": "1", "entrypoints": {"main": ["ThornsTest"], "client": ["ThornsTest$Client"]}}))
for side in ("server", "client"): subprocess.run([jdk / "jar", "cf", out / side / "mods/thorns_test.jar", "-C", classes, "."], check=True, env=env)
(out / "server/eula.txt").write_text("eula=true\n")
(out / "server/server.properties").write_text(f"online-mode=false\nlevel-name=world\nlevel-seed=elysium\nserver-port={a.port}\nserver-ip=127.0.0.1\nview-distance=5\nsimulation-distance=5\n"
                                              "spawn-protection=0\npause-when-empty-seconds=-1\nmax-tick-time=-1\nfunction-permission-level=4\nallow-flight=true\n")
(out / "client/options.txt").write_text('version:4903\nrenderDistance:5\nsimulationDistance:5\nmaxFps:30\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\n'
                                        'onboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\n')
(out / "client/alsoft.conf").write_text("[general]\ndrivers=null\n")
env["ALSOFT_CONF"] = str(out / "client/alsoft.conf")
loader = os.environ.get("FABRIC_LOADER")
jars = lambda d: [str(p) for p in sorted(d.rglob("*.jar")) if "osx" not in p.name and "aarch_64" not in p.name and not (loader and p.name.startswith("fabric-loader"))]
common = [loader] * bool(loader) + jars(mc / "libs") + jars(mc / "bundle/META-INF/libraries")
tiles = "-Delysium.earth.tiles=" + os.environ.get("EARTH_TILES", "/mnt/project-files/earth-1to1/tiles")
start, procs = time.time(), []
read = lambda side: (out / f"{side}.log").read_text(errors="replace") if (out / f"{side}.log").exists() else ""


def launch(side, cmd):
    procs.append(subprocess.Popen(cmd, cwd=out / side, stdout=open(out / f"{side}.log", "w"), stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True))


launch("server", [jdk / "java", "-Xmx5G", tiles, *([f"-Dthorns.plants={a.plants}"] if a.plants else []), f"-Dfabric.gameJarPath={mc / 'bundle/META-INF/versions/26.2/server-26.2.jar'}", "-cp", ":".join(common),
                  "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"])
while not re.search(r"Done \(", read("server")) and procs[0].poll() is None and time.time() - start < a.limit: time.sleep(1)
if procs[0].poll() is None:
    launch("client", ["xvfb-run", "-a", "-s", "-screen 0 854x480x24", jdk / "java", "-Xmx4G", tiles, "-cp", ":".join(common + jars(mc / "clientlibs") + [str(mc / "minecraft-client.jar")]),
                      "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Stage", "--gameDir", str(out / "client"),
                      "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", "640", "--height", "360", "--quickPlayMultiplayer", f"127.0.0.1:{a.port}"])
    while all(p.poll() is None for p in procs) and time.time() - start < a.limit: time.sleep(1)
    time.sleep(3)
for p in procs:
    if p.poll() is None: os.killpg(p.pid, signal.SIGKILL); p.wait()
print(f"{time.time() - start:.0f} s")
lines = lambda side: [l[l.index("[thorns]") + 9:] for l in read(side).splitlines() if "[thorns]" in l]
print("server\n" + "\n".join(lines("server")) + "\nclient\n" + "\n".join(lines("client")))
bad = [l[:260] for s in ("server", "client") for l in read(s).splitlines() if re.search("InvalidInjection|Mixin apply|Incompatible|elysium_forage.*(ERROR|Exception)|disconnect|Disconnect", l)]
print("\n".join(bad[:15]))
sys.exit(0 if "RESULT PASS" in "".join(lines("server")) else 1)
