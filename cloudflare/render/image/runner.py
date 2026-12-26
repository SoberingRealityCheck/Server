#!/usr/bin/env python3
"""One render job, inside the container: install the pack, make a world, take the shots.

Reads job.json from the store and writes everything back to out/<job>/ there:
screenshots as they are taken, then contact.jpg, logs and result.json.

The store is http://store.local (the Worker turns that into R2, see
src/index.ts), or a directory when STORE_DIR is set, for running the image by
hand:

    docker run -e STORE_DIR=/store -e JOB_ID=test -v DIR:/store IMAGE

where DIR holds in/test/job.json and packs/NAME.mrpack.
"""
from __future__ import annotations

import hashlib
import io
import json
import math
import os
import re
import shutil
import subprocess
import tarfile
import threading
import time
import traceback
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path, PurePosixPath

MC = Path("/opt/mc")
JAVA = "/opt/jdk25/lib/jvm/bin/java"
HERE = Path(__file__).resolve().parent
WORK = Path(os.environ.get("WORK_DIR", "/work"))
SERVER, CLIENT, OUT = WORK / "server", WORK / "client", WORK / "out"
PRISTINE = WORK / "pristine"
OVERLAID = WORK / "overlaid"  # which config files the job brought
TILES = WORK / "tiles"  # elevation and land cover of a 1:1 job
CACHE = MC / "cache"
STORE_DIR = os.environ.get("STORE_DIR")
JOB_ID = os.environ.get("JOB_ID", "test")

# Mods that make no difference to a picture, or break a headless game.
# jeiworldgen's login packet is too large with the atlas's biomes.
NO_PICTURE = ["voicechat", "svc-radio", "spark", "sound", "ambientsounds", "presencefootsteps", "hear_the_wind",
              "coolrain", "particlerain", "world_preview", "xaero", "dynamic-fps", "chat_heads", "modmenu",
              "autohud", "dynamiccrosshair", "betteradvancements", "skinlayers", "jeiworldgen", "better-clouds",
              "resourcepacks/"]
DH_ONLY = ["distanthorizons", "dh-emissive", "ssdh", "compsnow"]
SERVER_SKIP = ["distanthorizons", "dh-emissive", "voicechat", "svc-radio", "spark"]

timings: dict[str, float] = {}
STARTED = time.time()


def say(msg: str) -> None:
    print(f"[{time.time() - STARTED:6.1f}s] {msg}", flush=True)


# ---------------------------------------------------------------- store

def get(key: str) -> bytes | None:
    if STORE_DIR:
        p = Path(STORE_DIR) / key
        return p.read_bytes() if p.exists() else None
    try:
        with urllib.request.urlopen(f"http://store.local/{urllib.parse.quote(key)}", timeout=300) as r:
            return r.read()
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise


def put_key(key: str, data: bytes) -> None:
    if STORE_DIR:
        p = Path(STORE_DIR) / key
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(data)
        return
    req = urllib.request.Request(f"http://store.local/{urllib.parse.quote(key)}", data=data, method="PUT")
    urllib.request.urlopen(req, timeout=300).read()


def put(name: str, data: bytes) -> None:
    """A result of this job. The Worker files it under the job's own folder."""
    put_key(f"out/{JOB_ID}/{name}" if STORE_DIR else f"out/{name}", data)


# ---------------------------------------------------------------- install

def safe(rel: str) -> PurePosixPath:
    p = PurePosixPath(rel)
    if p.is_absolute() or ".." in p.parts:
        raise SystemExit(f"unsafe path: {rel}")
    return p


def download(url: str, algo: str, digest: str) -> Path:
    name = CACHE / urllib.parse.unquote(url.rsplit("/", 1)[1])
    if name.exists() and hashlib.new(algo, name.read_bytes()).hexdigest() == digest:
        return name
    for attempt in range(4):
        try:
            with urllib.request.urlopen(url, timeout=120) as r:
                data = r.read()
            break
        except Exception:
            if attempt == 3:
                raise
            time.sleep(2 ** attempt)
    if hashlib.new(algo, data).hexdigest() != digest:
        raise SystemExit(f"{algo} mismatch: {url}")
    name.parent.mkdir(parents=True, exist_ok=True)
    name.write_bytes(data)
    return name


