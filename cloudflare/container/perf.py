"""Where does world generation spend its time? Runs variants of one server, one
after another on the same machine (hosts differ by 2x, so only that compares).

Env:
  VARIANTS  JSON list of {"name", "mods": [files from /extra], "jvm": [flags],
            "configs": {path: text}}
  CENTER    "x z"
  RADIUS    blocks, square

For each variant it reports chunks per second, CPU seconds by thread group (from
/proc, which costs the server nothing) and, from a Java thread dump every few
seconds, which generation stage the busy threads were in.
"""
import collections, json, os, re, shutil, signal, subprocess, threading, time
from pathlib import Path

import bench

TICK = os.sysconf("SC_CLK_TCK")
# The first stage whose pattern appears anywhere in a stack claims the sample.
STAGES = [
    ("structures", r"StructureStart|JigsawPlacement|JigsawGenerator|createStructures|createReferences"),
    ("features", r"applyBiomeDecoration|PlacedFeature|FeaturePlaceContext|levelgen\.feature"),
    ("surface", r"buildSurface|SurfaceSystem|SurfaceRules"),
    ("carvers", r"applyCarvers|levelgen\.carver"),
    ("noise", r"fillFromNoise|doFill|NoiseChunk|DensityFunction"),
    ("biomes", r"createBiomes|fillBiomesFromNoise|BiomeSource"),
    ("light", r"lighting\.|LightEngine|starlight"),
    ("disk", r"RegionFile|SerializableChunkData|IOWorker|NbtIo|Deflater"),
]


def group(name: str) -> str:
    """"Worker-Main-12" -> "Worker-Main", so that a pool counts as one."""
    return re.sub(r"[-#\s]*(\[?\d+\]?)+$", "", name) or name


def thread_cpu(pid: int) -> dict[int, tuple[str, float]]:
    out = {}
    for t in Path(f"/proc/{pid}/task").iterdir():
        try:
            line = (t / "stat").read_text()
        except OSError:
            continue  # the thread ended
        name = line[line.index("(") + 1:line.rindex(")")]
        f = line[line.rindex(")") + 2:].split()
        out[int(t.name)] = (name, (int(f[11]) + int(f[12])) / TICK)
    return out


def read_dump(lines: list[str], stages: dict, frames: collections.Counter) -> None:
    """Count the RUNNABLE threads of one thread dump by group and stage."""
    name, state, stack = None, "", []
    for line in lines + ['"end"']:
        if line.startswith('"'):
            # A thread waiting in native code also says RUNNABLE; skip those.
            if name and state == "RUNNABLE" and stack and not re.search(r"Native Method|Unsafe\.park|EPoll", stack[0]):
                text = "\n".join(stack)
                stage = next((s for s, p in STAGES if re.search(p, text)), "other")
                stages[group(name)][stage] += 1
                if group(name).startswith(("Worker", "c2me", "Server")):
                    frames[f"{stage}: {re.sub(r'^.*?at (knot//)?', '', stack[0])}"] += 1
            name, state, stack = line.split('"')[1], "", []
        elif "java.lang.Thread.State:" in line:
            state = line.split()[1]
        elif line.lstrip().startswith("at "):
            stack.append(line.strip())


