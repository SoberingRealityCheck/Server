#!/usr/bin/env python3
"""Runs Rejoin.java in the real client: rejoin.py OUT SABLE_JAR [MORE_JARS...]. About a minute. Needs /opt/mc, LIBS (see run.py) and xvfb.
Leave elysium_walkers.jar out to see the fault. REJOIN holds more JVM options:
-Drejoin.seat=true       Create's seat; give the Create Aeronautics and Create Fly jars instead of SABLE_JAR, and ART=the official release jar
-Drejoin.in=DIMENSION,Y  in a cubic dimension; add chunks3.jar and its test mod"""
import json, os, pathlib, shutil, signal, subprocess, sys, time
here = pathlib.Path(__file__).resolve().parent
mc, jdk, libs = pathlib.Path("/opt/mc"), pathlib.Path("/opt/jdk25/lib/jvm/bin"), pathlib.Path(os.environ.get("LIBS", pathlib.Path.home() / "w/libs20"))
out, mods = pathlib.Path(sys.argv[1]).resolve(), [pathlib.Path(p).resolve() for p in sys.argv[2:]]
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", ALSOFT_CONF=str(out / "alsoft.conf"))
shutil.rmtree(out, ignore_errors=True)
classes = out / ".test"; classes.mkdir(parents=True); (out / "mods").mkdir()
cp = ":".join([(mc / "compile-client.cp").read_text().strip(), *map(str, mods), os.environ.get("SABLE", "")])
if subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:-classfile", "-d", classes, "-cp", cp, here / "Rejoin.java"], env=env).returncode: sys.exit("does not compile")
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "walkers_rejoin", "version": "1", "entrypoints": {"client": ["Rejoin"]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/rejoin.jar", "-C", classes, "."], check=True, env=env)
for jar in [*mods, next((mc / "cache").glob("fabric-api-*.jar"))]: shutil.copy(jar, out / "mods")
if os.environ.get("ART"): (out / "aeronautics-assets").mkdir(); shutil.copy(os.environ["ART"], out / "aeronautics-assets")
(out / "options.txt").write_text('version:4903\nrenderDistance:8\nmaxFps:30\nenableVsync:false\npauseOnLostFocus:false\nonboardAccessibility:false\nnarrator:0\ntutorialStep:none\n')
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n")
jars = [str(p) for d in (libs, mc / "clientlibs", mc / "bundle/META-INF/libraries") for p in sorted(d.rglob("*.jar")) if "osx" not in p.name and "aarch_64" not in p.name]
with open(out / "client.log", "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-s", "-screen 0 640x360x24", jdk / "java", "-Xmx3G", *os.environ.get("REJOIN", "").split(), "-cp", ":".join(jars + [str(mc / "minecraft-client.jar")]), "net.fabricmc.loader.impl.launch.knot.KnotClient",
                          "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Tester", "--gameDir", str(out), "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", "640", "--height", "360"],
                         cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    try: p.wait(180)
    except subprocess.TimeoutExpired: os.killpg(p.pid, signal.SIGKILL); p.wait()
lines = (out / "client.log").read_text(errors="replace").splitlines()
print("\n".join(l[l.index("[rejoin]"):] if "[rejoin]" in l else l[:200] for l in lines if "[rejoin]" in l or "Failed to handle packet" in l) or "\n".join(lines[-20:]))
sys.exit(0 if any("[rejoin] RESULT PASS" in l for l in lines) else 1)
