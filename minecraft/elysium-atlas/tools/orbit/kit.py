#!/usr/bin/env python3
"""Close-up studies of the old world's carving, as setblock commands.

Three styles of one wall bay, built from stairs, slabs, walls, chains and rods so the relief goes below one block.
usage: kit.py OUT.txt     then run the lines on a server, and look from +z.
A bay is 21 wide and 48 tall. x runs right, y up, z out of the wall toward the viewer.
"""
import random, sys

HALF, TALL = 10, 48


class Bay:
    def __init__(self):
        self.cells = {}

    def set(self, x, y, z, block):
        if -HALF <= x <= HALF and 0 <= y < TALL:
            self.cells[x, y, z] = block

    def mirror(self, x, y, z, block):
        """The same on both sides; stairs that face east or west are turned over with it."""
        self.set(x, y, z, block)
        swapped = block.replace("facing=east", "facing=?").replace("facing=west", "facing=east").replace("facing=?", "facing=west")
        self.set(-x, y, z, swapped)


def stair(kind, facing, top=False):
    return f"{kind}_stairs[facing={facing},half={'top' if top else 'bottom'}]"


def slab(kind, top=False):
    return f"{kind}_slab[type={'top' if top else 'bottom'}]"


def spike(bay, x, y, z, length, rng, mirrored=True):
    """A hanging point: full block, then wall, then rod."""
    put = bay.mirror if mirrored else bay.set
    for k in range(length):
        t = k / max(1, length - 1)
        put(x, y - k, z, "tuff_bricks" if t < 0.3 else "tuff_brick_wall" if t < 0.8 else "end_rod[facing=down]")


def ribs(bay, rng):
    """Bone: a central spine, paired ribs that rise from it and curl down into hanging points."""
    for y in range(TALL):
        bay.set(0, y, 1, "polished_tuff")
        bay.set(0, y, 2, "chiseled_tuff" if y % 6 == 0 else "tuff_brick_wall")
        bay.mirror(1, y, 1, stair("tuff_brick", "west", y % 3 == 0))
    top = TALL - 7
    while top > 14:
        reach, rise = rng.randint(7, 9), rng.randint(3, 5)
        y = top
        for x in range(2, reach + 1):
            t = (x - 2) / (reach - 2)
            y = top + round(rise * (1 - (2 * t - 1) ** 2))        # up and over
            depth = 3 if 0.2 < t < 0.8 else 2
            bay.mirror(x, y, depth, stair("tuff_brick", "west" if t < 0.5 else "east"))
            bay.mirror(x, y - 1, depth, stair("polished_tuff", "west" if t < 0.5 else "east", True))
            bay.mirror(x, y - 1, depth - 1, "tuff_bricks")
            if x % 2 == 0:
                bay.mirror(x, y + 1, depth, "tuff_brick_wall")
        spike(bay, reach, y - 2, 2, rng.randint(5, 8), rng)
        for x in range(3, reach, 2):                              # thin webbing under the rib
            for k in range(2, rng.randint(3, 6)):
                bay.mirror(x, top - k, 1, "tuff_brick_wall" if k < 3 else "iron_chain")
        top -= rng.randint(8, 10)
    for x in (3, 6):
        spike(bay, x, 11, 2, rng.randint(7, 10), rng)


def fluting(bay, rng):
    """Layers: clustered hanging blades of many depths under stacked chevrons."""
    crown = TALL - 14
    for x in range(1, HALF + 1):
        depth = [3, 1, 2, 1, 3, 2, 1, 2, 3, 1][x - 1]
        foot = 2 + int((x / HALF) ** 1.5 * 16) + rng.randint(0, 3)   # longest in the middle
        for y in range(foot, crown):
            for z in range(1, depth):
                bay.mirror(x, y, z, "polished_tuff")
            band = (y + x * 3) % 11 == 0
            bay.mirror(x, y, depth, slab("tuff_brick", True) if band else "tuff_brick_wall" if x % 2 else "tuff_bricks")
        bay.mirror(x, foot - 1, depth, stair("polished_tuff", "north", True))
        spike(bay, x, foot - 2, depth, rng.randint(1, 4), rng)
    for y in range(3, crown):
        bay.set(0, y, 3, "chiseled_tuff" if y % 4 == 0 else "tuff_brick_wall")
        bay.set(0, y, 2, "polished_tuff")
    spike(bay, 0, 2, 3, 3, rng, mirrored=False)
    for n in range(4):                                            # chevrons, each prouder than the one under it
        z = 1 + n
        for x in range(0, HALF + 1 - n):
            y = crown + n * 3 + x // 2
            bay.mirror(x, y, z, slab("polished_tuff", x % 2 == 1))
            bay.mirror(x, y + 1, z, stair("tuff_brick", "east"))
            bay.mirror(x, y - 1, z, stair("tuff_brick", "east", True))
            for k in range(1, z):
                bay.mirror(x, y, k, "tuff")


