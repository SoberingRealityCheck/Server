#!/usr/bin/env python3
"""Writes src/main/resources/regions.json: the grass of every ecoregion.

Each region gets a default worked out from its own entry in elysium-atlas/variants/db (its grasses, tree cover, habitat
and climate). A hand-written `grass:` block in the region's yaml overrides single keys; db/README.md documents them.

    python3 tools/regions.py          write the file
    python3 tools/regions.py --check  write nothing; fail on a bad range, a missing region or an out-of-date file
"""
import json, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "regions.json")
PALETTES = os.path.join(HERE, "..", "..", "elysium-atlas", "src", "main", "resources", "elysium_atlas", "season_palettes.json")
sys.path.insert(0, os.path.join(HERE, "..", "..", "elysium-atlas", "variants"))
sys.dont_write_bytecode = True
import db, seasons
import regions as splits

LIMITS = {"cover": (0, 1), "height": (0.1, 1.6), "lean": (0.05, 0.45), "straw": (0, 1), "seed_heads": (0, 1), "patchy": (0, 1)}

# What each kind of grass (`type` in db/seasons/grass_phenology.yaml) does on open ground.
#            cover  patchy  straw  seed_heads
KINDS = {
    "c3":        (0.80, 0.15, 0.15, 0.15),    # soft green turf and sedge
    "c4":        (0.80, 0.25, 0.32, 0.35),    # bluestems and gramas
    "steppe":    (0.65, 0.50, 0.45, 0.15),    # bunchgrass
    "annual":    (0.75, 0.25, 0.75, 0.20),    # wild oats
    "evergreen": (0.70, 0.30, 0.12, 0.05),    # dwarf bamboo, mondo grass
    "wetland":   (0.90, 0.15, 0.22, 0.25),    # reeds and bluejoint
    "tundra":    (0.50, 0.45, 0.25, 0.05),    # low sedge
    "desert":    (0.35, 0.80, 0.60, 0.15),    # galleta, tobosa
}
# Habitat (WWF biome number): share of the ground cover that is left. Not listed: all of it.
HABITAT = {11: 0.75, 13: 0.45}                # tundra, desert and shrub steppe
BARE_TOPS = ("sand", "coarse_dirt", "gravel", "red_sand", "terracotta")

# How the blades change through the year, by kind, at the six moments of db/seasons (seasons.KEYS6). When each moment
# comes is the region's own phase class; colour is not here, it follows the region's palette. Only the shape of each
# line matters: every curve is divided by its value in mid summer (mid wet in the tropics), where the ranges hold.
#            spring summer early_autumn autumn late_autumn winter
HEIGHTS = {
    "c3":        (0.70, 1.00, 0.95, 0.85, 0.80, 0.65),
    "c4":        (0.55, 0.90, 1.05, 1.05, 1.00, 0.85),    # up late, tallest at first frost, stands dead all winter
    "steppe":    (0.75, 1.00, 0.95, 0.90, 0.85, 0.70),
    "annual":    (0.95, 1.00, 0.80, 0.65, 0.45, 0.50),    # dead and falling from late summer, new shoots with the rain
    "evergreen": (1.00, 1.00, 1.00, 1.00, 1.00, 0.95),
    "wetland":   (0.50, 1.00, 1.05, 1.05, 1.00, 0.75),
    "tundra":    (0.60, 1.00, 1.00, 0.90, 0.80, 0.65),
    "desert":    (0.85, 1.00, 1.00, 0.95, 0.90, 0.85),
}
HEADS = {
    "c3":        (0.40, 1.00, 0.90, 0.60, 0.40, 0.20),
    "c4":        (0.10, 0.90, 1.40, 1.50, 1.20, 0.80),
    "steppe":    (0.60, 1.00, 0.90, 0.70, 0.50, 0.30),
    "annual":    (1.00, 1.00, 0.70, 0.50, 0.20, 0.10),
    "evergreen": (1.00, 1.00, 1.00, 1.00, 1.00, 1.00),
    "wetland":   (0.10, 1.00, 1.30, 1.40, 1.20, 0.90),
    "tundra":    (0.40, 1.00, 1.00, 0.80, 0.60, 0.40),
    "desert":    (0.40, 1.00, 1.00, 0.80, 0.60, 0.40),
}
# Share of the green blades that have died since summer. The palette shows most of it, but not that pale winter grass is dead.
DEAD = {
    "c3":        (0.00, 0.00, 0.00, 0.20, 0.40, 0.65),
    "c4":        (0.00, 0.00, 0.10, 0.50, 0.80, 0.90),
    "steppe":    (0.00, 0.00, 0.20, 0.50, 0.65, 0.75),
    "annual":    (0.00, 0.00, 0.00, 0.00, 0.00, 0.00),
    "evergreen": (0.00, 0.00, 0.00, 0.00, 0.00, 0.00),
    "wetland":   (0.00, 0.00, 0.10, 0.50, 0.80, 0.90),
    "tundra":    (0.00, 0.00, 0.10, 0.50, 0.70, 0.70),
    "desert":    (0.00, 0.00, 0.00, 0.20, 0.35, 0.45),
}
GREEN_WINTER = 0.35                           # share of that where cool-season grass stays green through a mild winter
SNOW_PRESS = 0.85                             # height left under a snowy winter
PEAK = {12: 4, 6: 1}                          # mid summer, mid wet
CURVES = {"straw": (-1, 1), "height": (0.2, 1.6), "seed_heads": (0, 3)}


