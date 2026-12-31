#!/usr/bin/env python3
"""Signs updates of the pack. Runs on Clay's Mac, where the key stays. Needs only Python and ssh-keygen, both part of macOS.

  python3 sign.py setup   once: makes the key and its backup, and puts this program and the key into ~/.elysium-sign
  ~/.elysium-sign/sign    each release: shows what is new, then asks for the passphrase
  ~/.elysium-sign/sign --backup      the same with the backup code, when the key or its passphrase is lost
  ~/.elysium-sign/sign new-key       a new key; the next release has to be signed with --backup
  ~/.elysium-sign/sign new-backup    a new backup code; the next release is signed as always

What to sign arrives as list.json in the folder setup was started from, and the signature goes there as list.sig. Threads can
write to that folder, so this program never runs from there again after setup and trusts nothing it reads there. A new version of it gets in only when Clay copies it: cp sign.py ~/.elysium-sign/sign
"""
import base64, getpass, hashlib, json, os, pathlib, re, shutil, struct, subprocess, sys, tempfile, time

HOME = pathlib.Path(os.environ.get("ELYSIUM_SIGN", pathlib.Path.home() / ".elysium-sign"))
KEY, PUBLIC, SETTINGS, LAST = HOME / "key", HOME / "keys.pub", HOME / "settings.json", HOME / "last.json"
SPACE = "elysium-update"
FOLDERS = re.compile(r"(mods|config|resourcepacks|shaderpacks|global_packs|aeronautics-assets)/[^\\:\x00-\x1f\x7f]+")


def text(b):
    return struct.pack(">I", len(b)) + b


def plain(s):
    """Nothing in a list may move the cursor and paint over what it says."""
    return "".join(c if c.isprintable() else "?" for c in str(s))


def keygen(*args, **how):
    return subprocess.run(["ssh-keygen", *map(str, args)], **how)


def fresh(name):
    """A new key pair: the public line and the private 32 bytes."""
    with tempfile.TemporaryDirectory(dir=HOME) as d:
        f = pathlib.Path(d) / "k"
        keygen("-q", "-t", "ed25519", "-N", "", "-C", name, "-f", f, check=True)
        body = base64.b64decode("".join(f.read_text().split("\n")[1:-2]))
        public = " ".join(f.with_suffix(".pub").read_text().split()[:2]) + " " + name
        raw = base64.b64decode(public.split()[1])[-32:]
        return public, body[body.rindex(raw) - 32:body.rindex(raw)]


def private_file(folder, public, seed):
    """The file ssh-keygen wants, made again from the backup code."""
    blob = base64.b64decode(public.split()[1])
    inner = b"\0" * 8 + blob + text(seed + blob[-32:]) + text(b"backup")
    inner += bytes(range(1, 1 + -len(inner) % 8))
    body = b"openssh-key-v1\0" + text(b"none") + text(b"none") + text(b"") + struct.pack(">I", 1) + text(blob) + text(inner)
    f = pathlib.Path(folder) / "k"
    f.touch(0o600)
    f.write_text("-----BEGIN OPENSSH PRIVATE KEY-----\n" + "\n".join(re.findall(".{1,70}", base64.b64encode(body).decode())) + "\n-----END OPENSSH PRIVATE KEY-----\n")
    return f


def new_key():
    part = HOME / "key.new"
    print("\nChoose a passphrase for the signing key. A few random words are good. Don't give it to anyone, Claude included.\n")
    while True:
        for f in (part, HOME / "key.new.pub"):
            if f.exists():
                f.unlink()
        if keygen("-q", "-t", "ed25519", "-a", "200", "-C", "release", "-f", part).returncode:
            sys.exit("No key was made.")
        if keygen("-y", "-P", "", "-f", part, capture_output=True).returncode:
            break
        print("\nThe passphrase can't be empty. Once more:")
    public = " ".join((HOME / "key.new.pub").read_text().split()[:2]) + " release"
    (HOME / "key.new.pub").unlink()
    part.replace(KEY)
    return public


def ask_code(prompt):
    """A code can also come in parts: of a paste with several lines the terminal keeps only the first."""
    got = re.sub(r"\s", "", getpass.getpass(prompt))
    while got and len(got) < 64:
        more = re.sub(r"\s", "", getpass.getpass(f"That was {len(got)} of 64 characters. The rest, or just Enter to start over: "))
        if not more:
            return ""
        got += more
    return got.lower()


