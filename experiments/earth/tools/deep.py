#!/usr/bin/env python3
"""What a build makes of the rock far under visited land, where the save holds nothing and audit.py does not look.

usage: deep.py run SAVE LAYOUT --tiles EARTH_TILES.json --out DIR [--engine CHUNKS3.jar] [--every N] [--port N]
       deep.py compare BEFORE AFTER     two OUTs of "run": the live build's engine, and the new one's
       deep.py ore SAVE LAYOUT PLACES.txt BLOCK --tiles EARTH_TILES.json --out DIR [--engine CHUNKS3.jar]     how much of an ore lies under places
SAVE and LAYOUT as for audit.py. Each run takes every N-th visited cube column and, along the edge of visited land, pairs on either side of it.
Under visited land no block may differ. Beside it the differences are listed by block, and silver is counted.
"""
import argparse, collections, concurrent.futures, gzip, pathlib, re, shutil, struct, sys

import numpy as np

from joins import EXP, boot


def saved(file):
    """Columns with cubes in a region file, from the names of its tags."""
    _, rx, ry, rz, _ = file.name.split(".")
    signed = lambda v, bits: v - (1 << bits) if v >> bits - 1 else v
    found = collections.Counter()
    for m in re.finditer(rb"\x0a\x00[\x01-\x14](-?\d+)[\x00-\x0c]", gzip.decompress(file.read_bytes())):
        key = int(m[1]) & (1 << 64) - 1
        x, z, y = signed(key >> 42, 22), signed(key >> 20 & (1 << 22) - 1, 22), signed(key & (1 << 20) - 1, 20)
        if (x >> 3, y >> 3, z >> 3) == (int(rx), int(ry), int(rz)):
            found[x, z] += 1
    return found


def noted(folder):
    """Every cube column with a note in explored/."""
    all_ = set()
    for file in folder.glob("e.*.bin"):
        _, rx, rz, _ = file.name.split(".")
        raw, at = file.read_bytes(), 0
        while at + 12 <= len(raw):
            place, _, length, _ = struct.unpack_from(">hhii", raw, at)
            all_.add((int(rx) * 32 + place % 32, int(rz) * 32 + place // 32))
            at += 12 + length
    return all_


def unnoted(world):
    """Cubes players dug or walked through far below ground they never saw would not be known to have been visited."""
    land = world / "dimensions/minecraft/overworld"
    known, cubes = noted(land / "explored"), collections.Counter()
    with concurrent.futures.ProcessPoolExecutor() as pool:
        for found in pool.map(saved, land.glob("cubes/r.*.nbt"), chunksize=32):
            cubes.update(found)
    without = sorted(cubes.keys() - known)
    print(f"{len(known)} noted columns, {sum(cubes.values())} saved cubes in {len(cubes)} columns, {len(without)} of them without a note {without[:10]}")


def run(a):
    unnoted(a.save / "world")
    start(a, f"deep;{a.out.resolve()};{a.every}", "deep")
    print((a.out / "notes.txt").read_text()[:3000])


def ore(a):
    (a.out / "ore.txt").unlink(missing_ok=True)
    start(a, f"ore;{a.places.resolve()};{(a.out / 'ore.txt').resolve()};{a.block}", "ore")
    print((a.out / "ore.txt").read_text())


def start(a, job, name):
    server = a.out / "server"
    shutil.rmtree(server, ignore_errors=True)
    shutil.copytree(a.layout / "server/files", server)
    shutil.copytree(a.layout / "server/mods", server / "mods")
    # Under the layout's own name: with two copies of the engine the loader would pick one.
    shutil.copy(a.engine or EXP / "chunks3/.build/chunks3.jar", server / "mods/chunks3.jar")
    for jar in (EXP / "playable/.build/earthgen.jar", EXP / "playable/.build/elysium_earth.jar"):
        shutil.copy(jar, server / "mods")
    shutil.copytree(a.save / "world", server / "world")
    shutil.copytree(a.layout / "server/packs", server / "world/datapacks", dirs_exist_ok=True)
    # The mod's search for trees in old land would fill the memory with the whole save: a list it can't read stops it.
    (server / "world/build_sites.json").write_text("none")
    (server / "eula.txt").write_text("eula=true\n")
    tiles = a.tiles.resolve()
    if tiles.is_file():
        (server / "config").mkdir(exist_ok=True)
        shutil.copy(tiles, server / "config/earth_tiles.json")
        tiles = a.out / "tiles"
        tiles.mkdir(exist_ok=True)
    boot(server, tiles, job, a.out / f"{name}.log", a.port, name, "8G")


def read(out):
    raw = np.fromfile(out / "blocks.bin", ">i4")
    raw = raw.reshape(-1, 5 + int(raw[4]) * 4096)
    return {(int(r[0]), int(r[1]), int(r[2])): r for r in raw}


def compare(a):
    old, new = read(a.before), read(a.after)
    names = dict(line.split(" ", 1) for line in (a.after / "states.txt").read_text().splitlines())
    print(f"{len(old)} and {len(new)} columns, {len(old.keys() & new.keys())} in both")
    for visited, name in ((1, "under visited land"), (0, "beside visited land")):
        changed, cubes, columns, touched = collections.Counter(), 0, 0, 0
        for k in old.keys() & new.keys():
            if k[2] != visited:
                continue
            x, y = old[k], new[k]
            columns += 1
            cubes += int(x[4])
            if x[3] != y[3]:
                sys.exit(f"{k}: the ground itself differs")
            at = np.flatnonzero(x[5:] != y[5:])
            touched += len(at) > 0
            changed.update(zip(x[5:][at].tolist(), y[5:][at].tolist()))
        print(f"{name}: {columns} columns, {cubes} cubes; {sum(changed.values())} blocks differ, in {touched} columns")
        for (was, now), n in changed.most_common(12):
            print(f"  {names[str(was)]} -> {names[str(now)]}: {n}")


p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
sub = p.add_subparsers(required=True)
r = sub.add_parser("run")
o = sub.add_parser("ore")
for q in (r, o):
    q.add_argument("save", type=pathlib.Path)
    q.add_argument("layout", type=pathlib.Path)
    q.add_argument("--tiles", type=pathlib.Path, required=True)
    q.add_argument("--out", type=pathlib.Path, required=True)
    q.add_argument("--engine", type=pathlib.Path)
    q.add_argument("--port", type=int, default=25596)
r.add_argument("--every", type=int, default=40)
r.set_defaults(do=run)
o.add_argument("places", type=pathlib.Path, help='lines of "name x z"')
o.add_argument("block", help="such as emerald_ore, or several with commas")
o.set_defaults(do=ore)
c = sub.add_parser("compare")
c.add_argument("before", type=pathlib.Path)
c.add_argument("after", type=pathlib.Path)
c.set_defaults(do=compare)
a = p.parse_args()
a.do(a)
