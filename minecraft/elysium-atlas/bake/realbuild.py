"""Ruin templates for ordinary city lots, shaped by the real buildings on them (Overture footprints and heights).

bake_city.py --real-buildings calls this for each lot in the sample box. Input is the lot's height map: the
height in metres of the real building over each lot cell (0 = open ground), already rasterised at map scale
(7.5 m per block in the NYC patch). Output is a label volume the caller turns into a Volume and decays.

  height      1 block per metre up to 40 m, 0.6 above (ordinary towers on 10-12 block lots would read as
              needles at full height); landmarks are built separately at full height
  shape       each column rises to its own cell height, rounded to whole storeys: adjacent real buildings of
              different height, and Overture building parts (setbacks), give stepped massing
  storeys     4 blocks: slab, 3 air. Ground storey of shops and offices has wide openings
  facade      window rhythm (width, pitch, rows) from the building's hash; curtain wall for glass
  palette     facade colour (nearest block pair) or material when Overture has them, else a period guess
              from height: row houses (brick, brownstone), pre-war mid-rise (limestone, buff brick),
              towers (glass, stone, dark)
  roof        parapet with trim; water towers on brick/stone roofs of 6-30 storeys
  interior    rooms from a per-building grid of partitions with doorways, a ladder shaft
  extras      fire escapes on the street face of brick walk-ups
"""
import math
import numpy as np
from scipy import ndimage as ndi

STOREY = 4

# block: approximate average colour of its texture
COLOURS = {
    "bricks": "976253", "granite": "956755", "polished_granite": "9A6A59", "mud_bricks": "89684F",
    "packed_mud": "8E6B50", "terracotta": "985E44", "brown_terracotta": "4D3324", "red_terracotta": "8F3D2F",
    "light_gray_terracotta": "876B62", "polished_diorite": "C0C1C2", "orange_terracotta": "A15325",
    "stone_bricks": "7A797A", "stone": "7E7E7E",
    "andesite": "888889", "polished_andesite": "848685", "diorite": "BCBCBC", "calcite": "DFE0DD",
    "deepslate_bricks": "464646", "polished_deepslate": "484849", "light_gray_concrete": "7D7D73",
    "gray_concrete": "36393D", "white_concrete": "CFD5D6", "smooth_quartz": "ECE6DF", "dripstone_block": "86695A",
    "tuff_bricks": "62675F", "sandstone": "D8CA9B", "smooth_sandstone": "DFD6AA", "white_terracotta": "D1B2A1",
}
_RGB = {k: np.array([int(v[i:i + 2], 16) for i in (0, 2, 4)], float) for k, v in COLOURS.items()}

# period guesses: (weight, wall blocks, trim)
LOW = [(0.34, ["bricks", "granite"], "smooth_stone"), (0.18, ["mud_bricks", "packed_mud", "dripstone_block"], "stone_bricks"),
       (0.10, ["mud_bricks", "light_gray_terracotta"], "calcite"), (0.09, ["red_terracotta", "bricks"], "calcite"),
       (0.11, ["light_gray_terracotta", "andesite"], "smooth_stone"), (0.12, ["smooth_sandstone", "sandstone"], "smooth_stone"),
       (0.06, ["white_terracotta", "calcite"], "stone_bricks")]
MID = [(0.25, ["calcite", "diorite", "polished_diorite"], "smooth_stone"), (0.20, ["smooth_sandstone", "calcite"], "smooth_stone"),
       (0.17, ["mud_bricks", "packed_mud"], "calcite"), (0.20, ["bricks", "granite"], "stone_bricks"),
       (0.18, ["stone_bricks", "andesite"], "polished_andesite")]
# above TOWER_M most towers are curtain wall
TOWER_M = 50
TALL = [(0.80, "glass", None), (0.12, ["smooth_sandstone", "calcite"], "smooth_stone"),
        (0.08, ["polished_andesite", "diorite"], "smooth_stone")]
# curtain wall tints: (weight, pane, frame)
GLASS = {"blue": (0.35, "light_blue_stained_glass", "polished_andesite"), "green": (0.20, "cyan_stained_glass", "polished_andesite"),
         "grey": (0.30, "light_gray_stained_glass", "polished_andesite"), "bronze": (0.15, "brown_stained_glass", "brown_terracotta")}
