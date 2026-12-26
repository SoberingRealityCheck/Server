"""List North America's great metro areas, largest first, for what stands under big cities only (DeepCities.java).

usage: python3 bake_metros.py GAZETTEER OUT.json
  GAZETTEER  minecraft/elysium-atlas/bake/cities/gazetteer.json.gz, for where each city lies

The populations are those of metros.tsv: published metro area figures, because players are meant to find these places by
looking up a real list. The gazetteer's own counts are of built-up areas and miss several of them. Each entry is
[name, longitude, latitude, people]. data/structures.json says how far down the list is used.
"""
import gzip, json, pathlib, sys

HOME = {"US", "CA", "MX", "DO"}
cities = [c for c in json.load(gzip.open(sys.argv[1])) if c["country"] in HOME and -170 < c["lon"] < -50 and c["lat"] > 7]
out = []
for line in pathlib.Path(__file__).with_name("metros.tsv").read_text(encoding="utf-8").splitlines():
    if line.startswith("#"): continue
    name, people, _, *other = line.split("\t")
    known = [c for c in cities if c["name"].removesuffix(" City") == (other[0] if other else name).removesuffix(" City")]
    if not known: sys.exit(f"{name} is not in the gazetteer")
    at = max(known, key=lambda c: c.get("metro") or c.get("pop") or 0)
    out.append([name, at["lon"], at["lat"], int(people)])
out.sort(key=lambda m: -m[3])
with open(sys.argv[2], "w", encoding="utf-8") as f:
    f.write("[\n" + ",\n".join(json.dumps(m, ensure_ascii=False) for m in out) + "\n]\n")
print(len(out), "metro areas,", sum(m[3] >= 5_000_000 for m in out), "of 5 million or more")
