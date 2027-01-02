#!/usr/bin/env python3
"""A dedicated server and two clients with this mod and the painting mod: duo.py OUT PAINTING_MOD_JAR. About a minute and a half."""
import json, os, pathlib, re, shutil, signal, subprocess, sys, time
here = pathlib.Path(__file__).resolve().parent; mc = pathlib.Path("/opt/mc"); jdk = pathlib.Path("/opt/jdk25/lib/jvm/bin"); loader = os.environ.get("FABRIC_LOADER", "/mnt/project-files/season-pictures/fabric-loader-0.20.1.jar")
out = pathlib.Path(sys.argv[1]).resolve(); shutil.rmtree(out, ignore_errors=True)
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="1")
ours = here.parents[1] / "overrides/mods/elysium_pottery.jar"; mods = [next((mc / "cache").glob("fabric-api-*.jar")), ours, pathlib.Path(sys.argv[2])]
for who, main in (("server", "Server"), ("a", "Client"), ("b", "Client")):
    d = out / who; (d / "mods").mkdir(parents=True); c = d / "cls"; c.mkdir()
    for m in mods: shutil.copy(m, d / "mods")
    subprocess.run([jdk / "javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:none", "-d", c, "-cp", (mc / "compile-client.cp").read_text().strip() + f":{ours}", here / f"duo/{main}.java"], env=env, check=True)
    (c / "fabric.mod.json").write_text(json.dumps({"schemaVersion": 1, "id": "duo", "version": "1", "entrypoints": {"main" if who == "server" else "client": [main]}}))
    subprocess.run([jdk / "jar", "cf", d / "mods/duo.jar", "-C", c, "."], env=env, check=True)
    (d / "options.txt").write_text('version:4903\nrenderDistance:2\nmaxFps:15\npauseOnLostFocus:false\nguiScale:2\nonboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\ntutorialStep:none\ninactivityFpsLimit:"afk"\nsoundCategory_master:0.0\n')
    (d / "alsoft.conf").write_text("[general]\ndrivers=null\n")
(out / "server/eula.txt").write_text("eula=true"); (out / "server/server.properties").write_text("online-mode=false\nserver-port=25571\nlevel-type=minecraft\\:flat\ngamemode=survival\ndifficulty=peaceful\nview-distance=3\nspawn-protection=0\nenforce-secure-profile=false\nmax-tick-time=-1\n")
jars = lambda *ds: [str(p) for d in ds for p in sorted((mc / d).rglob("*.jar")) if not re.search("osx|aarch_64|^fabric-loader", p.name)]
def start(who, cmd): return subprocess.Popen(cmd, cwd=out / who, stdout=open(out / who / "log.txt", "w"), stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, env=dict(env, ALSOFT_CONF=str(out / who / "alsoft.conf")), start_new_session=True)
log = lambda who: (out / who / "log.txt").read_text(errors="replace")
run = [start("server", [jdk / "java", "-Xmx2G", f"-Dfabric.gameJarPath={mc}/bundle/META-INF/versions/26.2/server-26.2.jar", "-cp", ":".join([loader, *jars("libs", "bundle/META-INF/libraries")]), "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"])]
t = time.time()
while "Done (" not in log("server") and time.time() - t < 90 and run[0].poll() is None: time.sleep(1)
for i, who in enumerate("ab"):
    run.append(start(who, ["xvfb-run", "-a", "-n", str(300 + os.getpid() % 300 + 300 * i), "-s", "-screen 0 854x480x24", jdk / "java", "-Xmx2G", "-cp", ":".join([loader, *jars("libs", "clientlibs", "bundle/META-INF/libraries"), str(mc / "minecraft-client.jar")]), "net.fabricmc.loader.impl.launch.knot.KnotClient",
        "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", f"Potter_{who}", "--gameDir", str(out / who), "--assetsDir", str(mc / "assets"), "--assetIndex", "26.2-32", "--width", "854", "--height", "480", "--quickPlayMultiplayer", "localhost:25571"]))
while run[0].poll() is None and time.time() - t < 170: time.sleep(1)
for p in run:
    if p.poll() is None: os.killpg(p.pid, signal.SIGKILL)
print(f"{time.time() - t:.0f} s")
for who in ("server", "a", "b"):
    for l in log(who).splitlines():
        if "[duo]" in l or re.search(r"pottery.*(rror|xception)|at dev\.elysium|Incompatible|lost connection|FATAL", l): print(who, l[l.find("[duo]") if "[duo]" in l else 0:][:300])
