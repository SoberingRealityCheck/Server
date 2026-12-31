#!/usr/bin/env python3
"""Clay's side of a release, typed at a real terminal: setup, signing, the backup code, new keys, and lists that must be refused.

usage: sign_test.py          needs ssh-keygen and Python's cryptography
"""
import base64, hashlib, json, os, pathlib, pty, re, select, signal, subprocess, sys, tempfile, time

sys.dont_write_bytecode = True
HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from signature import fits

work = pathlib.Path(tempfile.mkdtemp(prefix="sign-test-"))
repo, home = work / "a repo", work / "home"
repo.mkdir()
(repo / "sign.py").write_bytes((HERE.parent / "sign.py").read_bytes())
failed = 0


def check(name, ok, note=""):
    global failed
    failed += not ok
    print("ok  " if ok else "FAIL", name, "" if ok else note)


def run(program, *args, answers=(), **env):
    """Answers are (what to wait for, what to type); a function gets the screen so far."""
    pid, tty = pty.fork()
    if pid == 0:
        signal.signal(signal.SIGINT, signal.SIG_DFL)  # a shell in the background passes on that it is ignored
        os.environ.update(ELYSIUM_SIGN=str(home), **env)
        os.execvp(sys.executable, [sys.executable, str(program), *args])
    screen, seen, answers, end = "", 0, list(answers), time.time() + 60
    while time.time() < end:
        if answers and (m := re.search(answers[0][0], screen[seen:])):
            seen += m.end()
            reply = answers.pop(0)[1]
            time.sleep(0.2)  # the prompt comes just before the terminal stops showing what is typed
            os.write(tty, ((reply(screen) if callable(reply) else reply) + "\n").encode())
        if select.select([tty], [], [], 0.2)[0]:
            try:
                part = os.read(tty, 65536)
            except OSError:
                break
            if not part:
                break
            screen += part.decode(errors="replace")
    else:
        os.kill(pid, signal.SIGKILL)
        screen += "\n(killed after a minute)"
    return os.waitstatus_to_exitcode(os.waitpid(pid, 0)[1]), screen


code = lambda screen: "".join(re.findall(r"^    ((?:[0-9a-f]{8} ?){8})\r?$", screen, re.M)[-1:]).replace(" ", "")
new = [("Enter passphrase[^:]*: ", "four random pirate words"), ("again: ", "four random pirate words")]
kept = {}


def keep(screen):
    kept["code"] = code(screen)
    return kept["code"]


def write(serial, page="https://page.example", tweak=lambda l: None, dump=lambda l: json.dumps(l, separators=(",", ":")), **files):
    inline = json.dumps({"page": page, "key": "k"}).encode()
    rows = [{"path": "config/elysium-update/page.json", "sha256": hashlib.sha256(inline).hexdigest(), "size": len(inline), "inline": base64.b64encode(inline).decode()}]
    rows += [{"path": f"mods/{n}.jar", "sha256": hashlib.sha256(v.encode()).hexdigest(), "size": 1} for n, v in files.items()]
    made = {"format": 1, "serial": serial, "version": f"v{serial}", "notes": "Boats", "minecraft": "26.2", "loader": "0.20.1", "files": rows}
    tweak(made)
    (repo / "list.json").write_text(dump(made))
    return (repo / "list.json").read_bytes()


def by(body):
    f = repo / "list.sig"
    return fits(body, f.read_text(), (repo / "keys.pub").read_text()) if f.exists() else None


now = int(time.time())
status, screen = run(repo / "sign.py", "setup", answers=[*new, ("hidden\\): ", "\x03")])
check("stopped at the backup code, it says the setup isn't finished", status != 0 and "NOT FINISHED" in screen and not (repo / "keys.pub").exists(), screen)
status, screen = run(repo / "sign.py", "setup", answers=[("Enter passphrase[^:]*: ", ""), ("again: ", ""), *new, ("hidden\\): ", "not the code"), ("start over: ", ""), ("hidden\\): ", lambda s: keep(s)[:40]), ("start over: ", lambda _: kept["code"][40:])])
check("setup, after an empty passphrase and a mistyped code", status == 0 and len(kept.get("code", "")) == 64, screen)
sign = home / "sign"
check("only its owner can read the folder and the key", home.stat().st_mode & 0o077 == 0 and (home / "key").stat().st_mode & 0o077 == 0)
raw = bytes.fromhex(kept["code"])
stored = b"".join(p.read_bytes() for top in (home, repo) for p in top.rglob("*") if p.is_file())
check("the backup code is nowhere on the disk", raw not in stored and kept["code"].encode() not in stored and base64.b64encode(raw)[:40] not in stored)
check("the key needs the passphrase", subprocess.run(["ssh-keygen", "-y", "-P", "", "-f", home / "key"], capture_output=True).returncode != 0)
finished = (repo / "keys.pub").read_text(), (home / "key").read_bytes()
(repo / "keys.pub").unlink()
status, screen = run(repo / "sign.py", "setup")
check("setup once more only brings the public keys back", status == 0 and finished == ((repo / "keys.pub").read_text(), (home / "key").read_bytes()), screen)

