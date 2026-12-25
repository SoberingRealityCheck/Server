#!/usr/bin/env python3
"""Writes the guidebook data the mod reads (src/main/resources/elysium_guide/guide.json).

One chapter per ecoregion that has text in text/<eco>.yaml. A species is listed only if the game can
recognise it: a plant needs an entry in the atlas plant database, an animal is an entity id.

Plants are recognised by blocks, so this derives each species' blocks from the same sources worldgen uses:
the database's `render`, and for template trees the structures inside elysium_flora.jar.

  python3 tools/gen_guide.py            rebuild guide.json
  python3 tools/gen_guide.py --sync     first copy newer text from the project folder
"""
import glob, gzip, io, json, os, shutil, struct, sys, zipfile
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
    "minecraft:fancy_oak": ["oak_log", "oak_leaves"],
    "terrestria:hemlock_tree": ["terrestria:hemlock_log", "terrestria:hemlock_leaves"],
    "biomesoplenty:fir_tree_small": ["biomesoplenty:fir_log", "biomesoplenty:fir_leaves"],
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


def main():
    if "--sync" in sys.argv:
        for p in glob.glob("/mnt/project-files/env-pipeline/guidebook/*.yaml"): shutil.copy(p, TEXT)
    plants, ecos = db.plants(), db.ecoregions()
    regions, skipped = {}, []
    with zipfile.ZipFile(FLORA) as flora:
        for path in sorted(glob.glob(os.path.join(TEXT, "[0-9]*.yaml")), key=lambda p: int(os.path.basename(p)[:-5])):
            with open(path) as fh: page = yaml.safe_load(fh)
            eco, entry = page["region"]["id"], ecos.get(page["region"]["id"]) or {}
            species = []
            for sid, s in page.get("species", {}).items():
                out = {"id": sid, "name": s["title"], "text": " ".join(s["text"].split())}
                if ":" in sid:
                    out["entity"] = sid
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