def install(pack: Path, dest: Path, side: str, skip: list[str]) -> None:
    z = zipfile.ZipFile(pack)
    skip = [s.lower() for s in skip]
    wanted = lambda path: not any(s in path.lower() for s in skip)
    for f in json.loads(z.read("modrinth.index.json"))["files"]:
        if f.get("env", {}).get(side, "required") != "unsupported" and wanted(f["path"]):
            dst = dest / safe(f["path"])
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(download(f["downloads"][0], "sha512", f["hashes"]["sha512"]), dst)
    for prefix in ("overrides/", f"{side}-overrides/"):
        for m in z.namelist():
            if m.startswith(prefix) and not m.endswith("/") and wanted(m[len(prefix):]):
                dst = dest / safe(m[len(prefix):])
                dst.parent.mkdir(parents=True, exist_ok=True)
                dst.write_bytes(z.read(m))


def loader_libs(version: str, mc: str) -> list[str]:
    """Fabric loader and its libraries for the version the pack asks for."""
    d = MC / "loader" / version
    done = d / "OK"
    if not done.exists():
        d.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen(f"https://meta.fabricmc.net/v2/versions/loader/{mc}/{version}/profile/json", timeout=60) as r:
            profile = json.load(r)
        for lib in profile["libraries"]:
            group, artifact, ver = lib["name"].split(":")
            path = f"{group.replace('.', '/')}/{artifact}/{ver}/{artifact}-{ver}.jar"
            url = lib["url"].rstrip("/") + "/" + urllib.parse.quote(path, safe="/")
            digest = lib.get("sha256") or urllib.request.urlopen(url + ".sha256", timeout=60).read().decode().strip()
            shutil.copyfile(download(url, "sha256", digest), d / f"{artifact}-{ver}.jar")
        done.touch()
    return [str(p) for p in sorted(d.glob("*.jar"))]


def apply_overlay(data: bytes) -> None:
    """A job's own files. mods/ and config/ go to both sides, datapacks/ into the world."""
    zpath = WORK / "overlay.zip"
    zpath.write_bytes(data)
    z = zipfile.ZipFile(zpath)
    names = [n for n in z.namelist() if not n.endswith("/")]
    if any(n.startswith("config/elysium_atlas/") for n in names):
        for side in (SERVER, CLIENT):  # a new atlas replaces the old one whole
            shutil.rmtree(side / "config" / "elysium_atlas", ignore_errors=True)
    for n in names:
        p = safe(n)
        top, rest = p.parts[0], PurePosixPath(*p.parts[1:]) if len(p.parts) > 1 else None
        if rest is None:
            raise SystemExit(f"overlay file outside a folder: {n}")
        if top in ("mods", "config"):
            targets = [SERVER / p, CLIENT / p]
        elif top == "datapacks":
            targets = [SERVER / "world" / "datapacks" / rest]
        elif top in ("shaderpacks", "resourcepacks"):
            targets = [CLIENT / p]
        elif top == "tiles":
            targets = [WORK / p]
        else:
            raise SystemExit(f"overlay folder must be mods, config, datapacks, shaderpacks, resourcepacks or tiles: {n}")
        if top == "config":
            (OVERLAID / p).parent.mkdir(parents=True, exist_ok=True)
            (OVERLAID / p).touch()
        for t in targets:
            t.parent.mkdir(parents=True, exist_ok=True)
            t.write_bytes(z.read(n))
        if top != "tiles":
            say(f"overlay: {n}")


def remove_mods(substrings: list[str]) -> None:
    for s in substrings:
        hits = [p for side in (SERVER, CLIENT) for p in (side / "mods").glob("*.jar") if s.lower() in p.name.lower()]
        if not hits:
            raise SystemExit(f"remove: no mod matches {s!r}")
        for p in hits:
            p.unlink()
        say(f"removed {sorted({p.name for p in hits})}")


def biolith_fast(side: Path) -> None:
    # Vanilla's feature sorter runs about a minute on this many biomes, fails, and Biolith's is used anyway.
    p = side / "config" / "biolith" / "general.json"
    d = json.loads(p.read_text()) if p.exists() else {}
    d["force_resilient_feature_indexer"] = True
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(d, indent=2))


