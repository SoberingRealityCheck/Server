#!/usr/bin/env python3
"""What a build makes of the rock far under visited land, where the save holds nothing and audit.py does not look.

usage: deep.py run SAVE LAYOUT --tiles EARTH_TILES.json --out DIR [--engine CHUNKS3.jar] [--every N] [--port N]
       deep.py compare BEFORE AFTER     two OUTs of "run": the live build's engine, and the new one's
SAVE and LAYOUT as for audit.py. Each run takes every N-th visited cube column and, along the edge of visited land, pairs on either side of it.
Under visited land no block may differ. Beside it the differences are listed by block, and silver is counted.
"""
import argparse, collections, pathlib, shutil, sys

import numpy as np

from joins import EXP, boot


def run(a):
    server = a.out / "server"
    shutil.rmtree(server, ignore_errors=True)
    shutil.copytree(a.layout / "server/files", server)
    shutil.copytree(a.layout / "server/mods", server / "mods")
    for jar in (a.engine or EXP / "chunks3/.build/chunks3.jar", EXP / "playable/.build/earthgen.jar", EXP / "playable/.build/elysium_earth.jar"):
        shutil.copy(jar, server / "mods")
    shutil.copytree(a.save / "world", server / "world")
    shutil.copytree(a.layout / "server/packs", server / "world/datapacks", dirs_exist_ok=True)
    (server / "eula.txt").write_text("eula=true\n")
    tiles = a.tiles.resolve()
    if tiles.is_file():
        (server / "config").mkdir(exist_ok=True)
        shutil.copy(tiles, server / "config/earth_tiles.json")
        tiles = a.out / "tiles"
        tiles.mkdir(exist_ok=True)
    boot(server, tiles, f"deep;{a.out.resolve()};{a.every}", a.out / "deep.log", a.port, "deep", "8G")
    print((a.out / "notes.txt").read_text()[:3000])


def read(out):
    raw = np.fromfile(out / "blocks.bin", ">i4").reshape(-1, 5 + 16 * 4096)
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
            if x[3] != y[3]:
                sys.exit(f"{k}: the ground itself differs")
            at = np.flatnonzero(x[5:] != y[5:])
            touched += len(at) > 0
            changed.update(zip(x[5:][at].tolist(), y[5:][at].tolist()))
        print(f"{name}: {columns} columns, {columns * 16} cubes; {sum(changed.values())} blocks differ, in {touched} columns")
        for (was, now), n in changed.most_common(12):
            print(f"  {names[str(was)]} -> {names[str(now)]}: {n}")


p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
sub = p.add_subparsers(required=True)
r = sub.add_parser("run")
r.add_argument("save", type=pathlib.Path)
r.add_argument("layout", type=pathlib.Path)
r.add_argument("--tiles", type=pathlib.Path, required=True)
r.add_argument("--out", type=pathlib.Path, required=True)
r.add_argument("--engine", type=pathlib.Path)
r.add_argument("--every", type=int, default=40)
r.add_argument("--port", type=int, default=25596)
r.set_defaults(do=run)
c = sub.add_parser("compare")
c.add_argument("before", type=pathlib.Path)
c.add_argument("after", type=pathlib.Path)
c.set_defaults(do=compare)
a = p.parse_args()
a.do(a)
