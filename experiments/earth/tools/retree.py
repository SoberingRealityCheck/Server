#!/usr/bin/env python3
"""Gives the trees of visited land the wood and leaves that a new build makes them of, block for block, so that none is of two
woods where visited land meets new. Only blocks still as the old build made them change: what players placed, cut or planted stays,
and so do ground, water, ruins, animals and items. Works on a stopped world's files; the save given is not changed.

usage: retree.py plan OLD.gz NEW.gz PLAN.gz          what to change, from audit.py --changes with the live build and with the new one,
                                                     both on the same copy of a save
       retree.py apply SAVE PLAN.gz OUT [--undo]     a copy of a save with it done; the save may be newer than the plan. --undo
                                                     turns the trees back, on any later save
SAVE  folder with "world" in it, a copy of a save (never the live one)
PLAN  holds nobody's builds, but does show where players have been: don't commit it
A block that has changed since the plan was made is left alone.
"""
import argparse, collections, functools, gzip, multiprocessing, pathlib, shutil, struct, sys

from remake import children, root, skip

TREE = "log wood leaves stem".split()
SOFT = "air short_grass tall_grass short_dry_grass tall_dry_grass litter bush fern vine mushroom flower snow brush".split()
BESIDE = 3  # columns round a ruin that changed, where only wood for wood is changed


def plain(state):
    return state.split("[")[0]


def tree(state):
    return any(w in plain(state) for w in TREE) and "mushroom" not in state


def soft(state):
    return any(w in plain(state) for w in SOFT)


def read(file):
    """Each cube with its lines: state one, state two, places."""
    cube, lines = None, []
    for line in gzip.open(file, "rt"):
        w = line.split()
        if w[0] == "cube":
            if cube:
                yield cube, lines
            cube, lines = tuple(map(int, w[1:4])), []
        else:
            lines.append((w[0], w[1], list(map(int, w[2:]))))
    if cube:
        yield cube, lines


def plan(old, new, out):
    other, props = collections.defaultdict(set), collections.defaultdict(dict)
    for cube, lines in read(old):
        for made, now, places in lines:
            if plain(made) != plain(now):
                other[cube].update(places)
            else:
                props[cube].update(dict.fromkeys(places, made))
    ruins = set()
    for cube, lines in read(new):
        if any(plain(a) != plain(b) and not tree(a) and not tree(b) and any(w in a + b for w in ("brick", "polished")) and not other[cube].issuperset(places)
               for a, b, places in lines):
            ruins.update((cube[0] + dx, cube[2] + dz) for dx in range(-BESIDE, BESIDE + 1) for dz in range(-BESIDE, BESIDE + 1))
    kinds, total, columns = collections.Counter(), 0, set()
    with gzip.open(out, "wt") as f:
        for cube, lines in read(new):
            changes = collections.defaultdict(list)
            for then, now, places in lines:
                if plain(then) == plain(now) or not (tree(then) and tree(now) or (cube[0], cube[2]) not in ruins and (tree(then) and soft(now) or soft(then) and tree(now))):
                    continue
                for p in places:
                    if p not in other.get(cube, ()):
                        changes[props[cube].get(p, now), then].append(p)
            if not changes:
                continue
            print("cube", *cube, file=f)
            columns.add((cube[0], cube[2]))
            for (a, b), places in changes.items():
                print(a, b, *places, file=f)
                kinds[plain(a), plain(b)] += len(places)
                total += len(places)
    print(f"{total} blocks in {len(columns)} columns; {len(ruins)} columns in or beside ruins that differ")
    for (a, b), n in kinds.most_common(40):
        print(f"  {n:8} {a} -> {b}")


def parse(state):
    name, _, rest = state.partition("[")
    return name, dict(p.split("=") for p in rest[:-1].split(",")) if rest else {}


@functools.lru_cache(None)
def becomes(now, old, new):
    """The state to put where the plan has old turn to new and the save has now; None to leave it."""
    (n, np), (o, op), (t, tp) = parse(now), parse(old), parse(new)
    if n != o:
        return None
    tp.update({k: v for k, v in np.items() if k in tp and op.get(k) != v})
    return t + ("[" + ",".join(f"{k}={v}" for k, v in sorted(tp.items())) + "]" if tp else "")


def text(s):
    s = s.encode()
    return struct.pack(">H", len(s)) + s


