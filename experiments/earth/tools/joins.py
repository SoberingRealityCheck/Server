#!/usr/bin/env python3
"""What a changed map or generator does to a world that was played in: land is visited, the map changed, the edge looked at.

usage: joins.py LAYOUT [--tiles FOLDER] [--change NAME ...] [--at NAME,X,Z,CUBES ...] [--out DIR] [--picture]
LAYOUT    what experiments/playable/assemble.py wrote; our jars are taken fresh from the .build folders
--tiles   a folder of map tiles that holds the places (default /mnt/project-files/earth-1to1/tiles)
--change  same: nothing changed, for comparison; rebuilt: another edition of the mods that makes the same land; up, down: all land 25 m higher or lower; coarse: the finest tiles gone, so that
          heights, shores and rivers move by a few metres (default: all)
No player is needed. Every change starts from its own copy of the same visited world. For each place and change it prints:
  under    columns of visited land with air right under the lowest saved cube: the land floats
  buried   columns of visited land with something on top that was not there when they were visited
  step     the largest and the 99th percentile height difference between neighbouring blocks across the edge, and the same
           for the unchanged land beside the edge
  walls    blocks of still water with open air beside them at the edge
  far      share of the visited land where the far view's ground is more than 3 blocks off
"""
import argparse, os, pathlib, shutil, struct, subprocess, sys, time

import numpy as np

HERE = pathlib.Path(__file__).resolve().parent
EXP = HERE.parents[1]
MC, JAVA = pathlib.Path("/opt/mc"), "/opt/jdk25/lib/jvm/bin/java"
PLACES = ["river,-861400,-464900,6", "slope,-852600,-460000,6", "lake,-848700,-468300,6"]
AIR, GROUND, WATER, PLANT = range(4)


def changed_tiles(source, name, out):
    if name in ("same", "rebuilt"):
        return source
    shutil.rmtree(out, ignore_errors=True)
    for level in "01234":
        (out / level).mkdir(parents=True)
        for file in (source / level).iterdir():
            if name == "coarse" and level == "0" and file.suffix == ".elt":
                continue
            if file.suffix == ".elt" and name in ("up", "down"):
                raw = bytearray(file.read_bytes())
                struct.pack_into("<f", raw, 20, struct.unpack_from("<f", raw, 20)[0] + (25 if name == "up" else -25))
                (out / level / file.name).write_bytes(raw)
            else:
                os.symlink(file, out / level / file.name)
    return out


def boot(server, tiles, joins, log, port, edition, heap="5G"):
    (server / "server.properties").write_text(f"online-mode=false\nlevel-seed=elysium\nserver-port={port}\nserver-ip=127.0.0.1\nmax-tick-time=-1\n")
    jars = [str(p) for d in (MC / "libs", MC / "bundle/META-INF/libraries") for p in sorted(d.rglob("*.jar"))]
    with open(log, "w") as f:
        subprocess.run([JAVA, f"-Xmx{heap}", f"-Delysium.earth.tiles={tiles}", f"-Delysium.earth.joins={joins}", f"-Dchunks3.edition={edition}", *os.environ.get("EARTH_JVM", "").split(),
                        f"-Dfabric.gameJarPath={MC / 'bundle/META-INF/versions/26.2/server-26.2.jar'}", "-cp", ":".join(jars),
                        "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"], cwd=server, stdout=f, stderr=subprocess.STDOUT,
                       stdin=subprocess.DEVNULL, env=dict(os.environ, JAVA_TOOL_OPTIONS=""), timeout=12000)
    for line in log.read_text(errors="replace").splitlines():
        if "[earth]" in line or "Exception" in line and "yggdrasil" not in line:
            print("   ", line[-200:])


