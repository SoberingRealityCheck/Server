"""Speed test for the Elysium server. Prints progress, writes /job/result.json.

What each number says:
  cpu.single_s     fixed pure-Python loop on one core, lower is better. No
                   Minecraft in it, so it compares hosts and nothing else.
  cpu.scaling      how many cores' worth of work 4 processes really get.
  boot_s           process start to "Done".
  worldgen         chunks per second for a square of new terrain at spawn, plus the
                   tick time while it ran (what players feel when exploring).
  sprint_mspt      average ms per tick with the area loaded and nothing
                   generating. One thread does this, so extra cores don't help.

A tick has 50 ms. Above that the game runs slow.
"""
import json, multiprocessing, os, re, subprocess, threading, time
from pathlib import Path

SERVER = Path(os.environ.get("SERVER_DIR", "/server"))
RESULT = Path(os.environ.get("RESULT", "/job/result.json"))
HEAP = os.environ.get("HEAP", "10G")
RADIUS = int(os.environ.get("RADIUS", "256"))        # blocks, square
SPRINT_TICKS = int(os.environ.get("SPRINT_TICKS", "1200"))
SEED = "elysium-bench"


def spin(n: int = 12_000_000) -> float:
    t, x = time.perf_counter(), 1
    for _ in range(n):
        x = (x * 1103515245 + 12345) & 0x7FFFFFFF
    return time.perf_counter() - t


def cpu() -> dict:
    info = Path("/proc/cpuinfo").read_text()
    model = re.search(r"model name\s*:\s*(.+)", info)
    single = min(spin() for _ in range(3))
    with multiprocessing.Pool(4) as pool:
        t = time.perf_counter()
        pool.map(spin, [12_000_000] * 4)
        four = time.perf_counter() - t
    mem = int(re.search(r"MemTotal:\s*(\d+)", Path("/proc/meminfo").read_text())[1])
    return {"model": model[1] if model else None, "cores": os.cpu_count(), "mem_gib": round(mem / 2**20, 1),
            "single_s": round(single, 2), "scaling": round(4 * single / four, 2)}


class Server:
    def __init__(self) -> None:
        jars = [*sorted((SERVER / "fabric").glob("*.jar")), *sorted((SERVER / "libraries").glob("*.jar"))]
        self.started = time.time()
        self.lines: list[str] = []
        self.new_line = threading.Condition()
        self.proc = subprocess.Popen(
            ["java", f"-Xms{HEAP}", f"-Xmx{HEAP}", "-XX:+UseCompactObjectHeaders",
             f"-Dfabric.gameJarPath={SERVER / 'server.jar'}", "-cp", ":".join(map(str, jars)),
             "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"],
            cwd=SERVER, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace")
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self) -> None:
        for line in self.proc.stdout:
            with self.new_line:
                self.lines.append(line.rstrip())
                self.new_line.notify_all()
        with self.new_line:
            self.new_line.notify_all()

    def wait(self, pattern: str, timeout: float, start: int = 0) -> re.Match:
        """First match at or after line `start`. Fails loudly with the log tail."""
        deadline, i = time.time() + timeout, start
        with self.new_line:
            while True:
                while i < len(self.lines):
                    if m := re.search(pattern, self.lines[i]):
                        return m
                    i += 1
                left = deadline - time.time()
                if left <= 0 or self.proc.poll() is not None:
                    why = "timed out" if left <= 0 else f"server exited {self.proc.returncode}"
                    raise SystemExit(f"{why} waiting for /{pattern}/\n" + "\n".join(self.lines[-40:]))
                self.new_line.wait(min(left, 1))

    def ask(self, command: str, pattern: str, timeout: float = 60) -> re.Match:
        start = len(self.lines)
        self.send(command)
        return self.wait(pattern, timeout, start)

    def send(self, command: str) -> None:
        self.proc.stdin.write(command + "\n")
        self.proc.stdin.flush()


def configure() -> None:
    level = next((l for l in (SERVER / "server.properties.atlas").read_text().splitlines() if l.startswith("level-type=")))
    (SERVER / "eula.txt").write_text("eula=true\n")
    (SERVER / "server.properties").write_text("\n".join([
        level, f"level-seed={SEED}", "online-mode=true", "white-list=true", "server-ip=127.0.0.1",
        "max-tick-time=-1", "pause-when-empty-seconds=-1", "view-distance=10", "simulation-distance=10", ""]))
    # The pregenerator slows itself down to protect players. Here that would
    # measure its throttle instead of the machine.
    f = SERVER / "config/chunksmith/config.json"
    c = json.loads(f.read_text())
    c.update(ioThrottle=False, autoPauseOnOverload=False, pregenSettle=False, lodEnabled="false")
    f.write_text(json.dumps(c, indent=2))


def main() -> None:
    result = {"heap": HEAP, "cpu": cpu()}
    print("cpu", result["cpu"], flush=True)

    configure()
    s = Server()
    s.wait(r"Done \(", 900)
    result["boot_s"] = round(time.time() - s.started, 1)
    print("boot_s", result["boot_s"], flush=True)

    # The atlas mod picks the spawn just after "Done".
    spawn = s.wait(r"Atlas world: spawn set to (-?\d+) -?\d+ (-?\d+)", 120)
    x, z = (int(v) for v in (os.environ["CENTER"].split() if os.environ.get("CENTER") else spawn.groups()))
    print("center", x, z, flush=True)

    for c in ("cs world minecraft:overworld", "cs shape square", f"cs center {x} {z}", f"cs radius {RADIUS}"):
        s.send(c)
    time.sleep(2)
    begin, mark, during = time.time(), len(s.lines), []
    s.send("cs start")
    done = re.compile(r"Task finished.*?([\d,]+) chunks")
    while not (m := next(filter(None, map(done.search, s.lines[mark:])), None)):
        if time.time() - begin > 2400 or s.proc.poll() is not None:
            raise SystemExit("world generation did not finish\n" + "\n".join(s.lines[-40:]))
        time.sleep(5)
        during.append(float(s.ask("tick query", r"Average time per tick: ([\d.]+)", 120)[1]))
    took, chunks = time.time() - begin, int(m[1].replace(",", ""))
    during.sort()
    result["worldgen"] = {"center": [x, z], "chunks": chunks, "seconds": round(took, 1), "chunks_per_s": round(chunks / took, 2),
                          "mspt_median": during[len(during) // 2] if during else None, "mspt_worst": during[-1] if during else None}
    print("worldgen", result["worldgen"], flush=True)

    # 256 chunks is the most one forceload command takes.
    s.send(f"forceload add {x - 128} {z - 128} {x + 127} {z + 127}")
    time.sleep(20)
    m = s.ask(f"tick sprint {SPRINT_TICKS}", r"Sprint completed with ([\d.]+) ticks per second, or ([\d.]+) ms per tick", 900)
    result["sprint_mspt"] = float(m[2])
    print("sprint_mspt", result["sprint_mspt"], flush=True)

    status = Path(f"/proc/{s.proc.pid}/status").read_text()
    result["peak_rss_gib"] = round(int(re.search(r"VmHWM:\s*(\d+)", status)[1]) / 2**20, 2)
    result["world_mb"] = round(sum(p.stat().st_size for p in (SERVER / "world").rglob("*") if p.is_file()) / 1e6, 1)
    s.send("stop")
    try:
        s.proc.wait(120)
    except subprocess.TimeoutExpired:
        s.proc.kill()
    RESULT.write_text(json.dumps(result, indent=2))
    print("RESULT", json.dumps(result), flush=True)


if __name__ == "__main__":
    main()
