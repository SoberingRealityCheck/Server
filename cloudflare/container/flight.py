"""Can the server keep terrain ahead of a fast player? A server and a real
headless client in one container; the client flies straight over land that was
generated beforehand, at ice boat speed and then at elytra speed.

Env: VARIANTS (as perf.py, plus "server_jvm"), X0, Z0, SECONDS.
SETTLE=n (with FRESH): hover at the start for n seconds first, so the road
planner has finished something before the player flies into new land.
SOAK=minutes: instead of the two legs, keep flying over new land for that long,
saving as it goes, then restart the server on the same world and fly back.

Per leg it reports "ahead": chunks of unbroken terrain in front of the player as
the client sees it (the server's view distance is 10), and what the server was
doing. The client renders in software, so its frame rate says nothing about a
real GPU.
"""
import collections, json, os, re, shutil, signal, subprocess, sys, time
from pathlib import Path

sys.path.insert(0, "/flight")
import bench, perf, roadcheck, runner  # noqa: E402

X0, Z0 = float(os.environ["X0"]), float(os.environ["Z0"])
SECONDS = int(os.environ.get("SECONDS", "45"))
# name, blocks per second, direction. FRESH=1 pregenerates nothing and sends
# each leg a different way, so both cross new land.
FRESH = bool(os.environ.get("FRESH"))
LEGS = ([("sprintfly", 22.0, 1), ("elytra", 33.0, -1)] if FRESH else [("iceboat", 73.0, 1), ("elytra", 33.0, -1)])
Y = 220
WORLD_SERVER = Path("/tmp/world-server")
CLIENT, CONTROL = Path("/tmp/client"), Path("/tmp/flight.txt")


def server(root: Path) -> bench.Server:
    bench.SERVER, bench.SEED, bench.HEAP = root, "elysium", "8G"
    s = bench.Server()
    s.wait(r"Done \(", 900)
    return s


def stop(s: bench.Server) -> None:
    s.send("stop")
    try:
        s.proc.wait(300)
    except subprocess.TimeoutExpired:
        s.proc.kill()


def pregenerate() -> dict:
    shutil.copytree("/server", WORLD_SERVER)
    # C2ME only to build the test land sooner; each variant picks its own mods after.
    shutil.copy("/extra/c2me.jar", WORLD_SERVER / "mods" / "c2me.jar")
    bench.SERVER, bench.SEED = WORLD_SERVER, "elysium"
    bench.configure()
    props = WORLD_SERVER / "server.properties"
    text = props.read_text().replace("online-mode=true", "online-mode=false").replace("white-list=true", "white-list=false")
    props.write_text(text.replace("simulation-distance=10", "simulation-distance=8"))
    s = server(WORLD_SERVER)
    s.wait(r"Atlas world: spawn set to", 120)
    if FRESH:
        stop(s)
        (WORLD_SERVER / "mods" / "c2me.jar").unlink()
        return {"fresh": True}
    length = max(v for _, v, _ in LEGS) * SECONDS
    for c in ("cs world minecraft:overworld", "cs shape rectangle", f"cs center {int(X0 + length / 2)} {int(Z0)}",
              f"cs radius {int(length / 2 + 256)} 256"):
        s.send(c)
    time.sleep(2)
    begin, mark = time.time(), len(s.lines)
    s.send("cs start")
    while not (found := [m for l in s.lines[mark:] if (m := re.search(r"Task finished.*?Processed: (\d+) chunks", l))]):
        if time.time() - begin > 900 or s.proc.poll() is not None:
            raise SystemExit("pregeneration did not finish\n" + "\n".join(s.lines[-20:]))
        time.sleep(30)
        print(next((l[:250] for l in reversed(s.lines) if "Chunksmith" in l and "Processed" in l), s.lines[-1][:250]), flush=True)
    out = {"chunks": int(found[-1][1]), "seconds": round(time.time() - begin)}
    print("stopping the pregeneration server", flush=True)
    stop(s)
    (WORLD_SERVER / "mods" / "c2me.jar").unlink()
    return out


