"""Bake where the Nether's hanging cities are: one under each big city in cities/gazetteer.json.gz.

usage: python3 bake_nether_cities.py [OUT]

File (gzip, UTF-8), one city per line: name, x, z, radius, tab separated. x and z are Equal Earth metres
with z pointing south; radius is in Nether blocks.
"""
import gzip, json, math, os, sys
from bake_nether import fwd

HERE = os.path.dirname(os.path.abspath(__file__))

def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "src", "main", "resources", "data", "elysium_atlas", "nether", "cities.tsv.gz")
    cities = json.load(gzip.open(os.path.join(HERE, "cities", "gazetteer.json.gz")))
    size = lambda c: max(c.get("metro") or 0, c.get("pop") or 0)
    kept, rows = [], []
    for c in sorted(cities, key=size, reverse=True):
        if size(c) < 500_000: break
        x, y = (float(v) for v in fwd(c["lon"], c["lat"]))
        if any(math.hypot(x - a, -y - b) < 100_000 for a, b in kept): continue       # one per 33 Nether blocks
        kept.append((x, -y))
        radius = 80 if size(c) >= 5_000_000 else 56 if size(c) >= 1_500_000 else 38
        rows.append(f"{c['name']}\t{x:.0f}\t{-y:.0f}\t{radius}\n")
    with gzip.open(out, "wt", compresslevel=9, encoding="utf-8") as f:
        f.write("".join(rows))
    print(f"{len(rows)} hanging cities -> {out}")

if __name__ == "__main__":
    main()