def classpath(loader: list[str], client: bool) -> str:
    bundle = [str(p) for p in (MC / "bundle/META-INF/libraries").rglob("*.jar")
              if "osx" not in p.name and "aarch_64" not in p.name]
    if client:
        game = [str(p) for p in (MC / "clientlibs").glob("*.jar")] + bundle + [str(MC / "minecraft-client.jar")]
    else:
        game = bundle
    return ":".join(loader + game)


# ---------------------------------------------------------------- saved worlds
# Generating terrain is most of a job. A job that changes nothing that shapes the
# world (only cameras, shader, time) starts from the world an earlier one saved.

CHUNK_DIRS = ("region", "entities", "poi")
CACHE_LIMIT = 95_000_000  # the largest request a container may send the Worker


def world_key(pack_sha: str, job: dict, overlay: bytes | None, plan: dict | None = None) -> str:
    shaped = [pack_sha, str(job.get("seed", "elysium")), job.get("level_type"), sorted(job.get("remove", []))]
    h = hashlib.sha256(json.dumps(shaped + ([plan] if plan else [])).encode())
    if overlay:
        z = zipfile.ZipFile(io.BytesIO(overlay))
        # A saved 1:1 world holds no land, so new generator jars, settings and tiles can all start from it.
        skip = ("shaderpacks/", "resourcepacks/") + (("tiles/", "mods/", "config/") if job.get("earth") else ())
        for n in sorted(z.namelist()):
            if not n.startswith(skip):
                h.update(n.encode() + hashlib.sha256(z.read(n)).digest())
    return h.hexdigest()[:24]


def part_key(key: str, i: int) -> str:
    return hashlib.sha256(f"{key}:{i}".encode()).hexdigest()[:24]


def restore_world(key: str) -> bool:
    data = get(f"cache/{key}.tar.gz")
    if data is None:
        return False
    if data.startswith(b"PARTS "):
        parts = [get(f"cache/{part_key(key, i)}.tar.gz") for i in range(int(data[6:]))]
        if None in parts:
            return False
        data = b"".join(parts)
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as t:
        t.extractall(PRISTINE, filter="data")
    shutil.copytree(PRISTINE, CLIENT / "saves" / "job")
    return True


def save_world(key: str) -> None:
    """The world as it was before the game ran, plus the chunks generated since.

    Level data stays untouched, so the clock and season are the same next time.
    """
    played = CLIENT / "saves" / "job"
    for p in played.rglob("*"):
        rel = p.relative_to(played)
        if p.is_file() and (any(part in CHUNK_DIRS for part in rel.parts) or p.name.startswith("DistantHorizons.sqlite")):
            (PRISTINE / rel).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(p, PRISTINE / rel)
    put_world(key)


def put_world(key: str) -> None:
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w:gz", compresslevel=1) as t:
        t.add(PRISTINE, arcname=".")
    data = buf.getvalue()
    if len(data) > 8 * CACHE_LIMIT:
        say(f"world not saved: {len(data) / 1e6:.0f} MB is over the limit")
        return
    if len(data) > CACHE_LIMIT:
        pieces = [data[i:i + CACHE_LIMIT] for i in range(0, len(data), CACHE_LIMIT)]
        for i, piece in enumerate(pieces):
            put_key(f"cache/{part_key(key, i)}.tar.gz", piece)
        put_key(f"cache/{key}.tar.gz", f"PARTS {len(pieces)}".encode())
    else:
        put_key(f"cache/{key}.tar.gz", data)
    say(f"world saved for later jobs ({len(data) / 1e6:.0f} MB)")


# ---------------------------------------------------------------- world and shots

def match_height() -> None:
    """Tectonic's world top must match the atlas, or high ground is cut off."""
    atlas = SERVER / "config/elysium_atlas/atlas.json"
    if atlas.exists():
        top = json.loads(atlas.read_text())["profile"]["max_y"]
        for side in (SERVER, CLIENT):
            f = side / "config/tectonic.json"
            if f.exists():  # JSON with comments, so edit the text
                f.write_text(re.sub(r'("max_y"\s*:\s*)\d+', rf"\g<1>{top}", f.read_text()))