def clamp(v, lo=0.0, hi=1.0):
    return max(lo, min(hi, v))


def spread(key, middle, by):
    """A range around a middle value, inside the key's limits."""
    lo, hi = LIMITS[key]
    return [round(clamp(middle - by, lo, hi), 2), round(clamp(middle + by, lo, hi), 2)]


def tallness(plant):
    """0 to 1: how much of this grass is drawn with the two-block or tall dry plant."""
    entries = plant["feature"]["config"]["to_place"]
    entries = entries.get("entries") or [{"data": entries.get("state", {}), "weight": 1}]
    tall = sum(e["weight"] for e in entries if "tall" in e["data"].get("Name", "") or "barley" in e["data"].get("Name", ""))
    return tall / sum(e["weight"] for e in entries)


def habitat(eid):
    """WWF biome number; a carved or split region has that of the ecoregion it was cut from."""
    parent = splits.CARVE.get(eid, {}).get("of") or next((g["eco"][0] for g in splits.REGIONS.values() if g.get("as") == eid), eid)
    return seasons._load()["eco"].get(str(parent), {}).get("biome_num", 4)


def tree_cover(eco, biome):
    from_habitat = {1: 0.8, 2: 0.5, 3: 0.6, 6: 0.5, 7: 0.25, 8: 0.15, 9: 0.15, 10: 0.15, 11: 0.03, 12: 0.35, 13: 0.05}
    return eco.get("tree_cover", from_habitat.get(biome, 0.6))    # as TREE_COVER in biome_variants.py


def default(eid, eco):
    plants, ground = db.plants(), eco["ground"]
    phenology = seasons._load()["grass"]
    grasses = {p: w for p, w in ground.items() if plants[p]["form"] == "grass" and w > 0}
    total = sum(grasses.values())
    mean = lambda value: sum(value(p) * w for p, w in grasses.items()) / total
    kind = lambda i: mean(lambda p: KINDS[phenology[p]["type"]][i])

    biome, climate = habitat(eid), seasons.classes(eid)[2]
    trees = tree_cover(eco, biome)
    top = str((eco.get("ground_surface") or {}).get("top", ""))
    bare = any(b in top for b in BARE_TOPS)
    tall = mean(lambda p: tallness(plants[p]))

    share = (total / sum(ground.values())) ** 0.5              # what is not grass is heath, fern, moss, sagebrush
    light = clamp((0.82 - trees) / 0.55)                       # full sun up to a quarter tree cover, none in closed forest
    thick = clamp(eco.get("ground_density", 1.0) ** 0.25, 0.8, 1.2)
    cactus = eco.get("cactus") and eco.get("cactus_density", 1.0) >= 0.3
    dry = HABITAT.get(biome, 1.0) * (0.45 if bare else 1.0) * (0.75 if climate == "dry" or cactus else 1.0)
    cover = clamp(kind(0) * share * light * thick * dry)
    if cover < 0.06: cover = 0.0

    height = (0.30 + 0.75 * tall) * (0.85 + 0.15 * light) * (0.75 if biome == 11 else 1.0)
    straw = max(kind(2), {"summer_dry": 0.60, "dry": 0.50}.get(climate, 0.0))
    return {
        "cover": spread("cover", cover, min(0.12, 0.4 * cover)),
        "height": spread("height", height, 0.20 * height),
        "lean": spread("lean", 0.10 + 0.18 * height, 0.07),
        "straw": spread("straw", straw, 0.25 * straw + 0.04),
        "seed_heads": spread("seed_heads", kind(3) * (0.6 + 0.8 * tall), 0.08),
        "patchy": spread("patchy", 0.5 * kind(1) + 0.5 * (1 - cover), 0.12),
    }


def dryness(colour):
    """0 for green, 1 for dead straw: red against green."""
    r, g = colour >> 16 & 255, max(1, colour >> 8 & 255)
    return clamp((r / g - 0.62) / 0.60)