GLASS_RGB = {"blue": "6699D8", "green": "4C7F99", "grey": "999999", "bronze": "664C33"}
MATERIAL = {"brick": (["bricks", "granite"], "smooth_stone"), "stone": (["stone_bricks", "andesite"], "polished_andesite"),
            "concrete": (["light_gray_concrete", "polished_andesite"], "smooth_stone"), "plaster": (["calcite", "diorite"], "smooth_stone"),
            "metal": (["polished_deepslate", "gray_concrete"], "light_gray_concrete"), "glass": ("glass", None)}


def _h(*a):
    h = 0x9E3779B9
    for v in a:
        h = (h ^ (int(v) & 0xffffffff)) * 0x01000193 & 0xffffffff
        h ^= h >> 15
    return h / 2**32


def trim_height(m):
    # 7.5 m per block across but 1 m per block up stretches towers 7.5x; storeys above 20 m are thinned to 35 %
    return m if m <= 20 else min(20 + 0.35 * (m - 20), 110)


def massing(hm, true_scale=False):
    """Real per-cell heights -> at most a base, a tower and a setback. Per-cell heights at 7.5 m per block make
    a field of needles; real massing is a street wall with a few towers on it."""
    lot = hm > 0
    cover = ndi.binary_fill_holes(ndi.binary_closing(lot, iterations=1)) | lot
    if not cover.any(): return np.zeros_like(hm)
    hh = hm.copy() if true_scale else np.array([[trim_height(v) for v in row] for row in hm])
    filled = np.where(lot, hh, ndi.grey_dilation(hh, size=3))
    base = float(np.percentile(hh[lot], 50))
    out = np.where(cover, base, 0.0)
    tall = cover & (filled > max(1.5 * base, base + 12))
    tall = ndi.binary_dilation(ndi.binary_erosion(tall, iterations=2), iterations=2) & cover   # >= 5 wide
    if tall.sum() >= 25:
        w = 2 * float(ndi.distance_transform_edt(tall).max())          # tower's narrow width
        th = float(np.percentile(filled[tall], 75))
        if not true_scale: th = min(th, base + 5 * w)               # coarse scale only: no needles
        out[tall] = th
        if tall.sum() >= 20 and th > 60:        # one setback: the tower's outer ring stops at 70 %
            ring = tall & ~ndi.binary_erosion(tall, iterations=1, border_value=0)
            if (tall & ~ring).sum() >= 9: out[ring] = max(base, 0.7 * th)
    return out


def nearest_pair(hexcol):
    c = np.array([int(hexcol.lstrip("#")[i:i + 2], 16) for i in (0, 2, 4)], float)
    d = sorted(_RGB, key=lambda k: float(((_RGB[k] - c) ** 2 * (0.3, 0.59, 0.11)).sum()))
    return d[:2]


STYLE = {}   # one entry of cities/styles.json (bake_city.py sets it): "low", "mid", "high", "pitched", "tiles"


def _table(name, default):
    return [(w, walls, trim) for w, walls, trim in STYLE.get(name, default)]


def palette(info, seed, top_m):
    """(walls list or 'glass', trim block)."""
    look = info.get("look") or {}           # hand-set for one building (cities/<city>.fix.json "looks")
    if "glass" in look: return "glass", None
    if "walls" in look: return look["walls"], look.get("trim", "smooth_stone")
    mat = (info.get("material") or "").lower()
    if info.get("colour") and mat != "glass":
        walls = nearest_pair(info["colour"])
        trim = "smooth_stone" if _RGB[walls[0]].mean() < 150 else "stone_bricks"
        return walls, trim
    if mat in MATERIAL: return MATERIAL[mat]
    table = _table("low", LOW) if top_m <= 25 else _table("mid", MID) if top_m <= TOWER_M else _table("tall", TALL)
    r = _h(seed, 11); acc = 0
    for w, walls, trim in table:
        acc += w
        if r < acc: return walls, trim
    return table[-1][1], table[-1][2]


