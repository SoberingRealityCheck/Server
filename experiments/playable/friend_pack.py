#!/usr/bin/env python3
"""Pack a laid-out client into one .mrpack that Prism Launcher or the Modrinth app imports, for a friend who joins the server.

usage: friend_pack.py OUT_OF_ASSEMBLE FILE.mrpack [--server NAME=ADDRESS] [--version V]
Mods the pack's own manifest has a download for are fetched by the launcher; everything else goes inside. The result holds
private things (Illuminate, Matcha's metals), so it goes to friends only and never into the repository.
A tile service token is refused: only a world made on the player's own computer would need one.

Settings the player changes in the game go in through Default Options, which writes them only where there are none: importing a
newer pack over an old one would otherwise reset them.

With --sign the pack can update itself (minecraft/elysium-update): it gets a signed list of its files, and the address and key
of our page. DIR holds update-signing.key, update-key.txt and pack-page.txt. Never lose or leak update-signing.key: packs
already out there accept only updates signed with it, and whoever has it can put code on the players' computers.
"""
import argparse, base64, hashlib, io, json, pathlib, re, struct, time, zipfile, zlib

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("pack", type=pathlib.Path)
ap.add_argument("file", type=pathlib.Path)
ap.add_argument("--server")
ap.add_argument("--version", default="1")
ap.add_argument("--sign", type=pathlib.Path, metavar="DIR")
ap.add_argument("--serial", type=int, default=int(time.time()), help="the number of this release; the server's must be the same")
ap.add_argument("--notes", default="", help="what is new, shown before the player updates")
a = ap.parse_args()
client, files = a.pack / "client", a.pack / "client/files"
if (files / "config/earth_tiles.json").exists():
    raise SystemExit("config/earth_tiles.json holds the tile service's token; take it out first")
for shader in (files / "shaderpacks").glob("*.zip"):
    # Zipped from its sources instead of by its own tools/build.py, Illuminate lacks what that generates, and Iris turns it off.
    with zipfile.ZipFile(shader) as z:
        there = set(z.namelist())
        lost = {i for n in there if re.search(r"\.(glsl|[vfcg]sh)$", n) for i in re.findall(r'^\s*#include\s+"/([^"]+)"', z.read(n).decode("utf-8", "replace"), re.M) if f"shaders/{i}" not in there}
    if lost:
        raise SystemExit(f"{shader.name} lacks files it includes, such as {sorted(lost)[0]}")
manifest = json.loads((a.pack / "raw/modrinth.index.json").read_text())
known = {f["hashes"]["sha512"]: f for f in manifest["files"]}


def servers(name, address):
    """servers.dat: an uncompressed NBT compound with one entry in the server list."""
    def text(key, value):
        return b"\x08" + struct.pack(">H", len(key)) + key.encode() + struct.pack(">H", len(value.encode())) + value.encode()
    return b"\x0a\x00\x00\x09\x00\x07servers\x0a" + struct.pack(">i", 1) + text("name", name) + text("ip", address) + b"\x00\x00"


def steady(data):
    """The same jar with fixed dates and order, so that building it again from the same sources gives the same file."""
    out = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as old, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as new:
        for name in sorted({i.filename for i in old.infolist()}, key=lambda n: (n != "META-INF/MANIFEST.MF", n)):
            new.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), old.read(name), zipfile.ZIP_DEFLATED)
    return out.getvalue()


def pieces(data):
    """Cuts a jar between its files, at names picked by their checksum, so a change moves no cut elsewhere."""
    starts = [0]
    with zipfile.ZipFile(io.BytesIO(data)) as jar:
        for i in sorted(jar.infolist(), key=lambda i: i.header_offset):
            if i.header_offset and (zlib.crc32(i.filename.encode()) % 64 == 0 or i.compress_size > 256_000):
                starts.append(i.header_offset)
        starts.append(jar.start_dir)
    ends = [*starts[1:], len(data)]
    return [{"size": e - b, "sha256": hashlib.sha256(data[b:e]).hexdigest()[:24]} for b, e in zip(starts, ends) if e > b]


