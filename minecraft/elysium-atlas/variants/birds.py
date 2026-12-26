#!/usr/bin/env python3
"""Work out each region's birds from db/birds.yaml: writes ../src/main/resources/elysium_atlas/birds.json (read by Fauna.java).

usage: birds.py [--list REGION ...]   (needs PyYAML; run again after adding an ecoregion or a parent biome)
"""
import argparse, json, pathlib, random
import yaml

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parent / "src/main/resources/elysium_atlas/birds.json"
VARIANTS = HERE.parent / "src/main/resources/elysium_atlas/variants.json"

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("--list", nargs="*", default=[], help="print the birds of these regions")
a = ap.parse_args()
db = yaml.safe_load((HERE / "db/birds.yaml").read_text())
named = {f.stem: {str(k) for k in yaml.safe_load(f.read_text())} for f in (HERE / "db/ecoregions").glob("*.yaml")}


def regions(names):
    out = set()
    for n in names:
        if isinstance(n, str) and n not in named:
            raise SystemExit(f"birds.yaml: no group or ecoregion file {n}")
        out |= named[n] if isinstance(n, str) else {str(n)}
    return out


for name, members in db["groups"].items():
    named[name] = regions(members)


def habitat(parent):
    for rule in db["habitats"]:
        for kind, words in rule.items():
            if any(w in parent for w in words):
                return kind
    return "wood"


ranges = {b: regions(r["in"]) - regions(r.get("not", [])) for b, r in db["birds"].items()}
used, parents = set(), set()
for v in json.loads(VARIANTS.read_text())["variants"].values():
    used |= {r.removeprefix("eco:").split(":")[0] for r in v["regions"]}  # "689:western_alps" is a part of 689
    parents.add(v["parent"])
table, kinds = {}, ["wood", *(k for rule in db["habitats"] for k in rule if k != "wood")]
for region in sorted(used, key=int):
    draw = random.Random(f"birds {region}")
    share, mix = draw.uniform(*db["share"]), {b: draw.uniform(*db["mix"]) for b in db["birds"]}
    homes = {}
    for kind in kinds:
        here = {b: r["home"][kind] * mix[b] for b, r in db["birds"].items() if region in ranges[b] and kind in r["home"]}
        if here:
            homes[kind] = [{"type": f"birdsandflocks:{b}", "share": round(share * w / sum(here.values()), 4),
                            "min": db["birds"][b]["flock"][0], "max": db["birds"][b]["flock"][1]} for b, w in here.items()]
    table[region] = homes
OUT.write_text(json.dumps({"generated_by": "variants/birds.py from variants/db/birds.yaml",
                           "habitats": {p: habitat(p) for p in sorted(parents)}, "regions": table}, separators=(",", ":")) + "\n")
print(f"{len(table)} regions, {len(parents)} parent biomes -> {OUT.name}, {OUT.stat().st_size // 1024} KB")
for region in a.list:
    for kind, birds in table[region].items():
        print(region, kind, ", ".join(f"{b['type'].split(':')[1]} {b['share']:.1%}" for b in birds))
