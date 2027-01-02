"""Builds a trial mod and runs it on a throwaway dedicated server. Needs /opt/mc and Java 25, like the render rig.

    python3 minecraft/elysium-netherlife/test/run.py                 what the great roots' creatures do (Trial.java, a flat world)
    ... run.py Regions                                               what all the others do (Regions.java)
    ... run.py Living                                                the living roots, and how the great roots' creatures meet (Living.java)
    ... run.py Census --server DIR --jvm=-Dcensus=x,y,z;...          who spawns in the real Nether (Census.java, on a copy of the
                                                                     server folder experiments/playable/run.py made)
"""
import argparse, json, os, pathlib, shutil, subprocess, sys, tempfile

ap = argparse.ArgumentParser(); ap.add_argument("what", nargs="?", default="Trial"); ap.add_argument("--server", type=pathlib.Path); ap.add_argument("--jvm", default="")
a = ap.parse_args()
here = pathlib.Path(__file__).resolve().parent
mc = pathlib.Path("/opt/mc")
jdk = pathlib.Path("/opt/jdk25/lib/jvm/bin")
mod = here.parents[1] / "overrides/mods/elysium_netherlife.jar"
work = pathlib.Path(tempfile.mkdtemp(prefix="netherlife-"))
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")

classes = work / "classes"
classes.mkdir()
cp = (mc / "compile-client.cp").read_text().strip() + ":" + str(mod)
subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-Xlint:-classfile", "-sourcepath", here, "-d", classes, "-cp", cp, here / f"{a.what}.java"], check=True, env=env)
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "netherlife_trial", "version": "1", "entrypoints": {"main": [a.what]}}))
server = work / "server"
if a.server:
    shutil.copytree(a.server, server, ignore=shutil.ignore_patterns("session.lock", "earthtest.jar", "fabric-api*", "elysium_netherlife.jar", "logs"))
else: (server / "mods").mkdir(parents=True)
subprocess.run([jdk / "jar", "cf", server / "mods/trial.jar", "-C", classes, "."], check=True, env=env)
for jar in (mod, next((mc / "cache").glob("fabric-api-*.jar"))):
    shutil.copy(jar, server / "mods")
(server / "eula.txt").write_text("eula=true\n")
if not a.server: (server / "server.properties").write_text("online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25591\nserver-ip=127.0.0.1\n"
                                          "pause-when-empty-seconds=-1\nmax-tick-time=-1\ngenerate-structures=false\n")
bundle = mc / "bundle/META-INF"
loader = max([*(mc / "cache").glob("fabric-loader-*.jar"), *(mc / "libs").glob("fabric-loader-*.jar")], key=lambda j: j.name)
path = ":".join(str(j) for d in (mc / "libs", bundle / "libraries") for j in sorted(d.rglob("*.jar")) if "fabric-loader" not in j.name)
log = work / "server.log"
with open(log, "w") as f:
    subprocess.run([jdk / "java", "-Xmx5G" if a.server else "-Xmx2G", *a.jvm.split(), f"-Dfabric.gameJarPath={bundle / 'versions/26.2/server-26.2.jar'}", "-cp", f"{loader}:{path}",
                    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"], cwd=server, stdout=f, stderr=subprocess.STDOUT,
                   stdin=subprocess.DEVNULL, env=env, timeout=1500)
lines = log.read_text(errors="replace").splitlines()
print("\n".join(l[l.index("[trial]"):] for l in lines if "[trial]" in l) or "\n".join(lines[-30:]))
print(log)
sys.exit(0 if any("RESULT PASS" in l for l in lines) else 1)