def start_client() -> subprocess.Popen:
    pack = Path("/flight/pack.mrpack")
    skip = [m for m in runner.NO_PICTURE if m not in ("voicechat", "svc-radio", "resourcepacks/")] + runner.DH_ONLY
    runner.install(pack, CLIENT, "client", skip)
    shutil.copyfile("/flight/flight.jar", CLIENT / "mods" / "elysium_flight.jar")
    (CLIENT / "config").mkdir(exist_ok=True)
    (CLIENT / "config/iris.properties").write_text("enableShaders=false\n")
    options = Path("/flight/options.txt").read_text()
    (CLIENT / "options.txt").write_text(re.sub(r"renderDistance:\d+", "renderDistance:10", options))
    loader = runner.loader_libs("0.20.1", "26.2")
    env = dict(os.environ, LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="2")
    env.pop("JAVA_TOOL_OPTIONS", None)
    cmd = ["xvfb-run", "-a", "-s", "-screen 0 640x360x24", runner.JAVA, "-Xmx4G", f"-Delysium.flight={CONTROL}",
           "-cp", runner.classpath(loader, True), "net.fabricmc.loader.impl.launch.knot.KnotClient",
           "--version", "26.2", "--accessToken", "0", "--userType", "legacy", "--username", "Flyer",
           "--gameDir", str(CLIENT), "--assetsDir", str(runner.MC / "assets"), "--assetIndex", "26.2-32",
           "--width", "640", "--height", "360", "--quickPlayMultiplayer", "127.0.0.1:25565"]
    return subprocess.Popen(cmd, cwd=CLIENT, stdout=Path("/tmp/client.log").open("w"), stderr=subprocess.STDOUT,
                            env=env, start_new_session=True)


def kill(client: subprocess.Popen) -> None:
    if client.poll() is None:
        os.killpg(client.pid, 9)
    client.wait()


def client_lines() -> list[str]:
    return Path("/tmp/client.log").read_text(errors="replace").splitlines()