def run(v: dict, center: tuple[int, int], radius: int) -> dict:
    root = Path("/tmp/run") / v["name"]
    shutil.copytree("/server", root)
    for mod in v.get("mods", []):
        shutil.copy(Path("/extra") / mod, root / "mods" / mod)
    for path, text in v.get("configs", {}).items():
        (root / path).parent.mkdir(parents=True, exist_ok=True)
        (root / path).write_text(text)
    bench.SERVER, bench.SEED = root, "elysium"
    bench.configure()
    os.environ["JAVA_TOOL_OPTIONS"] = " ".join(v.get("jvm", []))
    s = bench.Server()
    s.wait(r"Done \(", 900)
    s.wait(r"Atlas world: spawn set to", 120)
    time.sleep(10)
    for c in ("cs world minecraft:overworld", "cs shape square", f"cs center {center[0]} {center[1]}", f"cs radius {radius}"):
        s.send(c)
    time.sleep(2)

    stages: dict = collections.defaultdict(collections.Counter)
    frames: collections.Counter = collections.Counter()
    cpu: dict[int, tuple[str, float]] = thread_cpu(s.proc.pid)
    first = dict(cpu)
    progress = re.compile(r"Processed: (\d+) chunks")
    done = re.compile(r"Task finished.*?Processed: (\d+) chunks")
    mark, begin, points, dumps = len(s.lines), time.time(), [], 0
    s.send("cs start")
    while True:
        time.sleep(4)
        start = len(s.lines)
        s.proc.send_signal(signal.SIGQUIT)  # Java answers with a thread dump
        time.sleep(1)
        read_dump(s.lines[start:], stages, frames)
        dumps += 1
        cpu.update(thread_cpu(s.proc.pid))
        seen = s.lines[mark:]
        if found := [m for line in seen if (m := progress.search(line))]:
            points.append((time.time() - begin, int(found[-1][1])))
        if any(done.search(line) for line in seen):
            break
        if time.time() - begin > 1500 or s.proc.poll() is not None:
            raise SystemExit("generation did not finish\n" + "\n".join(s.lines[-40:]))
    took = time.time() - begin
    chunks = points[-1][1]
    # Leave out the first 30% of the chunks, when Java is still warming up.
    warm = next((p for p in points if p[1] >= 0.3 * chunks), points[0])
    by_group: collections.Counter = collections.Counter()
    for tid, (name, secs) in cpu.items():
        by_group[group(name)] += secs - first.get(tid, (name, 0.0))[1]
    errors = [l for l in s.lines if re.search(r"/(ERROR|FATAL)\]|Exception", l) and "Error loading class" not in l]
    s.send("stop")
    try:
        s.proc.wait(180)
    except Exception:
        s.proc.kill()
    same = {}
    if os.environ.get("COMPARE"):
        keep = Path("/tmp/keep") / v["name"]
        shutil.copytree(root / "world", keep)
        first_world = Path("/tmp/keep") / json.loads(os.environ["VARIANTS"])[0]["name"]
        if keep != first_world:
            out = subprocess.run(["python3", "/job/compare.py", str(first_world), str(keep)], capture_output=True, text=True)
            same = {"compared_with_first": json.loads(out.stdout) if out.returncode == 0 else out.stderr[-500:]}
    shutil.rmtree(root)
    return same | {
        "name": v["name"], "chunks": chunks, "seconds": round(took), "cps": round(chunks / took, 1),
        "warm_cps": round((chunks - warm[1]) / max(1, points[-1][0] - warm[0]), 1),
        "cores_busy": round(sum(by_group.values()) / took, 2),
        "cpu_cores_by_thread": {k: round(x / took, 2) for k, x in by_group.most_common(12)},
        "dumps": dumps,
        "running_threads_per_dump": {g: {k: round(n / dumps, 2) for k, n in c.most_common()} for g, c in
                                     sorted(stages.items(), key=lambda i: -sum(i[1].values()))[:6]},
        "top_frames": frames.most_common(12), "errors": len(errors), "first_errors": [e[:300] for e in errors[:12]],
    }


def main() -> None:
    result = {"cpu": bench.cpu(), "variants": []}
    center = tuple(int(v) for v in os.environ["CENTER"].split())
    for v in json.loads(os.environ["VARIANTS"]):
        r = run(v, center, int(os.environ.get("RADIUS", "448")))
        result["variants"].append(r)
        print("VARIANT", json.dumps(r), flush=True)
        # Written after every variant, so a job that is cut off still answers.
        bench.RESULT.write_text(json.dumps(result))


if __name__ == "__main__":
    main()
