#!/usr/bin/env python3
"""Where players have built or dug in a save, from what audit.py --changes found. The lists hold players' places: never commit them.

usage: sites.py SAVE CHANGES.gz OUT [--margin BLOCKS]
SAVE     folder with "world" in it, the copy of the save that audit.py --changes read
CHANGES  OUT/changes.gz of audit.py --changes, made with the build that is live
Writes OUT/build_sites.json ("sites", each with "box": x, y, z low, then high), OUT/blocks.csv with every changed block, and OUT/keep.txt,
the cube columns within MARGIN (64) of a site, for audit.py --whole and then remake.py. What nature changes (vines, leaves, grass,
crops, falling sand) is left out by name; read the summary for anything it should not have kept or dropped.
A block placed where the generator makes the same block cannot be seen: hence the margin.
"""
import argparse, collections, csv, gzip, json, math, pathlib, struct, zlib

from remake import children, root, skip

# Grown, fallen or worn without players. Whatever a player has to place is taken back by PLACED.
NATURE = """leaves vine amethyst farmland lichen grass snow kelp sugar_cane bamboo cactus prickly_pear milkweed wheat carrots potatoes beetroots
eroded fire mushroom flower litter bush fern seagrass lily dripstone sculk rose tulip allium cornflower paintbrush goldenrod petals moss
lantana reed cattail roots lootr: dead cobweb melon_stem pumpkin_stem berry cocoa thicket web rabbitbrush sagebrush""".split()
PLACED = "campfire potted flower_pot sapling attached_pumpkin_stem stripped_ moss_carpet".split()
AIR = {"air", "cave_air"}
FALLS = {"water", "lava", "gravel", "sand"}
SOIL = {"dirt", "elysium_flora:desert_earth", "coarse_dirt", "grass_block", "packed_mud", "sandstone", "mud", "stone", "cobblestone", "obsidian",
        "podzol", "white_terracotta", "red_sand", "bubble_column", "rooted_dirt", "clay", "terracotta", "dirt_path", "tuff", "basalt"} | AIR | FALLS
LOOSE = FALLS | {"elysium_flora:desert_earth", "dirt", "grass_block"}
STORES = "chest barrel sleeping_bag jukebox fish_trap smoker furnace".split()
KEPT = "boat armor_stand item_frame pet_drone painting".split()
STRAY = "arrow firework_rocket trader_llama fishing_bobber".split()  # owned or led by someone, but nothing to keep
NEAR = 2  # columns between two changes of one site


def value(b, p, t):
    if t == 10:
        return {name: value(b, v, k) for name, k, _, v, _ in children(b, p)}
    if t == 9:
        kind, n, p = b[p], struct.unpack_from(">i", b, p + 1)[0], p + 5
        out = []
        for _ in range(n):
            out.append(value(b, p, kind))
            p = skip(b, p, kind)
        return out
    if t == 8:
        return b[p + 2:skip(b, p, 8)].decode("utf8", "replace")
    if t in (7, 11, 12):
        return b[p + 4:skip(b, p, t)]
    return struct.unpack_from(">" + " bhiqfd"[t], b, p)[0]


def plain(state):
    return state.split("[")[0].replace("minecraft:", "")


def kind(a, b):
    """What it means that the generator makes a and the save has b."""
    if a == b:
        return None
    if any(w in b for w in PLACED) or a == "coarse_dirt" and b == "farmland":
        return "built"
    if any(w in b for w in NATURE):
        return None
    if b in AIR:
        return None if a in FALLS or any(w in a for w in NATURE) else "dug"
    if b in SOIL:
        return "fill" if b == "cobblestone" or a in AIR and b not in LOOSE else None
    return "built"


def blocks(changes):
    for line in gzip.open(changes, "rt"):
        w = line.split()
        if w[0] == "cube":
            x, y, z = (int(v) * 16 for v in w[1:4])
            continue
        a, b = plain(w[0]), plain(w[1])
        what = kind(a, b)
        for p in map(int, w[2:]) if what else ():
            yield x + (p & 15), y + (p >> 8), z + (p >> 4 & 15), what, a, b


def stored(land):
    """Changed cubes' chests and the like with something in them."""
    for file in (land / "cubes").glob("r.*.nbt"):
        b = gzip.decompress(file.read_bytes())
        for cube in value(b, root(b), 10)["cubes"].values():
            for e in cube.get("block_entities", []) if not cube.get("untouched") else ():
                if any(w in e["id"] for w in STORES) and "lootr" not in e["id"] and (e.get("Items") or e.get("RecordItem")):
                    yield e["x"], e["y"], e["z"], "stored", "", plain(e["id"])


