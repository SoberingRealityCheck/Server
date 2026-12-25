#!/usr/bin/env python3
"""Put downloads we hold copies of inside a built .mrpack, so installing no longer depends on their links.

usage: python3 vendor_files.py IN.mrpack OUT.mrpack DIR

Every file in the pack's index whose name is in DIR is checked against the index's sha512, removed from the index and
written into the overrides folder for the side that used it. Matcha's author removed it from Modrinth (December 2026),
so its datapack and resource pack are shipped this way. The files are not ours: never commit them.
"""
import hashlib, json, sys, zipfile
from pathlib import Path


def folder(env):
    client, server = (env or {}).get("client") != "unsupported", (env or {}).get("server") != "unsupported"
    return "overrides" if client and server else "client-overrides" if client else "server-overrides"


def main(src, dst, held):
    held = {p.name: p.read_bytes() for p in Path(held).iterdir() if p.is_file()}
    used = set()
    with zipfile.ZipFile(src) as a, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as b:
        index = json.loads(a.read("modrinth.index.json"))
        keep = []
        for f in index["files"]:
            name = f["path"].rsplit("/", 1)[-1]
            if name not in held:
                keep.append(f); continue
            if hashlib.sha512(held[name]).hexdigest() != f["hashes"]["sha512"]:
                sys.exit(f"{name}: the held copy does not match the pack's sha512")
            b.writestr(f"{folder(f.get('env'))}/{f['path']}", held[name])
            used.add(name)
        index["files"] = keep
        for i in a.infolist():
            b.writestr(i, json.dumps(index, indent=2) if i.filename == "modrinth.index.json" else a.read(i))
    unused = set(held) - used
    if unused:
        sys.exit(f"not in the pack's index: {', '.join(sorted(unused))}")
    print(f"vendored {', '.join(sorted(used))} into {dst}")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
