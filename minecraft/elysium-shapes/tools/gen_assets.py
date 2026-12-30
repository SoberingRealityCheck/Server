#!/usr/bin/env python3
"""Write the models, drops, tags, recipes and names of every shape in families.json.

usage: gen_assets.py MINECRAFT_CLIENT_JAR OUT

Everything is derived from the full blocks' own files in ../../elysium-*: their random texture variants, tints, names and
mining tools. So a new family member needs one line in families.json, and a repainted block repaints its shapes.
"""
import json, pathlib, sys, zipfile

HERE = pathlib.Path(__file__).resolve().parent
MODS = HERE.parents[1]
FAMILIES = json.loads((HERE.parent / "src/main/resources/elysium_shapes/families.json").read_text())
NS = "elysium_shapes"
jar, out = zipfile.ZipFile(sys.argv[1]), pathlib.Path(sys.argv[2])


def vanilla(path):
    return json.loads(jar.read(path))


def write(path, data):
    f = out / path
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(data, separators=(",", ":")))


def resources(ns):
    return MODS / ns.replace("_", "-") / "src/main/resources"


def asset(kind, ref):
    ns, path = ref.split(":")
    return json.loads((resources(ns) / f"assets/{ns}/{kind}/{path}.json").read_text())


def textures(model):
    """The top, side and bottom pictures of a full block's model, and whether a colour is laid over them."""
    m = asset("models", model)
    t = m["textures"]
    tinted = any("tintindex" in f for e in m.get("elements", ()) for f in e["faces"].values())
    one = t.get("all") or t.get("t")
    faces = {k: t.get(k) or one for k in ("top", "side", "bottom")}
    if not all(faces.values()) or m.get("parent") not in ("minecraft:block/cube_all", "minecraft:block/cube_bottom_top", "minecraft:block/block"):
        sys.exit(f"{model}: do not know how to cut this model")
    return faces, tinted


TEMPLATES = {"stairs": "stairs", "stairs_inner": "inner_stairs", "stairs_outer": "outer_stairs", "slab": "slab", "slab_top": "slab_top"}
for name in TEMPLATES.values():
    t = vanilla(f"assets/minecraft/models/block/{name}.json")
    for e in t["elements"]:
        for face in e["faces"].values():
            face["tintindex"] = 0
    write(f"assets/{NS}/models/block/tinted_{name}.json", t)
# A bottom slab shows the lower half of the side picture. Where the side has an edge along its top, show the upper half.
capped = vanilla("assets/minecraft/models/block/slab.json")
for side in ("north", "south", "west", "east"):
    capped["elements"][0]["faces"][side]["uv"] = [0, 0, 16, 8]
write(f"assets/{NS}/models/block/capped_slab.json", capped)
STAIRS = vanilla("assets/minecraft/blockstates/cobblestone_stairs.json")
WALL = vanilla("assets/minecraft/blockstates/cobblestone_wall.json")

lang, tags = {}, {}


def tag(kind, name, member):
    ns, path = name.split(":")
    tags.setdefault(f"data/{ns}/tags/{kind}/{path}.json", []).append(member)


def tools(base):
    ns = base.split(":")[0]
    folder = resources(ns) / "data/minecraft/tags/block/mineable"
    return [f.stem for f in sorted(folder.glob("*.json")) if base in json.loads(f.read_text())["values"]]


def pick(entries):
    return entries[0] if len(entries) == 1 else entries


def shape_models(name, base):
    """Models for each texture variant of the full block. Returns [(suffix, weight)] and the full block's own entries."""
    full = asset("blockstates", base)["variants"][""]
    full = full if isinstance(full, list) else [full]
    weights = {}
    for v in full:
        weights[v["model"]] = weights.get(v["model"], 0) + v.get("weight", 1)
    looks = []
    for i, (model, weight) in enumerate(weights.items()):
        ns, path = model.split(":")
        looks.append((f"_{i}" if len(weights) > 1 else "", weight, *textures(model)))
    # How far the full block turns its top on the ground, so slabs turn alike.
    turns = sorted({v.get("y", 0) for v in full if not v.get("x")})
    return full, looks, turns


def entry(model, weight, count, **turn):
    e = {"model": f"{NS}:block/{model}", **{k: v for k, v in turn.items() if v}}
    if count > 1:
        e["weight"] = weight
    return e


