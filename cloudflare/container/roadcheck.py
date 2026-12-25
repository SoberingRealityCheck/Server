"""Did the roads that were planned actually get built, and do they sit on the ground?

    roadcheck.py WORLD      prints one JSON line

Reads RoadWeaver's saved roads and the region files. For each planned road point
inside a fully generated chunk (bridge spans excluded): "built" if one of the
road's blocks is within 3 of its planned height, and the gap between that height
and the natural ground a few blocks to either side.
"""
import json, math, sys
from pathlib import Path

from compare import blocks, chunks, nbt

# Natural ground, listed by name: trees and plants from mods are too many to list the other way round.
GROUND = ("dirt", "grass_block", "stone", "sand", "gravel", "terracotta", "mud", "podzol", "clay", "deepslate",
          "andesite", "granite", "diorite", "tuff", "calcite", "basalt", "dirt_path", "moss_block", "snow_block",
          "mycelium", "soil", "peat")
# What a road is made of when its file does not name its own blocks.
SURFACE = ("dirt_path", "gravel", "coarse_dirt", "cobblestone", "stone_bricks", "_planks")


def is_ground(name: str) -> bool:
    n = name.split(":")[1]
    return any(g in n for g in GROUND) and "mushroom" not in n


class World:
    def __init__(self, root: Path):
        self.chunks = dict(chunks(root))
        self.cache: dict = {}

    def block(self, x: int, y: int, z: int) -> str | None:
        c = self.chunks.get((x >> 4, z >> 4))
        if c is None:
            return None
        key = (x >> 4, y >> 4, z >> 4)
        if key not in self.cache:
            section = next((s for s in c["sections"] if s["Y"] == y >> 4), {})
            self.cache[key] = blocks(section)
        return self.cache[key][(y & 15) << 8 | (z & 15) << 4 | (x & 15)]

    def ground(self, x: int, z: int, near: int) -> int | None:
        if (x >> 4, z >> 4) not in self.chunks:
            return None
        for y in range(near + 48, near - 49, -1):
            if is_ground(self.block(x, y, z)):
                return y
        return None


def check(root: Path) -> dict:
    world = World(root)
    roads = points = built = 0
    gaps: list[int] = []
    longest_missing = 0
    for file in root.rglob("roadweaver/**/roads/*.nbt"):
        road = nbt(file.read_bytes())["road"]
        names = {m["Name"] for m in road["materials"] + road.get("slab_materials", [])}
        placed = road["placements"]
        target = road.get("target_y", [])
        if len(target) != len(placed):
            continue
        roads += 1
        bridged = set()
        for span in road.get("spans", []):  # bridges and tunnels, given as their end positions
            a, b = sorted(min(range(len(placed)), key=lambda i: math.dist(placed[i]["middle_pos"], end))
                          for end in (span["start"], span["end"]))
            bridged.update(range(a, b + 1))
        run = 0
        for i, (p, y) in enumerate(zip(placed, target)):
            x, _, z = p["middle_pos"]
            if i in bridged or (x >> 4, z >> 4) not in world.chunks:
                run = 0
                continue
            points += 1
            here = [world.block(x, y + d, z) for d in range(-3, 4)]
            found = any(b in names if names else b.endswith(SURFACE) for b in here)
            built += found
            run = 0 if found else run + 1
            longest_missing = max(longest_missing, run)
            if i % 4:
                continue
            x0, _, z0 = placed[max(0, i - 3)]["middle_pos"]
            x1, _, z1 = placed[min(len(placed) - 1, i + 3)]["middle_pos"]
            n = math.hypot(x1 - x0, z1 - z0) or 1
            reach = road["width"] / 2 + 3
            for side in (-1, 1):
                sx, sz = round(x - side * (z1 - z0) / n * reach), round(z + side * (x1 - x0) / n * reach)
                if (g := world.ground(sx, sz, y)) is not None:
                    gaps.append(abs(g - y))
    gaps.sort()
    return {"roads": roads, "points_in_generated_land": points,
            "built_percent": round(100 * built / points, 1) if points else None,
            "longest_missing_run": longest_missing,
            "ground_gap_median": gaps[len(gaps) // 2] if gaps else None,
            "ground_gap_p90": gaps[len(gaps) * 9 // 10] if gaps else None,
            "ground_samples": len(gaps)}


if __name__ == "__main__":
    print(json.dumps(check(Path(sys.argv[1]))))
