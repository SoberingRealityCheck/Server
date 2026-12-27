#!/usr/bin/env python3
"""Writes the guidebook data the mod reads (src/main/resources/elysium_guide/guide.json).

One chapter per ecoregion that has text in text/<eco>.yaml. A species is listed only if the game can
recognise it: a plant needs an entry in the atlas plant database, an animal is an entity id.

Plants are recognised by blocks, so this derives each species' blocks from the same sources worldgen uses:
the database's `render`, and for template trees the structures inside elysium_flora.jar.

  python3 tools/gen_guide.py            rebuild guide.json
  python3 tools/gen_guide.py --sync     first copy new pages from the project folder
"""
import glob, gzip, io, json, os, shutil, struct, subprocess, sys, tempfile, zipfile
import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
MOD = os.path.dirname(HERE)
ROOT = os.path.dirname(MOD)
TEXT = os.path.join(MOD, "text")
OUT = os.path.join(MOD, "src/main/resources/elysium_guide/guide.json")
FLORA = os.path.join(ROOT, "overrides/mods/elysium_flora.jar")
sys.path.insert(0, os.path.join(ROOT, "elysium-atlas/variants"))
import db

# Features that come from vanilla or another mod, so their blocks are not in our files.
OTHER_REFS = {
    "minecraft:spruce": ["spruce_log", "spruce_leaves"],
    "minecraft:birch": ["birch_log", "birch_leaves"],
    "minecraft:oak": ["oak_log", "oak_leaves"],
    "minecraft:fancy_oak": ["oak_log", "oak_leaves"],
    "minecraft:fallen_oak_tree": ["oak_log"],
    "minecraft:cherry": ["cherry_log", "cherry_leaves"],
    "minecraft:acacia": ["acacia_log", "acacia_leaves"],
    "minecraft:jungle_tree": ["jungle_log", "jungle_leaves"],
    "minecraft:mega_jungle_tree": ["jungle_log", "jungle_leaves"],
    "minecraft:bamboo_no_podzol": ["bamboo"],
    "terrestria:redwood_tree": ["terrestria:redwood_log", "terrestria:redwood_leaves"],
    "terrestria:cypress_tree": ["terrestria:cypress_log", "terrestria:cypress_leaves"],
    "terrestria:hemlock_tree": ["terrestria:hemlock_log", "terrestria:hemlock_leaves"],
    "terrestria:yucca_palm_tree": ["terrestria:yucca_palm_log", "terrestria:yucca_palm_leaves"],
    "terrestria:saguaro_cactus": ["terrestria:saguaro_cactus"],
    "biomesoplenty:pine_tree": ["biomesoplenty:pine_log", "biomesoplenty:pine_leaves"],
    "biomesoplenty:pine_tree_small": ["biomesoplenty:pine_log", "biomesoplenty:pine_leaves"],
    "biomesoplenty:tall_spruce_tree": ["spruce_log", "spruce_leaves"],
    "biomesoplenty:fir_tree": ["biomesoplenty:fir_log", "biomesoplenty:fir_leaves"],
    "biomesoplenty:fir_tree_large": ["biomesoplenty:fir_log", "biomesoplenty:fir_leaves"],
    "biomesoplenty:fir_tree_small": ["biomesoplenty:fir_log", "biomesoplenty:fir_leaves"],
    "biomesoplenty:willow_tree": ["biomesoplenty:willow_log", "biomesoplenty:willow_leaves"],
    "biomesoplenty:palm_tree": ["biomesoplenty:palm_log", "biomesoplenty:palm_leaves"],
    "wilderwild:juniper": ["wilderwild:cypress_log", "wilderwild:cypress_leaves"],
    "wilderwild:short_birch": ["birch_log", "birch_leaves"],
    "wilderwild:birch_tree": ["birch_log", "birch_leaves"],
    "wilderwild:fancy_oak": ["oak_log", "oak_leaves"],
    "wilderwild:small_windmill_palm": ["wilderwild:palm_log", "wilderwild:palm_fronds"],
}


def nbt_palette(data):
    """Block names in a structure file's palette. A minimal NBT reader, enough for structures."""
    f = io.BytesIO(gzip.decompress(data))
    num = {1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}

    def read(fmt):
        return struct.unpack(fmt, f.read(struct.calcsize(fmt)))[0]

    def string():
        return f.read(read(">H")).decode()

    def value(tag):
        if tag in num: return read(num[tag])
        if tag == 7: return f.read(read(">i"))
        if tag == 8: return string()
        if tag == 9:
            item, n = read(">b"), read(">i")
            return [value(item) for _ in range(n)]
        if tag == 10:
            out = {}
            while (t := read(">b")) != 0:
                key = string()
                out[key] = value(t)
            return out
        if tag in (11, 12): return [read(">i" if tag == 11 else ">q") for _ in range(read(">i"))]
        raise ValueError(f"nbt tag {tag}")

    tag = read(">b"); string()
    return [p["Name"] for p in value(tag)["palette"]]


def names(node):
    """Every block id written as "Name" anywhere inside a feature."""
    if isinstance(node, dict):
        if "Name" in node: yield node["Name"]
        for v in node.values(): yield from names(v)
    elif isinstance(node, list):
        for v in node: yield from names(v)


