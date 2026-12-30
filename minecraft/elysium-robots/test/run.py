"""Builds the trial mod and runs it on a throwaway dedicated server. Needs /opt/mc and Java 25, like the render rig.

    python3 minecraft/elysium-robots/test/run.py
"""
import json, os, pathlib, shutil, subprocess, sys, tempfile

here = pathlib.Path(__file__).resolve().parent
mc = pathlib.Path("/opt/mc")
jdk = pathlib.Path(os.environ.get("JAVA_HOME", "/opt/jdk25/lib/jvm")) / "bin"
mod = here.parents[1] / "overrides/mods/elysium_robots.jar"
work = pathlib.Path(tempfile.mkdtemp(prefix="robots-"))
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")

classes = work / "classes"
classes.mkdir()
cp = (mc / "compile-client.cp").read_text().strip() + ":" + str(mod)
if subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-Xlint:-classfile", "-d", classes, "-cp", cp, here / "Trial.java"], env=env).returncode: sys.exit("does not compile")
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "robots_trial", "version": "1", "entrypoints": {"main": ["Trial"]}}))
server = work / "server"
(server / "mods").mkdir(parents=True)
subprocess.run([jdk / "jar", "cf", server / "mods/trial.jar", "-C", classes, "."], check=True, env=env)
for jar in (mod, next((mc / "cache").glob("fabric-api-*.jar"))):
    shutil.copy(jar, server / "mods")
(server / "eula.txt").write_text("eula=true\n")
(server / "server.properties").write_text("online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25591\nserver-ip=127.0.0.1\n"
                                          "pause-when-empty-seconds=-1\nmax-tick-time=-1\ngenerate-structures=false\n")
bundle = mc / "bundle/META-INF"
loader = max([*(mc / "cache").glob("fabric-loader-*.jar"), *(mc / "libs").glob("fabric-loader-*.jar")], key=lambda j: j.name)
path = ":".join(str(j) for d in (mc / "libs", bundle / "libraries") for j in sorted(d.rglob("*.jar")) if "fabric-loader" not in j.name)
log = work / "server.log"
with open(log, "w") as f:
    subprocess.run([jdk / "java", "-Xmx2G", f"-Dfabric.gameJarPath={bundle / 'versions/26.2/server-26.2.jar'}", "-cp", f"{loader}:{path}",
                    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"], cwd=server, stdout=f, stderr=subprocess.STDOUT,
                   stdin=subprocess.DEVNULL, env=env, timeout=400)
lines = log.read_text(errors="replace").splitlines()
print("\n".join(l[l.index("[trial]"):] for l in lines if "[trial]" in l) or "\n".join(lines[-30:]))
print(log)
sys.exit(0 if any("RESULT PASS" in l for l in lines) else 1)