passphrase = [("passphrase[^:]*: ", "four random pirate words")]
body = write(now - 500, a="1", gone="1")
status, screen = run(sign, answers=passphrase)
check("signs a first release", status == 0 and by(body) == "release", screen)
status, screen = run(sign, answers=passphrase)
check("signs the same release again", status == 0 and by(body) == "release" and "signed v" in (repo / "outcome.txt").read_text(), screen)
status, screen = run(sign, answers=[("passphrase[^:]*: ", "wrong")])
check("a wrong passphrase then leaves the signature alone, and says so", status != 0 and by(body) == "release" and "Not signed" in (repo / "outcome.txt").read_text(), screen)
body = write(now - 400, a="2", b="1")
status, screen = run(sign, answers=passphrase)
check("shows what is new", status == 0 and by(body) == "release" and all(re.search(p, screen) for p in ("new +b.jar", "changed +a.jar", "removed +gone.jar", "Boats", "https://page.example")), screen)
body = write(now - 300, a="3")
check("a wrong passphrase signs nothing", run(sign, answers=[("passphrase[^:]*: ", "wrong")])[0] != 0 and by(body) is None)
body = write(now - 300, page="https://other.example", a="3")
status, screen = run(sign, answers=[("expected that: ", "no")])
check("another page needs a yes", status != 0 and "WARNING" in screen and by(body) is None, screen)

earlier = (repo / "list.sig").read_bytes()
for name, make in {
    "an older release": lambda: write(now - 9000),
    "a release from the future": lambda: write(now + 9000),
    "a huge number": lambda: write(2 ** 62),
    "a path outside the pack": lambda: write(now, tweak=lambda l: l["files"].append({"path": "mods/../../x", "sha256": "0" * 64, "size": 1})),
    "a path that paints over the screen": lambda: write(now, tweak=lambda l: l["files"].append({"path": "mods/\x1b[2Jx", "sha256": "0" * 64, "size": 1})),
    "an address elsewhere": lambda: write(now, tweak=lambda l: l["files"].append({"path": "mods/x.jar", "sha256": "0" * 64, "size": 1, "url": "https://example.com/x"})),
    "one path twice": lambda: write(now, tweak=lambda l: l["files"].append(dict(l["files"][0]))),
    "one name twice": lambda: write(now, dump=lambda l: json.dumps(l, separators=(",", ":")).replace('"notes":"Boats"', '"notes":"Bad","notes":"Boats"')),
    "a page that isn't the one shown": lambda: write(now, tweak=lambda l: l["files"][0].update(sha256="0" * 64)),
    "something else entirely": lambda: (repo / "list.json").write_text("[]"),
}.items():
    make()
    status, screen = run(sign)
    check(f"refuses {name}", status != 0 and "STOP" in screen and (repo / "list.sig").read_bytes() == earlier, screen)

body = write(now - 200, a="4")
status, screen = run(sign, "--backup", answers=[("to stop: ", lambda _: kept["code"])])
check("signs with the backup code", status == 0 and by(body) == "backup", screen)
write(now - 100)
earlier = (repo / "list.sig").read_bytes()
status, screen = run(sign, "--backup", answers=[("to stop: ", "0" * 64)])
check("a wrong backup code signs nothing", status != 0 and (repo / "list.sig").read_bytes() == earlier and "Traceback" not in screen, screen)
before = (repo / "keys.pub").read_text().splitlines()
status, screen = run(sign, "new-key", answers=new)
after = (repo / "keys.pub").read_text().splitlines()
check("a new key keeps the backup", status == 0 and before[0] != after[0] and before[1] == after[1], screen)
old = kept["code"]
status, screen = run(sign, "new-backup", answers=[("hidden\\): ", keep)])
last = (repo / "keys.pub").read_text().splitlines()
check("a new backup keeps the key", status == 0 and last[0] == after[0] and last[1] != after[1] and kept["code"] != old, screen)
subprocess.run(["rm", "-r", work])
print("FAILED" if failed else "all passed")
sys.exit(bool(failed))
