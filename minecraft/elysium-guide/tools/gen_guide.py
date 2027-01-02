#!/usr/bin/env python3
"""Writes the guidebook data the mod reads (src/main/resources/elysium_guide/guide.json).

One chapter per ecoregion of North America, and per page in text/<eco>.yaml. A chapter lists the species its page
names, then every other plant the database grows there. A species is listed only if the game can recognise it: a
plant needs an entry in the atlas plant database, an animal is an entity id.

  text/<eco>.yaml         a region's own page: its text, and words of its own for some species
  text/regions.yaml       regions with a text but no page
  text/plants.yaml        what the book says of a plant wherever a region's page says nothing, and of plant blocks
                          that are no region's species, such as crops, by block id; "*" stands for anything
  text/plant_uses.yaml    optional: a sentence added to a plant's text
  text/creatures.yaml     every creature: text, study, and a hint at an item it takes an interest in
  text/animal_skins.yaml  regional skins

It stops if a plant that grows in North America has no text, a region no chapter, or a chapter a plant its region doesn't grow. tools/check_creatures.py does
the same for creatures, from the pack's mods.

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
    "terrestria:jungle_palm_tree": ["terrestria:jungle_palm_log", "terrestria:jungle_palm_leaves"],
    "minecraft:tall_mangrove": ["mangrove_log", "mangrove_leaves", "mangrove_roots"],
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


# Blocks our trees still call by an old name, which the game turns into the new one.
RENAMED = {"biomesoplenty:yellow_autumn_leaves": "biomesoplenty:yellow_maple_leaves"}


def is_wood(b): return b.endswith(("_log", "_wood", "_stem")) or ":thin_" in b
def is_leaf(b): return b.endswith(("_leaves", "_fronds"))
def full(b): return RENAMED.get(b, b) if ":" in b else "minecraft:" + b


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
    blocks = {full(b) for b in blocks}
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


# Regions of the world as built so far: North America with the Caribbean and Hawaii.
BUILT = ("north_america", "caribbean", "hawaii")
# Litter, not plants, and a firefly bush that stands in for its insects.
NOT_PLANTS = {"leaf_litter", "dead_brush", "fallen_log", "common_eastern_firefly_bush"}


def built_regions():
    """{ecoregion id: its database entry} for the regions a player can walk to."""
    out = {}
    for path in glob.glob(os.path.join(ROOT, "elysium-atlas/variants/db/ecoregions", "*.yaml")):
        if os.path.basename(path).startswith(BUILT):
            with open(path) as fh: out.update(yaml.safe_load(fh))
    return {int(k): v for k, v in out.items()}


def text_file(name):
    path = os.path.join(TEXT, name)
    if not os.path.exists(path): return {}
    with open(path) as fh: return yaml.safe_load(fh) or {}


def flat(text): return " ".join(str(text).split())


def abundance(entry, sid): return sum((entry.get(layer) or {}).get(sid, 0) for layer in db.LAYERS)


def main():
    """Options: --sync, and --also REF (repeatable) to include plants from an unmerged branch."""
    if "--sync" in sys.argv:
        for p in glob.glob("/mnt/project-files/env-pipeline/guidebook/*.yaml"):     # new pages only: ours are fact-checked
            if not os.path.exists(os.path.join(TEXT, os.path.basename(p))): shutil.copy(p, TEXT)
    plants, ecos, jars = database([sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--also"])
    words, uses = text_file("plants.yaml"), text_file("plant_uses.yaml")
    for k, v in words.items():
        if isinstance(v, str) and v.startswith("="): words[k] = words[v[1:]]
    built, flora = built_regions(), Jars(jars)
    regions, skipped, untold, signatures = {}, [], {}, {}

    def grown(sid, text, entry, name=None):
        """A database plant's entry in a chapter."""
        p = plants[sid]
        if sid not in signatures: signatures[sid] = signature(p, flora)
        use = uses.get(sid)
        return {"id": sid, "name": name or p["name"].split(" (")[0], "text": flat(text) + (" " + flat(use) if use else ""),
                "latin": p.get("latin", ""), "abundance": abundance(entry, sid), **signatures[sid]}

    pages = {}
    for path in sorted(glob.glob(os.path.join(TEXT, "[0-9]*.yaml")), key=lambda p: int(os.path.basename(p)[:-5])):
        with open(path) as fh: page = yaml.safe_load(fh)
        pages[page["region"]["id"]] = page
    for eco, r in text_file("regions.yaml").items():
        pages.setdefault(eco, {"region": r})
    for eco, page in pages.items():
        entry, species = ecos.get(eco) or {}, []
        for sid, s in page.get("species", {}).items():
            if "blocks" in s:               # not in the plant database: the page names its blocks itself
                out = {"id": sid, "name": s["title"], "text": flat(s["text"]), "blocks": s["blocks"], "latin": s.get("latin", "")}
            elif ":" in sid:
                out = {"id": sid, "name": s["title"], "text": flat(s["text"]), "entity": sid}
                if "latin" in s: out["latin"] = s["latin"]
            elif sid in plants:
                out = grown(sid, s["text"], entry, s["title"])
            else:
                skipped.append(f"{eco}:{sid}")
                continue
            species.append(out)
        # The same plant can be in the database under several ids, one for each way of drawing it. It is one entry here.
        told = {}
        for s in species:
            if s.get("latin"): told.setdefault(s["latin"].lower(), s)
        rest = {sid for layer in db.LAYERS for sid in entry.get(layer) or {}} - {s["id"] for s in species} - NOT_PLANTS
        for sid in sorted(rest, key=lambda i: (-abundance(entry, i), i)):
            if sid not in words: untold.setdefault(sid, []).append(eco)
            more = grown(sid, words.get(sid, ""), entry)
            same = told.get(more["latin"].lower()) if more["latin"] else None
            if same is None or "entity" in same:
                told.setdefault(more["latin"].lower(), more)
                species.append(more)
            else:
                for key in ("wood", "leaves", "blocks"):
                    if key in more: same[key] = sorted(set(same.get(key, [])) | set(more[key]))
                same["abundance"] = same.get("abundance", 0) + more["abundance"]
        barren = [s["id"] for s in species if s.get("abundance", 1) <= 0]
        if barren: raise SystemExit(f"{eco}: the chapter has plants the region doesn't grow: {', '.join(barren)}")
        if species:
            regions[str(eco)] = {"title": page["region"]["title"], "text": flat(page["region"]["text"]), "species": species}
    nameless = sorted(set(built) - set(pages))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(os.path.join(TEXT, "animal_skins.yaml")) as sk: skins = {k: " ".join(v.split()) for k, v in yaml.safe_load(sk).items()}
    creatures = text_file("creatures.yaml")
    unseen = creatures.pop("unseen", [])
    for c in creatures.values():
        if "item" in c: c["item"] = [i if ":" in i else "minecraft:" + i for i in c["item"]]
        for key, v in c.items():
            if isinstance(v, str): c[key] = flat(v)
    blocks = {k: {"name": v["name"], "latin": v.get("latin", ""), "text": flat(v["text"])} for k, v in words.items() if isinstance(v, dict)}
    book = {"regions": regions, "skins": skins, "creatures": creatures, "plants": blocks, "unseen": unseen}
    with open(OUT, "w") as fh: json.dump(book, fh, indent=1, ensure_ascii=False)
    print(f"{len(regions)} chapters, {sum(len(r['species']) for r in regions.values())} species entries -> {OUT}")
    unused = sorted(k for k in words if isinstance(words[k], str) and k not in plants)
    if unused: print("text for plants the database lacks:", ", ".join(unused))
    if skipped: print("not in the plant database yet (left out):", ", ".join(skipped))
    if nameless: print("NO CHAPTER:", ", ".join(f"{e} {built[e].get('name', '')}" for e in nameless))
    if untold: print("NO TEXT:", ", ".join(sorted(untold)))
    if nameless or untold: sys.exit(1)


if __name__ == "__main__":
    main()
