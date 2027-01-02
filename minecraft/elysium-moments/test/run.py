#!/usr/bin/env python3
"""Plays SCRIPT (directions, one a line: see Stage.java) in the real client in a new 1:1 world, and keeps the pictures.

usage: run.py LAYOUT SCRIPT OUT [--shader] [--sure] [--size 1280x720] [--limit SECONDS] [--guest SCRIPT]

LAYOUT is what experiments/playable/assemble.py wrote (its client folder is used). Needs /opt/mc, Java 25 and xvfb.
FABRIC_LOADER names a loader jar to use instead of the one there.
"""
import argparse, json, os, pathlib, re, shutil, signal, subprocess, sys, time

here = pathlib.Path(__file__).resolve().parent
mc = pathlib.Path("/opt/mc")
jdk = pathlib.Path("/opt/jdk25/lib/jvm/bin")
LEFT_OUT = r"dynamic-fps|modernfix|^iris"          # these sleep or stall in a window nobody looks at
ap = argparse.ArgumentParser()
ap.add_argument("layout", type=pathlib.Path); ap.add_argument("script", type=pathlib.Path); ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--sure", action="store_true", help="every chance in moments.json is 1, to see the scenes come about by themselves")
ap.add_argument("--with", dest="more", type=pathlib.Path, action="append", default=[], help="another mod's test class, for the direction `call`")
ap.add_argument("--shader", action="store_true"); ap.add_argument("--size", default="1280x720"); ap.add_argument("--limit", type=int, default=900)
ap.add_argument("--guest", type=pathlib.Path, help="directions for a second player, in a game of their own, who joins at the direction `lan 25599`; pictures go to OUT-guest")
a = ap.parse_args()
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="4")
out = a.out.resolve()
shutil.rmtree(out, ignore_errors=True)
(out / "mods").mkdir(parents=True)
for j in (a.layout / "client/mods").glob("*.jar"):
    if a.shader or not re.search(LEFT_OUT, j.name, re.I): shutil.copy(j, out / "mods")
for name in ("elysium_guide", "elysium_moments", "elysium_forage", "elysium_mounts"): shutil.copy(here.parents[1] / f"overrides/mods/{name}.jar", out / "mods")
if a.sure:
    plan = json.loads((here.parent / "src/main/resources/elysium_moments/moments.json").read_text())
    for part in plan.values(): part.update({k: 1 for k in ("chance", "forage", "liftoff") if k in part})
    (out / "elysium_moments").mkdir()
    (out / "elysium_moments/moments.json").write_text(json.dumps(plan))
    subprocess.run([jdk / "jar", "uf", out / "mods/elysium_moments.jar", "-C", out, "elysium_moments/moments.json"], check=True, env=env)
if not list((out / "mods").glob("fabric-api*")): shutil.copy(next((mc / "cache").glob("fabric-api-*.jar")), out / "mods")
shutil.copytree(a.layout / "client/files", out, dirs_exist_ok=True)
classes = out / ".stage"
classes.mkdir()
cp = ":".join([(mc / "compile-client.cp").read_text().strip(), *map(str, (out / "mods").glob("*.jar")), *filter(None, [os.environ.get("EXTRA_CP")])])
subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-Xlint:-classfile", "-nowarn", "-d", classes, "-cp", cp, here / "Stage.java", *a.more], check=True, env=env)
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "moments_stage", "version": "1", "environment": "client", "entrypoints": {"client": ["Stage"]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/stage.jar", "-C", classes, "."], check=True, env=env)
(out / "options.txt").write_text('version:4903\nrenderDistance:10\nsimulationDistance:10\nmaxFps:30\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\nguiScale:3\n'
                                 'onboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\n')
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n")
env["ALSOFT_CONF"] = str(out / "alsoft.conf")
loader = pathlib.Path(os.environ["FABRIC_LOADER"]) if "FABRIC_LOADER" in os.environ else None      # some mods want a newer one
jars = lambda d: [str(p) for p in sorted(d.rglob("*.jar")) if "osx" not in p.name and "aarch_64" not in p.name and not (loader and p.name.startswith("fabric-loader"))]
w, h = a.size.split("x")
tiles = os.environ.get("EARTH_TILES", "/mnt/project-files/earth-1to1/tiles")
start = time.time()
def client(out, script, name, f, more=()):
    return subprocess.Popen(["xvfb-run", "-a", "-s", f"-screen 0 {w}x{h}x24", jdk / "java", "-Xmx" + ("5G" if a.guest else "6G"), f"-Dstage.script={script.resolve()}", *more, *os.environ.get("STAGE_JVM", "").split(), f"-Delysium.earth.tiles={tiles}",
                          "-cp", ":".join([str(loader)] * bool(loader) + jars(mc / "libs") + jars(mc / "clientlibs") + jars(mc / "bundle/META-INF/libraries") + [str(mc / "minecraft-client.jar")]),
                          "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", name,
                          "--gameDir", str(out), "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", w, "--height", h],
                         cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)


other = None
if a.guest:
    guest = out.with_name(out.name + "-guest")
    shutil.rmtree(guest, ignore_errors=True)
    shutil.copytree(out, guest)
with open(out / "client.log", "w") as f:
    p = client(out, a.script, "Stage", f)
    code = None
    while code is None:
        time.sleep(2)
        code = p.poll()
        log = (out / "client.log").read_text(errors="replace")
        if a.guest and not other and "[stage] open true" in log:
            with open(guest / "client.log", "w") as g: other = client(guest, a.guest, "Guest", g, ["-Dstage.guest=25599"])
        if "Incompatible mods found" in log[:200000]: code = "incompatible mods"
        elif time.time() - start > a.limit: code = "timeout"
    for q in (p, other):
        if q and q.poll() is None: os.killpg(q.pid, signal.SIGKILL); q.wait()
text = (out / "client.log").read_text(errors="replace").splitlines()
if other: print("\n".join("guest " + l[l.index("[stage]"):] for l in (guest / "client.log").read_text(errors="replace").splitlines() if "[stage]" in l))
print(f"exit {code} after {time.time() - start:.0f} s")
print("\n".join(l[l.index("[stage]"):] for l in text if "[stage]" in l))
print("\n".join(l[:300] for l in text if re.search(r"elysium_(guide|moments)|InvalidInjection|Mixin apply|Incompatible|requires|Exception", l))[:4000])
sys.exit(0 if any("RESULT PASS" in l for l in text) else 1)
