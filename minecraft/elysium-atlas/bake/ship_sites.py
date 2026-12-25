#!/usr/bin/env python3
"""Choose where the dead ships lie, by rules, and write bake/ships.json.

    python3 bake/ship_sites.py <atlas pack dir> [--count 5] [--seed 1]

Candidates are random points in the atlas window; the first one that satisfies a theme's rules is taken, so another
--seed gives another world and --count asks for more ships (themes repeat, each with its own hull and interior).
Rules: dry and fairly level ground with room for the hull overhead, a biome that suits the interior, far from cities
and other sites, ships far from each other, and the first within reach of spawn."""
import argparse, glob, gzip, json, math, os, re
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
TILE, LON0 = 256, 11.0
A1, A2, A3, A4, M3 = 1.340264, -0.081106, 0.000893, 0.003796, math.sqrt(3) / 2
THEMES = ("reef", "flesh", "mineral", "hanging", "null")
# words a biome under the ship must contain: what the outside should be like for that interior
SUITS = dict(
    reef=("prairie", "plains", "savanna", "shrubland", "scrubland", "field"),
    flesh=("forest", "woodland", "swamp", "bayou", "wetland", "marsh"),
    mineral=("desert", "badlands", "dryland", "arid", "crag", "scrubland", "steppe"),
    hanging=("forest", "taiga", "highland", "meadow", "grove", "shield", "mountain"),
    null=("plains", "prairie", "pasture", "steppe", "field", "brushland"),
)
CITY_KM, SHIP_KM, SITE_KM = 100, 300, 40
SPAWN_BLOCKS = (4_000, 20_000)


def fwd(lon, lat, radius, mpb):
    lam = math.radians((lon - LON0 + 180) % 360 - 180)
    th = math.asin(M3 * math.sin(math.radians(lat)))
    t2 = th * th
    t6 = t2 ** 3
    x = 2 * math.sqrt(3) * lam * math.cos(th) / (3 * (9 * A4 * t6 * t2 + 7 * A3 * t6 + 3 * A2 * t2 + A1))
    return radius * x / mpb, -radius * th * (A4 * t6 * t2 + A3 * t6 + A2 * t2 + A1) / mpb


def km(a, b):
    (la1, lo1), (la2, lo2) = a, b
    return math.hypot((lo1 - lo2) * 111.32 * math.cos(math.radians((la1 + la2) / 2)), (la1 - la2) * 110.6)


class Atlas:
    def __init__(self, root):
        d = glob.glob(os.path.join(root, "**", "atlas.json"), recursive=True)[0]
        self.dir, self.meta = os.path.dirname(d), json.load(open(d))
        self.levels = []
        for lv in sorted(self.meta["levels"], key=lambda l: l["cell"]):
            tiles = {}
            for f in glob.glob(f"{self.dir}/{lv['dir']}/*.bin.gz"):
                tiles[tuple(map(int, re.match(r"(-?\d+)_(-?\d+)", os.path.basename(f)).groups()))] = f
            self.levels.append((lv["cell"], tiles))
        self.cache = {}

    def at(self, bx, bz):
        """(ground y, biome name) from the finest level that covers the block, or None."""
        for cell, tiles in self.levels:
            i, j = int(bx // cell), int(bz // cell)
            key = (i // TILE, j // TILE)
            if key not in tiles:
                continue
            f = tiles[key]
            if f not in self.cache:
                raw = gzip.open(f).read()
                n = TILE * TILE
                self.cache[f] = (np.frombuffer(raw, "<i2", n, 8), np.frombuffer(raw, np.uint8, n, 8 + 3 * n))
            h, b = self.cache[f]
            k = (j % TILE) * TILE + i % TILE
            if h[k] != -32768:
                return h[k] / 8, self.meta["biome_palette"][b[k]] if b[k] != 255 else ""
        return None


def choose(atlas, cities, others, window, count, seed):
    m = atlas.meta
    mpb, radius, sea = m["metres_per_block"], m["projection"]["radius_m"], m["sea_level_y"]
    spawn = m["spawn"]
    lon0, lon1, lat0, lat1 = window                  # the playable window, not the atlas's wider block rectangle
    rng = np.random.default_rng(seed)
    cities = [(c["lat"], c["lon"]) for c in cities]
    picks = []
    for n in range(count):
        theme = THEMES[n % len(THEMES)]
        for _ in range(400_000):
            if n == 0:                                   # near spawn, so that somebody finds one
                r, a = rng.uniform(*SPAWN_BLOCKS) * mpb / 1000, rng.uniform(0, 2 * math.pi)
                lat = spawn["lat"] + r * math.sin(a) / 110.6
                lon = spawn["lon"] + r * math.cos(a) / (111.32 * math.cos(math.radians(spawn["lat"])))
            else:
                lat, lon = rng.uniform(lat0, lat1), rng.uniform(lon0, lon1)
            if not (lon0 + 0.3 < lon < lon1 - 0.3 and lat0 + 0.3 < lat < lat1 - 0.3):     # clear of the edge fade
                continue
            bx, bz = fwd(lon, lat, radius, mpb)
            here = atlas.at(bx, bz)
            if here is None or not any(w in here[1] for w in SUITS[theme]):
                continue
            around = [atlas.at(bx + dx, bz + dz) for dx in range(-120, 121, 40) for dz in range(-120, 121, 40)]
            if any(s is None or s[0] <= sea + 3 or "ocean" in s[1] or "beach" in s[1] or "river" in s[1] for s in around):
                continue
            ys = [s[0] for s in around]
            if not (0.3 < max(ys) - min(ys) < 10) or max(ys) + 265 > 760:     # dead level means a lake
                continue
            if any(km((lat, lon), c) < CITY_KM for c in cities) or any(km((lat, lon), o) < SITE_KM for o in others):
                continue
            if any(km((lat, lon), (p["lat"], p["lon"])) < SHIP_KM for p in picks):
                continue
            picks.append(dict(theme=theme, seed=int(rng.integers(1, 1_000_000)), turn=int(rng.integers(4)),
                              lat=round(float(lat), 4), lon=round(float(lon), 4)))
            break
        else:
            raise SystemExit(f"no site satisfies the rules for ship {n + 1} ({theme})")
    return picks


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("pack"); ap.add_argument("--profile", default=os.path.join(HERE, "profiles", "window-na-all.json"),
                                              help="bake profile of the world being played; its L0 extent is the window"); ap.add_argument("--count", type=int, default=5); ap.add_argument("--seed", type=int, default=1)
    a = ap.parse_args()
    cities = json.load(gzip.open(os.path.join(HERE, "cities", "gazetteer.json.gz")))
    sites = json.load(open(os.path.join(HERE, "..", "src/main/resources/data/elysium_atlas/sites/sites.json")))["sites"]
    others = [(s["lat"], s["lon"]) for s in sites if not s["id"].startswith("ship_")]
    picks = choose(Atlas(a.pack), [c for c in cities if c["pop"] >= 100_000], others,
                   json.load(open(a.profile))["levels"][0]["extent"], a.count, a.seed)
    with open(os.path.join(HERE, "ships.json"), "w") as fh:
        json.dump(picks, fh, indent=1)
        fh.write("\n")
    for p in picks:
        print(p)


if __name__ == "__main__":
    main()
