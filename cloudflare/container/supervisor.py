"""Runs the game server in the container and keeps its world safe in R2.

    supervisor.py                 restore, run, save every 5 minutes, sleep when empty
    supervisor.py send COMMAND    type COMMAND at the running server's console

The disk is empty at every start, so R2 holds the only lasting copy. A save is a
manifest that lists every file as SHA-256 chunks. Chunks go up first and the
manifest last, so a save that was cut off is never seen. Only files that changed
since the last save are read or sent.

SAVES_URL answers for R2 (the Saves class in game/src/index.ts). It refuses this
container once a newer one has started.
"""
import hashlib, json, os, random, re, shutil, signal, socket, subprocess, sys, threading, time, urllib.error, urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import voice_bridge

SERVER = Path(os.environ.get("SERVER_DIR", "/server"))
RUN = Path(os.environ.get("RUN_DIR", "/run/elysium"))
SAVES_URL = os.environ.get("SAVES_URL", "http://saves.internal")
STAGE, SOCKET, LOG = SERVER / ".saving", RUN / "console.sock", RUN / "server.log"

SAVED = ("world", "whitelist.json", "ops.json", "banned-players.json", "usercache.json")
# session.lock belongs to one process.
# Datapacks come with the image, so that a pack update reaches an old world.
SKIPPED = re.compile(r"(^|/)session\.lock$|^world/datapacks/")
# Distant Horizons writes to its database all the time, and a copy taken meanwhile
# may be broken. So it is saved only once the server has stopped. Saves before that
# list the copy from the last stop.
DATABASE = re.compile(r"(^|/)DistantHorizons\.sqlite[^/]*$")
CHUNK = 64 * 2**20  # one request to a Worker may carry at most 100 MB

# The 1:1 world (experiments/playable) is the plain "normal" level type, picks its spawn before "Done", and has no Chunksmith.
EARTH = (SERVER / "config" / "earth_tiles.json").exists()

SAVE_EVERY = float(os.environ.get("SAVE_EVERY", 300))
SLEEP_AFTER = float(os.environ.get("SLEEP_AFTER", 600))
HUNG_AFTER = 300


def request(method: str, path: str, body: bytes | None = None) -> bytes:
    for attempt in range(6):
        try:
            req = urllib.request.Request(f"{SAVES_URL}/{path}", data=body, method=method)
            with urllib.request.urlopen(req, timeout=120) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code < 500 and e.code != 429:
                raise SystemExit(f"{method} {path[:80]}: {e.code} {e.read()[:200]!r}")
            error = e
        except OSError as e:
            error = e
        time.sleep(2**attempt)
    raise OSError(f"{method} {path[:80]} kept failing: {error}")


class Store:
    """The world on disk against the newest save."""

    def __init__(self) -> None:
        self.files: dict[str, dict] = {}  # what the newest save holds
        self.stat: dict[str, tuple] = {}  # size and time of each file at that save

    def restore(self, manifest: str) -> None:
        self.files = json.loads(request("GET", manifest))["files"]
        with ThreadPoolExecutor(16) as pool:
            list(pool.map(self._fetch, self.files.items()))
        self.stat = {name: stat(SERVER / name) for name in self.files}

    def _fetch(self, item: tuple[str, dict]) -> None:
        name, entry = item
        dst = SERVER / name
        if not dst.resolve().is_relative_to(SERVER.resolve()):
            raise SystemExit(f"unsafe path in save: {name}")
        dst.parent.mkdir(parents=True, exist_ok=True)
        with dst.open("wb") as f:
            for digest in entry["chunks"]:
                data = request("GET", f"blobs/{digest}")
                if hashlib.sha256(data).hexdigest() != digest:
                    raise SystemExit(f"damaged save: {name}")
                f.write(data)

    def stage(self, stopped: bool = False) -> tuple[dict[str, tuple], list[str]]:
        """Copy changed files aside. Quick, so the server may write again soon."""
        now = {} if stopped else {n: s for n, s in self.stat.items() if DATABASE.search(n)}
        for root in SAVED:
            top = SERVER / root
            for p in [top] if top.is_file() else top.rglob("*"):
                name = p.relative_to(SERVER).as_posix()
                if p.is_file() and not SKIPPED.search(name) and (stopped or not DATABASE.search(name)):
                    now[name] = stat(p)
        changed = [n for n, s in now.items() if self.stat.get(n) != s]
        shutil.rmtree(STAGE, ignore_errors=True)
        for name in changed:
            (STAGE / name).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(SERVER / name, STAGE / name)
        return now, changed

    def upload(self, now: dict[str, tuple], changed: list[str], reason: str) -> None:
        if not changed and now.keys() == self.files.keys():
            return
        known = {c for f in self.files.values() for c in f["chunks"]}

        def send(name: str) -> tuple[str, dict]:
            size, chunks = 0, []
            with (STAGE / name).open("rb") as f:
                while data := f.read(CHUNK):
                    digest = hashlib.sha256(data).hexdigest()
                    if digest not in known:
                        request("PUT", f"blobs/{digest}", data)
                    size += len(data)
                    chunks.append(digest)
            return name, {"size": size, "chunks": chunks}

        with ThreadPoolExecutor(8) as pool:
            sent = dict(pool.map(send, changed))
        files = {n: sent.get(n) or self.files[n] for n in now}
        key = request("POST", "commit", json.dumps({"reason": reason, "files": files}).encode()).decode()
        self.files, self.stat = files, now
        shutil.rmtree(STAGE, ignore_errors=True)
        total = sum(f["size"] for f in sent.values())
        print(f"saved {key}: {len(changed)} of {len(files)} files, {total / 1e6:.1f} MB", flush=True)


