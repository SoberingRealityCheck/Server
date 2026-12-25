# Run by monolith.py (shares its names): the climb above and below the ground floor, and the lift.
# ROUTE holds the feet positions (x, y, z) the player is meant to walk, in order.
def room(x0, x1, y0, y1, z0, z1, floor, wall):
    """Hollow room: a skin of `wall` one block outside the given air box, `floor` underneath."""
    fill(box(x0 - 1, x1 + 1, y0 - 1, y1 + 1, z0 - 1, z1 + 1), wall)
    fill(box(x0, x1, y0, y1, z0, z1), "air")
    fill(box(x0, x1, y0 - 1, y0 - 1, z0, z1), floor)


def shade(x0, x1, y0, y1, z0, z1, ramp):
    """Re-pick the wall blocks of a room along a dark-to-light ramp, darkest at the foot."""
    shell = box(x0 - 1, x1 + 1, y0 - 1, y1 + 1, z0 - 1, z1 + 1) & ~box(x0, x1, y0, y1, z0, z1)
    lvl = (y - y0) / max(y1 - y0, 1) * (len(ramp) - 1) + soft * 2.5 + dither * 1.2
    lvl = np.clip(np.round(lvl), 0, len(ramp) - 1).astype(int)
    for i, name in enumerate(ramp):
        fill(shell & (lvl == i), name)


def line(points):
    """4-connected staircase through the waypoints, never rising more than 1 per step."""
    out = [points[0]]
    for (ax0, ay0, az0), (ax1, ay1, az1) in zip(points, points[1:]):
        dx, dz = ax1 - ax0, az1 - az0
        n = abs(dx) + abs(dz)
        assert n >= abs(ay1 - ay0), ("too steep", (ax0, ay0, az0), (ax1, ay1, az1))
        px, pz = ax0, az0
        for i in range(1, n + 1):
            if dx and (not dz or abs(px - ax0) * abs(dz) <= abs(pz - az0) * abs(dx)) and px != ax1:
                px += 1 if dx > 0 else -1
            else:
                pz += 1 if dz > 0 else -1
            out.append((px, ay0 + round((ay1 - ay0) * i / n), pz))
    return out


ROUTE = []


def path(points, floor, lamp=8, gap=0, clear=3):
    cells = line(points)
    for i, (px, py, pz) in enumerate(cells):
        flat_run = 0 < i < len(cells) - 1 and cells[i - 1][1] == py == cells[i + 1][1]
        straight = flat_run and (cells[i - 1][0] == cells[i + 1][0] or cells[i - 1][2] == cells[i + 1][2])
        fill(box(px, px, py, py + clear - 1, pz, pz), "air")
        if gap and straight and i % gap == gap // 2:
            fill(box(px, px, py - 3, py - 1, pz, pz), "air")                      # the jump
            continue
        block(px, py - 1, pz, "ochre_froglight" if lamp and i % lamp == 0 else floor)
        ROUTE.append((px, py, pz))


def rest(px, py, pz, r, floor):
    fill(box(px - r, px + r, py - 1, py - 1, pz - r, pz + r), floor)
    fill(box(px - r, px + r, py, py + 3, pz - r, pz + r), "air")


def lamp_at(px, py, pz):
    block(px, py, pz, "lantern", hanging="false", waterlogged="false")


# ---- stage 2: the undercroft, a flooded cavern crossed on thin bridges ------------------------------
room(-19, 19, -22, -2, -13, 13, "blackstone", "deepslate")
shade(-19, 19, -22, -2, -13, 13, ["blackstone", "polished_blackstone", "deepslate_tiles", "deepslate", "cobbled_deepslate", "tuff"])
fill(box(-19, 19, -22, -21, -13, 13), "water", level=0)
for px in (-10, 0, 10):
    for pz in (-7, 7):
        fill(box(px - 1, px, -23, -2, pz, pz + 1), "polished_deepslate")
        fill(box(px - 1, px, -12, -12, pz, pz + 1), "waxed_oxidized_copper")
for px in range(-16, 17, 8):
    block(px, -3, 0, "iron_chain", axis="y", waterlogged="false")
    block(px, -4, 0, "soul_lantern", hanging="true", waterlogged="false")