# ---------------------------------------------------------------- far terrain
# Distant Horizons generating while the game draws manages 3-5 chunks a second.
# A server with no graphics manages ten times that, and writes the same database
# the client then only has to read.

def far_plan(job: dict, shots: list[dict]) -> dict | None:
    """Where to generate, in chunks: bare ground over the view, trees near the cameras."""
    far = job.get("far")
    if not far:
        return None
    far = {} if far is True else far
    radius = min(float(far.get("radius", 2000)), 4096)
    trees = min(float(far.get("trees", 600)), radius, 1536)
    cams, views = [], []
    for s in shots:
        x, z = float(s["x"]), float(s["z"])
        if look := s.get("look"):
            dx, dz = look[0] - x, look[2] - z
        else:
            yaw = math.radians(float(s.get("yaw", 0)))  # 0 is south, 90 is west
            dx, dz = -math.sin(yaw), math.cos(yaw)
        length = math.hypot(dx, dz) or 1.0
        cams.append((x, z))
        views.append((x + dx / length * radius / 2, z + dz / length * radius / 2))
    mean = lambda pts: [round(sum(p[i] for p in pts) / len(pts) / 64) * 64 for i in (0, 1)]
    centre = [far["x"], far["z"]] if "x" in far else mean(views)
    # A square 1.3x the view distance, centred half way out. DH refuses fewer than 32 chunks.
    half = lambda blocks: max(32, math.ceil(blocks / 16))
    return {"centre": centre, "chunks": half(radius * 0.65), "near": mean(cams),
            "tree_chunks": half(trees) if trees else 0, "view": radius}


def dh_config(side: Path, **values: str) -> None:
    text = (HERE / "DistantHorizons.toml").read_text()
    for name, value in values.items():
        text, n = re.subn(rf"(?m)^(\s*{name} = ).*$", lambda m: m.group(1) + value, text)
        if n != 1:
            raise SystemExit(f"DistantHorizons.toml has no single {name!r}")
    (side / "config").mkdir(parents=True, exist_ok=True)
    (side / "config" / "DistantHorizons.toml").write_text(text)


PARTIAL = "far_land_partial.json"


def drawing_time(job: dict, shots: list[dict]) -> float:
    """Seconds to keep for the client. Slow machines need about twice what fast ones do."""
    return min(700 + 150 * len(shots), 0.4 * 60 * job.get("max_minutes", 20))


def pregenerate(p: subprocess.Popen, log_path: Path, plan: dict, until: float) -> dict:
    def command(c: str) -> None:
        p.stdin.write((c + "\n").encode())
        p.stdin.flush()

    stats = {}
    passes = [("trees", "CHUNKS_ONLY", plan["near"], plan["tree_chunks"]),
              ("ground", "SURFACE_ONLY", plan["centre"], plan["chunks"])]
    for name, mode, (x, z), chunks in passes:
        if not chunks:
            continue
        started = time.time()
        seen = log_path.stat().st_size
        command(f"dh config generation.plan {mode}")
        command(f"dh pregen start minecraft:overworld {x} {z} {chunks}")
        # A server that has just started can take a while to answer its first command.
        give_up = time.time() + 180
        while "Starting pregen" not in (new := log_path.read_bytes()[seen:].decode(errors="replace")):
            if p.poll() is not None or time.time() > give_up or "<--[HERE]" in new:
                raise SystemExit(f"far terrain generation did not start: {new[-600:]}")
            time.sleep(2)
        finished = False
        while not finished and time.time() < until:
            if p.poll() is not None:
                raise SystemExit("the server stopped while generating far terrain; see server.log")
            command("dh pregen status")
            time.sleep(10)
            new = log_path.read_bytes()[seen:].decode(errors="replace")
            seen = log_path.stat().st_size
            finished = "Pregen is complete" in new or "Pregen is not running" in new
            if progress := re.findall(r"Generated radius: [^\n]*", new):
                say(f"{name}: {progress[-1]}")
        if not finished:
            command("dh pregen stop")
            say(f"{name}: out of time, keeping what was generated")
        stats[name] = {"seconds": round(time.time() - started), "complete": finished}
    return stats


