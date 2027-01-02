#!/usr/bin/env python3
"""Plays SCRIPT (directions, one a line: see Film.java) in the real client with only this mod, and keeps the pictures.

usage: film.py SCRIPT OUT [--size 1280x720] [--limit SECONDS]        Needs /opt/mc, Java 25 and xvfb. About a minute.
"""
import argparse, json, os, pathlib, re, shutil, signal, subprocess, sys, time

here = pathlib.Path(__file__).resolve().parent
mc = pathlib.Path("/opt/mc")
jdk = pathlib.Path("/opt/jdk25/lib/jvm/bin")
ap = argparse.ArgumentParser()
ap.add_argument("script", type=pathlib.Path); ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--shader", type=pathlib.Path, help="a shader pack; needs --with for Iris and Sodium"); ap.add_argument("--with", dest="more", type=pathlib.Path, action="append", default=[])
ap.add_argument("--art", type=pathlib.Path, help="a resource pack"); ap.add_argument("--world", type=pathlib.Path, help="opens a copy of this world instead of making a flat one"); ap.add_argument("--files", type=pathlib.Path, help="settings to copy in"); ap.add_argument("--jvm", default="")
ap.add_argument("--size", default="1280x720"); ap.add_argument("--view", type=int, default=8, help="render distance in chunks"); ap.add_argument("--limit", type=int, default=300)
a = ap.parse_args()
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="4")
out = a.out.resolve()
shutil.rmtree(out, ignore_errors=True)
classes = out / ".film"
classes.mkdir(parents=True)
(out / "mods").mkdir()
for j in (here.parents[1] / "overrides/mods/elysium_netherlife.jar", max((mc / "cache").glob("fabric-api-*.jar"), key=lambda j: j.name)): shutil.copy(j, out / "mods")
for j in a.more: shutil.copy(j, out / "mods")
if a.files: shutil.copytree(a.files, out, dirs_exist_ok=True)
if a.world: shutil.copytree(a.world, out / "saves/film", ignore=shutil.ignore_patterns("session.lock"))
if a.shader:
    (out / "shaderpacks").mkdir(); (out / "config").mkdir()
    shutil.copy(a.shader, out / "shaderpacks")
    (out / "config/iris.properties").write_text(f"enableShaders=true\nshaderPack={a.shader.name}\n")
cp = (mc / "compile-client.cp").read_text().strip() + f":{out / 'mods/elysium_netherlife.jar'}"
if subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-Xlint:-classfile", "-nowarn", "-d", classes, "-cp", cp, here / "Film.java"], env=env).returncode: sys.exit("does not compile")
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "netherlife_film", "version": "1", "environment": "client", "entrypoints": {"client": ["Film"]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/film.jar", "-C", classes, "."], check=True, env=env)
(out / "options.txt").write_text('version:4903\nrenderDistance:' + str(a.view) + '\nsimulationDistance:8\nmaxFps:60\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\nguiScale:3\n'
                                 'onboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\n')
if a.art:
    (out / "resourcepacks").mkdir(exist_ok=True)
    shutil.copy(a.art, out / "resourcepacks")
    with open(out / "options.txt", "a") as f: f.write(f'resourcePacks:["vanilla","fabric","file/{a.art.name}"]\n')
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n")
env["ALSOFT_CONF"] = str(out / "alsoft.conf")
jars = lambda d: [str(p) for p in sorted(d.rglob("*.jar")) if "osx" not in p.name and "aarch_64" not in p.name]
w, h = a.size.split("x")
start = time.time()
with open(out / "client.log", "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-s", f"-screen 0 {w}x{h}x24", jdk / "java", "-Xmx5G", *a.jvm.split(), f"-Dfilm.script={a.script.resolve()}",
                          "-cp", ":".join([str(max([*(mc / "cache").glob("fabric-loader-*.jar"), *(mc / "libs").glob("fabric-loader-*.jar")], key=lambda j: j.name))] + [j for j in jars(mc / "libs") if "fabric-loader" not in j] + jars(mc / "clientlibs") + jars(mc / "bundle/META-INF/libraries") + [str(mc / "minecraft-client.jar")]),
                          "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Film",
                          "--gameDir", str(out), "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", w, "--height", h, *(["--quickPlaySingleplayer", "film"] if a.world else [])],
                         cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    code = None
    while code is None:
        time.sleep(1)
        code = p.poll()
        if time.time() - start > a.limit: code = "timeout"
    if p.poll() is None: os.killpg(p.pid, signal.SIGKILL); p.wait()
text = (out / "client.log").read_text(errors="replace").splitlines()
print(f"exit {code} after {time.time() - start:.0f} s")
print("\n".join(l[l.index("[film]"):] for l in text if "[film]" in l))
print("\n".join(l[:300] for l in text if re.search(r"elysium_netherlife|dev\.elysium|Incompatible|requires|Exception|Missing", l) and "yggdrasil" not in l.lower())[:4000])
sys.exit(0 if any("RESULT PASS" in l for l in text) else 1)