def cut(base, shape, family):
    path = base.split(":")[1]
    name = f"{path}_{shape}"
    me = f"{NS}:{name}"
    full, looks, turns = shape_models(name, base)
    n = len(looks)

    def models(part, template):
        for suffix, _, faces, tinted in looks:
            parent = f"{NS}:block/tinted_{template}" if tinted else f"minecraft:block/{template}"
            if template == "slab" and faces["side"] != faces["top"]:
                parent = f"{NS}:block/capped_slab"
            write(f"assets/{NS}/models/block/{path}_{part}{suffix}.json", {"parent": parent, "textures": faces})

    icon = f"{NS}:block/{name}{looks[0][0]}"
    if shape == "stairs":
        for part in ("stairs", "stairs_inner", "stairs_outer"):
            models(part, TEMPLATES[part])
        variants = {}
        for when, v in STAIRS["variants"].items():
            part = v["model"].split("cobblestone_")[1]
            turn = {k: v[k] for k in ("x", "y", "uvlock") if k in v}
            variants[when] = pick([entry(f"{path}_{part}{s}", w, n, **turn) for s, w, *_ in looks])
        state = {"variants": variants}
    elif shape == "slab":
        models("slab", "slab")
        models("slab_top", "slab_top")
        flat = lambda part: pick([entry(f"{path}_{part}{s}", w, n, y=y) for s, w, *_ in looks for y in turns])
        state = {"variants": {"type=bottom": flat("slab"), "type=top": flat("slab_top"), "type=double": pick(full)}}
    else:
        for part, template in (("wall_post", "template_wall_post"), ("wall_side", "template_wall_side"),
                               ("wall_side_tall", "template_wall_side_tall"), ("wall_inventory", "wall_inventory")):
            for suffix, _, faces, tinted in looks:
                if tinted:
                    sys.exit(f"{base}: no tinted wall models")
                write(f"assets/{NS}/models/block/{path}_{part}{suffix}.json", {"parent": f"minecraft:block/{template}", "textures": {"wall": faces["side"]}})
        parts = []
        for p in WALL["multipart"]:
            part = p["apply"]["model"].split("cobblestone_")[1]
            turn = {k: v for k, v in p["apply"].items() if k != "model"}
            parts.append({"when": p["when"], "apply": pick([entry(f"{path}_{part}{s}", w, n, **turn) for s, w, *_ in looks])})
        state = {"multipart": parts}
        icon = f"{NS}:block/{path}_wall_inventory{looks[0][0]}"
    write(f"assets/{NS}/blockstates/{name}.json", state)

    item = asset("items", base)
    item["model"]["model"] = icon
    write(f"assets/{NS}/items/{name}.json", item)
    names = json.loads((resources(base.split(":")[0]) / f"assets/{base.split(':')[0]}/lang/en_us.json").read_text())
    lang[f"block.{NS}.{name}"] = f"{names['block.' + base.replace(':', '.')]} {shape.title()}"

    drop = vanilla(f"data/minecraft/loot_table/blocks/cobblestone_{shape}.json")
    write(f"data/{NS}/loot_table/blocks/{name}.json", json.loads(json.dumps(drop).replace("minecraft:cobblestone_" + shape, me)
                                                              .replace(f"minecraft:blocks/cobblestone_{shape}", f"{NS}:blocks/{name}")))
    recipe = vanilla(f"data/minecraft/recipe/cobblestone_{shape}.json")
    recipe["key"] = {"#": base}
    recipe["result"]["id"] = me
    write(f"data/{NS}/recipe/{name}.json", recipe)
    if family.get("stonecutter"):
        recipe = vanilla(f"data/minecraft/recipe/cobblestone_{shape}_from_cobblestone_stonecutting.json")
        recipe["ingredient"], recipe["result"]["id"] = base, me
        write(f"data/{NS}/recipe/{name}_stonecutting.json", recipe)

    own = family.get("tags", {})
    group = {"stairs": "stairs", "slab": "slabs", "wall": "walls"}[shape]
    for kind in ("block", "item"):
        tag(kind, own.get(kind, {}).get(shape, f"minecraft:{group}"), me)
    if "item_all" in own:
        tag("item", own["item_all"], me)
    for tool in tools(base):
        tag("block", f"minecraft:mineable/{tool}", me)


for family in FAMILIES.values():
    for base in family["bases"]:
        if not tools(base):
            sys.exit(f"{base}: in no mineable tag")
        for shape in family["shapes"]:
            cut(base, shape, family)
for path, members in tags.items():
    write(path, {"values": members})
write(f"assets/{NS}/lang/en_us.json", lang)
print(f"{len(lang)} shapes of {sum(len(f['bases']) for f in FAMILIES.values())} blocks")
