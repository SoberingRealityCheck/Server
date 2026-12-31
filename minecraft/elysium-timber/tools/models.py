#!/usr/bin/env python3
"""Write what the mod and its test need to know of elysium_flora's tree models.

usage: models.py BARE_OUT [ALL_OUT]
BARE_OUT  logs of the models with too few leaves to be known by them (dead and burnt trees); the mod carries this file
ALL_OUT   every model, for test/ShapeTest.java
"""
import gzip, pathlib, struct, sys

TREES = pathlib.Path(__file__).resolve().parents[2] / "elysium-flora/src/main/resources/data/elysium_flora/structure/tree"
FACES = ("down", "up", "north", "south", "west", "east")
NUMBERS = {1: "b", 2: "h", 3: "i", 4: "q", 5: "f", 6: "d"}
BARE = 0.45     # leaves per log; the mod itself asks for 0.3, counting only leaves nearest to this tree


def nbt(data):
    at = 0

    def num(f):
        nonlocal at
        v, = struct.unpack_from(">" + f, data, at)
        at += struct.calcsize(f)
        return v

    def text():
        nonlocal at
        n = num("H")
        at += n
        return data[at - n:at].decode("utf8", "replace")

    def value(kind):
        if kind in NUMBERS: return num(NUMBERS[kind])
        if kind == 8: return text()
        if kind == 9:
            kind = num("b")
            return [value(kind) for _ in range(num("i"))]
        if kind == 10:
            out = {}
            while (k := num("b")):
                name = text()
                out[name] = value(k)
            return out
        return [num({7: "b", 11: "i", 12: "q"}[kind]) for _ in range(num("i"))]

    num("b"), text()
    return value(10)


bare, every = [], []
for f in sorted(TREES.glob("*/*.nbt")):
    t = nbt(gzip.decompress(f.read_bytes()))
    cx, cz, logs, cells = t["size"][0] // 2, t["size"][2] // 2, [], []
    for b in t["blocks"]:
        state = t["palette"][b["state"]]
        name, props = state["Name"], state.get("Properties", {})
        x, y, z = b["pos"][0] - cx, b["pos"][1], b["pos"][2] - cz
        if "thin_" in name:
            cell = 3 | sum((props.get(d) == "true") << i for i, d in enumerate(FACES)) << 5
        elif name.endswith(("_log", "_wood")):
            cell = 2 | "xyz".index(props.get("axis", "y")) << 3
        elif name.endswith("leaves"):
            cell = 4 | int(props.get("distance", 7)) << 11
        else:
            continue
        cells.append((x, y, z, cell))
        if cell & 7 != 4: logs.append((x, y, z))
    if not logs: continue       # cactus
    name = f"{f.parent.name}/{f.stem}"
    every.append(name + "".join(" %d,%d,%d,%d" % c for c in cells))
    if len(cells) - len(logs) < BARE * len(logs):
        foot = min(logs, key=lambda p: (p[1], abs(p[0]) + abs(p[2])))
        bare.append(name + "".join(" %d,%d,%d" % (p[0] - foot[0], p[1] - foot[1], p[2] - foot[2]) for p in logs))
pathlib.Path(sys.argv[1]).write_text("\n".join(bare) + "\n")
if len(sys.argv) > 2: pathlib.Path(sys.argv[2]).write_text("\n".join(every) + "\n")
print(f"{len(every)} models, {len(bare)} with few leaves")
