#!/usr/bin/env python3
"""Runs Film.java in the real client: film.py OUT JAR SABLE_JAR [MORE_JARS...]. Needs /opt/mc, LIBS (see run.py) and xvfb. SHADER=ZIP turns a shader pack on. Leaves pictures in OUT/screenshots."""
import json, os, pathlib, re, shutil, signal, subprocess, sys, time
here = pathlib.Path(__file__).resolve().parent
mc, jdk, libs = pathlib.Path("/opt/mc"), pathlib.Path("/opt/jdk25/lib/jvm/bin"), pathlib.Path(os.environ.get("LIBS", pathlib.Path.home() / "w/libs20"))
main = os.environ.get("MAIN", "Film")
out, mods = pathlib.Path(sys.argv[1]).resolve(), [pathlib.Path(p).resolve() for p in sys.argv[2:]]
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS=os.environ.get("LP_NUM_THREADS", "4"))
shutil.rmtree(out, ignore_errors=True)
classes = out / ".film"; classes.mkdir(parents=True); (out / "mods").mkdir()
cp = ":".join([(mc / "compile-client.cp").read_text().strip(), *map(str, mods), os.environ.get("SABLE", "")])
if subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:-classfile", "-d", classes, "-cp", cp, *[here / f"{n}.java" for n in ([main, "Trial", "Zoo", "Course"] if main == "Film" else [main])]], env=env).returncode: sys.exit("does not compile")
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "walkers_film", "version": "1", "entrypoints": {"client": [main]}}))
subprocess.run([jdk / "jar", "cf", out / "mods/film.jar", "-C", classes, "."], check=True, env=env)
for jar in [*mods, next((mc / "cache").glob("fabric-api-*.jar"))]: shutil.copy(jar, out / "mods")
(out / "options.txt").write_text('version:4903\nrenderDistance:7\nsimulationDistance:7\nmaxFps:60\nenableVsync:false\nrenderClouds:"false"\npauseOnLostFocus:false\nguiScale:2\nonboardAccessibility:false\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\n')
(out / "alsoft.conf").write_text("[general]\ndrivers=null\n"); env["ALSOFT_CONF"] = str(out / "alsoft.conf")
jars = [str(p) for d in (libs, mc / "clientlibs", mc / "bundle/META-INF/libraries") for p in sorted(d.rglob("*.jar")) if "osx" not in p.name and "aarch_64" not in p.name]
if os.environ.get("SHADER"):  # a shader pack; give the Iris and Sodium jars as MORE_JARS
    (out / "shaderpacks").mkdir(); shutil.copy(os.environ["SHADER"], out / "shaderpacks/pack.zip"); (out / "config").mkdir(exist_ok=True)
    (out / "config/iris.properties").write_text("enableShaders=true\nshaderPack=pack.zip\n")
start = time.time()
with open(out / "client.log", "w") as f:
    p = subprocess.Popen(["xvfb-run", "-a", "-s", "-screen 0 1280x720x24", jdk / "java", "-Xmx4G", *os.environ.get("FILM", "").split(), "-cp", ":".join(jars + [str(mc / "minecraft-client.jar")]), "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0",
                          "--userType", "legacy", "--username", "Film", "--gameDir", str(out), "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", "1280", "--height", "720"], cwd=out, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, start_new_session=True)
    while p.poll() is None and time.time() - start < int(os.environ.get("SECONDS_AT_MOST", 200)): time.sleep(0.5)
    if p.poll() is None: os.killpg(p.pid, signal.SIGKILL); p.wait()
lines = (out / "client.log").read_text(errors="replace").splitlines()
print(f"{time.time() - start:.0f} s"); print("\n".join(l[l.index("[film]"):] for l in lines if "[film]" in l))
print("\n".join([l[:260] for l in lines if re.search(r"elysium|Exception|Incompatible|requires", l) and "ggdrasil" not in l and "[film]" not in l][:14]))
