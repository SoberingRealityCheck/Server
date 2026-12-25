"""Can a survival player with no tools walk from the airlock to the portal? python3 check_route.py DATAPACK_DIR
Moves: step one block, jump up one, drop up to three, jump a one-block gap. The lift does not count."""
import sys
from collections import deque
from pathlib import Path
import numpy as np
import os
sys.path.insert(0, os.environ.get("ELYSIUM_RUINS") or str(Path(__file__).resolve().parents[3] / "ruins" / "code"))
from volume import Volume, VOID

G, C = 24, 56
v = Volume.load(sys.argv[1] + "/data/elysium/structure/warp_station.nbt")
name = [p[0].split(":")[1] for p in v.palette]
open_ = [n in ("air", "short_grass", "fern", "vine", "ladder", "lever", "iron_door") or n.endswith(("_sign", "_button")) for n in name]
passable = np.array(open_)[np.where(v.idx == VOID, 0, v.idx)]
passable[v.idx == VOID] = True
passable[:, :G + 1, :][v.idx[:, :G + 1, :] == VOID] = False
water = np.isin(v.idx, [i for i, n in enumerate(name) if n in ("water", "bubble_column", "lava")])
top_ok = np.array([not (o or n.endswith(("_wall", "_bars", "_fence", "chain", "lantern", "water", "bubble_column")))
                   for n, o in zip(name, open_)])[np.where(v.idx == VOID, 0, v.idx)]
top_ok[v.idx == VOID] = False
top_ok[:, :G + 1, :][v.idx[:, :G + 1, :] == VOID] = True
sx, sy, sz = v.idx.shape


def free(x, y, z):
    return 0 <= x < sx and 0 <= y < sy and 0 <= z < sz and passable[x, y, z] and not water[x, y, z]


def stands(x, y, z):
    return free(x, y, z) and free(x, y + 1, z) and y > 0 and top_ok[x, y - 1, z]


def reach(start, banned=lambda x, y, z: False):
    seen, q = {start: None}, deque([start])
    while q:
        x, y, z = cur = q.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nxt = []
            a, b = x + dx, z + dz
            if stands(a, y, b): nxt.append((a, y, b))
            if free(x, y + 2, z) and stands(a, y + 1, b): nxt.append((a, y + 1, b))
            if free(a, y, b) and free(a, y + 1, b):
                for d in (1, 2, 3):
                    if stands(a, y - d, b) and all(free(a, y - k, b) for k in range(d)): nxt.append((a, y - d, b))
                c, e = x + 2 * dx, z + 2 * dz                                      # over a gap
                if free(x, y + 2, z) and free(a, y + 2, b):
                    for d in (0, 1):
                        if stands(c, y - d, e) and free(c, y - d + 2, e) and free(c, y, e): nxt.append((c, y - d, e))
            for n in nxt:
                if n not in seen and not banned(*n):
                    seen[n] = cur
                    q.append(n)
    return seen


def w(x, y, z): return (C + x, G + y, C + z)


if __name__ == "__main__":
    seen = reach(w(0, 3, -28) if stands(*w(0, 3, -28)) else w(0, 4, -28))
    stages = {"lounge": (0, 3, -6), "machine hall": (16, 3, 3), "undercroft": (-6, -18, 3), "stair foot": (20, -18, 4),
              "shaft": (12, 32, 2), "way out": (-12, 84, 7), "control room": (0, 172, 4), "crown": (3, 217, 1)}
    for k, p in stages.items():
        near = [q for q in seen if max(abs(q[0] - w(*p)[0]), abs(q[2] - w(*p)[2])) <= 6 and abs(q[1] - w(*p)[1]) <= 2]
        print(f"{k:14s}", "reached" if near else "NOT reached")
    print("highest", max(q[1] for q in seen) - G)
    # nothing may be skipped: with the undercroft blocked the crown must be unreachable
    cut = reach(next(iter(seen)), lambda x, y, z: y < G - 4)
    print("crown without the undercroft:", max(q[1] for q in cut) - G)
    import json
    route = json.loads(Path(sys.argv[1], "route.json").read_text())
    bad = [i for i, p in enumerate(route) if w(*p) not in seen]
    print(len(route), "route cells,", len(bad), "unreached; first:")
    for i in bad[:3]:
        x, y, z = route[i]
        def nm(a, b, c):
            k = v.idx[w(a, b, c)]
            return "." if k == VOID else name[k]
        print(i, route[i - 1], route[i], [nm(x, y + d, z) for d in (-1, 0, 1, 2)])
