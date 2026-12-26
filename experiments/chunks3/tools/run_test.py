#!/usr/bin/env python3
"""Boot-check the Chunks3 port on a dedicated server, then screenshot it in the real client.

usage: run_test.py [--out DIR] [--stage server|client|all] [--stub] [--no-build] [--shots FILE]

Needs /opt/mc and /opt/jdk25 (render-loop/mc-cache/setup.sh); the client stage also needs xvfb.
server: two boots of the same new world. "write" loads every mixin target, generates cubes,
        edits them and saves; "verify" checks the edits after the restart.
client: opens a copy of that world, enters chunks3test:highlands, saves screenshots near and far.
--stub  tests the harness alone, with neither Chunks3 nor the engine classes.
Everything runs under DIR (default /tmp/chunks3-test), which is recreated by the server stage.
"""
import argparse, json, os, pathlib, shutil, subprocess, sys, time

HERE = pathlib.Path(__file__).resolve().parent.parent
MC = pathlib.Path("/opt/mc")
JAVA = "/opt/jdk25/lib/jvm/bin/java"
FAPI = MC / "cache/fabric-api-0.161.0+26.2.jar"
# Log text that means trouble even if the check itself passed.
BAD = ("MixinApplyError", "InvalidInjectionException", "Mixin apply for mod chunks3", "Mixin apply failed",
       "@Mixin target", "[chunks3/]: Could not")
ENV = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
# Extra JVM flags for both game runs, such as -Dchunks3test.teton=DIR.
JVM = os.environ.get("C3_JVM", "").split()
# Window size, such as C3_SIZE=640x360 for quicker frames; C3_TIMEOUT is the client's limit in seconds.
WIDTH, HEIGHT = os.environ.get("C3_SIZE", "1280x720").split("x")


def jars(folder):
    return [str(p) for p in sorted(folder.rglob("*.jar"))]


def install_mods(game, mods):
    target = game / "mods"
    shutil.rmtree(target, ignore_errors=True)
    target.mkdir(parents=True)
    for m in mods:
        shutil.copy(m, target)


def run(command, cwd, log, timeout, env=ENV):
    """Runs to completion with output in log; on timeout the whole process group is killed."""
    start = time.time()
    with open(log, "w") as f:
        process = subprocess.Popen(command, cwd=cwd, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                   env=env, start_new_session=True)
        try:
            code = process.wait(timeout)
        except subprocess.TimeoutExpired:
            code = "timeout"
        finally:
            if process.poll() is None:
                os.killpg(process.pid, 9)
                process.wait()
    print(f"  exit {code} after {time.time() - start:.0f} s, log {log}")
    return code


def complaints(log):
    lines = pathlib.Path(log).read_text(errors="replace").splitlines()
    return [l for l in lines if any(b in l for b in BAD)]


def report(log):
    lines = pathlib.Path(log).read_text(errors="replace").splitlines()
    for line in lines:
        if "[c3test]" in line:
            print("   ", line[line.index("[c3test]"):])
    bad = complaints(log)
    for line in bad[:10]:
        print("  BAD", line[:300])
    return bad


def server_stage(out, mods, stub):
    server = out / "server"
    shutil.rmtree(server, ignore_errors=True)
    install_mods(server, mods)
    (server / "eula.txt").write_text("eula=true\n")
    (server / "server.properties").write_text(
        f"online-mode=false\nlevel-name=world\nlevel-seed={os.environ.get('C3_SEED', 'chunks3')}\nserver-port=25599\nserver-ip=127.0.0.1\n"
        "view-distance=8\nsimulation-distance=6\nspawn-protection=0\npause-when-empty-seconds=-1\n"
        "max-tick-time=-1\ngamemode=creative\n")
    bundle = MC / "bundle/META-INF"
    classpath = ":".join(jars(MC / "libs") + jars(bundle / "libraries"))
    for check in ("write", "verify"):
        print(f"server boot: {check}")
        log = out / f"server-{check}.log"
        code = run([JAVA, "-Xmx4G", *JVM, f"-Dchunks3test.check={check}",
                    f"-Dfabric.gameJarPath={bundle / 'versions/26.2/server-26.2.jar'}", "-cp", classpath,
                    "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"], server, log, 600)
        bad = report(log)
        text = log.read_text(errors="replace")
        if code != 0 or "RESULT PASS" not in text or bad:
            errors = [l for l in text.splitlines() if "ERROR" in l or "Exception" in l or "Incompatible" in l]
            print("\n".join(errors[:20]))
            sys.exit(f"FAIL: server {check} boot (see {log})")
        if check == "write" and not stub:
            regions = sorted(server.glob("world/**/cubes/r.*.nbt"))
            if not regions:
                sys.exit("FAIL: no cube region files under the world after save")
            print(f"  {len(regions)} cube region files, e.g. {regions[0].relative_to(server)}")
    print("server stage PASS")


