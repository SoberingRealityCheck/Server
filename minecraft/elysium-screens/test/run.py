#!/usr/bin/env python3
"""Photograph every screen in SCRIPT with the whole pack.  run.py LAYOUT SCRIPT OUT [--without]

LAYOUT is what experiments/playable/assemble.py --client-only wrote. --without leaves our elysium-screens pack out (for a "before").
Other folders to put over the layout's: --pack DIR (into required_resources), --mod JAR. Needs /opt/mc, Java 25, xvfb.
"""
import argparse, json, os, pathlib, re, shutil, signal, subprocess, time

here = pathlib.Path(__file__).resolve().parent; mc = pathlib.Path("/opt/mc"); jdk = pathlib.Path("/opt/jdk25/lib/jvm/bin")
ap = argparse.ArgumentParser()
for n in ("layout", "script", "out"): ap.add_argument(n, type=pathlib.Path)
ap.add_argument("--without", action="store_true"); ap.add_argument("--pack", type=pathlib.Path, action="append", default=[]); ap.add_argument("--mod", type=pathlib.Path, action="append", default=[])
ap.add_argument("--loader", default="/mnt/project-files/season-pictures/fabric-loader-0.20.1.jar"); ap.add_argument("--limit", type=int, default=420); ap.add_argument("--scale", default="2"); ap.add_argument("--size", default="960x600")
a = ap.parse_args(); out = a.out.resolve()
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="2")
shutil.rmtree(out, ignore_errors=True); shutil.copytree(a.layout / "client/files", out); (out / "mods").mkdir()
for j in (a.layout / "client/mods").glob("*.jar"):
    if not re.search(r"dynamic-fps|modernfix|^iris|^gla-|chunks3|earthgen|elysium_earth|better-clouds", j.name, re.I): os.link(j, out / "mods" / j.name)
packs = out / "global_packs/required_resources"
ours = here.parents[1] / "client-overrides/global_packs/required_resources/elysium-screens"
shutil.rmtree(packs / ours.name, ignore_errors=True)
for p in ([] if a.without else [ours]) + a.pack: shutil.copytree(p, packs / p.name)
for j in a.mod: (out / "mods" / j.name).unlink(missing_ok=True); shutil.copy(j, out / "mods" / j.name)
jars = lambda d: [str(p) for p in sorted(d.rglob("*.jar")) if not re.search("osx|aarch_64|^fabric-loader", p.name)]
cls = out / ".tour"; cls.mkdir()
cp = ":".join([(mc / "compile-client.cp").read_text().strip(), *jars(out / "mods")])
subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:-classfile", "-d", cls, "-cp", cp, here / "ScreenTour.java"], check=True, env=env)
(cls / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "screentour", "version": "1", "environment": "client", "entrypoints": {"client": ["ScreenTour"]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/tour.jar", "-C", cls, "."], check=True, env=env)
(out / "options.txt").write_text(f'version:4903\nrenderDistance:2\nsimulationDistance:5\nmaxFps:30\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\nguiScale:{a.scale}\nonboardAccessibility:false\n'
                                 'skipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\nsoundCategory_master:0.0\n')
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n"); env["ALSOFT_CONF"] = str(out / "alsoft.conf")
w, h = a.size.split("x"); t = time.time()
with open(out / "client.log", "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-s", f"-screen 0 {w}x{h}x24", jdk / "java", "-Xmx5G", f"-Dtour.script={a.script.resolve()}", "-cp",
                          ":".join([a.loader, *jars(mc / "libs"), *jars(mc / "clientlibs"), *jars(mc / "bundle/META-INF/libraries"), str(mc / "minecraft-client.jar")]),
                          "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Tour", "--gameDir", str(out),
                          "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", w, "--height", h], cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    while p.poll() is None and time.time() - t < a.limit:
        time.sleep(1)
        if "Incompatible mods found" in (out / "client.log").read_text(errors="replace")[:200000]: break
    if p.poll() is None: os.killpg(p.pid, signal.SIGKILL)
log = (out / "client.log").read_text(errors="replace").splitlines()
print(f"{time.time() - t:.0f} s"); print("\n".join(l[l.index("[tour]"):] for l in log if "[tour]" in l))
print("\n".join(l[:250] for l in log if re.search(r"elysium-screens|InvalidInj|Mixin apply|Incompatible|requires", l))[:3000])
