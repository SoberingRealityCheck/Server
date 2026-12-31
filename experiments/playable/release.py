#!/usr/bin/env python3
"""Make a release of the 1:1 world from the sources as they stand, and put it on the live server.

usage: release.py [--shader ILLUMINATE.zip --intel-shader INTELLUMINATE.zip] [--world NAME] [--deploy] [--friends PUBLISH.py] [--notes TEXT]

Without --deploy it only prepares: compiles, lays out the server and the client, fills the server's image folder and packs the
friends' file. With --deploy it also deploys and wakes the server, and publishes the friends' file with --friends (publish.py of
the download page). Steps that don't need each other run side by side, and every step says how long it took.
Both shaders are built in one Illuminate checkout, with tools/build.py --better-night and tools/build_intelluminate.py.
--world picks a new world; without it the present one goes on. A failed step stops the release, and the last version stays live
unless the deploy itself had begun. Every release has a number, which the server and the friends' pack both hold: the server turns
away a pack with a lower one, and that pack then offers --notes and the update. Clay's profile on the Mac has to change with the
server: its Update button does it, or tell whoever swaps it to take the pack's config/elysium-update along with the jars.
"""
import argparse, concurrent.futures, io, json, pathlib, re, subprocess, sys, time, zipfile

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[1]
FILES = pathlib.Path("/mnt/project-files/playable-1to1")
CONFIG = REPO / "cloudflare/game/wrangler.jsonc"

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("--shader", type=pathlib.Path)
ap.add_argument("--intel-shader", type=pathlib.Path)
ap.add_argument("--world")
ap.add_argument("--deploy", action="store_true")
ap.add_argument("--friends", type=pathlib.Path)
ap.add_argument("--notes", default="", help="what is new, in a sentence or two for players")
ap.add_argument("--out", type=pathlib.Path, default=pathlib.Path("/tmp/release"))
a = ap.parse_args()
if a.shader and not a.intel_shader:
    ap.error("--shader needs --intel-shader: players on an Intel Mac pick that one")
began = time.time()


def step(name, *command, cwd=REPO):
    start = time.time()
    done = subprocess.run([str(c) for c in command], cwd=cwd, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(f"{time.time() - start:5.0f} s  {name}", flush=True)
    if done.returncode:
        sys.exit(f"{name} failed:\n" + done.stdout[-3000:])
    return done.stdout


def contents(jar):
    return {i.filename: i.CRC for i in zipfile.ZipFile(io.BytesIO(jar)).infolist()}


def together(*jobs):
    with concurrent.futures.ThreadPoolExecutor() as pool:
        for job in [pool.submit(j) for j in jobs]:
            job.result()


text = CONFIG.read_text()
world = re.search(r'"WORLD_NAME": "([^"]+)"', text)[1]
if a.world and a.world != world:
    CONFIG.write_text(text.replace(f'"WORLD_NAME": "{world}"', f'"WORLD_NAME": "{a.world}"'))
    world = a.world
commit = subprocess.run(["git", "rev-parse", "--short=9", "HEAD"], cwd=REPO, text=True, capture_output=True, check=True).stdout.strip()
if a.deploy and subprocess.run(["git", "status", "--porcelain", "-uno", "--", ".", ":!cloudflare/game/wrangler.jsonc"], cwd=REPO, text=True, capture_output=True).stdout:
    sys.exit("commit first: the live server has to match a commit")

# The engine first: the others compile against it.
step("engine", sys.executable, "experiments/chunks3/build.py")
step("atlas", "bash", "minecraft/elysium-atlas/build.sh")
# A jar's file dates differ at every build. If nothing else does, the committed one stays, so the tree stays clean.
ATLAS = "minecraft/server-overrides/mods/elysium_atlas.jar"
committed = subprocess.run(["git", "show", f"HEAD:{ATLAS}"], cwd=REPO, capture_output=True, check=True).stdout
if contents(committed) == contents((REPO / ATLAS).read_bytes()):
    (REPO / ATLAS).write_bytes(committed)
elif a.deploy:
    sys.exit("the committed elysium_atlas.jar is older than its sources: commit the one just built, then release")
step("generator", sys.executable, "experiments/playable/build.py")
shader = ["--shader", a.shader, "--intel-shader", a.intel_shader] if a.shader else []
step("layout", sys.executable, "experiments/playable/assemble.py", FILES / "elysium-1.16.2-client.mrpack", a.out, "--create", FILES / "create-release", *shader)
version = f"{world}-{commit[:7]}"  # one world lives through several builds
friends = a.out / f"elysium-friends-{version}.mrpack"
address = (FILES / "private/server-address.txt").read_text().strip()
# Counted from the clock, so going back to an older commit is a new release too, and players follow.
serial = int(time.time())
check = a.out / "server/files/config/elysium-update/server.json"
check.parent.mkdir(parents=True, exist_ok=True)
check.write_text(json.dumps({"serial": serial, "version": version, "page": (FILES / "private/pack-page.txt").read_text().strip()}))


def server():
    step("server image", sys.executable, "experiments/playable/image.py", a.out)
    if a.deploy:
        game = REPO / "cloudflare"
        if '"running": false' not in step_quiet(game):
            sys.exit("the server is running: see that nobody plays, then game.py sleep, which saves")
        step("deploy", sys.executable, "game.py", "deploy", cwd=game)
        step("wake", sys.executable, "game.py", "wake", cwd=game)
        start = time.time()
        while True:
            now = step_quiet(game)
            if '"phase": "ready"' in now: break
            if re.search(r'"phase": "(failed|crashed)"', now) or time.time() - start > 600:
                sys.exit("the server did not start; go back to the last commit and deploy it\n" + now[:1500])
            time.sleep(5)
        print(f"{time.time() - start:5.0f} s  server start", flush=True)


def step_quiet(cwd):
    return subprocess.run([sys.executable, "game.py", "status"], cwd=cwd, text=True, capture_output=True).stdout


def pack():
    if not a.shader:
        print("       no friends' pack: it needs --shader", flush=True)
        return
    step("friends' pack", sys.executable, "experiments/playable/friend_pack.py", a.out, friends, "--server", f"Elysium={address}", "--version", version, "--sign", FILES / "private", "--serial", serial, "--notes", a.notes)


together(server, pack)
if a.deploy and a.friends and a.shader:  # only once the server it belongs to is up
    folder = a.friends.resolve().parent
    step("publish", "uv", "run", "publish.py", "pack", friends, "--version", version, "--world", world, cwd=folder)
    step("names", "uv", "run", "publish.py", "allow", cwd=folder)
print(f"{time.time() - began:5.0f} s  in all: {commit}, world {world}, {'live' if a.deploy else 'prepared in ' + str(a.out)}")
