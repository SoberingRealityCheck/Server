#!/usr/bin/env python3
"""Runs Trial.java on a throwaway dedicated server: run.py JAR SABLE_JAR [MORE_JARS...]. Needs /opt/mc and LIBS (Fabric Loader 0.20.1 and its libraries). SAVE=1 also stops the server in mid-stride and starts it again."""
import json, os, pathlib, shutil, subprocess, sys, tempfile
here = pathlib.Path(__file__).resolve().parent
mc, jdk, libs = pathlib.Path("/opt/mc"), pathlib.Path("/opt/jdk25/lib/jvm/bin"), pathlib.Path(os.environ.get("LIBS", pathlib.Path.home() / "w/libs20"))
test = os.environ.get("TEST", "Trial")  # or Hands, Weight, Menagerie
mods = [pathlib.Path(p).resolve() for p in sys.argv[1:]]
work = pathlib.Path(tempfile.mkdtemp(prefix="walkers-"))
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
classes = work / "classes"; classes.mkdir()
cp = ":".join([(mc / "compile-client.cp").read_text().strip(), *map(str, mods), os.environ.get("SABLE", "")])
if subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:-classfile", "-d", classes, "-cp", cp, *sorted({here / "Trial.java", here / "Zoo.java", here / f"{test}.java"})], env=env, stderr=None).returncode: sys.exit("does not compile")
(classes / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "walkers_trial", "version": "1", "entrypoints": {"main": [test]}}))
server = work / "server"; (server / "mods").mkdir(parents=True)
subprocess.run([jdk / "jar", "cf", server / "mods/trial.jar", "-C", classes, "."], check=True, env=env)
for jar in [*mods, next((mc / "cache").glob("fabric-api-*.jar"))]: shutil.copy(jar, server / "mods")
(server / "eula.txt").write_text("eula=true\n")
(server / "server.properties").write_text(f"online-mode=false\nlevel-type=minecraft\\:flat\nserver-port={os.environ.get('PORT', 25591)}\nserver-ip=127.0.0.1\npause-when-empty-seconds=-1\nmax-tick-time=-1\ngenerate-structures=false\nspawn-protection=0\n")
bundle = mc / "bundle/META-INF"
path = ":".join(str(j) for d in (libs, bundle / "libraries") for j in sorted(d.rglob("*.jar")))
def run(log, *more):
  with open(log, "w") as f:
    subprocess.run([jdk / "java", "-Xmx3G", *os.environ.get("TRIAL", "").split(), *more, f"-Dfabric.gameJarPath={bundle / 'versions/26.2/server-26.2.jar'}", "-cp", path, "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"],
                   cwd=server, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=env, timeout=400)
  lines = log.read_text(errors="replace").splitlines()
  print("\n".join(l[l.index("[trial]"):] for l in lines if "[trial]" in l) or "\n".join(lines[-40:]))
  bad = [l[:260] for l in lines if "xception" in l or "/ERROR" in l or "\tat dev.elysium" in l]
  print("\n".join(bad[:15])); print(log)
  return any("RESULT PASS" in l for l in lines)
if os.environ.get("SAVE"): ok = run(work / "server.log", "-Dtrial.save=1") and run(work / "again.log", "-Dtrial.save=2")
else: ok = run(work / "server.log")
sys.exit(0 if ok else 1)
