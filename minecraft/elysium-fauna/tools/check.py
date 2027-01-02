#!/usr/bin/env python3
"""Every animal of every region has a page, name and coat of its own. Fails on any gap. usage: check.py [--written] [--only BATCH ECO ECO ...]

build.py already refuses a name or text used twice, and the mod keeps an animal out of a region that doesn't list it. Left to
check here: that each region with land of its own is written, and that what its spawn lists ask for is among its animals, since
it would silently never appear. --written passes over the regions nobody has written yet, --only looks at some regions, with the
species of species/new/BATCH.yaml."""
import itertools, json, sys
from pathlib import Path
import yaml

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
import build

ATLAS = HERE.parent / "elysium-atlas"


def asked():
    """{ecoregion: entity ids its biomes' lists name}"""
    out = {}
    for b in json.loads(build.BIOMES.read_text())["variants"]:
        if b.startswith("elysium:eco/"): out.setdefault(b.split("/")[1], set())
    for f in (ATLAS / "variants/db/ecoregions").glob("*.yaml"):
        doc = yaml.safe_load(f.read_text())
        for eco, e in (doc.get("ecoregions") or doc).items():
            if str(eco) in out:
                for a in e.get("fauna") or []:
                    out[str(eco)].add(a["type"] if ":" in a["type"] else "minecraft:" + a["type"])
    return out


def main():
    at = sys.argv.index("--only") if "--only" in sys.argv else None
    batch, only = (sys.argv[at + 1], set(sys.argv[at + 2:])) if at else (None, None)
    species = build.library(batch)
    regions = {f.stem: yaml.safe_load(f.read_text()) for f in (HERE / "regions").glob("*.yaml") if not only or f.stem in only}
    index = build.build(yaml.safe_load((HERE / "skins.yaml").read_text()), json.loads(build.BIOMES.read_text())["variants"])["data/elysium_fauna/species.json"]
    bad, missing, want = [], [], asked()
    try: made = build.forms(index, only, batch)
    except (ValueError, KeyError) as e: sys.exit(f"build.py would refuse this: {e!r}")
    for eco, types in sorted(want.items(), key=lambda x: int(x[0])):
        if only and eco not in only: continue
        if eco not in regions:
            missing.append(eco)
            continue
        have = {e for s in regions[eco]["animals"] for e in species[s]["entity"]}
        bad += [f"{eco}: {t} is on its spawn list but not among its animals" for t in sorted(types - have)]
    skins = yaml.safe_load((HERE / "skins.yaml").read_text())
    def look(s):
        kind, _, skin = s.get("skin", "").partition("/")
        return s.get("texture") or skins.get(kind, {}).get(skin, {}).get("texture", skin), build.coat(s)["paint"], s.get("swaps")
    for eco, r in regions.items():
        for a, b in itertools.combinations(r["animals"], 2):
            if set(species[a]["entity"]) & set(species[b]["entity"]) and look(species[a]) == look(species[b]): bad.append(f"{eco}: {a} and {b} look the same")
    for slug, s in species.items() if not only else ():
        if not any(slug in r["animals"] for r in regions.values()): bad.append(f"species {slug} lives nowhere")
    pages = sum(len(r["forms"]) for r in made["regions"].values())
    print(f"{pages} animals in {len(regions)} regions; {len(missing)} regions not written" + (": " + " ".join(missing) if missing else ""))
    print("\n".join(bad))
    sys.exit(bool(bad or (missing and "--written" not in sys.argv)))


if __name__ == "__main__": main()