def new_backup():
    public, seed = fresh("backup")
    code = seed.hex()
    print("\nThis is the backup code. It can sign without the passphrase, for the day this Mac or the passphrase is gone.\n")
    print("    " + " ".join(code[i:i + 8] for i in range(0, 64, 8)))
    print("\nWrite it down on paper, or put it into a password manager that isn't only on this Mac.\nDon't put it in a chat, an email, a repo or a photo.\n")
    while ask_code("Type or paste it from there to check it (it stays hidden): ") != code:
        print("That isn't the same code. Look again.")
    print("\033[3J\033[2J\033[H", end="", flush=True)
    print("The backup code is right, and gone from this screen. It isn't stored on this Mac.")
    return public


def publics():
    return {l.split()[2]: l for l in PUBLIC.read_text().splitlines() if l}


def save(keys):
    PUBLIC.write_text("".join(keys[n] + "\n" for n in ("release", "backup")))
    out = pathlib.Path(json.loads(SETTINGS.read_text())["folder"]) / "keys.pub"
    shutil.copy(PUBLIC, out)
    print(f"\nThe public halves are in {out}. They are no secret: tell Claude that they are there.")


def setup():
    HOME.mkdir(mode=0o700, exist_ok=True)
    HOME.chmod(0o700)
    here = pathlib.Path(__file__).resolve()
    if PUBLIC.exists():
        print("There is a finished key already. It stays as it is.")
        return finish(here)
    if KEY.exists():
        print("The setup was started before but not finished. It starts over: a passphrase or backup code from then no longer counts.")
    SETTINGS.write_text(json.dumps({"folder": str(here.parent)}))
    keys = {"release": new_key(), "backup": new_backup()}
    PUBLIC.write_text("".join(keys[n] + "\n" for n in ("release", "backup")))
    finish(here)


def finish(here):
    if not (HOME / "sign").exists():
        shutil.copy(here, HOME / "sign")
        (HOME / "sign").chmod(0o700)
    save(publics())
    print(f"\nSETUP FINISHED. For each release, run:   {str(HOME / 'sign').replace(str(pathlib.Path.home()), '~')}")


def read(body):
    try:
        made = json.loads(body)
        # Two readers could understand an odd file differently, and this one has to show what the game will do.
        if json.dumps(made, separators=(",", ":")).encode() != body:
            sys.exit("STOP: the list isn't written the way our release makes it. Don't sign it.")
        rows = {f["path"]: f for f in made["files"]}
        row = rows["config/elysium-update/page.json"]
        inline = base64.b64decode(row["inline"])
        page = json.loads(inline)["page"]
        serial = made["serial"]
        good = hashlib.sha256(inline).hexdigest() == row["sha256"] and len(rows) == len(made["files"]) and type(serial) is int and all(
            FOLDERS.fullmatch(p) and not any(q in ("", ".", "..") for q in p.split("/")) and re.fullmatch("[0-9a-f]{64}", f["sha256"])
            and (f.get("url") is None or f["url"].startswith("https://cdn.modrinth.com/data/")) for p, f in rows.items())
    except (ValueError, KeyError, TypeError, AttributeError):
        good = False
    if not good:
        sys.exit("STOP: this isn't a proper list of the pack. Don't sign it.")
    return made, rows, page


def record(made, page):
    return {"version": made["version"], "serial": made["serial"], "page": page, "files": [{"path": f["path"], "sha256": f["sha256"]} for f in made["files"]]}


def show(made, rows, page):
    last = json.loads(LAST.read_text()) if LAST.exists() else None
    now = time.time()
    if made["serial"] > now + 3600:
        sys.exit("STOP: this release is dated in the future, which could block later ones. Don't sign it.")
    if last == record(made, page):
        print("\n  You have signed this one before. Signing it again does no harm.")
    elif last and made["serial"] <= last["serial"]:
        sys.exit("STOP: this release isn't newer than the last one you signed.")
    old = {f["path"]: f["sha256"] for f in last["files"]} if last else {}
    new = [p for p in rows if p not in old]
    changed = [p for p in rows if p in old and old[p] != rows[p]["sha256"]]
    gone = [p for p in old if p not in rows]
    warnings = []
    print(f"\n  Release   {plain(made['version'])}, made {time.strftime('%A %H:%M', time.localtime(made['serial']))}, {max(0, (now - made['serial']) / 3600):.1f} hours ago")
    print(f"  Notes     {plain(made.get('notes') or 'none')}")
    print(f"  Page      {plain(page)}")
    print(f"  Fabric    {plain(made['loader'])} for Minecraft {plain(made['minecraft'])}")
    if not last:
        print(f"  Files     {len(rows)}, {sum(p.startswith('mods/') for p in rows)} of them mods. This is the first list signed here, so there is nothing to compare it with.")
    else:
        print(f"  Compared with {plain(last['version'])}, the last you signed:")
        for word, paths in (("new", new), ("changed", changed), ("removed", gone)):
            mods = sorted(p for p in paths if p.startswith("mods/"))
            for p in mods:
                source = "" if word == "removed" else "  from Modrinth" if rows[p].get("url") else "  from us"
                print(f"    {word:8}{plain(p[5:])}{source}")
            if len(paths) > len(mods):
                print(f"    {word:8}{len(paths) - len(mods)} settings, packs and shaders")
        if not (new or changed or gone):
            print("    nothing")
        if last["page"] != page:
            warnings.append(f"The page the pack updates from has changed. It was {plain(last['page'])}.")
    if now - made["serial"] > 3 * 86400:
        warnings.append("This list is more than three days old.")
    for w in warnings:
        print(f"\n  WARNING: {w}")
    print()
    if warnings and input('Type "yes" if you expected that: ').strip().lower() != "yes":
        sys.exit("Not signed.")