def make_world(job: dict, loader: list[str], plan: dict | None = None, until: float = 0) -> dict:
    hint = SERVER / "server.properties.atlas"
    default = "minecraft:flat" if job.get("earth") else "elysium_atlas:globe" if hint.exists() else "minecraft:normal"
    level_type = job.get("level_type", default)
    props = {"online-mode": "false", "level-name": "world", "spawn-protection": "0", "view-distance": "10",
             "level-seed": str(job.get("seed", "elysium")), "level-type": level_type.replace(":", "\\:"),
             "server-port": "25599", "pause-when-empty-seconds": "-1", "max-tick-time": "-1"}
    (SERVER / "server.properties").write_text("".join(f"{k}={v}\n" for k, v in props.items()))
    (SERVER / "eula.txt").write_text("eula=true\n")
    log_path = OUT / "server.log"
    stats = {}
    if plan and not (OVERLAID / "config" / "DistantHorizons.toml").exists():
        dh_config(SERVER, numberOfThreads=str(os.cpu_count()))
    with log_path.open("wb") as log:
        p = subprocess.Popen([JAVA, "-Xmx7G" if plan else "-Xmx5G", *earth_flags(job), f"-Dfabric.gameJarPath={MC}/bundle/META-INF/versions/26.2/server-26.2.jar",
                              "-cp", classpath(loader, False), "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"],
                             cwd=SERVER, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT)
    try:
        deadline = time.time() + 600
        while b"Done (" not in log_path.read_bytes():
            if p.poll() is not None or time.time() > deadline:
                raise SystemExit("the server did not start; see server.log")
            time.sleep(2)
        if plan:
            stats = pregenerate(p, log_path, plan, until)
        for _ in range(30):  # the server sometimes ignores the first stop
            try:
                p.stdin.write(b"stop\n")
                p.stdin.flush()
                p.wait(timeout=20)
                break
            except subprocess.TimeoutExpired:
                continue
            except BrokenPipeError:
                break
    finally:
        if p.poll() is None:
            p.kill()
            p.wait()
    (SERVER / "world" / "session.lock").unlink(missing_ok=True)
    shutil.copytree(SERVER / "world", PRISTINE)
    shutil.copytree(PRISTINE, CLIENT / "saves" / "job")
    return stats


# ---------------------------------------------------------------- the 1:1 world
# True Earth scale: Chunks3 cubes in their own dimension, made by the earth generator from elevation
# tiles. The engine's test mod has its own camera, which knows when cubes and far land are finished.

EARTH_GENERATOR = "dev.elysium.earth.gen.EarthGenerator"


def earth_flags(job: dict) -> list[str]:
    if not job.get("earth"):
        return []
    earth = {} if job["earth"] is True else job["earth"]
    return [f"-Dchunks3test.generator={earth.get('generator', EARTH_GENERATOR)}", f"-Delysium.earth.tiles={TILES}",
            f"-Dchunks3test.time={job.get('time', 3000)}", "-Dchunks3.far.threads=8",
            f"-Dchunks3test.settle={job.get('settle_frames', 14 if job.get('shader') else 4)}",
            *(f"-D{k}={v}" for k, v in earth.get("props", {}).items())]


def earth_shots(job: dict, shots: list[dict]) -> dict:
    """The shot list as the engine's camera reads it: whole blocks, and a yaw and pitch for each shot."""
    out = []
    for s in shots:
        if "look" in s:
            raise SystemExit(f"shot {s['name']!r}: 1:1 jobs take yaw and pitch, not look")
        shot = {"name": s["name"], "x": round(s["x"]), "z": round(s["z"]),
                "yaw": round(s.get("yaw", 0)), "pitch": round(s.get("pitch", 0))}
        shot |= {"y": round(s["y"])} if "y" in s else {"dy": round(s.get("dy", 2))}
        out.append(shot)
    return {"out": str(OUT), "timeout_s": job.get("shot_timeout_s", 300), "shots": out}