path([(-16, 3, 1), (-17, 3, 2), (-17, -6, 11), (-17, -6, 12), (-14, -6, 12), (-14, -6, 11), (-14, -16, 1), (-14, -18, -1)],
     "polished_deepslate", lamp=6)
path([(-14, -18, -1), (-6, -18, -1), (-6, -18, 9), (4, -18, 9), (4, -18, -9), (12, -18, -9), (12, -18, 4), (19, -18, 4)],
     "deepslate_tiles", lamp=9, gap=7)
for px, pz in ((-6, 9), (4, -9)):
    rest(px, -18, pz, 2, "polished_deepslate")
    block(px - 2, -18, pz - 2, "soul_lantern", hanging="false", waterlogged="false")
for px, pz in ((-13, -1), (11, 4)):                                               # ways back up from the water
    fill(box(px, px, -22, -19, pz + 1, pz + 1), "polished_deepslate")
    fill(box(px, px, -22, -18, pz + 2, pz + 2), "ladder", facing="south", waterlogged="false")

# ---- the enclosed stair from the undercroft to the shaft, outside the machine hall's east wall ------
fill(box(20, 23, -19, 35, -8, 8), "polished_deepslate")
fill(box(20, 22, -18, 31, -7, 7), "air")
path([(19, -18, 4), (20, -18, 4), (20, -8, -6), (20, -8, -7), (22, -8, -7), (22, -8, -6), (22, 4, 6), (22, 4, 7), (20, 4, 7),
      (20, 4, 6), (20, 16, -6), (20, 16, -7), (22, 16, -7), (22, 16, -6), (22, 28, 6), (22, 28, 7), (20, 28, 7), (20, 28, 6),
      (20, 32, 2)], "cobbled_deepslate", lamp=7)

# ---- stage 3: the shaft, crossbeams spiralling up the inside ----------------------------------------
room(-14, 14, 32, 88, -9, 9, "deepslate_tiles", "deepslate_bricks")
shade(-14, 14, 32, 88, -9, 9, ["blackstone", "deepslate_tiles", "deepslate_bricks", "polished_deepslate", "cobbled_deepslate"])
for py in range(38, 86, 8):
    for px in (-7, 7):
        fill(box(px, px, py, py, -9, 9), "stripped_dark_oak_log" if py % 16 == 6 else "waxed_weathered_copper", **({"axis": "z"} if py % 16 == 6 else {}))
    for px, pz in ((-14, -9), (14, -9), (-14, 9), (14, 9)):
        block(px, py, pz, "shroomlight")
for px in (-14, 14):
    for pz in (-5, 0, 5):
        fill(box(px, px, 33, 87, pz, pz) & (y % 11 < 6), "red_terracotta" if pz else "yellow_terracotta")