def tracery(bay, rng):
    """Window lattice: lancets nested three deep, mullions, and a wheel above them."""
    def arch(half, spring, z, kind):
        for y in range(1, spring):
            bay.mirror(half, y, z, f"{kind}_wall" if y % 9 else "chiseled_tuff")
        x, y = half, spring
        while x >= 0:
            bay.mirror(x, y, z, stair(kind, "west", False))
            bay.mirror(x, y + 1, z, slab(kind))
            if x > 0:
                bay.mirror(x - 1, y, z, stair(kind, "east", True))
            x -= 1
            y += 1 if x > half // 2 else 2
        return y

    arch(10, 24, 3, "tuff_brick")
    for half_at, z in ((8, 2), (6, 1)):
        arch(half_at, 24 - (10 - half_at), z, "polished_tuff")
    for x in (2, 4):
        for y in range(1, 22 - x):
            bay.mirror(x, y, 1, "tuff_brick_wall")
        spike(bay, x, TALL - 9 - x, 3, 2 + x // 2, rng)
    for y in range(1, 24):
        bay.set(0, y, 2, "polished_tuff_wall")
    cy, r = 26, 6                                                 # the wheel
    for x in range(-r, r + 1):
        for y in range(cy - r, cy + r + 1):
            d = ((x * x + (y - cy) ** 2) ** 0.5)
            spoke = d > 1.5 and (x == 0 or y == cy or abs(abs(x) - abs(y - cy)) == 0)
            if r - 0.5 <= d < r + 0.5:
                bay.set(x, y, 3, "tuff_bricks")
            elif abs(d - 3) < 0.5:
                bay.set(x, y, 2, "polished_tuff_wall")
            elif d < r and spoke:
                bay.set(x, y, 2, "iron_bars")
            elif d < 1.5:
                bay.set(x, y, 3, "chiseled_tuff")
    for x in range(1, HALF + 1, 3):
        spike(bay, x, TALL - 1, 2, 3, rng)


def commands(style, ox, oy, seed):
    rng = random.Random(seed)
    bay = Bay()
    for x in range(-HALF - 2, HALF + 3):                          # the wall behind
        for y in range(-2, TALL + 2):
            yield f"setblock {ox + x} {oy + y} -1 deepslate_tiles"
    style(bay, rng)
    for (x, y, z), block in sorted(bay.cells.items(), key=lambda c: (c[0][2], c[0][1])):
        yield f"setblock {ox + x} {oy + y} {z} {block}"
    # unseen lamps: a strong one raking from the left, a faint one from the right
    for y in range(4, TALL, 9):
        yield f"setblock {ox - HALF - 1} {oy + y} 4 light[level=13]"
        yield f"setblock {ox + HALF + 1} {oy + y + 4} 6 light[level=7]"


if __name__ == "__main__":
    lines = ["execute in minecraft:the_end run forceload add 370 -32 520 32", "sleep 25"]
    for i, style in enumerate((ribs, fluting, tracery)):
        lines += [f"execute in minecraft:the_end run {c}" for c in commands(style, 400 + 40 * i, 200, 7 + i)]
    lines += ["sleep 10", "save-all flush", "sleep 10"]
    open(sys.argv[1], "w").write("\n".join(lines) + "\n")
    print(len(lines), "lines")
