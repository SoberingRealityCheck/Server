#!/usr/bin/env python3
"""Writes assets/elysium_map/map_art.json: what the charcoal map scribbles in each ecoregion.

Read from the plant and ecoregion database of elysium_atlas: each region's tree cover, and its trees, shrubs and cacti
sorted into the drawings the map has. Run it again when regions change."""
import json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ATLAS = os.path.join(HERE, "..", "..", "elysium-atlas", "variants")
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "elysium_map", "map_art.json")
sys.path.insert(0, ATLAS)
import db  # noqa: E402

# tree cover by WWF habitat number, as biome_variants.py assumes when a region gives none
COVER = {1: 0.8, 2: 0.5, 3: 0.6, 4: 0.6, 5: 0.6, 6: 0.5, 7: 0.25, 8: 0.15, 9: 0.15, 10: 0.15, 11: 0.03, 12: 0.35, 13: 0.05, 14: 0.6}
CONIFERS = {"Abies", "Araucaria", "Cedrus", "Chamaecyparis", "Cupressus", "Juniperus", "Larix", "Metasequoia", "Picea",
            "Pinus", "Pseudotsuga", "Sequoia", "Sequoiadendron", "Taxodium", "Taxus", "Thuja", "Tsuga", "Calocedrus"}
SPREADING = {"Acacia", "Vachellia", "Senegalia", "Prosopis", "Parkinsonia", "Enterolobium", "Lysiloma", "Delonix"}


def drawing(key, plant):
    """Which of the map's drawings stands for a plant, or None for grasses and flowers."""
    form = plant.get("form")
    latin = plant.get("latin", "")
    genus = latin.split(" ")[0]
    words = f"{key} {plant.get('name', '')}".lower()
    if form == "cactus": return "cactus"
    if re.search(r"yucca|agave|sotol|joshua|ocotillo", words): return "yucca"
    if re.search(r"burn|snag|dead|ghost", words): return "snag"
    if re.search(r"palm|palmetto", words): return "palm"
    if form == "tree": return "conifer" if genus in CONIFERS else "spread" if genus in SPREADING else "broadleaf"
    if form == "shrub" or "sage" in words or "creosote" in words: return "shrub"
    return None


def main():
    plants = db.plants()
    with open(os.path.join(ATLAS, "data", "ecoregions.json")) as f: ecos = json.load(f)
    out = {}
    for eid, region in sorted(db.ecoregions().items()):
        habitat = ecos.get(str(eid), {}).get("biome_num", 4)
        entry = {"cover": round(region.get("tree_cover", COVER.get(habitat, 0.3)), 2)}
        for group, layers in (("trees", ("trees",)), ("open", ("shrubs", "cactus", "ground"))):
            weights = {}
            for layer in layers:
                for key, weight in (region.get(layer) or {}).items():
                    kind = drawing(key, plants[key])
                    if kind: weights[kind] = round(weights.get(kind, 0) + weight, 2)
            if weights: entry[group] = weights
        out[str(eid)] = entry
    with open(OUT, "w") as f: json.dump(out, f, separators=(",", ":"), sort_keys=True)
    print(f"{len(out)} regions -> {os.path.normpath(OUT)}")


if __name__ == "__main__":
    main()