SHADERS = ("shaderpacks/Illuminate.zip", "shaderpacks/Intelluminate.zip")
MODRINTH, SMALL, OWN = "https://cdn.modrinth.com/data/", 64_000, re.compile(r"(elysium|chunks3|earthgen).*\.jar")
# Where a setting the player may change goes, for Default Options to put in place if it isn't there yet.
FIRST = "config/defaultoptions/"
CHANGED_IN_GAME = {"options.txt": FIRST + "options.txt", "servers.dat": FIRST + "extra/servers.dat"} | {
    f"config/{n}": f"{FIRST}extra/config/{n}" for n in ("iris.properties", "sodium-options.json")}

listed, inside = [], {}
for jar in sorted((client / "mods").glob("*.jar")):
    data = jar.read_bytes()
    entry = known.get(hashlib.sha512(data).hexdigest())
    if entry and entry["downloads"][0].startswith(MODRINTH):
        listed.append({**entry, "path": f"mods/{jar.name}", "env": {"client": "required", "server": "unsupported"}, "sha256": hashlib.sha256(data).hexdigest(), "fileSize": len(data)})
    else:
        inside[f"mods/{jar.name}"] = steady(data) if OWN.fullmatch(jar.name) else data
for f in sorted(files.rglob("*")):
    if f.is_file():
        # One name in every version: Iris keeps a player's shader choice and settings by the name of the file.
        path = re.sub(r"^shaderpacks/Illuminate-[^/]*\.zip", "shaderpacks/Illuminate.zip", f.relative_to(files).as_posix())
        data = f.read_bytes()
        if path in SHADERS:
            data = steady(data)
        if path == "config/iris.properties":
            data = re.sub(rb"(?m)^shaderPack=Illuminate-.*\.zip$", b"shaderPack=Illuminate.zip", data)
        if path == "shaderpacks/Illuminate.zip.txt":
            path = FIRST + "extra/" + path
        inside[CHANGED_IN_GAME.get(path, path)] = data
if a.server:
    inside[CHANGED_IN_GAME["servers.dat"]] = servers(*a.server.split("=", 1))

if a.sign:
    from cryptography.hazmat.primitives.serialization import load_pem_private_key
    inside["config/elysium-update/page.json"] = json.dumps({"page": (a.sign / "pack-page.txt").read_text().strip(), "key": (a.sign / "update-key.txt").read_text().strip()}).encode()
    rows = [{"path": e["path"], "sha256": e["sha256"], "size": e["fileSize"], "url": e["downloads"][0]} for e in listed]
    for path, data in inside.items():
        row = {"path": path, "sha256": hashlib.sha256(data).hexdigest(), "size": len(data)}
        if len(data) < SMALL:
            row["inline"] = base64.b64encode(data).decode()
        elif OWN.fullmatch(pathlib.PurePosixPath(path).name) or path in SHADERS:
            row["pieces"] = pieces(data)
        rows.append(row)
    needs = manifest["dependencies"]
    body = json.dumps({"format": 1, "serial": a.serial, "version": a.version, "notes": a.notes, "minecraft": needs["minecraft"], "loader": needs["fabric-loader"], "files": rows}, separators=(",", ":")).encode()
    inside["config/elysium-update/list.json"] = body
    inside["config/elysium-update/list.sig"] = load_pem_private_key((a.sign / "update-signing.key").read_bytes(), None).sign(body)
index = {**{k: manifest[k] for k in ("formatVersion", "game", "dependencies")}, "name": "Elysium 1:1", "versionId": a.version,
         "files": [{k: v for k, v in e.items() if k != "sha256"} for e in listed]}
with zipfile.ZipFile(a.file, "w", zipfile.ZIP_DEFLATED) as out:
    out.writestr("modrinth.index.json", json.dumps(index, indent=1))
    for path, data in inside.items():
        out.writestr(f"overrides/{path}", data, zipfile.ZIP_STORED if path.endswith((".jar", ".zip")) else None)
print(f"{a.file}: {len(listed)} mods to download, {len(inside)} files inside, {a.file.stat().st_size >> 20} MB" + (f", release {a.serial}" if a.sign else ", can't update itself"))