def tint(info, seed):
    """Which of GLASS a curtain wall wears: hand-set, else nearest the mapped colour, else by weight."""
    name = (info.get("look") or {}).get("glass")
    if name: return name
    if info.get("colour"):
        c = np.array([int(info["colour"].lstrip("#")[i:i + 2], 16) for i in (0, 2, 4)], float)
        return min(GLASS_RGB, key=lambda k: float(((np.array([int(GLASS_RGB[k][i:i + 2], 16) for i in (0, 2, 4)]) - c) ** 2).sum()))
    r = _h(seed, 12); acc = 0
    for name, (w, _, _) in GLASS.items():
        acc += w
        if r < acc: return name
    return "grey"


GLASS_SHARE = 0.07   # share of glass patches left (Clay's pick); city_lots varies it around this per building


def pane(x, y, z, seed):
    """Little glass survives: scattered scraps, a few panes wide and a storey or so tall (Clay's pick)."""
    return _h(x // 3, y // 3, z // 3, seed, 2) < GLASS_SHARE and _h(x, y, z, seed, 3) < 0.9


def shops_flat(cls):
    return cls in ("industrial", "warehouse", "garage", "garages", "retail", "supermarket", "parking", "roof")


PITCHED = {"gabled", "hipped", "half-hipped", "gambrel", "mansard", "pyramidal", "skillion", "saltbox", "half_hipped"}


def pitched_roof(lab, st, gy, pid, info, seed):
    """Tiled hip roof on each flat top of a low building: rises one block per block in from the eaves, at most 5."""
    tiles = nearest_pair(info["roof_colour"]) if info.get("roof_colour") else STYLE.get("tiles") or ["deepslate_tiles"]
    T = [pid(b) for b in tiles]
    gone = 0.06 + 0.4 * _h(seed, 62) ** 1.5        # share of tiles fallen in: most roofs lose a little, a few lose a lot
    for s in np.unique(st[st > 0]):
        top = st == s
        if top.sum() < 12: continue
        d = ndi.distance_transform_cdt(np.pad(top, 1), "chessboard")[1:-1, 1:-1]
        y0 = gy + int(s) * STOREY
        for x, z in zip(*np.nonzero(top)):
            h = min(int(d[x, z]), 5)
            # holes come in patches a few blocks wide with ragged edges; the eaves hold so the outline still reads
            if d[x, z] > 1 and 0.75 * _h(x // 3, z // 3, seed, 63) + 0.25 * _h(x, z, seed, 64) < gone: continue
            for y in range(y0 + 1, min(y0 + h + 1, lab.shape[1])):
                lab[x, y, z] = T[0] if len(T) == 1 or _h(x // 2, y, z // 2, seed, 61) < 0.8 else T[1]


def build(hm, info, seed, front=None, true_scale=False, crown_loss=False):
    """hm: [x, z] real height in metres per lot cell (0 = no building). info: material, colour, cls of the
    lot's dominant building. front: side facing the street ('x0', 'x1', 'z0', 'z1') or None.
    Returns (labels uint8 [x, y, z] 0 void / 1 air / 2+ palette index, block state names, ground_y)."""
    nx, nz = hm.shape
    cover = hm > 0
    # storeys per column, light smoothing so single cells don't spike
    hm = massing(hm, true_scale); cover = hm > 0
    st = np.where(cover, np.maximum(1, np.round(hm / STOREY)), 0).astype(int)
    top_s = int(st.max())
    top_m = float(hm.max()) if true_scale else (20 + (float(hm.max()) - 20) / 0.35 if hm.max() > 20 else float(hm.max()))  # real metres
    walls, trim = palette(info, seed, top_m)
    glass = walls == "glass"
    brickish = not glass and any(b in ("bricks", "granite", "mud_bricks", "packed_mud", "red_terracotta", "dripstone_block", "terracotta") for b in walls)
    cls = (info.get("cls") or "").lower()
    shops = cls in ("commercial", "retail", "office", "hotel") or _h(seed, 3) < 0.45
    # facade rhythm
    win_w = 1 + int(_h(seed, 4) * 2)                     # 1 or 2 wide
    pitch = win_w + 1 + int(_h(seed, 5) * 1.5)           # solid between windows: mostly 1
    rows = (1, 2)
    room = 4 + int(_h(seed, 7) * 3)
    gy = 1
    H = gy + top_s * STOREY + 7
    lab = np.zeros((nx, H, nz), np.uint8)
    names = []

    def pid(n):
        if n not in names: names.append(n)
        return names.index(n) + 2
    W = [pid(b) for b in walls] if not glass else None
    TRIM = pid(trim) if trim else pid("light_gray_concrete")
    FLOOR = pid("smooth_stone")
    # the open roof deck wears the roof's own colour where one is known, as a patchy mix of the two nearest blocks
    DECK = [pid(b) for b in nearest_pair(info["roof_colour"])] if info.get("roof_colour") else [FLOOR]
    INNER = pid("polished_andesite" if not glass else "light_gray_concrete")
    _, pane_block, frame_block = GLASS[tint(info, seed)]
    PANE = pid(pane_block) if glass else None
    FRAME = pid((info.get("look") or {}).get("frame", frame_block)) if glass else None
    LADDER = None

    def wall(x, y, z):
        return W[0] if len(W) == 1 or _h(x, y, z, seed) < 0.72 else W[1 + int(_h(x, y, z, 9) * (len(W) - 1))]
    foot = cover
    lab[np.broadcast_to(foot[:, None, :], lab.shape)] = 1     # air inside the footprint, void outside
    lab[:, 0, :][foot] = FLOOR
    # ladder shaft: an interior cell with a wall cell east of it
    inner0 = ndi.binary_erosion(st >= max(2, top_s // 2), iterations=1, border_value=0)
    shaft = None
    if inner0.sum() >= 6:
        xs, zs = np.nonzero(inner0)
        i = int(np.argmin((xs - xs.mean()) ** 2 + (zs - zs.mean()) ** 2))
        if xs[i] + 1 < nx and inner0[xs[i] + 1, zs[i]]: shaft = (int(xs[i]), int(zs[i]))
        LADDER = pid("ladder[facing=west]")
    # fire escape: brick walk-ups, on the street face, a 4-wide run in the middle
    fe = None
    if brickish and 3 <= top_s <= 10 and min(nx, nz) >= 4 and front and STYLE.get("fire_escapes", True):
        fe = front
    ox, oz = int(_h(seed, 21) * room), int(_h(seed, 22) * room)
    for s in range(top_s):
        m = st > s
        if not m.any(): break
        shell = m & ~ndi.binary_erosion(m, iterations=1, border_value=0)
        nb = ndi.convolve(m.astype(int), np.ones((3, 3), int), mode="constant") - 1
        corner = shell & (nb <= 4)
        inner = m & ~shell
        for dy in range(STOREY):
            y = gy + s * STOREY + dy
            xs, zs = np.nonzero(m)
            for x, z in zip(xs, zs):
                b = 0
                if dy == 0:
                    b = FLOOR if not shell[x, z] else (FRAME if glass else TRIM if s in (1,) or (s > 1 and s % 5 == 0) else wall(x, y, z))
                elif shell[x, z]:
                    if glass:
                        mull = (x + z) % 3 == 0 or corner[x, z]
                        b = FRAME if mull else (PANE if pane(x, y, z, seed) else 1)
                    elif corner[x, z]:
                        b = wall(x, y, z)
                    else:
                        x_face = not (x > 0 and m[x - 1, z]) or not (x < nx - 1 and m[x + 1, z])
                        along = z if x_face else x
                        if s == 0 and shops:
                            win = dy in (1, 2, 3) and along % 4 != 0
                        else:
                            win = dy in rows and (along % pitch) < win_w
                        if win: b = 1
                        elif dy == max(rows) + 1 and (along % pitch) < win_w and not (s == 0 and shops): b = TRIM   # lintel
                        else: b = wall(x, y, z)
                elif inner[x, z] and dy > 0:
                    # partitions on a room grid, doorways where the hash says
                    gx_, gz_ = (x + ox) % room == 0, (z + oz) % room == 0
                    if (gx_ or gz_) and not (dy < 3 and _h(x // 2, z // 2, s, seed, 31) < 0.35):
                        b = INNER
                if shaft and (x, z) == shaft:
                    b = LADDER
                elif shaft and (x, z) == (shaft[0] + 1, shaft[1]) and inner[x, z]:
                    b = INNER
                if b: lab[x, y, z] = b
        # roof of the columns that end at this storey: slab plus parapet with trim
        rm = (st == s + 1)
        if rm.any():
            y = gy + (s + 1) * STOREY
            edge = rm & shell
            for x, z in zip(*np.nonzero(rm)):
                lab[x, y, z] = DECK[0] if len(DECK) == 1 or _h(x // 3, z // 3, seed, 62) < 0.7 else DECK[1]
            lab[:, y, :][edge] = TRIM
            lab[:, y + 1, :][edge] = TRIM if not glass else FRAME
            if shaft and rm[shaft]: lab[shaft[0], y, shaft[1]] = LADDER
    # pitched roof on low buildings: mapped roof shape, else the region's habit
    shape = (info.get("roof") or "").lower()
    pitched = top_m <= 25 and not glass and (shape in PITCHED or (not shape and not shops_flat(cls) and _h(seed, 60) < STYLE.get("pitched", 0.0)))
    if pitched: pitched_roof(lab, st, gy, pid, info, seed)
    # water tower on a 3x3 interior roof patch of a brick/stone building of 6-30 storeys
    if not glass and 6 <= top_s <= 30 and _h(seed, 41) < STYLE.get("water_towers", 0.55):
        topm = st == top_s
        ok = ndi.binary_erosion(topm, structure=np.ones((5, 5)), border_value=0)
        if ok.any():
            xs, zs = np.nonzero(ok); i = int(_h(seed, 42) * len(xs)); cx, cz = int(xs[i]), int(zs[i])
            y0 = gy + top_s * STOREY + 1
            LEG, BAR, CAP = pid("spruce_fence"), pid("spruce_planks"), pid("spruce_slab")
            for dx in (-1, 1):
                for dz in (-1, 1):
                    for dy in range(2): lab[cx + dx, y0 + dy, cz + dz] = LEG
            for dy in range(2, 5):
                for dx in (-1, 0, 1):
                    for dz in (-1, 0, 1): lab[cx + dx, y0 + dy, cz + dz] = BAR
            lab[cx, y0 + 5, cz] = CAP
    # fire escape: platforms of iron trapdoors at each floor and bars as railing, one cell out from the wall
    if fe:
        IRON, BARS = pid("iron_trapdoor[half=top]"), pid("iron_bars")
        if fe in ("z0", "z1"):
            zf = 0 if fe == "z0" else nz - 1; zi = 1 if fe == "z0" else nz - 2
            run = [x for x in range(nx // 2 - 2, nx // 2 + 2) if 0 < x < nx - 1 and st[x, zf] > 1]
            cells = [(x, zf, x, zi) for x in run]
        else:
            xf = 0 if fe == "x0" else nx - 1; xi = 1 if fe == "x0" else nx - 2
            run = [z for z in range(nz // 2 - 2, nz // 2 + 2) if 0 < z < nz - 1 and st[xf, z] > 1]
            cells = [(xf, z, xi, z) for z in run]
        # the front row of the run steps back: the wall moves one cell in above the ground storey
        for (x, z, xi, zi) in cells:
            for s in range(1, int(st[x, z])):
                for dy in range(STOREY):
                    y = gy + s * STOREY + dy
                    lab[xi, y, zi] = wall(xi, y, zi) if dy not in rows else 1
                    lab[x, y, z] = IRON if dy == 0 else (BARS if dy == 1 else 1)
    # crown loss: tall buildings lose their upper floors raggedly (shell stays below, so the footprint still reads)
    if crown_loss and top_s >= 12:
        top = gy + top_s * STOREY
        cut = gy + int(top_s * STOREY * (0.72 + 0.23 * _h(seed, 51)))
        # the break line steps down in whole storeys across broad patches (bilinear over 7-cell knots),
        # so the top reads as missing floors with clean slab edges rather than a comb of columns
        K = 7
        kx, kz = nx // K + 2, nz // K + 2
        knot = np.array([[_h(i, j, seed, 52) ** 1.5 for j in range(kz)] for i in range(kx)])
        for x in range(nx):
            fx = x / K; i = int(fx); tx = fx - i
            for z in range(nz):
                fz = z / K; j = int(fz); tz = fz - j
                n = (knot[i, j] * (1 - tx) * (1 - tz) + knot[i + 1, j] * tx * (1 - tz) +
                     knot[i, j + 1] * (1 - tx) * tz + knot[i + 1, j + 1] * tx * tz)
                c = cut - STOREY * int(n * 5)
                c = gy + ((c - gy) // STOREY) * STOREY + 1      # just above a floor slab
                col = lab[x, c:, z]; col[col >= 2] = 1
    return lab, names, gy