def read(file):
    raw = file.read_bytes()
    wide, tall, bottom, past, x0, z0 = struct.unpack_from(">6i", raw)
    blocks = np.frombuffer(raw, np.uint8, wide * wide * tall, 24).reshape(tall, wide, wide)
    far = np.frombuffer(raw, ">i2", wide * wide // 4, 24 + blocks.size).reshape(wide // 2, wide // 2)
    return blocks, far, bottom, past


def top(mask):
    """Index of the highest true cell of each column, -1 for none."""
    return np.where(mask.any(0), mask.shape[0] - 1 - mask[::-1].argmax(0), -1)


def judge(file, before):
    blocks, far, bottom, past = read(file)
    kind, saved = blocks & 3, blocks & 4 > 0
    ground = top(kind == GROUND)
    wide = ground.shape[0]
    inside = np.zeros((wide, wide), bool)
    inside[past:wide - past, past:wide - past] = True
    old_blocks, _, old_bottom, _ = read(before)
    old_ground, old_top = top((old_blocks & 3) == GROUND) + old_bottom, top((old_blocks & 3) != AIR) + old_bottom
    now, now_top = ground + bottom, top(kind != AIR) + bottom
    # The lowest saved block of each column, and what lies under it.
    any_saved = saved.any(0)
    lowest = np.where(any_saved, saved.argmax(0), 0)
    lowest -= lowest % 16
    here, there = np.take_along_axis(kind, lowest[None], 0)[0], np.take_along_axis(kind, np.maximum(lowest - 1, 0)[None], 0)[0]
    under = inside & any_saved & (here == GROUND) & (there != GROUND)
    buried = inside & (now_top > old_top + 1)
    a, b = past, wide - past
    level = np.maximum(now, top(kind == WATER) + bottom)
    pairs = lambda h, k: np.concatenate([h[a:b, k] - h[a:b, k - 1], h[a:b, wide - k] - h[a:b, wide - k - 1], h[k, a:b] - h[k - 1, a:b], h[wide - k, a:b] - h[wide - k - 1, a:b]])
    at, beside = np.abs(pairs(level, a)), np.abs(np.concatenate([pairs(level, a + n) for n in (3, 5, 7)]))
    wet, open_air, walls = kind == WATER, kind == AIR, 0
    for k in (a, b):
        for one, two in ((k, k - 1), (k - 1, k)):
            walls += int((wet[:, a:b, one] & open_air[:, a:b, two]).sum() + (wet[:, one, a:b] & open_air[:, two, a:b]).sum())
    coarse = now[::2, ::2][a // 2:b // 2, a // 2:b // 2]
    off = np.abs(far[a // 2:b // 2, a // 2:b // 2] - coarse) > 3
    print(f"  {file.stem:8} under {under.sum():6}  buried {buried.sum():6}  ground moved {int((inside & (np.abs(now - old_ground) > 1)).sum()):6}  "
          f"step {at.max():3} / {np.percentile(at, 99):4.0f}  (beside {beside.max():3} / {np.percentile(beside, 99):4.0f})  walls {walls:5}  far {off.mean():6.1%}")


def picture(file, out):
    """A cut through the middle, west to east: visited cubes darker."""
    from PIL import Image
    blocks, _, _, _ = read(file)
    cut = blocks[::-1, blocks.shape[1] // 2]
    colors = np.array([[214, 228, 240], [156, 130, 98], [70, 120, 200], [96, 150, 80], [190, 205, 220], [98, 78, 55], [40, 80, 150], [50, 100, 45]], np.uint8)
    Image.fromarray(colors[cut]).resize((cut.shape[1] * 2, cut.shape[0] * 2), 0).save(out)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("layout", type=pathlib.Path)
    p.add_argument("--tiles", type=pathlib.Path, default="/mnt/project-files/earth-1to1/tiles")
    p.add_argument("--change", nargs="*", default=["same", "rebuilt", "up", "down", "coarse"])
    p.add_argument("--at", nargs="*", default=PLACES)
    p.add_argument("--out", type=pathlib.Path, default="/tmp/joins")
    p.add_argument("--picture", action="store_true")
    p.add_argument("--port", type=int, default=25593)
    a = p.parse_args()
    a.tiles = a.tiles.resolve()
    first = a.out / "visited"
    shutil.rmtree(a.out, ignore_errors=True)
    shutil.copytree(a.layout / "server/files", first)
    shutil.copytree(a.layout / "server/mods", first / "mods")
    for jar in ("chunks3/.build/chunks3.jar", "playable/.build/earthgen.jar", "playable/.build/elysium_earth.jar"):
        shutil.copy(EXP / jar, first / "mods")
    shutil.copytree(a.layout / "server/packs", first / "world/datapacks", dirs_exist_ok=True)
    (first / "eula.txt").write_text("eula=true\n")
    places, start = "/".join(a.at), time.time()
    boot(first, a.tiles, f"visit;{places}", a.out / "visit.log", a.port, "first")
    cubes = sorted((first / "world").rglob("cubes"))
    print(f"visited in {time.time() - start:.0f} s; {sum(f.stat().st_size for d in cubes for f in d.iterdir()) / 1e6:.1f} MB of cubes")
    # The visited land itself, unchanged, is what the others are held against.
    changes = ["same"] + [c for c in a.change if c != "same"]
    for change in changes:
        server = a.out / change
        shutil.copytree(first, server, symlinks=True)
        tiles = changed_tiles(a.tiles, change, a.out / f"tiles-{change}")
        boot(server, tiles, f"look;{places};{a.out / change / 'seen'}", a.out / f"{change}.log", a.port, "first" if change == "same" else change)
        print(change)
        for place in a.at:
            name = place.split(",")[0]
            file = a.out / change / "seen" / f"{name}.bin"
            if not file.exists():
                sys.exit(f"nothing was written; see {a.out / change}.log")
            judge(file, a.out / "same/seen" / f"{name}.bin")
            if a.picture:
                picture(file, a.out / f"{change}-{name}.png")


if __name__ == "__main__":
    main()
