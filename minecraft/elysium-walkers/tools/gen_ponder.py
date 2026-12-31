#!/usr/bin/env python3
"""Writes the small builds of the Ponder scenes (assets/elysium_walkers/ponder/*.nbt). Run from anywhere; client/ponder/Scenes.java tells the stories.

Every walker looks north, towards the left front corner of the screen. y = 0 is the stage, soles stand on y = 1."""
import gzip
import pathlib
import struct

OUT = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_walkers/ponder"
W = "elysium_walkers:"
JOINT, HINGE, SWIVEL = (f"{W}leg_joint[mode={m}]" for m in ("combined", "hinge", "swivel"))
CONNECTOR, CONTROLS = W + "connector_block[facing=north]", W + "pilot_controls[facing=north]"
FEET = [f"{W}{s}_foot" for s in ("small", "medium", "large", "claw")]
LOG, IRON, PLANK, DARK = "stripped_spruce_log[axis=y]", "iron_block", "spruce_planks", "polished_deepslate"
COPPER, WORN, GREEN = "waxed_exposed_cut_copper", "waxed_weathered_cut_copper", "waxed_oxidized_cut_copper"


class Build:
    def __init__(self, name, plate):
        self.name, self.plate, self.blocks = name, plate, {}
        for x in range(plate):
            for z in range(plate): self.set(x, 0, z, "snow_block" if (x + z) % 2 else "white_concrete")

    def set(self, x, y, z, block): self.blocks[x, y, z] = block
    def box(self, x0, y0, z0, x1, y1, z1, block):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1): self.set(x, y, z, block)

    def leg(self, x, z, hip, foot=1, low=1, long=1):
        """A straight leg from the foot up: a shin of ``low`` blocks, the knee, a thigh of ``long``, the hip."""
        y = 1
        for block in [FEET[foot], *[LOG] * low, JOINT, *([IRON] * long)[:1], *[LOG] * (long - 1), JOINT]:
            self.set(x, y, z, block)
            y += 1
        assert y == hip + 1, (self.name, y, hip)

    def save(self):
        size = [max(p[i] for p in self.blocks) + 1 for i in range(3)]
        palette = sorted(set(self.blocks.values()))

        def text(s): return struct.pack(">H", len(s.encode())) + s.encode()
        def tag(kind, name, body): return bytes([kind]) + text(name) + body
        def ints(v): return bytes([3]) + struct.pack(">i", len(v)) + b"".join(struct.pack(">i", i) for i in v)
        def state(s):
            name, _, rest = s.partition("[")
            body = tag(8, "Name", text(name if ":" in name else "minecraft:" + name))
            if rest: body += tag(10, "Properties", b"".join(tag(8, k, text(v)) for k, v in (p.split("=") for p in rest[:-1].split(","))) + b"\0")
            return body + b"\0"
        def many(items): return bytes([10]) + struct.pack(">i", len(items)) + b"".join(items)
        blocks = [tag(9, "pos", ints(p)) + tag(3, "state", struct.pack(">i", palette.index(b))) + b"\0" for p, b in sorted(self.blocks.items(), key=lambda e: (e[0][1], e[0]))]
        data = b"\x0a\0\0" + tag(3, "DataVersion", struct.pack(">i", 4903)) + tag(9, "size", ints(size)) + tag(9, "entities", many([])) + tag(9, "palette", many([state(s) for s in palette])) + tag(9, "blocks", many(blocks)) + b"\0"
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / f"{self.name}.nbt").write_bytes(gzip.compress(data, mtime=0))
        print(f"{self.name}: {'x'.join(map(str, size))}, {len(self.blocks) - self.plate ** 2} blocks")


def strider():
    """Connector Block: two legs under a pair of barrels, the least that walks."""
    b = Build("strider", 7)
    for x in (1, 5): b.leg(x, 3, 5, foot=2)
    b.box(2, 5, 2, 4, 5, 4, PLANK)
    b.box(2, 6, 3, 4, 6, 4, "barrel[facing=up]")
    b.set(3, 6, 3, WORN); b.set(3, 7, 3, "lantern")
    b.set(2, 6, 2, COPPER); b.set(4, 6, 2, COPPER)
    b.set(3, 6, 2, CONNECTOR)
    return b


