#!/usr/bin/env python3
"""Pack a laid-out client into one .mrpack that Prism Launcher or the Modrinth app imports, for a friend who joins the server.

usage: friend_pack.py OUT_OF_ASSEMBLE FILE.mrpack [--server NAME=ADDRESS] [--version V]
Mods the pack's own manifest has a download for are fetched by the launcher; everything else goes inside. The result holds
private things (Illuminate, Matcha's metals), so it goes to friends only and never into the repository.
A tile service token is refused: only a world made on the player's own computer would need one.
"""
import argparse, hashlib, json, pathlib, re, struct, zipfile

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("pack", type=pathlib.Path)
ap.add_argument("file", type=pathlib.Path)
ap.add_argument("--server")
ap.add_argument("--version", default="1")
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


listed, inside = [], []
for jar in sorted((client / "mods").glob("*.jar")):
    entry = known.get(hashlib.sha512(jar.read_bytes()).hexdigest())
    if entry:
        listed.append({**entry, "path": f"mods/{jar.name}", "env": {"client": "required", "server": "unsupported"}})
    else:
        inside.append((jar, f"overrides/mods/{jar.name}"))
inside += [(f, f"overrides/{f.relative_to(files)}") for f in sorted(files.rglob("*")) if f.is_file()]
index = {**{k: manifest[k] for k in ("formatVersion", "game", "dependencies")}, "name": "Elysium 1:1", "versionId": a.version, "files": listed}
with zipfile.ZipFile(a.file, "w", zipfile.ZIP_DEFLATED) as out:
    out.writestr("modrinth.index.json", json.dumps(index, indent=1))
    for source, name in inside:
        out.write(source, name, zipfile.ZIP_STORED if source.suffix in (".jar", ".zip") else None)
    if a.server:
        out.writestr("overrides/servers.dat", servers(*a.server.split("=", 1)))
print(f"{a.file}: {len(listed)} mods to download, {len(inside)} files inside, {a.file.stat().st_size >> 20} MB")
