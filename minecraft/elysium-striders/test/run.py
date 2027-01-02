#!/usr/bin/env python3
"""Plays SCRIPT (see Trial.java) in the real client with this mod and the Fabric API alone, and keeps the pictures.

usage: run.py SCRIPT OUT [--size 854x480] [--limit SECONDS] [--jar more.jar ...]

Needs /opt/mc, Java 25 and xvfb. About a minute and a half.
"""
import argparse, json, os, pathlib, re, shutil, signal, subprocess, sys, time

here = pathlib.Path(__file__).resolve().parent
mc, jdk = pathlib.Path("/opt/mc"), pathlib.Path("/opt/jdk25/lib/jvm/bin")
ap = argparse.ArgumentParser()
ap.add_argument("script", type=pathlib.Path); ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--size", default="854x480"); ap.add_argument("--limit", type=int, default=300); ap.add_argument("--jar", action="append", default=[])
a = ap.parse_args()
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="3")
out = a.out.resolve()
shutil.rmtree(out, ignore_errors=True)
(out / "mods").mkdir(parents=True)
for j in [here.parents[1] / "overrides/mods/elysium_striders.jar", next((mc / "cache").glob("fabric-api-*.jar")), *a.jar]: shutil.copy(j, out / "mods")
classes = out / ".trial"
classes.mkdir()
cp = (mc / "compile-client.cp").read_text().strip() + ":" + str(out / "mods/elysium_striders.jar")
subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-Xlint:-classfile", "-d", classes, "-cp", cp, here / "Trial.java"], check=True, env=env)
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "striders_trial", "version": "1", "environment": "client", "entrypoints": {"client": ["Trial"]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/trial.jar", "-C", classes, "."], check=True, env=env)
(out / "options.txt").write_text('version:4903\nrenderDistance:8\nsimulationDistance:6\nmaxFps:40\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\nguiScale:2\nhideGui:true\nbobView:false\n'
                                 'onboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\n')
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n")
env["ALSOFT_CONF"] = str(out / "alsoft.conf")
jars = lambda d: [str(p) for p in sorted(d.rglob("*.jar")) if "osx" not in p.name and "aarch_64" not in p.name]
w, h = a.size.split("x")
start = time.time()
with open(out / "client.log", "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-s", f"-screen 0 {w}x{h}x24", jdk / "java", "-Xmx4G", f"-Dtrial.script={a.script.resolve()}", *os.environ.get("TRIAL_JVM", "").split(),
                          "-cp", ":".join(jars(mc / "libs") + jars(mc / "clientlibs") + jars(mc / "bundle/META-INF/libraries") + [str(mc / "minecraft-client.jar")]),
                          "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Trial",
                          "--gameDir", str(out), "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", w, "--height", h],
                         cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    while p.poll() is None and time.time() - start < a.limit: time.sleep(1)
    code = p.poll()
    if code is None: os.killpg(p.pid, signal.SIGKILL); p.wait()
text = (out / "client.log").read_text(errors="replace").splitlines()
print(f"exit {code} after {time.time() - start:.0f} s")
print("\n".join(l[l.index("[trial]"):] for l in text if "[trial]" in l))
print("\n".join(l[:300] for l in text if re.search(r"elysium_striders|InvalidInjection|Mixin apply|Incompatible|Exception", l))[:4000])
sys.exit(0 if any("RESULT PASS" in l for l in text) else 1)