def leg(s: bench.Server, name: str, speed: float, x0: float, x1: float) -> dict:
    CONTROL.write_text(f"{name}-wait 0 {x0} {x0} {Y} {Z0}")
    s.send(f"tp Flyer {x0} {Y} {Z0} {-90 if x1 > x0 else 90} 25")
    time.sleep(30)
    stages: dict = collections.defaultdict(collections.Counter)
    frames: collections.Counter = collections.Counter()
    first, cpu = perf.thread_cpu(s.proc.pid), {}
    mark, mspt, dumps, begin = len(s.lines), [], 0, time.time()
    CONTROL.write_text(f"{name} {speed} {x0} {x1} {Y} {Z0}")
    while time.time() - begin < SECONDS + 2:
        time.sleep(3)
        start = len(s.lines)
        s.proc.send_signal(signal.SIGQUIT)
        mspt.append(float(s.ask("tick query", r"Average time per tick: ([\d.]+)", 60)[1]))
        perf.read_dump(s.lines[start:], stages, frames)
        dumps += 1
        cpu.update(perf.thread_cpu(s.proc.pid))
    took = time.time() - begin
    by_group: collections.Counter = collections.Counter()
    for tid, (n, secs) in cpu.items():
        by_group[perf.group(n)] += secs - first.get(tid, (n, 0.0))[1]
    rows = [dict(re.findall(r"(\w+)=(\S+)", l)) for l in client_lines() if f"[FLIGHT] leg={name} flying=true" in l]
    ahead = sorted(int(r["ahead"]) for r in rows)
    said = s.lines[mark:]
    return {
        "speed": speed, "samples": len(rows),
        "ahead_median": ahead[len(ahead) // 2] if ahead else None, "ahead_min": ahead[0] if ahead else None,
        "ahead_per_second": [int(r["ahead"]) for r in rows],
        "chunks_received_per_s": round(sum(int(r["recv"]) for r in rows) / max(1, len(rows))),
        "near_loaded_percent": round(sum(int(r["near"]) for r in rows) / max(1, len(rows))),
        "client_fps": round(sum(int(r["fps"]) for r in rows) / max(1, len(rows))),
        "server_mspt_max": max(mspt), "cant_keep_up": [l for l in said if "Can't keep up" in l or "moved too" in l][:6],
        "server_cores_busy": round(sum(by_group.values()) / took, 2),
        "cpu_cores_by_thread": {k: round(x / took, 2) for k, x in by_group.most_common(8)},
        "running_threads_per_dump": {g: {k: round(n / dumps, 2) for k, n in c.most_common(5)} for g, c in
                                     sorted(stages.items(), key=lambda i: -sum(i[1].values()))[:5]},
        "top_frames": frames.most_common(10),
    }


def problems(lines: list[str]) -> dict:
    """Server errors, each kind counted once. Mixin probes for mods that are not installed are noise."""
    found: collections.Counter = collections.Counter()
    for l in lines:
        if ("/ERROR]" in l or "/FATAL]" in l or "Exception" in l) and "Error loading class" not in l:
            found[re.sub(r"\d+", "N", l[11:220])] += 1
    return {"lines": sum(found.values()), "kinds": found.most_common(25)}


def chunks_on_disk(root: Path) -> int:
    """Chunks with a slot in any overworld region file (region headers only)."""
    total = 0
    for f in root.rglob("region/r.*.mca"):
        if "nether" not in f.as_posix() and "the_end" not in f.as_posix() and f.stat().st_size >= 4096:
            head = f.read_bytes()[:4096]
            total += sum(head[i:i + 4] != bytes(4) for i in range(0, 4096, 4))
    return total


def soak(s: bench.Server, root: Path, client: subprocess.Popen, minutes: int) -> dict:
    """Fly lanes of new land, 320 blocks apart, out and back. Each minute, record
    what the client received and what is on disk. When new chunks stop, keep the
    evidence (thread dump, client log), then restart the client and carry on."""
    began, lane, worst, late, timeline, stalls, read = time.time(), 0, 0.0, 0, [], [], 0
    lane_began, a, b, z = 0.0, X0, X0, Z0
    while time.time() - began < minutes * 60:
        if time.time() - lane_began > 125:  # 4000 blocks at 33 a second
            a, b = (X0, X0 + 4000) if lane % 2 == 0 else (X0 + 4000, X0)
            z = Z0 + 320 * lane
            CONTROL.write_text(f"soak{lane}-wait 0 {a} {a} {Y} {z}")
            s.send(f"tp Flyer {a} {Y} {z} {-90 if b > a else 90} 25")
            time.sleep(5)
            CONTROL.write_text(f"soak{lane} 33 {a} {b} {Y} {z}")
            lane, lane_began = lane + 1, time.time()
        mark = len(s.lines)
        time.sleep(60)
        said = client_lines()
        got = sum(int(m[1]) for l in said[read:] if (m := re.search(r"recv=(\d+)", l)))
        read = len(said)
        mspt = float(s.ask("tick query", r"Average time per tick: ([\d.]+)", 120)[1])
        worst = max(worst, mspt)
        s.ask("save-all flush", r"Saved the game", 600)
        at = s.ask("data get entity Flyer Pos", r"(has the following entity data: \[.*\]|No entity was found)", 60)[1]
        row = {"server_has_player_at": at[-60:], "flight": next((l[-110:] for l in reversed(said) if "[FLIGHT]" in l), ""),
               "minute": round((time.time() - began) / 60, 1), "lane": lane, "received": got,
               "on_disk": chunks_on_disk(root), "mspt": mspt, "client_alive": client.poll() is None,
               "online": s.ask("list", r"There are (\d+) of", 60)[1], "problems": problems(s.lines)["lines"]}
        timeline.append(row)
        print("SOAK", json.dumps(row), flush=True)
        late += sum("Can't keep up" in l for l in s.lines[mark:])
        grew = row["on_disk"] - (timeline[-2]["on_disk"] if len(timeline) > 1 else 0)
        if grew < 300:
            start = len(s.lines)
            s.proc.send_signal(signal.SIGQUIT)
            time.sleep(10)
            dump = s.lines[start:]
            stages, frames = collections.defaultdict(collections.Counter), collections.Counter()
            perf.read_dump(dump, stages, frames)
            stall = {"minute": row["minute"], "grew": grew, "client_alive": row["client_alive"], "online": row["online"],
                     "server_has_player_at": row["server_has_player_at"], "flight": row["flight"],
                     "server_said": [l[:250] for l in s.lines[mark:start] if "Flyer" in l or "lost connection" in l][:8],
                     "client_said": [l[:250] for l in said[-400:] if "FLIGHT" not in l and "Surveyor" not in l][-30:],
                     "busy": {g: dict(c.most_common(4)) for g, c in stages.items()},
                     "c2me_and_server_threads": [l[:200] for i, l in enumerate(dump) if l.startswith(('"c2me', '"Server thread'))
                                                 for l in dump[i:i + 8]][:90]}
            stalls.append(stall)
            print("STALL", json.dumps(stall), flush=True)
            if len(stalls) > 4:
                break
        if s.proc.poll() is not None:
            break
    return client, {"minutes": round((time.time() - began) / 60, 1), "lanes": lane, "server_alive": s.proc.poll() is None,
            "mspt_worst": worst, "cant_keep_up": late, "timeline": timeline, "stalls": stalls}


def reload(root: Path) -> dict:
    """Read every saved chunk, then start the server on the world again and load some of them."""
    saved = sum(1 for _ in roadcheck.chunks(root))  # raises on a chunk that cannot be decoded
    s = server(root)
    for x in range(int(X0), int(X0) + 4000, 400):
        s.send(f"forceload add {x} {int(Z0)} {x + 100} {int(Z0) + 100}")
        time.sleep(5)
        s.send("forceload remove all")
    s.ask("save-all flush", r"Saved the game", 600)
    out = {"chunks_saved": saved, "problems": problems(s.lines)}
    stop(s)
    return out


def fly(v: dict) -> dict:
    root = Path("/tmp/run") / v["name"]
    shutil.copytree(WORLD_SERVER, root)
    for mod in v.get("mods", []):
        shutil.copy(Path("/extra") / mod, root / "mods" / mod)
    for path, text in v.get("configs", {}).items():
        (root / path).write_text(text)
    for path, changes in v.get("json", {}).items():
        data = json.loads((root / path).read_text())
        for section, values in changes.items():
            data[section].update(values)
        (root / path).write_text(json.dumps(data, indent=2))
    os.environ["JAVA_TOOL_OPTIONS"] = " ".join(v.get("server_jvm", []))
    print("VARIANT", v["name"], "c2me jar:", (root / "mods/c2me.jar").exists(), flush=True)
    s = server(root)
    os.environ.pop("JAVA_TOOL_OPTIONS")
    shutil.rmtree(CLIENT, ignore_errors=True)
    CONTROL.write_text(f"boot 0 {X0} {X0} {Y} {Z0}")
    client = start_client()
    out: dict = {"name": v["name"], "legs": {}}
    try:
        s.wait(r"Flyer joined the game", 600)
        # Without the movement check off, the server rejects a test client that jumps after a stall.
        start = len(s.lines)
        for c in ("op Flyer", "gamemode spectator Flyer", "time set 17000", "gamerule player_movement_check false"):
            s.send(c)
        time.sleep(3)
        print("\n".join(l[:200] for l in s.lines[start:] if "Gamerule" in l or "gamerule" in l or "Unknown" in l or "<--" in l), flush=True)
        time.sleep(20)
        if settle := int(os.environ.get("SETTLE", "0")):
            CONTROL.write_text(f"settle 0 {X0} {X0} {Y} {Z0}")
            s.send(f"tp Flyer {X0} {Y} {Z0} -90 25")
            out["roads_by_minute"] = []
            for _ in range(settle // 60):
                time.sleep(60)
                out["roads_by_minute"].append(sum(1 for _ in root.rglob("roadweaver/**/roads/*.nbt")))
                print("SETTLE roads", out["roads_by_minute"], flush=True)
        length = 0.0
        for name, speed, direction in [] if os.environ.get("SOAK") else LEGS:
            d = speed * SECONDS
            if FRESH:
                a, b = X0, X0 + direction * d
            else:  # out over the corridor, then back over the same land
                a, b = (X0, X0 + d) if direction > 0 else (X0 + length, X0 + length - d)
                length = d
            out["legs"][name] = leg(s, name, speed, a, b)
            print("LEG", v["name"], name, json.dumps(out["legs"][name]), flush=True)
        if os.environ.get("SOAK"):
            client, out["soak"] = soak(s, root, client, int(os.environ["SOAK"]))
        began = time.time()
        s.ask("save-all flush", r"Saved the game", 600)
        out["save_all_flush_s"] = round(time.time() - began, 1)
    except SystemExit as e:
        out["error"] = str(e)[-1500:]
        out["client_log_tail"] = [l[:300] for l in client_lines()[-30:]]
    kill(client)
    out["atlas_heights"] = any("reads terrain height from the atlas" in l for l in s.lines)
    out["errors"] = problems(s.lines)
    out["road_log"] = [l[:200] for l in s.lines if "roadweaver" in l.lower()][-25:]
    stop(s)
    if os.environ.get("SOAK"):
        out["restart"] = reload(root)
    out["roads"] = roadcheck.check(root)
    print("ROADS", v["name"], json.dumps(out["roads"]), flush=True)
    shutil.rmtree(root)
    return out


def main() -> None:
    print("start", flush=True)
    result = {"cpu": bench.cpu(), "pregen": pregenerate(), "variants": []}
    print("pregen", result["pregen"], flush=True)
    for v in json.loads(os.environ["VARIANTS"]):
        result["variants"].append(fly(v))
        bench.RESULT.write_text(json.dumps(result))


if __name__ == "__main__":
    main()
