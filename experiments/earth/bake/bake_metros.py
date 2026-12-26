"""List North America's metro areas, largest first, for what stands under big cities only (DeepCities.java).

usage: python3 bake_metros.py GAZETTEER OUT.json
  GAZETTEER  minecraft/elysium-atlas/bake/cities/gazetteer.json.gz

Each entry is [name, longitude, latitude, people in the metro area]. A city within MERGE km of a larger one belongs to it.
The list goes down to FROM people; data/structures.json says how far down it is used.
"""
import gzip, json, math, sys

MERGE, FROM = 150, 500_000
SOUTH = {"VE", "CO", "GY", "SR"}      # South America is another map

def km(a, b):
    p, q = math.radians(a["lat"]), math.radians(b["lat"])
    h = math.sin((p - q) / 2) ** 2 + math.cos(p) * math.cos(q) * math.sin(math.radians(a["lon"] - b["lon"]) / 2) ** 2
    return 12742 * math.asin(math.sqrt(h))

cities = [c for c in json.load(gzip.open(sys.argv[1]))
          if -170 < c["lon"] < -50 and c["lat"] > 7 and c["country"] not in SOUTH and (c.get("metro") or 0) >= FROM]
kept = []
for c in sorted(cities, key=lambda c: -c["metro"]):
    if all(km(c, k) > MERGE for k in kept): kept.append(c)
with open(sys.argv[2], "w", encoding="utf-8") as out:
    out.write("[\n" + ",\n".join(json.dumps([c["name"], c["lon"], c["lat"], c["metro"]], ensure_ascii=False) for c in kept) + "\n]\n")
print(len(kept), "metro areas")