def signals():
    """Connector Block: a table on four short legs, steered by the levers around its heart."""
    b = Build("signals", 11)
    b.box(3, 4, 5, 7, 4, 9, PLANK)
    for x in (3, 7):
        for z in (5, 9): b.set(x, 4, z, COPPER)
    for x in (2, 8):
        for z in (5, 9): b.set(x, 1, z, FEET[1]); b.set(x, 2, z, JOINT); b.set(x, 3, z, IRON); b.set(x, 4, z, JOINT)
    b.set(5, 5, 7, CONNECTOR)
    b.set(5, 5, 8, "lever[face=floor,facing=north,powered=false]")
    b.set(4, 5, 7, "lever[face=floor,facing=east,powered=false]"); b.set(6, 5, 7, "lever[face=floor,facing=east,powered=false]")
    return b


def bench():
    """Leg Joint: one leg on a test stand, clear of the ground."""
    b = Build("bench", 5)
    b.box(2, 1, 4, 2, 6, 4, DARK); b.box(1, 1, 4, 3, 1, 4, DARK)
    b.set(2, 7, 4, WORN); b.set(2, 7, 3, CONNECTOR); b.set(2, 7, 2, WORN)
    for y, s in zip(range(6, 1, -1), (JOINT, IRON, JOINT, LOG, FEET[1])): b.set(2, y, 2, s)
    return b


def shapes():
    """Leg Joint: a straight leg, one with its knee ahead, and one with an ankle, side by side."""
    b = Build("shapes", 11)
    b.box(0, 7, 4, 10, 7, 4, WORN)
    for x in (0, 10): b.box(x, 1, 4, x, 6, 4, DARK)
    b.set(5, 8, 4, CONNECTOR)
    for y, s in zip(range(6, 1, -1), (JOINT, IRON, JOINT, LOG, FEET[1])): b.set(2, y, 4, s)
    for y, z, s in ((6, 4, JOINT), (5, 4, IRON), (5, 3, LOG), (4, 3, JOINT), (3, 3, LOG), (3, 4, IRON), (2, 4, FEET[1])): b.set(5, y, z, s)
    for y, z, s in ((6, 4, JOINT), (5, 4, IRON), (5, 5, JOINT), (4, 5, LOG), (3, 5, LOG), (3, 4, JOINT), (2, 4, FEET[3])): b.set(8, y, z, s)
    return b


def goat():
    """Feet: four legs, each on another kind of foot, in front of rough ground."""
    b = Build("goat", 11)
    b.box(4, 5, 7, 6, 5, 9, PLANK); b.box(4, 6, 8, 6, 6, 9, "hay_block[axis=x]"); b.set(4, 6, 7, COPPER); b.set(6, 6, 7, COPPER)
    b.set(5, 6, 7, CONNECTOR)
    for i, (x, z) in enumerate(((3, 7), (7, 7), (3, 9), (7, 9))): b.leg(x, z, 5, foot=i)
    # the ground it has to cross
    high = {4: "0110100", 3: "1121211", 2: "1222122", 1: "2212221", 0: "1121221"}
    for z, row in high.items():
        for x, h in enumerate(row, 2):
            for y in range(1, int(h) + 1): b.set(x, y, z, "mossy_cobblestone" if (x * 7 + z * 3) % 5 < 2 else "cobblestone" if (x + z) % 3 else "stone")
    # what may not be there: something else that reaches the ground
    b.box(5, 1, 8, 5, 4, 8, "oak_fence")
    return b


def crow():
    """Pilot Controls: two legs and an open cabin."""
    b = Build("crow", 11)
    for x in (3, 7): b.leg(x, 7, 6, foot=2, low=2)
    b.box(4, 6, 6, 6, 6, 8, WORN); b.set(5, 6, 5, COPPER)
    b.set(4, 7, 8, COPPER); b.set(6, 7, 8, COPPER); b.set(5, 7, 8, CONNECTOR)
    b.box(4, 8, 8, 6, 8, 8, COPPER)
    b.set(4, 7, 7, "spruce_trapdoor[facing=west,half=bottom,open=true]"); b.set(6, 7, 7, "spruce_trapdoor[facing=east,half=bottom,open=true]")
    b.set(5, 7, 7, CONTROLS)
    b.set(5, 7, 5, "lantern")
    return b


