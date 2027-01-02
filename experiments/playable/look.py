#!/usr/bin/env python3
"""Photograph the seasons in the real client, on a copy of a world run.py made.

usage: look.py WORLD|new|--join HOST:PORT [--out DIR] [--mods JAR ...] [--files DIR] [--size 854x480] [--limit SECONDS]

"new" instead of a world makes one from the title screen, as a player does, and visits -Dearthtest.places (see
PlayCamera.java; pass it in EARTH_JVM). With -Dearthtest.views in EARTH_JVM it photographs those through the seasons instead
(SeasonsCamera.java).

--join   joins a server running JoinTest (run.py with EARTH_JVM="-Dearthtest.join=x,z;x,z") and answers it instead.
--record WAV  plays the sound into a file. With -Dearthtest.sounds=true in EARTH_JVM the log says what plays and why.
Needs xvfb; draws in software, so give it time. Pictures end up in DIR/screenshots.
"""
import argparse, os, pathlib, shutil, subprocess, sys, time

HERE = pathlib.Path(__file__).resolve().parent
MC = pathlib.Path("/opt/mc")
OURS = [MC / "cache/fabric-api-0.161.0+26.2.jar", HERE.parent / "chunks3/.build/chunks3.jar", HERE / ".build/earthgen.jar", HERE / ".build/elysium_earth.jar", HERE / ".build/earthtest.jar"]

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("world", nargs="?")
ap.add_argument("--join")
ap.add_argument("--record")
ap.add_argument("--heap", default="5G")
ap.add_argument("--out", default="/tmp/look")
ap.add_argument("--mods", nargs="*", default=[])
ap.add_argument("--files")
ap.add_argument("--size", default="854x480")
ap.add_argument("--limit", type=int, default=1700)
a = ap.parse_args()
out = pathlib.Path(a.out)
shutil.rmtree(out, ignore_errors=True)
(out / "mods").mkdir(parents=True)
for m in [*OURS, *a.mods]:
    shutil.copy(m, out / "mods")
if a.files:
    shutil.copytree(a.files, out, dirs_exist_ok=True)
new = a.world == "new"
if a.world and not new:
    shutil.copytree(a.world, out / "saves/earth", ignore=shutil.ignore_patterns("session.lock"))
(out / "options.txt").write_text(
    f'version:4903\nrenderDistance:{os.environ.get("LOOK_DISTANCE", 8)}\nsimulationDistance:5\nmaxFps:30\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\n'
    'onboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\nsoundCategory_master:1.0\ntutorialStep:none\ninactivityFpsLimit:"afk"\n')
jars = lambda folder: [str(p) for p in sorted(folder.rglob("*.jar"))]
libraries = [j for j in jars(MC / "bundle/META-INF/libraries") if "osx" not in j and "aarch_64" not in j]
width, height = a.size.split("x")
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="4")
conf = out / "alsoft.conf"
conf.write_text(f"[general]\ndrivers=wave\nchannels=stereo\n[wave]\nfile={pathlib.Path(a.record).resolve()}\n" if a.record else "[general]\ndrivers=null\n")
env["ALSOFT_CONF"] = str(conf)
log, start = out / "client.log", time.time()
with open(log, "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-s", "-screen 0 1280x720x24", "/opt/jdk25/lib/jvm/bin/java", f"-Xmx{a.heap}", *os.environ.get("EARTH_JVM", "").split(),
                          *([f"-Dearthtest.guest={out}"] if a.join else ["-Dearthtest.make=true", f"-Dearthtest.look={out}"] if new and "-Dearthtest.views" in os.environ.get("EARTH_JVM", "") else ["-Dearthtest.new=earth"] if new else [f"-Dearthtest.look={out}"]), "-Dearthtest.seasons=none", f"-Delysium.earth.tiles={os.environ.get('EARTH_TILES', '/mnt/project-files/earth-1to1/tiles')}",
                          "-cp", ":".join(jars(MC / "libs") + jars(MC / "clientlibs") + libraries + [str(MC / "minecraft-client.jar")]),
                          "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy",
                          "--username", "Camera", "--gameDir", str(out), "--assetsDir", str(MC / "assets"), "--assetIndex", "26.2-32",
                          "--width", width, "--height", height, *(["--quickPlayMultiplayer", a.join] if a.join else [] if new else ["--quickPlaySingleplayer", "earth"])],
                         cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    try:
        code = p.wait(a.limit)
    except subprocess.TimeoutExpired:
        os.killpg(p.pid, 9); p.wait(); code = "timeout"
text = log.read_text(errors="replace").splitlines()
print(f"exit {code} after {time.time() - start:.0f} s, {log}")
print("\n".join(l[l.index("[earthtest]") + 12:] for l in text if "[earthtest]" in l))
print("\n".join("   " + l[:260] for l in text if any(b in l for b in ("Mixin apply", "InvalidInjection", "mesh build failed", "Incompatible mods"))))
sys.exit(0 if any("RESULT PASS" in l for l in text) else 1)