def sign(backup):
    folder = pathlib.Path(json.loads(SETTINGS.read_text())["folder"])
    source, target = folder / "list.json", folder / "list.sig"
    if not source.exists():
        sys.exit(f"There is nothing to sign: no {source}")
    body = source.read_bytes()  # read once: what is shown is what gets signed
    made, rows, page = read(body)
    show(made, rows, page)
    keys = publics()
    with tempfile.TemporaryDirectory(dir=HOME) as d:
        name, key = ("backup", None) if backup else ("release", KEY)
        if backup:
            code = ask_code("Backup code (it stays hidden), or Ctrl-C to stop: ")
            if not re.fullmatch("[0-9a-f]{64}", code):
                sys.exit("A backup code has 64 letters and digits. Not signed.")
            key = private_file(d, keys["backup"], bytes.fromhex(code))
        else:
            print("If this is the release you expect, enter the passphrase. If not, press Ctrl-C.")
        copy = pathlib.Path(d) / "list"
        copy.write_bytes(body)
        if keygen("-q", "-Y", "sign", "-f", key, "-n", SPACE, copy, stderr=None if not backup else subprocess.DEVNULL).returncode:
            sys.exit("Not signed.")
        armoured = copy.with_name("list.sig")
        (pathlib.Path(d) / "who").write_text("elysium " + " ".join(keys[name].split()[:2]) + "\n")
        with copy.open("rb") as f:
            right = keygen("-Y", "verify", "-f", pathlib.Path(d) / "who", "-I", "elysium", "-n", SPACE, "-s", armoured, stdin=f, capture_output=True).returncode == 0
        if not right:
            sys.exit("That code isn't the backup of this pack. Not signed." if backup else "The signature came out wrong. Not signed.")
        signature = base64.b64decode("".join(armoured.read_text().split("\n")[1:-2]))[-64:]
    target.write_text(base64.b64encode(signature).decode() + "\n")
    LAST.write_text(json.dumps(record(made, page)))
    tell(f"signed {made['version']}, number {made['serial']}")
    print(f"\nSigned. Tell Claude that {plain(made['version'])} is signed.")


def tell(outcome):
    """Leaves the outcome beside the list, so that Claude can see it. Nothing secret goes in here."""
    if SETTINGS.exists():
        (pathlib.Path(json.loads(SETTINGS.read_text())["folder"]) / "outcome.txt").write_text(f"{time.strftime('%Y-%m-%d %H:%M:%S %z')} {outcome.strip()}\n")


def main():
    os.umask(0o077)
    args = sys.argv[1:]
    if args == ["setup"]:
        return setup()
    if args not in ([], ["--backup"], ["new-key"], ["new-backup"]):
        sys.exit(__doc__)
    if not PUBLIC.exists():
        sys.exit("Run the setup first: python3 sign.py setup")
    if args == ["new-key"]:
        save({**publics(), "release": new_key()})
        print("Sign the next release with:   ~/.elysium-sign/sign --backup")
    elif args == ["new-backup"]:
        save({**publics(), "backup": new_backup()})
    else:
        sign(bool(args))


if __name__ == "__main__":
    try:
        main()
    except SystemExit as e:
        if isinstance(e.code, str) and e.code != __doc__:
            tell(e.code)
        raise
    except (KeyboardInterrupt, EOFError):
        tell("stopped by hand")
        sys.exit("\nStopped. THE SETUP IS NOT FINISHED: run it again." if sys.argv[1:] == ["setup"] else "\nStopped. Nothing was signed.")
