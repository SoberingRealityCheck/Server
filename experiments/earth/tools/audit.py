#!/usr/bin/env python3
"""What a build would make of the land players have been to, against what is in a save of the world. Run it before a release
that changes the generator, its plants, structures or the map: visited land is kept as it is, but new land has to meet it.

usage: audit.py SAVE LAYOUT --tiles EARTH_TILES.json [--out DIR] [--before DIR] [--ruins CUBES | --changes | --whole FILE] [--port N]
SAVE      folder with "world" in it, a copy of a save (never the live one); it is copied again, not changed
LAYOUT    what experiments/playable/assemble.py wrote; our jars are taken fresh from the .build folders
--tiles   config/earth_tiles.json of the tile service (never committed), or a folder of tiles
--before  OUT of the same check with the build that is live: also says what differs beside visited land, up to 192 blocks out
--changes only list what play changed: every block in the save that the generator would not put there, in OUT/changes.gz
--whole   FILE lists cube columns, "x z" a line: only add the columns of every ruin that stands in them, in OUT/whole.txt
--ruins   also list every ruin within CUBES of visited land in OUT/ruins.txt, and in OUT/kept.gz the blocks of visited land that would
          be made otherwise with the visited land known, as in play
Makes every visited cube column as if nobody had been there. Prints how many would come out at another height, with other blocks
(plants, ruins), and how many have treetops or ruins above the saved part that the save lacks. Lines in OUT/audit.txt.
"""
import argparse, collections, pathlib, shutil, sys

from joins import EXP, boot

FIELDS = "x z edition ground water sky saved played differ blocks missing held".split()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("save", type=pathlib.Path)
    p.add_argument("layout", type=pathlib.Path)
    p.add_argument("--tiles", type=pathlib.Path, required=True)
    p.add_argument("--out", type=pathlib.Path, default="/tmp/audit")
    p.add_argument("--before", type=pathlib.Path)
    p.add_argument("--changes", action="store_true")
    p.add_argument("--whole", type=pathlib.Path)
    p.add_argument("--ruins", type=int, default=0, metavar="CUBES")
    p.add_argument("--port", type=int, default=25594)
    a = p.parse_args()
    server = a.out / "server"
    shutil.rmtree(server, ignore_errors=True)
    shutil.copytree(a.layout / "server/files", server)
    shutil.copytree(a.layout / "server/mods", server / "mods")
    for jar in ("chunks3/.build/chunks3.jar", "playable/.build/earthgen.jar", "playable/.build/elysium_earth.jar"):
        shutil.copy(EXP / jar, server / "mods")
    shutil.copytree(a.save / "world", server / "world")
    shutil.copytree(a.layout / "server/packs", server / "world/datapacks", dirs_exist_ok=True)
    (server / "eula.txt").write_text("eula=true\n")
    tiles = a.tiles.resolve()
    if tiles.is_file():
        (server / "config").mkdir(exist_ok=True)
        shutil.copy(tiles, server / "config/earth_tiles.json")
        tiles = a.out / "tiles"  # kept between runs
        tiles.mkdir(exist_ok=True)
    if a.whole:
        boot(server, tiles, f"whole;{a.whole.resolve()};{(a.out / 'whole.txt').resolve()}", a.out / "whole.log", a.port, "audit", "10G")
        return
    if a.changes:
        boot(server, tiles, f"changes;{(a.out / 'changes.gz').resolve()}", a.out / "changes.log", a.port, "audit", "10G")
        return
    out = a.out / "audit.txt"
    out.unlink(missing_ok=True)
    first = f"ruins;{(a.out / 'ruins.txt').resolve()};{a.ruins}|changes;{(a.out / 'kept.gz').resolve()};kept|" if a.ruins else ""
    boot(server, tiles, f"{first}audit;{out.resolve()}", a.out / "audit.log", a.port, "audit", "10G")
    if not out.exists():
        sys.exit(f"nothing was written; see {a.out / 'audit.log'}")
    rows, failed = [], 0
    for line in out.read_text().splitlines():
        if " failed " in line:
            failed += 1
        else:
            rows.append(dict(zip(FIELDS, map(int, line.split()))))
    print(f"{len(rows)} visited cube columns, {failed} could not be made")
    for what in ("ground", "water", "sky"):
        off = collections.Counter(r[what] for r in rows if r[what])
        print(f"  {what:6} would move in {sum(off.values()):6}: {dict(off.most_common(6))}")
    other, cut = [r for r in rows if r["differ"]], [r for r in rows if r["missing"]]
    print(f"  other blocks in {len(other):6}: {sum(r['blocks'] for r in other)} blocks")
    print(f"  tops not in the save in {len(cut):6}: {sum(r['held'] for r in cut)} blocks; by edition {dict(collections.Counter(r['edition'] for r in cut))}")
    if a.before:
        old, new = beside(a.before), beside(a.out)
        both = old.keys() & new.keys()
        moved, looks = [k for k in both if old[k][3] != new[k][3]], [k for k in both if old[k][4] != new[k][4]]
        most = max((max(abs(old[k][i] - new[k][i]) for i in (0, 1)) for k in moved), default=0)
        print(f"beside visited land, {len(both)} columns compared ({len(old.keys() ^ new.keys())} only in one)")
        print(f"  other ground or water in {len(moved):6}, highest or lowest ground by up to {most}")
        print(f"  other blocks in          {len(looks):6}: {', '.join(f'{x * 16} {z * 16}' for x, z in sorted(looks)[:8])}")


def beside(folder):
    lines = [line.split() for line in (folder / "around.txt").read_text().splitlines() if " failed " not in line]
    return {(int(w[0]), int(w[1])): tuple(map(int, w[2:])) for w in lines}


if __name__ == "__main__":
    main()