def entry(state):
    name, props = parse(state)
    b = b"\x08" + text("Name") + text(name)
    if props:
        b += b"\x0a" + text("Properties") + b"".join(b"\x08" + text(k) + text(v) for k, v in props.items()) + b"\0"
    return b + b"\0"


def recut(b, p, end, changes):
    """The "blocks" compound at p with the changes made, and how many were."""
    palette, words = [], None
    for name, _, _, v, _ in children(b, p):
        if name == "palette":
            assert b[v] == 10, "palette of an unknown form"
            q = v + 5
            for _ in range(struct.unpack_from(">i", b, v + 1)[0]):
                state = {k: (s, t) for k, t, _, s, _ in children(b, q)}
                s = b[state["Name"][0] + 2:skip(b, state["Name"][0], 8)].decode()
                if "Properties" in state:
                    s += "[" + ",".join(sorted(k + "=" + b[a + 2:skip(b, a, 8)].decode() for k, _, _, a, _ in children(b, state["Properties"][0]))) + "]"
                palette.append(s)
                q = skip(b, q, 10)
        elif name == "data":
            words = struct.unpack_from(f">{struct.unpack_from('>i', b, v)[0]}Q", b, v + 4)
    bits = max(4, (len(palette) - 1).bit_length())
    per, mask = 64 // bits, (1 << bits) - 1
    cells = [w >> i * bits & mask for w in words for i in range(per)][:4096] if words else [0] * 4096
    states, done = [palette[c] for c in cells], 0
    for old, new, places in changes:
        for at in places:
            to = becomes(states[at], old, new)
            if to:
                states[at] = to
                done += 1
    if not done:
        return b[p:end], 0
    index = {s: i for i, s in enumerate(dict.fromkeys(states))}
    out = b"\x09" + text("palette") + b"\x0a" + struct.pack(">i", len(index)) + b"".join(map(entry, index))
    if len(index) > 1:
        bits = max(4, (len(index) - 1).bit_length())
        per = 64 // bits
        packed = [sum(index[s] << i * bits for i, s in enumerate(states[at:at + per])) for at in range(0, 4096, per)]
        out += b"\x0c" + text("data") + struct.pack(f">i{len(packed)}Q", len(packed), *packed)
    return out + b"\0", done


def one(job):
    file, wanted = job
    b = gzip.decompress(file.read_bytes())
    parts, last, blocks = [], 0, 0
    for name, _, _, value, _ in children(b, root(b)):
        if name != "cubes":
            continue
        for _, _, _, cube, _ in children(b, value):
            tags = {k: (v, e) for k, _, _, v, e in children(b, cube)}
            changes = wanted.get(tuple(struct.unpack_from(">i", b, tags[k][0])[0] for k in "xyz"))
            if not changes:
                continue
            v, e = tags["blocks"]
            fresh, n = recut(b, v, e, changes)
            if n:
                parts += [b[last:v], fresh]
                last, blocks = e, blocks + n
    if blocks:
        file.write_bytes(gzip.compress(b"".join(parts) + b[last:], 6))
    return blocks


def apply(save, plan, out, undo):
    if out.exists():
        sys.exit(f"{out} is there already")
    shutil.copytree(save, out)
    land = out / "world/dimensions/minecraft/overworld"
    files, wanted = collections.defaultdict(dict), 0
    for (x, y, z), lines in read(plan):
        files[land / f"cubes/r.{x >> 3}.{y >> 3}.{z >> 3}.nbt"][x, y, z] = [(b, a, p) for a, b, p in lines] if undo else lines
        wanted += sum(len(p) for _, _, p in lines)
    with multiprocessing.Pool() as pool:
        done = sum(pool.imap_unordered(one, [(f, w) for f, w in files.items() if f.exists()], 8))
    # What changed cubes look like from afar is worked out again when the world opens.
    shutil.rmtree(land / "builds", ignore_errors=True)
    print(f"{done} of {wanted} blocks changed; {wanted - done} are something else by now")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="what", required=True)
    a = sub.add_parser("plan")
    for name in ("old", "new", "plan"):
        a.add_argument(name, type=pathlib.Path)
    a = sub.add_parser("apply")
    for name in ("save", "plan", "out"):
        a.add_argument(name, type=pathlib.Path)
    a.add_argument("--undo", action="store_true")
    a = p.parse_args()
    if a.what == "plan":
        plan(a.old, a.new, a.plan)
    else:
        apply(a.save, a.plan, a.out, a.undo)


if __name__ == "__main__":
    main()