def year(eid, eco, palette):
    """The region's curves: 12 steps from early spring, or 6 from early wet. Straw follows the grass colour the atlas mod
    paints the ground with, so blades and ground turn together: 1 makes all of it dead, -1 none, 0 is as in mid summer."""
    phase, winter = seasons.classes(eid)[0], seasons.classes(eid)[2]
    colours = palette["blocks"].get("grass") if palette else None
    tropical = palette["tropical"] if palette else phase == "tropical"
    if tropical: phase = "tropical"
    elif phase == "tropical": phase = "warm"
    steps, moments = (seasons.TROP if tropical else seasons.SUB), seasons.PHASE[phase]
    phenology = seasons._load()["grass"]
    grasses = [(phenology[p]["type"], w) for p, w in eco["ground"].items() if db.plants()[p]["form"] == "grass" and w > 0]

    def through(table, weight=lambda kind, moment: 1):
        def at(moment):
            i, total = seasons.KEYS6.index(moment), 0
            for kind, w in grasses:
                if winter == "summer_dry" and kind in ("c3", "steppe"): kind = "annual"
                total += table[kind][i] * w * weight(kind, moment)
            return total / sum(w for _, w in grasses)
        return [(at(m[0]) + at(m[1])) / 2 if isinstance(m, tuple) else at(m) for m in (moments[s] for s in steps)]

    def curve(table, weight=lambda kind, moment: 1):
        out = through(table, weight)
        return [round(v / out[PEAK[len(out)]], 2) for v in out]

    dead = through(DEAD, lambda kind, _: GREEN_WINTER if kind == "c3" and winter == "mild" else 1)
    straw = [0] * len(steps)
    if colours:
        dry = [dryness(c) for c in colours]
        now = dry[PEAK[len(dry)]]
        straw = [0.9 * (d - now) / (1 - now) if d > now else -min(0.95, 1.6 * (now - d) / now) if d < now else 0 for d in dry]
    straw = [round(s + max(0, d - s) * d, 2) for s, d in zip(straw, dead)]
    snow = lambda _, moment: SNOW_PRESS if winter == "snow" and moment == "winter" else 1
    return {"straw": straw, "height": curve(HEIGHTS, snow), "seed_heads": curve(HEADS)}


# Months by which a region's phase class moves the start of spring; autumn moves the other way.
LATE = {"cold": 0.6, "mid": 0.0, "warm": -0.6, "tropical": 0.0}
# Flowers our tables do not name for the region: from, to in months. In the tropics something is always out.
OTHERS = {"cold": [4.6, 9.4], "mid": [3.5, 9.8], "warm": [2.6, 10.6], "tropical": [0, 12]}
SHRUBS = ("minecraft:azalea", "minecraft:flowering_azalea", "minecraft:bush", "minecraft:firefly_bush", "minecraft:fern",
          "minecraft:large_fern", "minecraft:short_grass", "minecraft:short_dry_grass")


def flower_blocks(plant):
    place = plant["feature"]["config"]["to_place"]
    entries = place.get("entries") or [{"data": place.get("state", {})}]
    return {e["data"]["Name"] for e in entries if e["data"].get("Name")} - set(SHRUBS)


def shifted(months, phase):
    """First and last month as [from, to] in months from new year, `to` past 12 if it wraps, moved by the region's phase."""
    first, last = months
    start, end = first - 1.0, last + (12.0 if last < first else 0.0)
    if end - start < 12:
        start += LATE[phase] if first <= 7 else -LATE[phase] / 2
        end += LATE[phase] / 2 if last <= 7 else -LATE[phase]
    return round(start, 1), round(end, 1)


def bloom(eid, eco):
    """For each flower block of the region, when it blooms: [from, to] in months from new year, `to` past 12 if it wraps.
    Species that share a block share its months, since the block does not say which it is."""
    phase, out = seasons.classes(eid)[0], {}
    for p, weight in (eco.get("flowers") or {}).items():
        blocks = flower_blocks(db.plants()[p]) if weight > 0 else ()
        if not blocks: continue
        if p not in blooming(): raise SystemExit(f"{p}: add its months to db/seasons/bloom.yaml")
        start, end = shifted(blooming()[p], phase)
        for b in blocks: out.setdefault(b, []).append([start, end])
    return {b: sorted(v) for b, v in sorted(out.items())}, OTHERS[phase]


def blossom(eid, eco):
    """For each blossom block in the region's trees, the leaf beside it that tells the tree, and when that tree blooms."""
    with open(os.path.join(seasons.SD, "tree_bloom.yaml"), encoding="utf-8") as f: trees = seasons.yaml.load(f, Loader=seasons._Strict)
    if bad := set(trees) - set(db.plants()): raise SystemExit(f"tree_bloom.yaml: unknown plant: {', '.join(sorted(bad))}")
    if len({(t["block"], t["leaf"]) for t in trees.values()}) != len(trees): raise SystemExit("tree_bloom.yaml: two trees share block and leaf")
    here, out = {p for part in eco.values() if isinstance(part, dict) for p in part}, {}
    for p, t in sorted(trees.items()):
        if p not in here: continue
        tree = out.setdefault(t["block"], {})[t["leaf"]] = {"months": shifted(t["months"], seasons.classes(eid)[0])}
        if "show" in t: tree |= {"show": t["show"], "tint": int(t["tint"][1:], 16)}
    # far land is not told which leaf is beside a blossom
    if shared := [b for b, leaves in out.items() if len(leaves) > 1]: raise SystemExit(f"{eid} {eco['name']}: two trees bloom with {', '.join(shared)}")
    return out


