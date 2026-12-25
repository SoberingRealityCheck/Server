#!/usr/bin/env python3
"""Turn build.py's dist/pack.mrpack into a play pack for an atlas world.

build.py makes the server's pack. A new atlas world (singleplayer, or a
fresh server world) also needs files that are not in this repo:

- the baked atlas data (config/elysium_atlas/, hundreds of MB), and
- Illuminate, the pack's shader. Its built zip contains Better Night code,
  which has no licence, so it is never committed to this public repo.

This script copies the base pack and adds:

- overrides/config/elysium_atlas/      atlas data, from a directory or from
                                       an .mrpack that carries it
- overrides/mods/elysium_atlas.jar     the atlas mod for both sides
                                       (singleplayer runs the server inside
                                       the client, and the mod's leaf tints
                                       are client code)
- overrides/config/tectonic.json and   Tectonic max_y raised to the atlas
  server-overrides/config/tectonic.json  profile's max_y
- client-overrides/shaderpacks/Illuminate-<v>.zip
- client-overrides/config/iris.properties   Illuminate on by default
- server-overrides/server.properties.atlas  the two lines a server needs

Nothing here touches a world. An atlas pack needs a new world.

Usage:
    python3 tools/play_pack.py dist/pack.mrpack OUT.mrpack \\
        --atlas PATH (dir or .mrpack) --illuminate Illuminate-0.3.6.zip \\
        [--name "Elysium play"] [--version 1.8.0-play]
        [--client-out SLIM.mrpack [--server ADDRESS]]
"""
from __future__ import annotations

import argparse
import json
import re
import zipfile
from pathlib import Path, PurePosixPath

HERE = Path(__file__).resolve().parent.parent  # minecraft/
ATLAS_JAR = HERE / "server-overrides" / "mods" / "elysium_atlas.jar"
TECTONIC = HERE / "server-overrides" / "config" / "tectonic.json"
ATLAS_PREFIX = "overrides/config/elysium_atlas/"


def atlas_files(src: Path):
    """Yield (relative path under config/elysium_atlas/, bytes)."""
    if src.is_dir():
        for p in sorted(src.rglob("*")):
            if p.is_file():
                yield p.relative_to(src).as_posix(), p.read_bytes()
        return
    with zipfile.ZipFile(src) as z:
        names = [n for n in z.namelist() if n.startswith(ATLAS_PREFIX) and not n.endswith("/")]
        if not names:
            raise SystemExit(f"{src}: no {ATLAS_PREFIX} files")
        for n in names:
            yield n[len(ATLAS_PREFIX):], z.read(n)


def servers_dat(name: str, address: str) -> bytes:
    """Minecraft's multiplayer list (uncompressed NBT) holding one server."""
    def text(value: str) -> bytes:
        raw = value.encode()
        return len(raw).to_bytes(2, "big") + raw

    entry = b"\x08" + text("name") + text(name) + b"\x08" + text("ip") + text(address) + b"\x00"
    servers = b"\x09" + text("servers") + b"\x0a" + (1).to_bytes(4, "big") + entry
    return b"\x0a" + text("") + servers + b"\x00"


def slim(full: Path, out: Path, server: str | None = None) -> None:
    """The client pack for joining a server: the full pack minus what only a world generator reads.

    Cut from the finished full pack, so the two carry the same mods and settings. A dedicated server generates the
    world, so the client needs no atlas data and no server files. It cannot create an atlas world in singleplayer.
    """
    with zipfile.ZipFile(full) as zin, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            if info.filename.startswith((ATLAS_PREFIX, "server-overrides/")):
                continue
            data = zin.read(info)
            if info.filename == "modrinth.index.json":
                idx = json.loads(data)
                idx["name"] = f"{idx['name']} (client)"
                data = json.dumps(idx, indent=2).encode()
            zout.writestr(info, data)
        if server:
            # Default Options copies this only if the player has no server list yet, so theirs is never replaced.
            zout.writestr("client-overrides/config/defaultoptions/extra/servers.dat", servers_dat("Elysium", server))
    print(f"wrote {out} ({out.stat().st_size / 1e6:.0f} MB; client only, for joining a server)")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("base", type=Path, help="dist/pack.mrpack from build.py")
    ap.add_argument("out", type=Path)
    ap.add_argument("--atlas", type=Path, required=True, help="atlas data dir, or an .mrpack carrying overrides/config/elysium_atlas/")
    ap.add_argument("--illuminate", type=Path, required=True, help="Illuminate-<version>.zip")
    ap.add_argument("--name")
    ap.add_argument("--version")
    ap.add_argument("--client-out", type=Path, help="also write the slim client pack for joining a server")
    ap.add_argument("--server", help="address to list under Multiplayer in the --client-out pack; "
                    "never commit it, this repo is public")
    a = ap.parse_args()
    if a.server and not a.client_out:
        ap.error("--server only applies to --client-out")

    atlas = list(atlas_files(a.atlas))
    meta = json.loads(dict(atlas)["atlas.json"])
    max_y = int(meta["profile"]["max_y"])
    tect = TECTONIC.read_text()
    tect, n = re.subn(r'("max_y"\s*:\s*)\d+', rf"\g<1>{max_y}", tect)
    if n != 1:
        raise SystemExit("tectonic.json: expected exactly one max_y")

    shader = a.illuminate.name
    iris = f"enableShaders=true\nshaderPack={shader}\n"
    server_props = (
        "# Add to server.properties for a NEW atlas world (never on an existing one).\n"
        "level-type=elysium_atlas\\:globe\n"
        f"# atlas profile: {meta['profile']['name']} ({meta['atlas_version']}), max_y {max_y}\n"
    )

    replaced = {
        "overrides/config/tectonic.json",
        "server-overrides/config/tectonic.json",
        "client-overrides/config/iris.properties",
        "overrides/mods/elysium_atlas.jar",
    }
    a.out.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(a.base) as zin, zipfile.ZipFile(a.out, "w", zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            n = info.filename
            if n in replaced or n.startswith(ATLAS_PREFIX) or n.startswith("client-overrides/shaderpacks/Illuminate-"):
                continue
            data = zin.read(n)
            if n == "modrinth.index.json":
                idx = json.loads(data)
                if a.name:
                    idx["name"] = a.name
                if a.version:
                    idx["versionId"] = a.version
                data = json.dumps(idx, indent=2).encode()
            zout.writestr(info, data)
        for rel, data in atlas:
            zout.writestr(str(PurePosixPath(ATLAS_PREFIX) / rel), data)
        zout.writestr("overrides/mods/elysium_atlas.jar", ATLAS_JAR.read_bytes())
        zout.writestr("overrides/config/tectonic.json", tect)
        zout.writestr("server-overrides/config/tectonic.json", tect)
        zout.writestr(f"client-overrides/shaderpacks/{shader}", a.illuminate.read_bytes())
        zout.writestr("client-overrides/config/iris.properties", iris)
        zout.writestr("server-overrides/server.properties.atlas", server_props)
    if a.client_out:
        slim(a.out, a.client_out, a.server)
    size = a.out.stat().st_size
    unpacked = sum(len(d) for _, d in atlas)
    print(f"wrote {a.out} ({size / 1e6:.0f} MB; atlas {meta['atlas_version']} {unpacked / 1e6:.0f} MB unpacked; "
          f"tectonic max_y {max_y}; shader {shader})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
