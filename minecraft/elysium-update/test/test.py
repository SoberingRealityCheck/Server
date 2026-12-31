#!/usr/bin/env python3
"""Update a small made-up pack from a made-up page, and break it in every way we could think of. No game needed.

usage: test.py          needs Java 25 on the PATH, MC_CP as for ../build.sh, and Python's cryptography
"""
import base64, gzip, hashlib, http.server, importlib.util, io, json, os, pathlib, random, shutil, subprocess, sys, tempfile, threading, time, zipfile

from cryptography.hazmat.primitives import serialization as ser
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

HERE = pathlib.Path(__file__).resolve().parent
CP = os.environ["MC_CP"]
work = pathlib.Path(tempfile.mkdtemp(prefix="update-test-"))
sha = lambda b: hashlib.sha256(b).hexdigest()
# The two functions that cut jars, as friend_pack.py has them.
source = (HERE.parents[2] / "experiments/playable/friend_pack.py").read_text()
cut = {"io": io, "zipfile": zipfile, "hashlib": hashlib, "zlib": __import__("zlib")}
exec(source[source.index("def steady("):source.index("MODRINTH, SMALL")], cut)

sys.path.insert(0, str(HERE.parent)); sys.dont_write_bytecode = True
from signature import message
key, backup = Ed25519PrivateKey.generate(), Ed25519PrivateKey.generate()
ssh = lambda k: k.public_key().public_bytes(ser.Encoding.OpenSSH, ser.PublicFormat.OpenSSH).decode()
classes = work / "classes"
subprocess.run(["javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:none", "-d", classes, "-cp", CP, *[HERE.parent / "src/main/java/dev/elysium/update" / f"{n}.java" for n in ("Swap", "PackList", "Updater")], HERE / "Drive.java"], check=True)
(classes / "elysium_update.pub").write_text(f"{ssh(key)} release\n{ssh(backup)} backup\n")

rng = random.Random(1)
noise = lambda n: rng.randbytes(n)
def jar(entries):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        for n, d in entries.items(): z.writestr(n, d)
    return cut["steady"](out.getvalue())