def shot_list(job: dict) -> list[dict]:
    shots = []
    if job.get("earth") and job.get("survey"):
        raise SystemExit("1:1 jobs take shots, not a survey")
    if s := job.get("survey"):
        x, z, r = s["x"], s["z"], s.get("radius", 96)
        for name, ang in (("aerial_ne", 45), ("aerial_se", 135), ("aerial_sw", 225), ("aerial_nw", 315)):
            a = math.radians(ang)
            shots.append({"name": name, "x": x + r * math.sin(a), "z": z - r * math.cos(a), "dy": r * 0.75,
                          "look": [x, 0, z], "look_dy": 0, "fov": 60})
        shots.append({"name": "top_down", "x": x + 0.01, "z": z, "dy": r * 1.6, "yaw": 180, "pitch": 90, "fov": 60})
        for name, yaw in (("eye_n", 180), ("eye_e", -90), ("eye_s", 0), ("eye_w", 90)):
            shots.append({"name": name, "x": x + 0.5, "z": z + 0.5, "dy": 1.0, "yaw": yaw, "pitch": 4, "fov": 70})
    shots += job.get("shots", [])
    if not shots:
        raise SystemExit("the job has no 'shots' and no 'survey'")
    names = [s["name"] for s in shots]
    if len(set(names)) != len(names) or any("/" in n or n.startswith(".") for n in names):
        raise SystemExit("shot names must be unique file names")
    return shots


