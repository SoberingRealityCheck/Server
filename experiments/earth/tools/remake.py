#!/usr/bin/env python3
"""Makes a copy of a save in which visited land is forgotten, but for the columns to keep, so that the generator of the day makes it
again. For a one-time update of land that was only walked through. Works on a stopped world's files; the save given is not changed.

usage: remake.py SAVE KEEP.txt OUT
SAVE  folder with "world" in it, a copy of a save (never the live one)
KEEP  cube columns that stay just as they are, "x z" a line: builds with a margin, with whole ruins added by audit.py --whole
Forgets the cubes, notes, animals and dropped items, points of interest and far-view changes of every other column. Players, the map,
loot players took, seasons and other dimensions stay.
"""
import argparse, gzip, pathlib, shutil, struct, sys

XZ, Y = 22, 20
SIZES = {1: 1, 2: 2, 3: 4, 4: 8, 5: 4, 6: 8}


def signed(v, bits):
    return v - (1 << bits) if v >> (bits - 1) & 1 else v


def column(key):
    """x and z of a CubeKey."""
    key &= (1 << 64) - 1
    return signed(key >> (XZ + Y), XZ), signed(key >> Y & (1 << XZ) - 1, XZ)


def skip(b, p, t):
    """Where the NBT value of type t at p ends."""
    if t in SIZES:
        return p + SIZES[t]
    if t == 8:
        return p + 2 + struct.unpack_from(">H", b, p)[0]
    if t in (7, 11, 12):
        return p + 4 + struct.unpack_from(">i", b, p)[0] * {7: 1, 11: 4, 12: 8}[t]
    if t == 9:
        kind, n = b[p], struct.unpack_from(">i", b, p + 1)[0]
        p += 5
        if kind in SIZES:
            return p + n * SIZES[kind]
        for _ in range(n):
            p = skip(b, p, kind)
        return p
    if t != 10:
        raise ValueError(f"tag {t}")
    while b[p]:
        p = skip(b, p + 3 + struct.unpack_from(">H", b, p + 1)[0], b[p])
    return p + 1


def children(b, p):
    """Name, type, start, start of the value and end of each entry of the compound at p."""
    while b[p]:
        n = struct.unpack_from(">H", b, p + 1)[0]
        start, value, t = p, p + 3 + n, b[p]
        p = skip(b, value, t)
        yield b[start + 3:value].decode(), t, start, value, p


def root(b):
    return 3 + struct.unpack_from(">H", b, 1)[0]


def cubes(file, keep):
    """Cuts a file of cubes; how many stay and go."""
    b = gzip.decompress(file.read_bytes())
    parts, last, stay, go = [], 0, 0, 0
    for name, t, _, value, _ in children(b, root(b)):
        if name != "cubes":
            continue
        assert t == 10
        for key, _, start, _, end in children(b, value):
            if column(int(key)) in keep:
                stay += 1
            else:
                parts.append(b[last:start])
                last, go = end, go + 1
    if not stay:
        file.unlink()
    elif go:
        file.write_bytes(gzip.compress(b"".join(parts) + b[last:], 6))
    return stay, go


def builds(file, keep):
    b = gzip.decompress(file.read_bytes())
    for name, t, start, value, end in children(b, root(b)):
        if name != "cubes" or b[value] != 10:
            continue
        p, kept, n = value + 5, [], struct.unpack_from(">i", b, value + 1)[0]
        for _ in range(n):
            q = skip(b, p, 10)
            k = next(struct.unpack_from(">q", b, v)[0] for name, _, _, v, _ in children(b, p) if name == "k")
            if column(k) in keep:
                kept.append(b[p:q])
            p = q
        if not kept:
            file.unlink()
        elif len(kept) < n:
            file.write_bytes(gzip.compress(b[:value + 1] + struct.pack(">i", len(kept)) + b"".join(kept) + b[end:], 6))
        return len(kept), n - len(kept)
    return 0, 0


def notes(file, keep):
    _, rx, rz, _ = file.name.split(".")
    b, p, out, stay, go = file.read_bytes(), 0, [], 0, 0
    while p + 12 <= len(b):
        place, _, n, _ = struct.unpack_from(">hhii", b, p)
        if n < 0 or p + 12 + n > len(b):
            break
        if (int(rx) * 32 + (place & 31), int(rz) * 32 + (place >> 5)) in keep:
            out.append(b[p:p + 12 + n])
            stay += 1
        else:
            go += 1
        p += 12 + n
    if out:
        file.write_bytes(b"".join(out))
    else:
        file.unlink()
    return stay, go


def chunks(file, keep):
    """Clears the table entries of a vanilla region file."""
    _, rx, rz, _ = file.name.split(".")
    b, stay, go = bytearray(file.read_bytes()), 0, 0
    for i in range(1024 if len(b) >= 8192 else 0):
        if not struct.unpack_from(">I", b, i * 4)[0]:
            continue
        if (int(rx) * 32 + (i & 31), int(rz) * 32 + (i >> 5)) in keep:
            stay += 1
        else:
            struct.pack_into(">I", b, i * 4, 0)
            struct.pack_into(">I", b, 4096 + i * 4, 0)
            go += 1
    if go:
        file.write_bytes(b)
    return stay, go


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("save", type=pathlib.Path)
    p.add_argument("keep", type=pathlib.Path)
    p.add_argument("out", type=pathlib.Path)
    a = p.parse_args()
    keep = {tuple(map(int, line.split())) for line in a.keep.read_text().splitlines()}
    if not keep:
        sys.exit("nothing to keep: that would forget the whole world")
    if a.out.exists():
        sys.exit(f"{a.out} is there already")
    shutil.copytree(a.save, a.out)
    land = a.out / "world/dimensions/minecraft/overworld"
    for folder, pattern, cut in (("cubes", "r.*.nbt", cubes), ("explored", "e.*.bin", notes), ("builds", "b.*.nbt", builds),
                                 ("entities", "r.*.mca", chunks), ("poi", "r.*.mca", chunks)):
        stay = go = 0
        for file in sorted((land / folder).glob(pattern)):
            s, g = cut(file, keep)
            stay, go = stay + s, go + g
        print(f"{folder:9} {stay:7} stay {go:7} go")
    todo = land / "explored/unfinished.bin"
    if todo.exists():
        b = todo.read_bytes()
        all_ = [b[i:i + 8] for i in range(0, len(b), 8)]
        left = [c for c in all_ if struct.unpack(">ii", c) in keep]
        todo.write_bytes(b"".join(left))
        print(f"unfinished {len(left):6} stay {len(all_) - len(left):7} go")


if __name__ == "__main__":
    main()
