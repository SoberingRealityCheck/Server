"""Bundle the water cells from water_cells.py, 16 x 16 cells to a file, so there are hundreds of files to upload
instead of a hundred thousand.

usage: water_pack.py CELLS OUT        reads CELLS/water/{zoom}/{cx}_{cz}.wcl, writes OUT/water/{zoom}/{px}_{pz}.wpk

A pack is 'WPK1', u32 count, then for each cell i32 cx, i32 cz, u32 start, u32 length, then the cell files as they are.
start counts from the beginning of the pack. px = floor(cx / 16). Little endian.
"""
import pathlib, struct, sys
from collections import defaultdict

SIDE = 16


def main(cells, out):
    for folder in sorted((pathlib.Path(cells) / "water").iterdir()):
        packs = defaultdict(list)
        for file in folder.glob("*.wcl"):
            cx, cz = map(int, file.stem.split("_"))
            packs[cx // SIDE, cz // SIDE].append((cx, cz, file))
        target = pathlib.Path(out) / "water" / folder.name
        target.mkdir(parents=True, exist_ok=True)
        total = 0
        for (px, pz), members in packs.items():
            head, body = b"", b""
            start = 8 + 16 * len(members)
            for cx, cz, file in sorted(members, key=lambda m: m[:2]):
                data = file.read_bytes()
                head += struct.pack("<iiII", cx, cz, start + len(body), len(data))
                body += data
            pack = b"WPK1" + struct.pack("<I", len(members)) + head + body
            (target / f"{px}_{pz}.wpk").write_bytes(pack)
            total += len(pack)
        print(f"zoom {folder.name}: {len(packs)} packs, {total / 1e6:.0f} MB")


if __name__ == "__main__":
    main(*sys.argv[1:3])