def stat(p: Path) -> tuple:
    s = p.stat()
    return s.st_size, s.st_mtime_ns


class Game:
    def __init__(self) -> None:
        heap = os.environ.get("HEAP", "10G")
        jars = [*sorted((SERVER / "fabric").glob("*.jar")), *sorted((SERVER / "libraries").glob("*.jar"))]
        self.proc = subprocess.Popen(
            ["java", f"-Xms{heap}", f"-Xmx{heap}", "-XX:+UseCompactObjectHeaders",
             "-Dfabric.gameJarPath=server.jar", "-cp", ":".join(map(str, jars)),
             "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"],
            cwd=SERVER, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace",
            start_new_session=True)  # a signal meant for us must not reach Java first
        self.lines: list[str] = []
        self.dropped = 0  # how many old lines were forgotten
        self.new_line = threading.Condition()
        self.typing = threading.Lock()
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self) -> None:
        with LOG.open("a") as log:
            for line in self.proc.stdout:
                log.write(line)
                log.flush()
                with self.new_line:
                    self.lines.append(line.rstrip())
                    if len(self.lines) > 5000:
                        del self.lines[:1000]
                        self.dropped += 1000
                    self.new_line.notify_all()
        with self.new_line:
            self.new_line.notify_all()

    @property
    def running(self) -> bool:
        return self.proc.poll() is None

    def end(self) -> int:
        return self.dropped + len(self.lines)

    def since(self, mark: int) -> list[str]:
        return self.lines[max(0, mark - self.dropped):]

    def type(self, command: str) -> None:
        with self.typing:
            self.proc.stdin.write(command.replace("\n", " ") + "\n")
            self.proc.stdin.flush()

    def wait(self, pattern: str, seconds: float, mark: int) -> re.Match:
        deadline = time.time() + seconds
        with self.new_line:
            while True:
                for line in self.since(mark):
                    if m := re.search(pattern, line):
                        return m
                mark = self.end()
                left = deadline - time.time()
                if left <= 0 or not self.running:
                    raise TimeoutError(f"no /{pattern}/ from the server")
                self.new_line.wait(min(left, 1))

    def ask(self, command: str, pattern: str, seconds: float = HUNG_AFTER) -> re.Match:
        mark = self.end()
        self.type(command)
        return self.wait(pattern, seconds, mark)


# Console lines look like "[12:00:00] [Server thread/INFO]: text". Anchoring on
# that stops a player's chat message from passing for the server's own answer.
SAYS = r"\[Server thread/INFO\](?: \([^)]*\))?: "


