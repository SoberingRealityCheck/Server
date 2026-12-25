# Run by monolith.py (shares its names): cover, and the places a trial spawner may go. Which of them are used in a
# given world, and how big each wave is, is drawn from the world seed when the station is placed (StationSpawners).
ledges = ((-10, 3), (-2, 3), (0, -5), (8, 1), (16, -8), (-9, -10))
for px, pz in ledges:                                             # undercroft: stone shelves off the bridges
    cells = [(px + i, pz + k) for i in (-1, 0, 1) for k in (-1, 0, 1)]
    if not any((a, q, b) in TAKEN for a, b in cells for q in (-19, -18, -17)):
        fill(box(px - 1, px + 1, -19, -19, pz - 1, pz + 1), "polished_deepslate")
        fill(box(px - 1, px + 1, -18, -16, pz - 1, pz + 1), "air")


def empty(px, py, pz):
    k = v.idx[C + px, G + py, C + pz]
    return k == VOID or v.palette[k][0].split(":")[1] == "air"


def floored(px, py, pz):
    k = v.idx[C + px, G + py - 1, C + pz]
    return k != VOID and v.palette[k][0].split(":")[1] not in ("air", "water", "glass", "lantern", "soul_lantern", "iron_bars")


def spots(x0, x1, ys, z0, z1, want, apart=6, not_near=()):
    """Up to `want` well-spread cells with a floor, room for a drone round and above them, and off the route."""
    found = []
    for py in ys:
        for px in range(x0, x1 + 1):
            for pz in range(z0, z1 + 1):
                if floored(px, py, pz) and all(empty(px + i, py + j, pz + k) for i in (-1, 0, 1) for j in (0, 1, 2) for k in (-1, 0, 1)) \
                        and not any((px + i, py + j, pz + k) in TAKEN for i in (-1, 0, 1) for j in (0, 1) for k in (-1, 0, 1)):
                    found.append((px, py, pz))
    if not found:
        return []
    picked = [found[int(len(found) * 0.37)]]
    while len(picked) < want:
        far = max(found, key=lambda p: min(np.linalg.norm(np.subtract(p, q)) for q in picked + list(not_near)))
        if min(np.linalg.norm(np.subtract(far, q)) for q in picked + list(not_near)) < apart:
            break
        picked.append(far)
    return picked


GROUPS = []


def group(floor, mob, cells, pick, total, at_once):
    assert len(cells) >= pick[1], (floor, mob, "only room for", len(cells))
    GROUPS.append(dict(floor=floor, mob=mob, pick=pick, total=total, at_once=at_once,
                       spots=[[C + a, G + b, C + c] for a, b, c in cells]))


# cover first, so the spots are found round it: stacks two high, never on the route
def crate(px, py, pz, name="barrel", **props):
    if not any((px, py + k, pz) in TAKEN for k in (0, 1)) and floored(px, py, pz) and empty(px, py, pz) and empty(px, py + 1, pz):
        fill(box(px, px, py, py + 1, pz, pz), name, **(props or {"facing": "up", "open": "false"} if name == "barrel" else props))
        return 1
    return 0


covered = 0
for px, pz in ((-3, 3), (3, 3), (-2, 12), (4, 11), (-5, 6), (5, 5)):              # machine hall
    covered += crate(px, 3, pz, "waxed_exposed_cut_copper")
    covered += crate(px + 1, 3, pz, "waxed_exposed_cut_copper")
for px, pz in ledges:                                                              # undercroft shelves
    covered += crate(px + 1, -18, pz, "polished_blackstone_bricks")
for px, pz in ((-5, -2), (0, -2), (5, -2), (-5, 2), (5, 2)):                        # control room
    covered += crate(px, 172, pz, "dark_oak_planks")
for px, py, pz in [(q[0], q[1], q[2]) for q in ROUTE[:] if 40 <= q[1] <= 80 and abs(q[2]) == 7 and q[0] % 6 == 0]:
    covered += crate(px, py, pz - 1 if pz > 0 else pz + 1, "waxed_weathered_copper")   # shaft, beside the beams
print("cover stacks:", covered)

group("machine hall", "drone", spots(-17, 17, [3], 2, 10, 4), [1, 2], [3, 5], [1, 2])
group("undercroft", "drone", spots(-18, 18, [-18], -12, 12, 5), [2, 3], [3, 5], [1, 2])
shaft_cells = spots(-13, 13, range(33, 84), -8, 8, 5, apart=14)
group("shaft", "drone", shaft_cells, [2, 3], [3, 4], [1, 2])
walk_cells = []
for k in (27, 45, 63):
    px, py, pz = ring[k]
    cell = (px + (-2 if px > 0 else 2), py, pz)
    if (cell[0], py - 1, cell[2]) in TAKEN or cell in TAKEN:
        continue
    block(cell[0], py - 1, cell[2], "polished_deepslate")
    walk_cells.append(cell)
group("walkway", "drone", walk_cells, [1, 2], [2, 3], [1, 1])
control_cells = spots(-10, 10, [172], -6, 6, 3, apart=7)
group("control room", "drone", control_cells, [1, 1], [3, 4], [1, 2])

blaze_cells = []
for k in (18, 54):
    px, py, pz = ring[k]
    blaze_cells.append((px + (-2 if px > 0 else 2), py, pz))
group("lounge stair", "blaze", [(0, 3, 3)], [1, 1], [2, 3], [1, 1])
group("undercroft water", "guardian", [(-6, -21, 11), (4, -21, -11)], [1, 2], [2, 3], [1, 1])
group("coolant pools", "guardian", [(-11, 2, 7), (11, 2, 7)], [1, 2], [1, 2], [1, 1])
group("shaft", "breeze", [(-12, 48, -8), (12, 66, 8)], [1, 1], [1, 2], [1, 1])
group("walkway", "blaze", blaze_cells, [1, 2], [2, 3], [1, 1])
group("control room", "breeze", [(-10, 172, -5)], [0, 1], [1, 2], [1, 1])
for g in GROUPS:
    print(f"{g['floor']:18s}{g['mob']:9s}pick {g['pick']} of {len(g['spots'])}")