_bloom = {}
def blooming():
    if not _bloom:
        with open(os.path.join(seasons.SD, "bloom.yaml"), encoding="utf-8") as f: _bloom.update(seasons.yaml.load(f, Loader=seasons._Strict))
        bad = [p for p, v in _bloom.items() if p not in db.plants() or len(v) != 2 or not all(1 <= m <= 12 for m in v)]
        if bad: raise SystemExit(f"bloom.yaml: unknown plant or month: {', '.join(bad)}")
    return _bloom


def merge(base, own):
    """The default with the region's own keys. Its `seasons` give single steps by name: {height: {mid_autumn: 1.2}}."""
    out = {**base, **{k: v for k, v in own.items() if k != "seasons"}}
    out["seasons"] = {k: list(v) for k, v in base["seasons"].items()}
    for curve, steps in own.get("seasons", {}).items():
        names = seasons.TROP if len(base["seasons"]["straw"]) == 6 else seasons.SUB
        if curve not in CURVES or set(steps) - set(names): raise SystemExit(f"{base['name']}: seasons takes {', '.join(CURVES)}, each by {', '.join(names)}")
        for step, v in steps.items(): out["seasons"][curve][names.index(step)] = v
    return out


def problems(where, grass):
    number = lambda v: isinstance(v, (int, float)) and not isinstance(v, bool)
    for k in sorted(set(grass) ^ {*LIMITS, "seasons"}): yield f"{where}: {k} is unknown or missing"
    for k, (lo, hi) in LIMITS.items():
        v = grass.get(k)
        if not (isinstance(v, list) and len(v) == 2 and all(map(number, v))): yield f"{where}: {k} is a range [low, high], not {v}"
        elif v[0] > v[1]: yield f"{where}: {k} {v} is reversed"
        elif v[0] < lo or v[1] > hi: yield f"{where}: {k} {v} is outside {lo} to {hi}"
    for c in sorted(set(grass["seasons"]) ^ set(CURVES)): yield f"{where}: curve {c} is unknown or missing"
    if len({len(v) for v in grass["seasons"].values()}) != 1: yield f"{where}: the curves have different lengths"
    for c, values in grass["seasons"].items():
        lo, hi = CURVES[c]
        for v in values:
            if not number(v) or not lo <= v <= hi: yield f"{where}: seasons {c} {v} is outside {lo} to {hi}"


def table():
    out = {}
    with open(PALETTES, encoding="utf-8") as f: palettes = json.load(f)["regions"]
    for eid, eco in sorted(db.ecoregions().items()):
        base = {"name": eco["name"], **default(eid, eco), "seasons": year(eid, eco, palettes.get(str(eid)))}
        out[eid] = merge(base, eco.get("grass") or {})
        out[eid]["bloom"], out[eid]["bloom_others"] = bloom(eid, eco)
        out[eid]["blossom"] = blossom(eid, eco)
        if len(out[eid]["seasons"]["straw"]) == 6: out[eid]["wet_from"] = seasons.wet_from(eid)
    return out


def main():
    regions = table()
    bad = [p for eid, g in regions.items() for p in problems(f"{eid} {g['name']}", {k: v for k, v in g.items() if k not in ("name", "bloom", "bloom_others", "blossom", "wet_from")})]
    text = "{\n" + ",\n".join(f'  "{eid}": {json.dumps(g, ensure_ascii=False)}' for eid, g in regions.items()) + "\n}\n"
    if "--check" in sys.argv and not bad:
        with open(OUT, encoding="utf-8") as f: written = f.read()
        held = json.loads(written)
        bad = [f"{eid} {g['name']}: missing from regions.json" for eid, g in regions.items() if str(eid) not in held]
        bad += [f"{eid}: in regions.json but not in the yaml files" for eid in held if not (eid.isdigit() and int(eid) in regions)]
        if not bad and written != text: bad = ["regions.json is out of date: run tools/regions.py"]
    if bad: raise SystemExit("\n".join(bad))
    if "--check" not in sys.argv:
        with open(OUT, "w", encoding="utf-8") as f: f.write(text)
    print(f"{len(regions)} regions, {sum('grass' in e for e in db.ecoregions().values())} with their own grass block")


if __name__ == "__main__":
    main()
