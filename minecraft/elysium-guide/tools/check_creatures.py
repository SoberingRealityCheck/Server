#!/usr/bin/env python3
"""Lists the creatures of the pack that text/creatures.yaml has no page for, and exits 1 if there are any.

  python3 tools/check_creatures.py JAR_OR_FOLDER...      the pack's mod jars, and the Minecraft client jar

Reads each jar's English names for entity types, and World Alive's species files. Run it after adding or updating a mod.
"""
import fnmatch, glob, json, os, re, sys, zipfile
import yaml

TEXT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "text")
# Entity types that are no creatures: vehicles, projectiles, displays, machines in motion.
THINGS = re.compile(r"""boat|raft|minecart|contraption|projectile|arrow|fireball|_skull$|potion|display|item|painting|package|orb$|knot|
    ^(area_effect_cloud|breeze_wind_charge|command_block.*|coconut|crafting_blueprint|creaking_transient|egg|end_crystal|ender_pearl|
    evoker_fangs|experience_bottle|eye_of_ender|falling_block.*|firework_rocket|fishing_bobber|hook|interaction|lightning_bolt|shell|
    llama_spit|marker|player|seat|shulker_bullet|slug|snowball|super_glue|tnt|trident|wind_charge|killer_bunny)$""", re.X)


def creatures(jar):
    with zipfile.ZipFile(jar) as z:
        for name in z.namelist():
            if re.fullmatch(r"assets/[^/]+/lang/en_us\.json", name):
                try: lang = json.loads(z.read(name))
                except ValueError: continue
                for key in lang:
                    m = re.fullmatch(r"entity\.([a-z0-9_]+)\.([a-z0-9_]+)", key)
                    if m and not THINGS.search(m[2]): yield f"{m[1]}:{m[2]}"
            m = re.fullmatch(r"(?:assets|data)/(worldalive)/(?:.*/)?(?:birds?|butterfl(?:y|ies)|cicadas?|crawlers?)(?:_species)?/([a-z0-9_]+)\.json", name)
            if m: yield f"{m[1]}:{m[2]}"


def main():
    if len(sys.argv) < 2: sys.exit(__doc__)
    with open(os.path.join(TEXT, "creatures.yaml")) as fh: book = yaml.safe_load(fh)
    unseen = book.pop("unseen")
    jars = [j for a in sys.argv[1:] for j in (glob.glob(os.path.join(a, "*.jar")) if os.path.isdir(a) else [a])]
    found = {c: os.path.basename(j) for j in jars for c in creatures(j)}
    missing = sorted(c for c in found if c not in book and not any(fnmatch.fnmatchcase(c, u) for u in unseen))
    print(f"{len(found)} creatures in {len(jars)} jars, {len(missing)} without a page")
    for c in missing: print(f"  {c}  ({found[c]})")
    sys.exit(bool(missing))


if __name__ == "__main__":
    main()