def configure() -> None:
    level = "level-type=minecraft\\:normal" if EARTH else next(
        l for l in (SERVER / "server.properties.atlas").read_text().splitlines() if l.startswith("level-type="))
    (SERVER / "eula.txt").write_text("eula=true\n")
    (SERVER / "server.properties").write_text("\n".join([
        level, f"level-seed={os.environ.get('SEED', '')}",
        f"online-mode={os.environ.get('ONLINE_MODE', 'true')}", "white-list=true", "enforce-whitelist=true",
        "motd=Elysium", "difficulty=normal", "max-players=8", "view-distance=10", "simulation-distance=8",
        # The supervisor handles sleeping and hanging itself.
        "pause-when-empty-seconds=-1", "max-tick-time=-1",
        # Gliders, thermals and the grapple hold players up; vanilla kicks anyone who stays up for four seconds.
        "allow-flight=true",
        # The allowlist is the guard. Vanilla's spawn protection silently stops everyone but operators from using a block
        # within 16 of the world spawn, where the first campfires are.
        "spawn-protection=0",
        # Lets the pregen datapack use Chunksmith, which only operators may.
        "function-permission-level=4", ""]))


def sync_allowlist(game: Game) -> None:
    want = {n.lower(): n for n in os.environ.get("ALLOWED", "").split(",") if n}
    path = SERVER / "whitelist.json"
    have = {e["name"].lower(): e["name"] for e in json.loads(path.read_text())} if path.exists() else {}
    for key in have.keys() - want.keys():
        game.type(f"whitelist remove {have[key]}")
    for key in want.keys() - have.keys():
        game.type(f"whitelist add {want[key]}")


def warm_up(game: Game) -> None:
    """Generate one new chunk before anyone can join.

    The first new chunk after a start waits while Minecraft puts the features of
    every biome in order. With this many biomes that froze the game for 40-90 s,
    and a player who joined meanwhile was dropped.
    """
    # The console stands at the world's spawn. The spot is random because a chunk
    # that already exists would not be generated.
    x, z = (random.choice((-1, 1)) * random.randint(4000, 12000) for _ in range(2))
    chunk, began = f"execute positioned ~{x} ~ ~{z} run forceload", time.time()
    game.ask(f"{chunk} add ~ ~", SAYS + "Marked chunk", 600)
    game.type(f"{chunk} remove ~ ~")
    print(f"first new chunk after {time.time() - began:.0f} s", flush=True)


def generating(game: Game) -> bool:
    """Is Chunksmith at work? Its answer is either a progress line or "No tasks"."""
    if EARTH:
        return False
    try:
        return game.ask("cs progress", r"\[Chunksmith\] (No tasks running|Task running)", 10)[1] == "Task running"
    except TimeoutError:
        return False


def save(game: Game, store: Store, reason: str) -> None:
    # The flush below stops the game until everything is on disk. So hand the world
    # over first with a save that does not wait, and give the disk a moment: on a copy
    # of the live world the longest stop fell from about 900 ms to 150. Chunksmith
    # keeps up to 1,000 chunks waiting to be written, over 20 seconds: pause it, and
    # wait longer.
    paused = generating(game)
    try:
        try:
            if paused:
                game.ask("cs pause", "Chunksmith: drain finished", 60)
            game.ask("save-all", SAYS + "Saved the game")
            time.sleep(15 if paused else 4)
        except TimeoutError:
            if not paused:
                raise  # the game hangs
        game.ask("save-off", SAYS + "(Automatic saving is now disabled|Saving is already turned off)")
        game.ask("save-all flush", SAYS + "Saved the game")
        now, changed = store.stage()
    finally:
        game.type("save-on")
        if paused:
            game.type("cs continue")
    store.upload(now, changed, reason)


def report_crash(game: Game, hung: bool) -> None:
    """Send what is known about a crash to R2 (game.py crashes): the disk goes with the container."""
    try:
        if hung and game.running:
            game.proc.send_signal(signal.SIGQUIT)  # Java prints what every thread is doing
            time.sleep(5)
        written = sorted((SERVER / "crash-reports").glob("*.txt"), key=lambda p: p.stat().st_mtime)
        parts = [p.read_bytes()[:200_000] for p in written[-1:]]
        parts += [p.read_bytes()[:100_000] for p in SERVER.glob("hs_err_pid*.log")]  # Java itself fell over
        with LOG.open("rb") as log:
            log.seek(max(0, LOG.stat().st_size - 400_000))
            parts.append(log.read())
        print("crash kept as " + request("PUT", "crashes/" + ("hung" if hung else "crashed"), b"\n\n========\n\n".join(parts)).decode(), flush=True)
    except (OSError, SystemExit) as e:  # a lost report must not keep the server down
        print(f"could not keep the crash report: {e}", flush=True)