def client_stage(out, mods, shots_file):
    world = out / "server/world"
    if not world.is_dir():
        sys.exit("no server world yet: run the server stage first")
    if not shutil.which("xvfb-run"):
        sys.exit("xvfb-run missing: apt-get install -y xvfb")
    client = out / "client"
    shutil.rmtree(client, ignore_errors=True)
    # C3_CLIENT_MODS: extra jars for the client only; C3_CLIENT_FILES: a folder copied into its game directory.
    install_mods(client, mods + os.environ.get("C3_CLIENT_MODS", "").split())
    if os.environ.get("C3_CLIENT_FILES"):
        shutil.copytree(os.environ["C3_CLIENT_FILES"], client, dirs_exist_ok=True)
    shutil.copytree(world, client / "saves/c3test", ignore=shutil.ignore_patterns("session.lock"))
    (client / "options.txt").write_text(
        "version:4903\nrenderDistance:10\nsimulationDistance:6\nmaxFps:30\nenableVsync:false\nrenderClouds:\"false\"\n"
        "pauseOnLostFocus:false\nonboardAccessibility:false\nskipMultiplayerWarning:true\nnarrator:0\n"
        "soundCategory_master:0.0\ntutorialStep:none\ninactivityFpsLimit:\"afk\"\n"
        # C3_FOV: vertical field of view in degrees, to match a photo's lens (the game's own setting goes from 30 to 110).
        f"fov:{(float(os.environ.get('C3_FOV', '70')) - 70) / 40}\n")
    shots = json.loads(pathlib.Path(shots_file).read_text())
    spec = client / "shots.json"
    spec.write_text(json.dumps({"out": str(client), "timeout_s": int(os.environ.get("C3_SHOT_TIMEOUT", "240")), "shots": shots}, indent=1))
    bundle = MC / "bundle/META-INF"
    libraries = [j for j in jars(bundle / "libraries") if "osx" not in j and "aarch_64" not in j]
    classpath = ":".join(jars(MC / "libs") + jars(MC / "clientlibs") + libraries + [str(MC / "minecraft-client.jar")])
    env = dict(ENV, LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="4")
    print("client run")
    log = out / "client.log"
    code = run(["xvfb-run", "-a", "-s", "-screen 0 1280x720x24", JAVA, "-Xmx6G", *JVM, f"-Dchunks3test.shots={spec}",
                "-cp", classpath, "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2",
                "--accessToken", "0", "--userType", "legacy", "--username", "Camera", "--gameDir", str(client),
                "--assetsDir", str(MC / "assets"), "--assetIndex", "26.2-32", "--width", WIDTH, "--height", HEIGHT,
                "--quickPlaySingleplayer", "c3test"], client, log, int(os.environ.get("C3_TIMEOUT", "1800")), env)
    bad = report(log)
    images = client / "screenshots"
    contact_sheet(images, [s["name"] for s in shots], out / "contact.jpg")
    done = (client / "DONE").read_text() if (client / "DONE").exists() else ""
    missing = [s["name"] for s in shots if not (images / f"{s['name']}.png").exists()]
    if code != 0 or not done or "FAIL" in done or "TIMEOUT" in done or missing or bad:
        sys.exit(f"FAIL: client run (missing shots: {missing or 'none'}; see {log} and {images})")
    print(f"client stage PASS: look at {out / 'contact.jpg'} (a pass does not say the pictures are right)")


def contact_sheet(folder, names, out):
    found = [(n, folder / f"{n}.png") for n in names if (folder / f"{n}.png").exists()]
    if not found:
        return
    try:
        from PIL import Image, ImageDraw
    except ImportError:
        print(f"  no Pillow, so no contact sheet; shots are in {folder}")
        return
    sheet = Image.new("RGB", (1920, 360 * ((len(found) + 2) // 3)), (20, 20, 20))
    draw = ImageDraw.Draw(sheet)
    for i, (name, path) in enumerate(found):
        x, y = i % 3 * 640, i // 3 * 360
        sheet.paste(Image.open(path).convert("RGB").resize((640, 360)), (x, y))
        draw.rectangle([x, y, x + 8 * len(name) + 10, y + 18], fill=(0, 0, 0))
        draw.text((x + 5, y + 3), name, fill=(255, 255, 255))
    sheet.save(out, quality=88)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", default="/tmp/chunks3-test")
    ap.add_argument("--stage", choices=("server", "client", "all"), default="all")
    ap.add_argument("--stub", action="store_true")
    ap.add_argument("--no-build", action="store_true")
    ap.add_argument("--shots", default=str(HERE / "test/shots.json"))
    a = ap.parse_args()
    out = pathlib.Path(a.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    test_jar = out / ("chunks3test-stub.jar" if a.stub else "chunks3test.jar")
    if not a.no_build:
        if not a.stub:
            subprocess.run([sys.executable, str(HERE / "build.py")], check=True)
        subprocess.run([str(HERE / "tools/build_test_mod.sh"), str(test_jar)] + (["--stub"] if a.stub else []), check=True)
    mods = [FAPI, test_jar] + ([] if a.stub else [HERE / ".build/chunks3.jar"])
    if a.stage in ("server", "all"):
        server_stage(out, mods, a.stub)
    if a.stage in ("client", "all"):
        client_stage(out, mods, a.shots)


if __name__ == "__main__":
    main()
