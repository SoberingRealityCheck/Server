#!/usr/bin/env python3
"""What a changed map or mod does to a Nether that was visited: compares two files of the "nether" job of -Delysium.earth.joins.

usage: nether_joins.py BEFORE AFTER [PICTURE]
BEFORE  the visited land; AFTER, in a later start with other data, the same place with more land about it
It prints how many blocks of the visited land differ (those that move by themselves apart), and the steps in the floor and the roof between neighbouring
columns across its edge, beside the steps just inside and outside. PICTURE gets a map of the floor, one of the roof, and a section.
"""
import sys

import numpy as np

AIR = ("minecraft:air", "minecraft:cave_air")
ROCK = ("netherrack", "basalt", "blackstone", "bedrock", "soul_s", "nylium", "lava", "ore", "magma", "gravel", "stone", "dirt", "grass_block", "slag", "ice", "obsidian")


def read(file):
    with open(file, "rb") as f:
        wide, tall, *names = f.readline().decode().split()
        return np.frombuffer(f.read(), ">i2").reshape(int(tall), int(wide), int(wide)), np.array(names)


def rock(blocks, names):
    return np.array([n not in AIR and any(r in n for r in ROCK) for n in names])[blocks]


def heights(solid):
    """Top of what rises unbroken from the bottom, and bottom of what hangs unbroken from the bedrock."""
    tall = solid.shape[0]
    floor = np.where(solid.all(0), tall, (~solid).argmax(0))
    top = tall - 1 - solid[::-1].argmax(0)
    hang = (~solid[::-1]) & (np.arange(tall)[:, None, None] >= tall - 1 - top)
    return floor, tall - hang.argmax(0)


def across(h, low, high, out):
    """Steps between the columns on both sides of a square's edge, moved outwards by so many blocks."""
    a, b = low - out, high + out
    return np.abs(np.concatenate([h[a - 1, a:b] - h[a, a:b], h[b, a:b] - h[b - 1, a:b], h[a:b, a - 1] - h[a:b, a], h[a:b, b] - h[a:b, b - 1]]))


(old, old_names), (new, new_names) = read(sys.argv[1]), read(sys.argv[2])
low = (new.shape[1] - old.shape[1]) // 2
high = low + old.shape[1]
kept = new[:, low:high, low:high]
differ = old_names[old] != new_names[kept]
print(f"visited land: {differ.sum()} of {differ.size} blocks differ")
pairs, count = np.unique(np.char.add(np.char.add(old_names[old[differ]], " > "), new_names[kept[differ]]), return_counts=True)
for i in np.argsort(-count)[:8]:
    print("   ", count[i], pairs[i])
floor, roof = heights(rock(new, new_names))
for what, h in ("floor", floor), ("roof", roof):
    for where, out in ("inside", -6), ("edge", 0), ("outside", 6), ("32 out", 32):
        if low - out < 1:
            continue
        s = across(h, low, high, out)
        print(f"{what:6}{where:8} mean step {s.mean():5.2f}, 99th percentile {np.percentile(s, 99):5.1f}, over 4 blocks {100 * (s > 4).mean():4.1f}%")
if len(sys.argv) > 3:
    from PIL import Image
    flat = [np.clip(h.astype(float) * 255 / new.shape[0], 0, 255).astype(np.uint8) for h in (floor, roof)]
    for f in flat:
        f[[low, high - 1], low:high] = 255
        f[low:high, [low, high - 1]] = 255
    middle = np.where(new_names[new[::-1, new.shape[1] // 2]] == "minecraft:air", 255, 60).astype(np.uint8)
    middle[:, [low, high - 1]] = 150
    Image.fromarray(np.vstack([np.hstack(flat), np.hstack([middle, np.full_like(middle, 255)])])).save(sys.argv[3])