def owned(land):
    for file in (land / "entities").glob("r.*.mca"):
        b = file.read_bytes()
        for i in range(1024 if len(b) >= 8192 else 0):
            at = (struct.unpack_from(">I", b, i * 4)[0] >> 8) * 4096
            if not at:
                continue
            n, how = struct.unpack_from(">iB", b, at)
            raw = b[at + 5:at + 4 + n]
            raw = zlib.decompress(raw) if how == 2 else gzip.decompress(raw) if how == 1 else raw if how == 3 else None
            if raw is None:
                raise SystemExit(f"{file} is packed in a way this cannot read ({how})")
            for e in value(raw, root(raw), 10).get("Entities", []):
                if any(w in e["id"] for w in STRAY):
                    continue
                if any(w in e["id"] for w in KEPT) or "Owner" in e or "CustomName" in e or "leash" in e:
                    yield *(math.floor(v) for v in e["Pos"]), "entity", "", plain(e["id"])


def players(save):
    for file in (save / "world/players/data").glob("*.dat"):
        b = gzip.decompress(file.read_bytes())
        t = value(b, root(b), 10)
        if t.get("Dimension", "minecraft:overworld") == "minecraft:overworld":
            yield *(math.floor(v) for v in t["Pos"]), "player", "", "a player"
        if t.get("respawn") and t["respawn"].get("dimension", "minecraft:overworld") == "minecraft:overworld":
            yield *struct.unpack(">3i", t["respawn"]["pos"]), "bed", "", "a player's bed"


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("save", type=pathlib.Path)
    p.add_argument("changes", type=pathlib.Path)
    p.add_argument("out", type=pathlib.Path)
    p.add_argument("--margin", type=int, default=64)
    a = p.parse_args()
    land = a.save / "world/dimensions/minecraft/overworld"
    cells = collections.defaultdict(list)
    for e in (*blocks(a.changes), *stored(land), *owned(land), *players(a.save)):
        cells[e[0] >> 4, e[2] >> 4].append(e)
    a.out.mkdir(parents=True, exist_ok=True)
    left, sites = set(cells), []
    near = [(x, z) for x in range(-NEAR, NEAR + 1) for z in range(-NEAR, NEAR + 1)]
    while left:
        group = [left.pop()]
        for x, z in group:
            for dx, dz in near:
                if (x + dx, z + dz) in left:
                    left.remove((x + dx, z + dz))
                    group.append((x + dx, z + dz))
        found = [e for c in group for e in cells[c]]
        n = collections.Counter(e[3] for e in found)
        sites.append({"box": [min(e[i] for e in found) for i in range(3)] + [max(e[i] for e in found) for i in range(3)],
                      "placed": n["built"] + n["fill"], "dug": n["dug"], "stored": n["stored"],
                      "logs_placed": sum(e[3] == "built" and ("log" in e[5] or "wood" in e[5]) for e in found),
                      "holds": sorted({e[5] for e in found if e[3] != "dug"})})
    sites.sort(key=lambda s: -s["placed"])
    (a.out / "build_sites.json").write_text(json.dumps({"axes": "x, y, z low, then high", "sites": sites}, indent=1))
    everything = [e for c in cells.values() for e in c]
    with open(a.out / "blocks.csv", "w", newline="") as f:
        w = csv.writer(f)
        w.writerow("x y z kind made_by_generator now".split())
        w.writerows(everything)
    m = -(-a.margin // 16)
    keep = {(x + dx, z + dz) for x, z in cells for dx in range(-m, m + 1) for dz in range(-m, m + 1)}
    (a.out / "keep.txt").write_text("".join(f"{x} {z}\n" for x, z in sorted(keep)))
    print(f"{len(sites)} sites, {dict(collections.Counter(e[3] for e in everything))}; {sum(s['logs_placed'] for s in sites)} logs placed; {len(keep)} columns to keep")
    print("placed:", dict(collections.Counter(e[5] for e in everything if e[3] in ("built", "fill")).most_common(60)))
    print("dug:", dict(collections.Counter(e[4] for e in everything if e[3] == "dug").most_common(40)))


if __name__ == "__main__":
    main()