class Console(threading.Thread):
    """Lets `supervisor.py send` reach the server. Also holds "stay-awake" and "threads"."""

    def __init__(self, game: Game) -> None:
        super().__init__(daemon=True)
        self.game, self.awake_until = game, 0.0
        SOCKET.unlink(missing_ok=True)
        self.listener = socket.socket(socket.AF_UNIX)
        self.listener.bind(str(SOCKET))
        self.listener.listen()

    def run(self) -> None:
        while True:
            conn, _ = self.listener.accept()
            with conn:
                try:
                    conn.sendall(self.answer(conn.makefile().readline().strip()).encode())
                except OSError:
                    pass

    def answer(self, command: str) -> str:
        if m := re.fullmatch(r"stay-awake (\d+)", command):
            self.awake_until = time.time() + 60 * int(m[1])
            return f"staying awake for {m[1]} minutes\n"
        mark = self.game.end()
        if command == "threads":  # what a server that does not answer is doing
            self.game.proc.send_signal(signal.SIGQUIT)
            time.sleep(2)
            dump = "\n".join(self.game.since(mark))
            return dump[dump.find('"Server thread"'):][:6000] + "\n"
        self.game.type(command)
        time.sleep(2)  # the console does not say when an answer is complete
        return "\n".join(self.game.since(mark)) + "\n"


def send(command: str) -> None:
    with socket.socket(socket.AF_UNIX) as s:
        s.connect(str(SOCKET))
        s.sendall(command.encode() + b"\n")
        print(s.makefile().read(), end="")


def main() -> int:
    RUN.mkdir(parents=True, exist_ok=True)
    stopping = threading.Event()
    signal.signal(signal.SIGTERM, lambda *_: stopping.set())

    store, began = Store(), time.time()
    if manifest := os.environ.get("RESTORE"):
        store.restore(manifest)
        print(f"restored {len(store.files)} files in {time.time() - began:.0f} s", flush=True)
    configure()

    voice_bridge.serve()
    game = Game()
    try:
        game.wait(SAYS + r"Done \(", 1100, 0)
        if not store.files and not EARTH:
            # The atlas mod picks a new world's spawn a few seconds after "Done".
            game.wait(SAYS + "Atlas world: spawn set to", 120, 0)
        sync_allowlist(game)
        # Otherwise the server pulls fast players back after a stutter.
        game.type("gamerule player_movement_check false")
        # The spawn is in a ruined city, where a random spot nearby can be a tower top.
        game.type("gamerule respawn_radius 0")
        if not EARTH:
            warm_up(game)
    except TimeoutError as e:
        # Nothing was played, so there is nothing to save.
        report_crash(game, game.running)
        game.proc.kill()
        print(f"the server did not start: {e}", flush=True)
        return 1
    console = Console(game)
    console.start()
    request("POST", "phase/ready")
    print(f"ready after {time.time() - began:.0f} s", flush=True)

    busy = saved = time.time()
    hung = False
    while game.running and not stopping.wait(15):
        try:
            if int(game.ask("list", SAYS + r"There are (\d+) of a max")[1]):
                busy = time.time()
            if time.time() - saved > SAVE_EVERY:
                saved = time.time()
                save(game, store, "timer")
        except TimeoutError:
            hung = game.running
            break
        except OSError as e:
            print(f"save failed, will try again: {e}", flush=True)  # players keep playing
        if time.time() - max(busy, console.awake_until) > SLEEP_AFTER:
            if not generating(game):
                break
            busy = time.time()  # look again in SLEEP_AFTER seconds

    if not game.running or hung:
        # The files may be half written. The last save stays the newest.
        print("the server " + ("hung" if hung else "crashed") + "; keeping the last save", flush=True)
        report_crash(game, hung)
        game.proc.kill()
        return 1

    request("POST", "phase/stopping")
    game.type("stop")
    try:
        code = game.proc.wait(300)
    except subprocess.TimeoutExpired:
        game.proc.kill()
        print("the server did not stop; keeping the last save", flush=True)
        return 1
    if code:
        print(f"the server stopped with code {code}; keeping the last save", flush=True)
        return 1
    store.upload(*store.stage(stopped=True), "stop")
    return 0


if __name__ == "__main__":
    if sys.argv[1:2] == ["send"]:
        send(" ".join(sys.argv[2:]))
    else:
        sys.exit(main())
