#!/usr/bin/env python3
"""Make surface structures rarer, for long view distances.

With Distant Horizons a village shows from kilometres away, so vanilla-style spacing
fills the horizon. Keep factors gentle: atlas regional biomes already rule out most
candidate spots, so the distance to the nearest village grows much faster than the factor. This writes the z-structure-rarity datapack: every surface structure
set gets its spacing multiplied by its tier's factor (density falls by the factor
squared), and its separation is capped at MAX_SEP of the spacing so placement is less
grid-like. Salt, biomes, weights and exclusion zones are kept.

Underground, Nether and End sets and strongholds are not listed, so they stay as they were.

Run after changing a tier or bumping a structure mod or Matcha:

    python3 tools/structure_rarity.py SERVER.jar MOD.jar ... MATCHA.zip

Later files win, as datapacks do, so pass the vanilla server jar first (the inner
versions/*/server-*.jar of the bundle) and Matcha last.
"""
import json, re, shutil, sys, zipfile
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / "server-overrides/world/datapacks/z-structure-rarity"
MAX_SEP = 0.4  # separation / spacing. Lower means more irregular placement.

# factor: structure sets
TIERS = {
    1.4: """minecraft:villages terralith:rare_village""",
    1.5: """minecraft:woodland_mansions minecraft:pillager_outposts
            structory_towers:towers structory_towers:rare_towers structory_towers:ultra_rare_towers
            structory:old_manor terralith:mage terralith:rare_dungeon
            explorify:taverns explorify:watchtowers explorify:dark_forest_settlements explorify:black_spirals""",
    # The abbey carries Matcha content and cartographer maps, and Tidal Towns only fit deep ocean.
    1.25: "minecraft:abbey joshie:village_ocean",
    1.35: """minecraft:ocean_monuments minecraft:desert_pyramids minecraft:jungle_temples minecraft:igloos
            minecraft:swamp_huts friendsandfoes:iceologer_cabin friendsandfoes:illusioner_shack
            friendsandfoes:illusioner_training_grounds terralith:regular
            structory:ruin structory:ruin_quiet structory:mid_rare_ruin structory:outcast_villager
            explorify:ruins explorify:mausoleums explorify:farmsteads explorify:badlands_pyramids
            explorify:desert_shrines explorify:mangrove_huts""",
    # Small trail sites: hard to see from far off, so they thin out least.
    1.2: """explorify:campsites explorify:guide_posts explorify:supply_caches lonely_grave:lonely_grave
            terralith:rubble minecraft:shipwrecks minecraft:ocean_ruins minecraft:ruined_portals""",
}


def main(paths):
    sets = {}
    for path in paths:
        with zipfile.ZipFile(path) as z:
            for name in z.namelist():
                if m := re.match(r"data/([^/]+)/worldgen/structure_set/(.+)\.json$", name):
                    sets[f"{m[1]}:{m[2]}"] = json.loads(z.read(name))
    factors = {sid: f for f, ids in TIERS.items() for sid in ids.split()}
    if missing := sorted(set(factors) - set(sets)):
        sys.exit(f"not found in the given files: {missing}")

    shutil.rmtree(OUT, ignore_errors=True)
    for sid, factor in sorted(factors.items()):
        data = sets[sid]
        p = data["placement"]
        old, old_sep = p["spacing"], p["separation"]
        p["spacing"] = round(old * factor)
        p["separation"] = round(p["spacing"] * min(old_sep / old, MAX_SEP))
        ns, name = sid.split(":")
        out = OUT / "data" / ns / "worldgen/structure_set" / f"{name}.json"
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(data, indent=2) + "\n")
        print(f"{sid:46} {old:3}/{old_sep:<3} -> {p['spacing']:3}/{p['separation']}")
    (OUT / "pack.mcmeta").write_text(json.dumps({"pack": {
        "description": "Elysium: rarer surface structures for long view distances",
        "min_format": 88, "max_format": 107.1}}, indent=2) + "\n")


if __name__ == "__main__":
    main(sys.argv[1:])
