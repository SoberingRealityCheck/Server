#!/usr/bin/env python3
"""Pots and the wheel in a real client, in a flat world of their own: run.py OUT [scene ...] [--shader ZIP]. About a minute.

Scenes: look, table, hand, slots, throw, shelf, fill, glaze, kiln, paint (--extra the painting mod). Pictures land in OUT/screenshots. Needs /opt/mc, Java 25, xvfb."""
import argparse, json, os, pathlib, re, shutil, signal, subprocess, time
here = pathlib.Path(__file__).resolve().parent; mod = here.parent; mc = pathlib.Path("/opt/mc"); jdk = pathlib.Path("/opt/jdk25/lib/jvm/bin")
ap = argparse.ArgumentParser(); ap.add_argument("out", type=pathlib.Path); ap.add_argument("scenes", nargs="*", default=["look"])
ap.add_argument("--shader", type=pathlib.Path); ap.add_argument("--extra", type=pathlib.Path, action="append", default=[], help="more mod jars, such as Sodium and Iris")
ap.add_argument("--pack", type=pathlib.Path, help="a folder with mods/ and packs/, to try the whole pack's server mods and data and resource packs")
ap.add_argument("--firing", default="200", help="ticks a firing takes"); ap.add_argument("--gui", default="2", help="GUI scale")
ap.add_argument("--size", default="1280x720"); ap.add_argument("--limit", type=int, default=300); ap.add_argument("--loader", default="/mnt/project-files/season-pictures/fabric-loader-0.20.1.jar")
a = ap.parse_args(); out = a.out.resolve(); shutil.rmtree(out, ignore_errors=True); (out / "mods").mkdir(parents=True)
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe")
for j in [*(mc / "cache").glob("fabric-api-*.jar"), mod.parent / "overrides/mods/elysium_pottery.jar", *a.extra]: shutil.copy(j, out / "mods")
if a.pack:
    for j in (a.pack / "mods").glob("*.jar"):
        if not any(out.glob(f"mods/{j.stem.split('-')[0]}*")) and not re.search("dynamic-fps|modernfix|^iris|chunks3|earthgen|elysium_earth", j.name): shutil.copy(j, out / "mods")
    for d in ("required_data", "required_resources"): shutil.copytree(a.pack / "packs", out / "global_packs" / d)
cls = out / ".bench"; cls.mkdir()
cp = (mc / "compile-client.cp").read_text().strip() + f":{out}/mods/elysium_pottery.jar"
subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:-classfile", "-d", cls, "-cp", cp, here / "Bench.java", here / "Uses.java", mod / "tools/Sheet.java", mod / "tools/Hands.java"], env=env).returncode and exit("did not compile")
(cls / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "potbench", "version": "1", "environment": "client", "entrypoints": {"client": ["Bench"]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/bench.jar", "-C", cls, "."], env=env).returncode and exit("did not compile")
(out / "options.txt").write_text('version:4903\nrenderDistance:3\nsimulationDistance:5\nmaxFps:260\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\nguiScale:' + a.gui + '\nonboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\nsoundCategory_master:0.0\n')
if a.shader:
    (out / "shaderpacks").mkdir(); shutil.copy(a.shader, out / "shaderpacks/s.zip"); (out / "config").mkdir(); (out / "config/iris.properties").write_text("shaderPack=s.zip\nenableShaders=true\nmaxShadowRenderDistance=8\n")
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n"); env["ALSOFT_CONF"] = str(out / "alsoft.conf")
jars = lambda d: [str(p) for p in sorted(d.rglob("*.jar")) if not re.search("osx|aarch_64|^fabric-loader", p.name)]
w, h = a.size.split("x"); t = time.time()
with open(out / "client.log", "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-n", str(100 + os.getpid() % 800), "-s", f"-screen 0 {w}x{h}x24", jdk / "java", "-Xmx5G" if a.pack else "-Xmx3G", f"-Dbench={','.join(a.scenes)}", f"-Delysium.pottery.firing={a.firing}", f"-Dbench.brief={str(a.shader is not None).lower()}", "-cp",
                          ":".join([a.loader, *jars(mc / "libs"), *jars(mc / "clientlibs"), *jars(mc / "bundle/META-INF/libraries"), str(mc / "minecraft-client.jar")]),
                          "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Potter", "--gameDir", str(out),
                          "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", w, "--height", h], cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    while p.poll() is None and time.time() - t < a.limit and "Incompatible mods found" not in (out / "client.log").read_text(errors="replace"): time.sleep(1)
    if p.poll() is None: os.killpg(p.pid, signal.SIGKILL)
log = (out / "client.log").read_text(errors="replace").splitlines()
print(f"{time.time() - t:.0f} s"); print("\n".join(l[l.index("[bench]"):] for l in log if "[bench]" in l))
print("\n".join(l[:250] for l in log if re.search(r"pottery.*(rror|xception|missing|nable)|InvalidInj|Mixin apply|Incompatible|^\s+at dev\.elysium|Caused by|rror compil", l))[:3000])
