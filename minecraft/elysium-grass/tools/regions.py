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
sys.path.insert(0, os.path.join(HERE, "..", "..", "elysium-atlas", "variants"))
sys.dont_write_bytecode = True
import db, seasons
import regions as splits

LIMITS = {"cover": (0, 1), "height": (0.1, 1.6), "lean": (0.05, 0.45), "straw": (0, 1), "seed_heads": (0, 1), "patchy": (0, 1)}
SEASONS = ("spring", "summer", "autumn", "winter")
MULTIPLIER = (0, 3)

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

# Multipliers on straw and height through the year, by when the grass dies back.
YEAR = {
    "snow":       {"spring": (0.4, 0.70), "summer": (1.0, 1.0), "autumn": (1.6, 1.00), "winter": (2.0, 0.75)},
    "mild":       {"spring": (0.4, 0.80), "summer": (1.0, 1.0), "autumn": (1.4, 1.00), "winter": (1.7, 0.85)},
    "summer_dry": {"spring": (0.2, 0.90), "summer": (1.0, 1.0), "autumn": (1.1, 0.85), "winter": (0.5, 0.60)},
    "dry":        {"spring": (0.9, 0.80), "summer": (1.0, 1.0), "autumn": (1.1, 0.95), "winter": (1.3, 0.85)},
}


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
        "seasons": {s: dict(zip(("straw", "height"), v)) for s, v in YEAR[climate].items()},
    }


def merge(base, own):
    out = {**base, **{k: v for k, v in own.items() if k != "seasons"}}
    out["seasons"] = {**base["seasons"], **{s: {**base["seasons"].get(s, {}), **v} for s, v in own.get("seasons", {}).items()}}
    return out


def problems(where, grass):
    number = lambda v: isinstance(v, (int, float)) and not isinstance(v, bool)
    for k in sorted(set(grass) ^ {*LIMITS, "seasons"}): yield f"{where}: {k} is unknown or missing"
    for k, (lo, hi) in LIMITS.items():
        v = grass.get(k)
        if not (isinstance(v, list) and len(v) == 2 and all(map(number, v))): yield f"{where}: {k} is a range [low, high], not {v}"
        elif v[0] > v[1]: yield f"{where}: {k} {v} is reversed"
        elif v[0] < lo or v[1] > hi: yield f"{where}: {k} {v} is outside {lo} to {hi}"
    for s in sorted(set(grass["seasons"]) ^ set(SEASONS)): yield f"{where}: season {s} is unknown or missing"
    for s, m in grass["seasons"].items():
        if set(m) != {"straw", "height"}: yield f"{where}: {s} takes straw and height"
        for k, v in m.items():
            if not number(v) or not MULTIPLIER[0] <= v <= MULTIPLIER[1]: yield f"{where}: {s} {k} {v} is outside {MULTIPLIER[0]} to {MULTIPLIER[1]}"


def table():
    out = {}
    for eid, eco in sorted(db.ecoregions().items()):
        out[eid] = {"name": eco["name"], **merge(default(eid, eco), eco.get("grass") or {})}
    return out


def main():
    regions = table()
    bad = [p for eid, g in regions.items() for p in problems(f"{eid} {g['name']}", {k: v for k, v in g.items() if k != "name"})]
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
