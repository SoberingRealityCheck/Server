#!/usr/bin/env python3
"""Hold birds.yaml against real sightings: GBIF's human observations of 2005 to 2025 (eBird's are most of them), by month, inside each region.

usage: sightings.py ECOREGIONS.shp [CACHE]          (pip install pyshp shapely pyyaml; the shapefile is RESOLVE's Ecoregions2017)
Prints every bird and region where the two contradict each other. A row of twelve digits is a year: 0 none, 9 nearly as many as
at the peak, X the peak, a dot where too few people look to say. Needs api.gbif.org; about 3,500 requests, kept in CACHE.

What it can't tell: how often a bird is reported is not how many there are. Birds are quiet after breeding, and owls and ravens
of the far north show up in winter, when little else does. Read the rows; don't copy them.
"""
import json, re, sys, time, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from statistics import median

HERE = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(HERE))
import yaml, arrivals, build

CACHE = Path(sys.argv[2] if len(sys.argv) > 2 else "/tmp/gbif")
MONTHS = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
# Birds that stay, all over: how often they are reported tells how many people were out.
KNOWN = ["Dryobates pubescens", "Dryobates villosus", "Passer domesticus", "Columba livia", "Corvus corax", "Pitangus sulphuratus",
         "Quiscalus mexicanus", "Coereba flaveola", "Perisoreus canadensis", "Poecile atricapillus", "Columbina passerina"]


def get(path, key, **ask):
    kept = CACHE / (re.sub(r"\W+", "_", key) + ".json")
    if kept.exists(): return json.loads(kept.read_text())
    for wait in (2, 10, 30, 60, None):
        try:
            with urllib.request.urlopen(f"https://api.gbif.org/v1/{path}?{urllib.parse.urlencode(ask)}", timeout=90) as f: data = json.load(f)
            break
        except OSError as e:
            if wait is None: return print("no answer for", key, e) or {}
            time.sleep(wait)
    kept.write_text(json.dumps(data))
    return data


def key(latin): return get("species/match", "name " + latin, name=latin, **{"class": "Aves"}).get("speciesKey")


def outlines(path, wanted):
    """{region: its outline in few points}"""
    import shapefile
    from shapely.geometry import MultiPolygon, Polygon, shape
    from shapely.geometry.polygon import orient
    from shapely.ops import unary_union
    out, file = {}, shapefile.Reader(path, encoding="latin1")
    for i, record in enumerate(file.iterRecords()):
        if int(record["ECO_ID"]) not in wanted: continue
        whole = shape(file.shape(i).__geo_interface__).buffer(0)
        parts, near = sorted(getattr(whole, "geoms", [whole]), key=lambda p: -p.area)[:12], 0.02
        while True:
            g = unary_union(parts).buffer(0.05).simplify(near)
            text = MultiPolygon([orient(Polygon(p.exterior)) for p in getattr(g, "geoms", [g])]).wkt
            text = re.sub(r"(\d+\.\d\d)\d+", r"\1", text).replace(", ", ",")
            if len(text) < 3000: break
            near *= 1.4
        out[int(record["ECO_ID"])] = text
    return out


def counts(taxon, region, outline):
    data = get("occurrence/search", f"occ {taxon} {region}", taxonKey=taxon, geometry=outline, facet="month", facetLimit=12, limit=0,
               year="2005,2025", basisOfRecord="HUMAN_OBSERVATION")
    year = [0] * 12
    for facet in data.get("facets", []):
        for c in facet["counts"]: year[int(c["name"]) - 1] = c["count"]
    return year


def ours(entry):
    """The share birds.yaml has there, by month."""
    if not entry: return [1] * 12
    def on(day): return next((share for start, share in reversed(entry["turns"]) if start <= day % 365), entry["turns"][-1][1])
    return [sum(on(sum(MONTHS[:m]) + d + off) for d in range(n) for off in (-10, -5, 0, 5, 10)) / n / 5 for m, n in enumerate(MONTHS)]


def main():
    CACHE.mkdir(parents=True, exist_ok=True)
    species, lives = build.library(), {}
    for f in (HERE / "regions").glob("*.yaml"):
        for s in yaml.safe_load(f.read_text())["animals"]:
            if arrivals.is_bird(species[s]): lives.setdefault(s, []).append(int(f.stem))
    dates, regions = arrivals.calendar(lives), sorted({r for l in lives.values() for r in l})
    real = {r: r if r < 1000 else r % 1000 for r in regions}            # 1367 is a part of 367
    shape = outlines(sys.argv[1], set(real.values()))
    with ThreadPoolExecutor(5) as pool:
        keys = dict(zip(lives, pool.map(lambda s: key(species[s]["latin"]), lives)))
        known = [k for k in pool.map(key, KNOWN) if k]
        ask = lambda job: counts(job[0], real[job[1]], shape[real[job[1]]])
        jobs = [(k, r) for r in regions for k in known] + [(keys[s], r) for s in lives for r in lives[s] if keys[s]]
        seen = dict(zip(jobs, pool.map(ask, jobs)))
    compared = wrong = 0
    show = lambda year, enough: "".join("." if not e else "0123456789X"[min(10, max(0, round(x * 10)))] for x, e in zip(year, enough))
    for s in sorted(lives):
        for r in sorted(lives[s]):
            n = seen.get((keys[s], r), [0] * 12)
            rows = [[x / sum(k) for x in k] for k in (seen[j, r] for j in known) if sum(k) >= 300]
            if sum(n) < 120 or len(rows) < 2: continue
            people = [median(c) for c in zip(*rows)]
            often = [a / b if b else 0 for a, b in zip(n, people)]
            peak, us = sum(sorted(often)[-3:]) / 3, ours(dates[s, r])
            often, enough = [x / peak for x in often], [p * peak >= 8 for p in people]
            top = sum(sorted(us)[-3:]) / 3
            us = [x / top for x in us]
            compared += 1
            if any(e and (o <= 0.06 and u >= 0.5 or o >= 0.35 and u <= 0.12) for o, u, e in zip(often, us, enough)) \
                    or sum(e and o >= 0.6 and u <= 0.35 for o, u, e in zip(often, us, enough)) > 1:
                wrong += 1
                print(f"{s} {r}: seen {show(often, enough)}, birds.yaml {show(us, [1] * 12)}, {sum(n)} sightings")
    print(f"{compared} compared, {wrong} contradict")


main()