def template_blocks(flora, feature_id):
    ns, path = feature_id.split(":")
    cfg = json.loads(flora.read(f"data/{ns}/worldgen/configured_feature/{path}.json"))["config"]
    if "templates" not in cfg:     # an ordinary tree with thin logs
        return set(names(cfg["trunk_provider"])) | set(names(cfg["foliage_provider"]))
    out = set()
    for t in cfg["templates"]:
        tns, tpath = t["data"].split(":")
        out |= set(nbt_palette(flora.read(f"data/{tns}/structure/{tpath}.nbt")))
    return out


def is_wood(b): return b.endswith(("_log", "_wood", "_stem")) or ":thin_" in b
def is_leaf(b): return b.endswith("_leaves")
def full(b): return b if ":" in b else "minecraft:" + b


def signature(plant, flora):
    """{"wood": [...], "leaves": [...]} for a tree or shrub built from logs and leaves, else {"blocks": [...]}."""
    f = plant["feature"]
    if plant["kind"] == "ref":
        ref = full(f)
        blocks = template_blocks(flora, ref) if ref.startswith("elysium_flora:") else {full(b) for b in OTHER_REFS[ref]}
    elif plant["kind"] == "tree":
        blocks = set(names(f["config"]["trunk_provider"])) | set(names(f["config"]["foliage_provider"]))
    else:
        blocks = set(names(f))
    wood, leaves = sorted(b for b in blocks if is_wood(b)), sorted(b for b in blocks if is_leaf(b))
    if wood or leaves: return {"wood": wood, "leaves": leaves}
    return {"blocks": sorted(blocks)}


def database(refs):
    """Plants, ecoregions and flora jars of this checkout, plus those of other git refs (region work not merged yet)."""
    plants, ecos, jars = dict(db.plants()), dict(db.ecoregions()), [FLORA]
    for ref in refs:
        tmp = tempfile.mkdtemp()
        paths = ["minecraft/elysium-atlas/variants", "minecraft/overrides/mods/elysium_flora.jar"]
        tar = subprocess.run(["git", "-C", os.path.dirname(ROOT), "archive", ref, "--"] + paths,
                             check=True, capture_output=True).stdout
        subprocess.run(["tar", "-x", "-C", tmp], input=tar, check=True)
        db.DB = os.path.join(tmp, paths[0], "db")
        db._cache.clear()
        for k, v in db.plants().items(): plants.setdefault(k, v)
        for k, v in db.ecoregions().items():
            old = ecos.setdefault(k, v)
            ecos[k] = dict(old, **{L: {**(old.get(L) or {}), **(v.get(L) or {})} for L in db.LAYERS})
        jars.append(os.path.join(tmp, paths[1]))
    return plants, ecos, jars


class Jars:
    """Reads a file from the first flora jar that has it."""
    def __init__(self, paths): self.zips = [zipfile.ZipFile(p) for p in paths]

    def read(self, name):
        for z in self.zips:
            if name in z.namelist(): return z.read(name)
        raise KeyError(name)


def main():
    """Options: --sync, and --also REF (repeatable) to include plants from an unmerged branch."""
    if "--sync" in sys.argv:
        for p in glob.glob("/mnt/project-files/env-pipeline/guidebook/*.yaml"):     # new pages only: ours are fact-checked
            if not os.path.exists(os.path.join(TEXT, os.path.basename(p))): shutil.copy(p, TEXT)
    plants, ecos, jars = database([sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--also"])
    regions, skipped = {}, []
    for flora in [Jars(jars)]:
        for path in sorted(glob.glob(os.path.join(TEXT, "[0-9]*.yaml")), key=lambda p: int(os.path.basename(p)[:-5])):
            with open(path) as fh: page = yaml.safe_load(fh)
            eco, entry = page["region"]["id"], ecos.get(page["region"]["id"]) or {}
            species = []
            for sid, s in page.get("species", {}).items():
                out = {"id": sid, "name": s["title"], "text": " ".join(s["text"].split())}
                if "blocks" in s:           # not in the plant database: the page names its blocks itself
                    out["blocks"] = s["blocks"]
                    out["latin"] = s.get("latin", "")
                elif ":" in sid:
                    out["entity"] = sid
                    if "latin" in s: out["latin"] = s["latin"]
                elif sid in plants:
                    p = plants[sid]
                    out["latin"] = p.get("latin", "")
                    out["abundance"] = sum((entry.get(layer) or {}).get(sid, 0) for layer in db.LAYERS)
                    out.update(signature(p, flora))
                else:
                    skipped.append(f"{eco}:{sid}")
                    continue
                species.append(out)
            if species:
                regions[str(eco)] = {"title": page["region"]["title"], "text": " ".join(page["region"]["text"].split()), "species": species}
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(os.path.join(TEXT, "animal_skins.yaml")) as sk: skins = {k: " ".join(v.split()) for k, v in yaml.safe_load(sk).items()}
    with open(OUT, "w") as fh: json.dump({"regions": regions, "skins": skins}, fh, indent=1, ensure_ascii=False)
    print(f"{len(regions)} chapters, {sum(len(r['species']) for r in regions.values())} species entries -> {OUT}")
    if skipped: print("not in the plant database yet (left out):", ", ".join(skipped))


if __name__ == "__main__":
    main()