def contact_sheet(names: list[str]) -> None:
    from PIL import Image, ImageDraw

    ims = [(n, OUT / "screenshots" / f"{n}.png") for n in names]
    ims = [(n, Image.open(p).convert("RGB")) for n, p in ims if p.exists()]
    if not ims:
        return
    w, h, cols = 640, 360, min(3, len(ims))
    sheet = Image.new("RGB", (cols * w, (len(ims) + cols - 1) // cols * h), (20, 20, 20))
    d = ImageDraw.Draw(sheet)
    for i, (n, im) in enumerate(ims):
        x0, y0 = (i % cols) * w, (i // cols) * h
        sheet.paste(im.resize((w, h)), (x0, y0))
        d.rectangle([x0, y0, x0 + 8 * len(n) + 10, y0 + 18], fill=(0, 0, 0))
        d.text((x0 + 5, y0 + 3), n, fill=(255, 255, 255))
    sheet.save(OUT / "contact.jpg", quality=88)


def upload_new(sent: dict[str, int], everything: bool = False) -> None:
    """Send screenshots whose size has stopped changing."""
    for p in sorted((OUT / "screenshots").glob("*.png")):
        size = p.stat().st_size
        if sent.get(p.name) == size:
            continue
        time.sleep(1)
        if size and (everything or p.stat().st_size == size):
            put(f"screenshots/{p.name}", p.read_bytes())
            sent[p.name] = size


def take_shots(job: dict, shots: list[dict], loader: list[str], deadline: float) -> None:
    shader = job.get("shader", False)
    packs = sorted(p.name for p in (CLIENT / "shaderpacks").glob("*.zip"))
    if shader is True:
        if len(packs) != 1:
            raise SystemExit(f"shader: true needs exactly one shader pack, found {packs}; name one instead")
        shader = packs[0]
    if shader and shader not in packs:
        raise SystemExit(f"no shader pack {shader}; found {packs}")
    config = CLIENT / "config"
    config.mkdir(exist_ok=True)
    earth = bool(job.get("earth"))
    # The usual camera turns the shader on itself, once the land has loaded.
    enabled = "true" if earth and shader else "false"
    (config / "iris.properties").write_text(f"enableShaders={enabled}\nshaderPack={shader or ''}\n")
    if opts := job.get("shader_options"):
        # Added after the pack's own settings: the last value of a name is the one that counts.
        chosen = CLIENT / "shaderpacks" / f"{shader}.txt"
        old = chosen.read_text().rstrip("\n") + "\n" if chosen.exists() else ""
        chosen.write_text(old + "".join(f"{k}={v}\n" for k, v in opts.items()))
    shutil.copyfile(HERE / "options.txt", CLIENT / "options.txt")
    if earth:
        options = (CLIENT / "options.txt").read_text()
        fov = (job["earth"].get("fov", 70) if isinstance(job["earth"], dict) else 70) - 70
        for name, value in {"fov": fov / 40, "renderDistance": job.get("load_radius", 10), "simulationDistance": 6, "renderClouds": '"false"',
                            "pauseOnLostFocus": "false"}.items():
            options = re.sub(rf"(?m)^{name}:.*\n", "", options) + f"{name}:{value}\n"
        (CLIENT / "options.txt").write_text(options)
    far = far_plan(job, shots)
    dh = bool(job.get("dh") or far)
    if dh:
        if not (OVERLAID / "config" / "DistantHorizons.toml").exists():  # a job may bring its own
            if far:  # only read what the server made
                view = min(256, max(96, math.ceil(far["view"] * 1.25 / 16)))
                dh_config(CLIENT, generatorPlan='"DISABLED"', lodChunkRenderDistanceRadius=str(view))
            else:
                dh_config(CLIENT)
        for s in shots:
            s.setdefault("dh", True)

    spec = {"out": str(OUT), "time": job.get("time", 17000), "timeout_s": 400,
            "load_radius_chunks": job.get("load_radius", 12), "commands": job.get("commands", []), "shots": shots,
            "dh_wait_s": job.get("dh_wait_s", 90 if far else 240) if dh else 0, "two_pass": bool(shader or dh)}
    if shader:
        spec |= {"settle_frames": job.get("settle_frames", 14), "idle_ms": 200, "min_ticks": 20, "settle_ticks": 10}
    if earth:
        spec = earth_shots(job, shots)
    (OUT / "shots.json").write_text(json.dumps(spec, indent=1))

    w, _, h = job.get("size", "1280x720").partition("x")
    env = dict(os.environ, LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS=str(min(os.cpu_count() or 4, 16)))
    env.pop("JAVA_TOOL_OPTIONS", None)
    cmd = ["xvfb-run", "-a", "-s", f"-screen 0 {int(w)}x{int(h)}x24", JAVA, "-Xmx6G",
           f"-D{'chunks3test' if earth else 'elysium.camera'}.shots={OUT / 'shots.json'}", *earth_flags(job), "-cp", classpath(loader, True),
           "net.fabricmc.loader.impl.launch.knot.KnotClient", "--version", "26.2", "--accessToken", "0",
           "--userType", "legacy", "--username", "Camera", "--gameDir", str(CLIENT), "--assetsDir", str(MC / "assets"),
           "--assetIndex", "26.2-32", "--width", w, "--height", h, "--quickPlaySingleplayer", "job"]
    sent: dict[str, int] = {}
    with (OUT / "client.log").open("wb") as log:
        p = subprocess.Popen(cmd, cwd=CLIENT, stdout=log, stderr=subprocess.STDOUT, env=env, start_new_session=True)
        stop = threading.Event()

        def watch() -> None:
            while not stop.wait(5):
                try:
                    upload_new(sent)
                    put("client.log", (OUT / "client.log").read_bytes()[-200_000:])
                except Exception as e:  # a failed partial upload is retried at the end
                    say(f"upload: {e}")

        t = threading.Thread(target=watch, daemon=True)
        t.start()
        # Once the camera is done, only saving is left. The game can hang there and would cost the job its whole time limit.
        until, closing = time.time() + max(30, deadline - time.time()), False
        while p.poll() is None and time.time() < until:
            time.sleep(1)
            if not closing and (OUT / "DONE").exists():
                closing, until = True, min(until, time.time() + (15 if earth else 180))
        if p.poll() is None:
            say("the game did not close; stopping it" if closing else "out of time; stopping the game")
            os.killpg(p.pid, 9)
            p.wait()
        stop.set()
        t.join()
    upload_new(sent, everything=True)


def main() -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    result: dict = {"job": JOB_ID, "ok": False}
    shots: list[dict] = []
    try:
        job = json.loads(get(f"in/{JOB_ID}/job.json") or b"null")
        if job is None:
            raise SystemExit("no job.json")
        # Leave two minutes to upload before the container is destroyed.
        deadline = STARTED + job.get("max_minutes", 20) * 60 - 120
        t = time.time()

        def lap(name: str) -> None:
            nonlocal t
            timings[name] = round(time.time() - t, 1)
            say(f"{name}: {timings[name]} s")
            t = time.time()

        shots = shot_list(job)
        name = job.get("pack", "standard")
        data = get(f"packs/{name}.mrpack")
        if data is None:
            raise SystemExit(f"no pack named {name!r} in the store")
        pack = WORK / "pack.mrpack"
        pack.write_bytes(data)
        result["pack_sha256"] = hashlib.sha256(data).hexdigest()[:16]
        deps = json.loads(zipfile.ZipFile(pack).read("modrinth.index.json"))["dependencies"]
        loader = loader_libs(deps["fabric-loader"], deps["minecraft"])
        plan = far_plan(job, shots)
        dh = bool(job.get("dh") or plan)
        overlay = None
        if okey := job.get("overlay"):
            overlay = get(okey)
            if overlay is None:
                raise SystemExit(f"overlay {okey} is missing")
        key = world_key(result["pack_sha256"], job, overlay, plan)
        install(pack, SERVER, "server", [s for s in SERVER_SKIP if not (plan and s == "distanthorizons")])
        install(pack, CLIENT, "client", NO_PICTURE + ([] if dh else DH_ONLY))
        if overlay:
            apply_overlay(overlay)
        remove_mods(job.get("remove", []))
        if job.get("shader") and not list((CLIENT / "shaderpacks").glob("*.zip")):
            raise SystemExit('this pack has no shader: add one with "files": {"shaderpacks/X.zip": path}')
        if job.get("earth"):
            if not any(TILES.rglob("*.elt")):
                raise SystemExit("a 1:1 job needs elevation tiles; submit it with render.py, which adds them")
        else:
            shutil.copyfile(MC / "camera.jar", CLIENT / "mods" / "elysium_camera.jar")
        biolith_fast(SERVER)
        biolith_fast(CLIENT)
        lap("install")
        match_height()
        result["world_reused"] = not job.get("fresh_world") and restore_world(key)
        if not result["world_reused"]:
            stats = make_world(job, loader, plan, deadline - drawing_time(job, shots))
            if plan:
                result["far"] = plan | {"passes": stats}
                if not all(s["complete"] for s in stats.values()):
                    (PRISTINE / PARTIAL).write_text(json.dumps(stats))
            if plan or job.get("earth"):
                put_world(key)  # keep it even if the client then runs out of time
        if (PRISTINE / PARTIAL).exists():
            result["far_land"] = "partial: generation ran out of time, so the outer edge may be missing"
        lap("world")
        take_shots(job, shots, loader, deadline)
        lap("client")
        if (OUT / "DONE").exists() and not job.get("earth"):
            try:
                save_world(key)
            except Exception as e:  # the pictures are done; the next job is just slower
                say(f"world not saved: {e}")
            lap("save")
    except SystemExit as e:
        result["error"] = str(e)
    except Exception:
        result["error"] = traceback.format_exc()[-3000:]

    taken = [s["name"] for s in shots if (OUT / "screenshots" / f"{s['name']}.png").exists()]
    done = OUT / "DONE"
    contact_sheet(taken)
    result |= {"ok": bool(shots) and len(taken) == len(shots) and "error" not in result,
               "shots": [f"screenshots/{n}.png" for n in taken], "missing": [s["name"] for s in shots if s["name"] not in taken],
               "timings_s": timings, "seconds": round(time.time() - STARTED, 1), "cpus": os.cpu_count(),
               "camera_log": done.read_text() if done.exists() else None, "files": []}
    dh_config = CLIENT / "config" / "DistantHorizons.toml"
    if dh_config.exists():
        shutil.copyfile(dh_config, OUT / "DistantHorizons.toml")
    for f in ("contact.jpg", "server.log", "client.log", "shots.json", "DistantHorizons.toml"):
        if (OUT / f).exists():
            put(f, (OUT / f).read_bytes())
            result["files"].append(f)
    result["files"] += result["shots"]
    if "error" in result:
        say(result["error"])
    put("result.json", json.dumps(result, indent=1).encode())
    Path("/job").mkdir(exist_ok=True)
    Path("/job/result.json").write_text(json.dumps({k: result[k] for k in ("ok", "seconds", "timings_s", "missing")}))
    return 0 if result["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