def digger():
    """Pilot Controls: four legs, and an arm with a claw in front."""
    b = Build("digger", 11)
    b.box(4, 5, 6, 6, 5, 9, GREEN); b.box(4, 6, 9, 6, 6, 9, WORN); b.set(4, 6, 6, WORN); b.set(6, 6, 6, WORN); b.set(5, 6, 6, IRON)
    for x in (3, 7):
        for z in (6, 9): b.leg(x, z, 5, foot=3)
    b.set(5, 6, 8, CONTROLS); b.set(5, 6, 7, CONNECTOR)
    for y, z, s in ((6, 5, JOINT), (6, 4, IRON), (6, 3, LOG), (6, 2, JOINT), (5, 2, IRON), (4, 2, LOG), (3, 2, "grindstone[face=floor,facing=north]")): b.set(5, y, z, s)
    return b


def crane():
    """Limb Positioner: three short legs under a mast, and an arm that ends in a lantern."""
    b = Build("crane", 9)
    b.box(3, 4, 4, 5, 4, 6, PLANK)
    for x, z in ((4, 3), (2, 6), (6, 6)):
        for y, s in ((1, FEET[1]), (2, JOINT), (3, IRON), (4, JOINT)): b.set(x, y, z, s)
    b.set(3, 5, 6, "barrel[facing=up]"); b.set(4, 5, 6, CONNECTOR)
    b.box(4, 5, 5, 4, 8, 5, LOG); b.set(4, 9, 5, COPPER)
    b.box(4, 9, 2, 4, 9, 4, "stripped_spruce_log[axis=z]"); b.set(4, 9, 1, COPPER)
    for y, s in ((8, JOINT), (7, IRON), (6, JOINT), (5, IRON), (4, "lantern[hanging=true]")): b.set(4, y, 1, s)
    return b


def beetle():
    """Remote Controller: six legs with high knees, and nobody aboard."""
    b = Build("beetle", 13)
    cx, cz = 6, 9
    for z in range(-3, 4):
        for x in range(-1, 2):
            if abs(z) == 3 and x: continue
            b.set(cx + x, 3, cz + z, WORN)
            if abs(z) < 3 and (x == 0 or abs(z) < 2): b.set(cx + x, 4, cz + z, GREEN if (x + z) % 2 else WORN)
    for s in (-1, 1):
        for z in (-2, 0, 2):
            for x, y, block in ((2, 3, JOINT), (3, 3, IRON), (3, 4, LOG), (4, 4, JOINT), (4, 3, LOG), (4, 2, LOG), (4, 1, FEET[3])): b.set(cx + s * x, y, cz + z, block)
    b.set(cx, 5, cz - 1, CONTROLS); b.set(cx, 5, cz + 1, CONNECTOR)
    return b


def lamp():
    """Wire Mount and Cord: a lamp on a loose arm, and the lever that lights it."""
    b = Build("lamp", 5)
    b.box(0, 1, 2, 0, 6, 2, DARK); b.box(0, 7, 2, 3, 7, 2, WORN); b.set(1, 7, 2, CONNECTOR)
    b.set(0, 1, 1, DARK); b.set(0, 1, 3, DARK)
    for y, s in ((6, JOINT), (5, IRON), (4, JOINT), (3, IRON), (2, "redstone_lamp[lit=false]")): b.set(3, y, 2, s)
    b.set(1, 8, 2, "lever[face=floor,facing=east,powered=false]")
    b.set(2, 8, 2, W + "wire_mount[facing=up,powered=false]"); b.set(2, 2, 2, W + "wire_mount[facing=west,powered=false]")
    return b


def turret():
    """Amethyst Links and the Tuning Fork: a gun that turns on three legs, fired from below."""
    b = Build("turret", 11)
    b.box(3, 5, 5, 7, 5, 9, PLANK)
    for x in (3, 7):
        for z in (5, 9): del b.blocks[x, 5, z]
    for x, z in ((5, 4), (2, 8), (8, 8)): b.leg(x, z, 5, foot=2)
    b.set(5, 6, 7, SWIVEL)
    b.box(4, 7, 7, 6, 7, 7, COPPER); b.set(5, 7, 8, IRON); b.set(5, 8, 7, WORN)
    b.set(5, 7, 6, "dispenser[facing=north,triggered=false]"); b.set(5, 8, 6, W + "amethyst_link[facing=up,powered=false]")
    b.set(3, 6, 6, "lever[face=floor,facing=east,powered=false]"); b.set(3, 6, 7, W + "amethyst_link[facing=up,powered=false]"); b.set(3, 6, 8, CONNECTOR)
    return b


for build in (strider, signals, bench, shapes, goat, crow, digger, crane, beetle, lamp, turret): build().save()