page = {"head": {}, "files": {}, "asked": [], "break": None}
class Page(http.server.BaseHTTPRequestHandler):
    def log_message(self, *_): pass
    def do_GET(self):
        if self.headers.get("Authorization") != "Bearer " + "a" * 64: return self.send_error(403)
        if page["break"] == "redirect": self.send_response(302); self.send_header("Location", "http://127.0.0.1:1/"); return self.end_headers()
        data = json.dumps(page["head"]).encode() if self.path == "/update/head" else page["files"].get(self.path.removeprefix("/update/file/"))
        if data is None: return self.send_error(404)
        code, r = 200, self.headers.get("Range")
        if r:
            b, e = map(int, r.removeprefix("bytes=").split("-")); data, code = data[b:e + 1], 206
        is_list = self.path.endswith(page["head"].get("list", "-"))
        if self.path != "/update/head" and not is_list:
            page["asked"].append(len(data))
            if page["break"] == "damage": data = bytes([data[0] ^ 1]) + data[1:]
            if page["break"] == "short": self.send_response(code); self.send_header("Content-Length", str(len(data))); self.end_headers(); self.wfile.write(data[:len(data) // 2]); self.close_connection = True; return
        self.send_response(code); self.send_header("Content-Length", str(len(data))); self.end_headers(); self.wfile.write(data)
server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Page)
threading.Thread(target=server.serve_forever, daemon=True).start()
URL = f"http://127.0.0.1:{server.server_port}"

def listing(files, serial, signer=key, tweak=lambda l: None):
    rows = []
    for p, d in files.items():
        row = {"path": p, "sha256": sha(d), "size": len(d)}
        if len(d) < 2000: row["inline"] = base64.b64encode(d).decode()
        elif p.endswith(".jar"): row["pieces"] = cut["pieces"](d)
        rows.append(row)
    made = {"format": 1, "serial": serial, "version": f"v{serial}", "notes": "", "minecraft": "26.2", "loader": "0.20.1", "files": rows}
    tweak(made)
    body = json.dumps(made).encode()
    return body, signer.sign(message(body))

def install(files, serial):
    game = pathlib.Path(tempfile.mkdtemp(dir=work, prefix="game "))  # a space, as in "Application Support"
    body, sig = listing(files, serial)
    for p, d in {**files, "config/elysium-update/list.json": body,
                 "config/elysium-update/page.json": json.dumps({"page": URL, "key": "a" * 64}).encode(), "options.txt": b"mine", "saves/w/level.dat": b"world"}.items():
        (game / p).parent.mkdir(parents=True, exist_ok=True); (game / p).write_bytes(d)
    return game

def offer(files, serial, **how):
    body, sig = listing(files, serial, **how)
    packed = gzip.compress(body)
    page.update(head={"serial": serial, "version": f"v{serial}", "list": sha(packed), "signature": base64.b64encode(sig).decode()}, files={sha(d): d for d in files.values()} | {sha(packed): packed}, asked=[], **{"break": None})

def java(*args, main="Drive", check=False):
    r = subprocess.run(["java", "-cp", f"{classes}:{CP}", f"dev.elysium.update.{main}", *map(str, args)], text=True, capture_output=True)
    return ((r.stdout.strip() or r.stderr.strip()[-400:]) or "-").splitlines()[-1]

def holds(game, files):
    ours = {p.relative_to(game).as_posix(): p.read_bytes() for top in ("mods", "config", "resourcepacks") for p in (game / top).rglob("*") if p.is_file() and "elysium-update" not in p.parts}
    return ours == {p: d for p, d in files.items()}

failed = 0
def check(name, ok, note=""):
    global failed
    failed += not ok
    print("ok  " if ok else "FAIL", name, note)

big = {f"data/{i}.json": noise(3000) for i in range(3000)} | {"roads.bin": noise(2_000_000)}
one = {"mods/a.jar": jar(big), "mods/gone.jar": jar({"x": noise(5000)}), "mods/elysium_update.jar": jar({"u": noise(3000)}), "resourcepacks/p/pack.png": noise(9000),
       "config/set.json": b"{1}", "config/same.json": b"{s}", "config/theirs.json": b"{t}"}
two = {k: v for k, v in one.items() if k != "mods/gone.jar"} | {"mods/a.jar": jar(big | {"data/77.json": noise(3000), "data/new.json": noise(2000)}), "mods/new.jar": jar({"n": noise(4000)}),
       "mods/elysium_update.jar": jar({"u": noise(3100)}), "config/set.json": b"{2}", "config/twin1.json": b"{tw}", "config/twin2.json": b"{tw}"}

# The plain way, with a player's own changes: a setting, another setting the pack also changed, a mod of their own, a jar shared by a hard link.
game = install(one, 1); offer(two, 2)
(game / "config/same.json").write_bytes(b"{mine}"); (game / "config/set.json").write_bytes(b"{edited}"); (game / "mods/own.jar").write_bytes(b"own")
os.link(game / "mods/a.jar", work / "store.jar")
said = java("stage", game)
check("downloads only what changed", said.startswith("staged") and 0 < sum(page["asked"]) < 0.1 * len(two["mods/a.jar"]), f"{said}; {sum(page['asked'])} of {sum(map(len, two.values()))} bytes in {len(page['asked'])} requests")
check("nothing changes before the swap", (game / "mods/a.jar").read_bytes() == one["mods/a.jar"] and (game / "mods/gone.jar").exists())
check("the swap", java(game, main="Swap") == "done")
want = two | {"config/same.json": b"{mine}", "mods/own.jar": b"own"}
check("the new pack is in, the player's changes stay", holds(game, want) and (game / "options.txt").read_bytes() == b"mine" and (game / "saves/w/level.dat").exists())
check("a jar other instances share is untouched", (work / "store.jar").read_bytes() == one["mods/a.jar"])
java("tidy", game)
check("the replaced setting is kept", (game / "elysium-update/yours/config/set.json").read_bytes() == b"{edited}" and [p.name for p in (game / "elysium-update").iterdir()] == ["yours"])
check("then it is up to date", java("stage", game) == "none")
offer(one, 1); check("an older signed list is no update", java("stage", game) == "none")

game = install(one, 1); offer(two, 2, signer=backup); check("the backup key signs too", java("stage", game).startswith("staged"))
game = install(one, 1); offer(two, int(time.time()) + 3600); check("a release number an hour ahead is fine", java("stage", game).startswith("staged"))

# Lies: each must leave the pack alone.
def lie(name, act, want="refused", files=two):
    game = install(one, 1); offer(files, 2); act()
    said = java("stage", game)
    check(name, said.startswith(want) and holds(game, one) and not (game / "elysium-update/state").exists(), said)
def signed(tweak): return lambda: offer(two, 2, tweak=tweak)
lie("a list signed by someone else", lambda: offer(two, 2, signer=Ed25519PrivateKey.generate()))
def forged():
    body, sig = listing(two, 2); packed = gzip.compress(body.replace(b'"v2"', b'"v3"')); page["files"][sha(packed)] = packed; page["head"].update(list=sha(packed), signature=base64.b64encode(sig).decode())
lie("a list changed after signing", forged)
def plainly():
    body, _ = listing(two, 2); page["head"].update(signature=base64.b64encode(key.sign(body)).decode())
lie("a signature made for something else", plainly)
lie("no signature", lambda: page["head"].update(signature=""))
lie("a signature with bytes missing", lambda: page["head"].update(signature=base64.b64encode(bytes(63)).decode()))
for ahead in (2 * 86400, 2 ** 62 - int(time.time())):
    lie(f"a number {ahead} seconds ahead", lambda ahead=ahead: offer(two, int(time.time()) + ahead))
def replay():
    body, sig = listing(one, 1); packed = gzip.compress(body); page["files"][sha(packed)] = packed; page["head"].update(list=sha(packed), signature=base64.b64encode(sig).decode())
lie("an old list under a new number", replay, "none")
for bad in ("../x.jar", "mods/../../x", "/etc/x", "options.txt", "saves/w/level.dat", "mods/a\tb", "mods\\x", "C:/x", "mods/x:y", "elysium-update/state"):
    lie(f"a signed path outside the pack: {bad!r}", signed(lambda l, bad=bad: l["files"][0].update(path=bad)))
lie("a signed address elsewhere", signed(lambda l: l["files"][0].update(url="https://example.com/x")))
def damage(): page["break"] = "damage"
def short(): page["break"] = "short"
def redirect(): page["break"] = "redirect"
lie("damaged files", damage); lie("downloads that break off", short); lie("a redirect", redirect)
game = install(one, 1); offer(two, 2); short(); java("stage", game); page["break"] = None
check("tries again after a broken download", java("stage", game).startswith("staged") and java(game, main="Swap") == "done" and holds(game, two))

# A swap that fails goes back; one that is cut off carries on.
game = install(one, 1); offer(two, 2); java("stage", game)
plan = (game / "elysium-update/plan").read_text().splitlines()
check("the updater itself goes in last", plan[-1].startswith("put\tconfig/elysium-update") and any("elysium_update.jar" in l for l in plan[-3:]))
for at in range(len(plan)):
    game = install(one, 1); java("stage", game)
    said = java("break", game, at)
    if not (said.startswith("failed") and holds(game, one)): check(f"goes back when step {at} fails", False, said)
check(f"goes back when any of {len(plan)} steps fails", True)
for at in range(2 * len(plan)):
    game = install(one, 1); java("stage", game)
    java("cut", game, at)
    said = java(game, main="Swap")
    if not (said == "done" and holds(game, two)): check(f"carries on after being cut off at move {at}", False, said)
check(f"carries on after being cut off at any of {2 * len(plan)} moves", True)
game = install(one, 1); (game / "mods/gone.jar").rename(game / "mods/gone.jar.disabled"); (game / "mods/a.jar").rename(game / "mods/a.jar.disabled"); java("stage", game); java(game, main="Swap")
check("a mod that is turned off stays off", (game / "mods/a.jar.disabled").read_bytes() == two["mods/a.jar"] and not (game / "mods/a.jar").exists() and not (game / "mods/gone.jar.disabled").exists())
if hasattr(os, "symlink"):
    game = install(one, 1); outside = work / "outside"; shutil.move(game / "config", outside); os.symlink(outside, game / "config")
    said = java("stage", game); check("doesn't follow a linked folder", not said.startswith("staged"), said)
shutil.rmtree(work)
print("FAILED" if failed else "all passed")
sys.exit(bool(failed))