corners = [(12, -7), (-12, -7), (-12, 7), (12, 7)]
pts, pos, height = [(20, 32, 2), (12, 32, 2)], (12, 2), 32
for i in range(8):
    nxt = corners[i % 4]
    run = abs(nxt[0] - pos[0]) + abs(nxt[1] - pos[1])
    top = min(height + run // 2, 84)
    pts.append((nxt[0], top, nxt[1]))
    pos, height = nxt, top
    if top == 84:
        break
assert height == 84, height
for px, py, pz in pts[2:-1]:                                   # corner platforms first: the path cuts through them
    rest(px, py, pz, 1, "waxed_weathered_cut_copper")
path(pts, "waxed_exposed_cut_copper", lamp=7, gap=6)

# ---- stage 4: out through the hull and once round the outside ---------------------------------------
def rim(py, ang, off):
    k = np.interp(py, LEVELS, TAPER)
    c, sn = np.cos(ang), np.sin(ang)
    return (int(round((29 * k + off) * np.sign(c) * abs(c) ** (2 / 2.6))), int(round((22 * k + off) * np.sign(sn) * abs(sn) ** (2 / 2.6))))


exit_from = pos
start = np.pi * 0.40
out_x, out_z = rim(84, start, 4)
path([(exit_from[0], 84, exit_from[1]), (exit_from[0], 84, 9), (out_x, 84, 9), (out_x, 84, out_z)], "polished_deepslate", lamp=5)
ring = []
for i in range(73):
    ang = start + i / 72 * 2 * np.pi
    py = int(round(84 + i / 72 * 88))
    px, pz = rim(py, ang, 4)
    ring.append((px, py, pz))
for i, (px, py, pz) in enumerate(ring):                                           # rail posts and brackets first
    ang = start + i / 72 * 2 * np.pi
    ix, iz = rim(py, ang, 1)
    fill(box(min(ix, px), max(ix, px), py - 2, py - 2, min(iz, pz), max(iz, pz)), "polished_blackstone")
for k in (18, 36, 54):
    rest(*ring[k], 2, "waxed_weathered_cut_copper")
path(ring, "waxed_exposed_copper_grate", lamp=9, clear=4)
walk = list(ROUTE)
for px, py, pz in line(ring):                                                     # widen inward, rail the outside
    sx, sz = -np.sign(px), -np.sign(pz)
    for wx, wz in ((px + int(sx), pz), (px, pz + int(sz))):
        if not any((wx, q, wz) in walk for q in range(py - 3, py + 4)):
            block(wx, py - 1, wz, "waxed_exposed_copper_grate", waterlogged="false")
            fill(box(wx, wx, py, py + 2, wz, wz), "air")
# ---- stage 5: the control room, wood panels and old screens -----------------------------------------
fill(box(5, 11, 184, 213, -7, 7), "polished_deepslate")
fill(box(6, 10, 184, 213, -6, 6), "air")
end_x, _, end_z = ring[-1]
room(-11, 11, 172, 182, -7, 7, "spruce_planks", "dark_oak_planks")
fill(box(-9, 9, 171, 171, -5, 5), "brown_concrete_powder")
for pz in (-7, 7):
    fill(box(-9, 9, 174, 177, pz, pz) & (x % 5 != 0), "black_concrete")
    fill(box(-9, 9, 175, 176, pz, pz) & (x % 5 != 0) & ((x + y) % 3 == 0), "green_stained_glass")
    fill(box(-9, 9, 173, 173, pz, pz), "polished_blackstone_slab", type="top", waterlogged="false")
fill(box(-11, 11, 180, 180, -7, 7) & ((ax == 11) | (az == 7)), "ochre_froglight", axis="y")
for px in (-8, -3, 2):
    fill(box(px, px + 1, 172, 172, -2, -1), "polished_blackstone")
    block(px, 173, -2, "polished_blackstone_button", face="floor", facing="north", powered="false")
    block(px + 1, 172, 0, "dark_oak_stairs", facing="south", half="bottom", shape="straight", waterlogged="false")
block(10, 172, -6, "chest", facing="west", type="single", waterlogged="false")
data(10, 172, -6, Compound({"id": String("minecraft:chest"), "LootTable": String("minecraft:chests/stronghold_library")}))
path([(end_x, 172, end_z), (8, 172, end_z), (8, 172, 4), (-9, 172, 4), (-9, 172, -5), (3, 184, -5), (9, 184, -5)],
     "stripped_spruce_wood", lamp=7)

# ---- stage 6: the last stair, through the hood to the crown -----------------------------------------
path([(9, 184, -5), (9, 194, 5), (9, 194, 6), (7, 194, 6), (7, 194, 5), (7, 204, -5), (7, 204, -6), (9, 204, -6), (9, 204, -5),
      (9, 214, 5), (9, 214, 6), (7, 214, 6), (7, 214, 5), (7, 217, 2), (4, 217, 2), (3, 217, 1)], "polished_blackstone_bricks", lamp=6)
fill(box(-6, 3, 217, 218, -1, 1) & (np.maximum(ax, az) > 2), "air")

# ---- enemies: trial spawners beside the route ---------------------------------------------------------
for px, py, pz, mob in ((-6, -21, 11, "guardian"), (4, -21, -11, "guardian"), (-12, 48, -8, "breeze"), (12, 66, 8, "breeze")):
    block(px, py - 1, pz, "polished_deepslate")
    spawner(px, py, pz, mob)
for k in (18, 54):
    px, py, pz = ring[k]
    spawner(px + (-2 if px > 0 else 2), py, pz, "blaze")
spawner(-10, 172, -5, "breeze")

# ---- the lift: a locked booth in the lounge, a bubble column up and a drop shaft down ------------------
# Booth x -18..-14, z -10..-4. Iron door with its lever inside only, so it opens after the first climb.
fill(box(-18, -14, 2, 8, -10, -4), "polished_deepslate")
fill(box(-15, -15, 3, 6, -9, -5), "air")
for pz, up_col in ((-8, False), (-6, True)):
    casing = box(-17, -15, 3, 216, pz - 1, pz + 1) & ~box(-16, -16, 3, 216, pz, pz)
    fill(casing & (y > 6), "waxed_oxidized_copper")
    fill(casing & (y > 6) & (y % 9 == 0), "sea_lantern")
    fill(box(-17, -17, 3, 6, pz - 1, pz + 1) | box(-16, -16, 3, 6, pz - 1, pz - 1) | box(-16, -16, 3, 6, pz + 1, pz + 1),
         "waxed_oxidized_copper")
    fill(box(-16, -16, 3, 219, pz, pz), "air")
    if up_col:
        block(-16, 2, pz, "soul_sand")
        fill(box(-16, -16, 3, 216, pz, pz), "bubble_column", drag="false")
    else:
        block(-16, 3, pz, "water", level=0)                                        # lands the drop
    for py in ((3, 4) if up_col else (3,)):                                        # signs hold the water in
        block(-15, py, pz, "oak_wall_sign", facing="west", waterlogged="false")
    if up_col:
        fill(box(-15, -15, 5, 6, pz, pz), "waxed_oxidized_copper")          # or the column floods the booth
for py, half in ((3, "lower"), (4, "upper")):
    block(-14, py, -7, "iron_door", facing="west", half=half, hinge="left", open="false", powered="false")
block(-15, 5, -7, "lever", face="wall", facing="west", powered="false")

# ---- lanterns on chains (they swing with the Dangle mod, which the pack already has) --------------------
TAKEN = {(px, py + k, pz) for px, py, pz in ROUTE for k in range(3)}


def hang(px, top, pz, links, lamp="lantern", support="polished_blackstone"):
    """A support block at `top`, then `links` of chain, then a lantern. Skipped if it would block the route."""
    cells = [(px, top - 1 - k, pz) for k in range(links + 1)]
    if any(c in TAKEN for c in cells + [(px, top, pz)]):
        return 0
    if v.idx[C + px, G + top, C + pz] in ids(["air"]) or v.idx[C + px, G + top, C + pz] == VOID:
        block(px, top, pz, support)
    for c in cells[:-1]:
        block(*c, "iron_chain", axis="y", waterlogged="false")
    block(*cells[-1], lamp, hanging="true", waterlogged="false")
    return 1


hung = 0
for i, px in enumerate(range(-15, 16, 6)):                                         # undercroft: from the ceiling
    for j, pz in enumerate((-10, -3, 4, 11)):
        if (i + j) % 2:
            hung += hang(px, -2, pz, 3 + (i * 5 + j * 3) % 8, "soul_lantern" if (i + j) % 4 == 1 else "lantern")
for k, py in enumerate(range(38, 86, 8)):                                          # shaft: under the crossbeams
    for px in (-7, 7):
        for pz in ((-5, 2) if k % 2 else (-1, 6)):
            hung += hang(px, py, pz, 1 + (k + pz) % 3)
for n, (px, py, pz) in enumerate(ring[3::5]):                                      # outside: on arms over the walkway
    ix, iz = rim(py, start + (3 + n * 5) / 72 * 2 * np.pi, 2)
    top = py + 6
    for t_ in np.linspace(0, 1, 6):
        bx, bz = int(round(ix + (px - ix) * t_)), int(round(iz + (pz - iz) * t_))
        block(bx, top, bz, "polished_blackstone")
    hung += hang(px, top, pz, 1 + n % 2)
for px, pz in ((-7, -4), (0, 3), (7, -4)):                                         # control room
    hung += hang(px, 183, pz, 2, support="dark_oak_planks")
for px, pz in ((-9, 4), (9, 4), (-9, 10), (9, 10)):                                # machine hall
    hung += hang(px, 31, pz, 6 + abs(px + pz) % 5, support="deepslate_bricks")
print("lanterns on chains:", hung)
