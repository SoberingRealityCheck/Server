"""Resources of our own woods (ElysiumFlora's OwnWood): called by gen_assets.py.

Most files are vanilla birch's with the names changed, read from the client jar (MC_CLIENT_JAR), so shapes, drops and recipes
stay vanilla's. The pictures are wood_art.py's. What only our woods have is written here: mixed bark, thin stems, the pole fence.
"""
import json
import os
import re
import zipfile
from pathlib import Path

import wood_art

NS = "elysium_flora"
RES = Path(__file__).resolve().parent.parent / "src" / "main" / "resources"
JAR = os.environ.get("MC_CLIENT_JAR", "/opt/mc/minecraft-client.jar")
LIKE = "birch"
LATER = re.compile(r"sign|shelf|boat")          # not made yet

# wood: its pictures; the green its leaves have in the inventory; bark variants for each face (picture, weight); thin bark
# variants; a decorative second set of planks; the tree a sapling grows into (Java).
WOODS = {"aspen": {"art": wood_art.aspen, "leaf": 0x86AC45, "second": "latillas",
                   "bark": ["aspen_log", "aspen_log_eye", "aspen_log_brow"],
                   "thin": [("aspen_thin", 6), ("aspen_thin_eye", 2), ("aspen_thin_brow", 3)], "fence": "poles"},
         "larch": {"art": wood_art.larch, "leaf": 0x9CBB55, "second": "fretwork",
                   "bark": ["larch_log", "larch_log_flake", "larch_log_plate"], "rare": "larch_log_scar",
                   "thin": [("larch_thin", 5), ("larch_thin_flake", 3), ("larch_thin_plate", 3)], "fence": "pickets"},
         "elm": {"art": wood_art.elm, "leaf": 0x5E9440, "second": "lattice",
                 "bark": ["elm_log", "elm_log_deep", "elm_log_moss"], "rare": "elm_log_burl",
                 "thin": [("elm_thin", 5), ("elm_thin_deep", 4), ("elm_thin_moss", 1)], "fence": "fret"},
         "beech": {"art": wood_art.beech, "leaf": 0x6BA545, "second": "carving",
                   "bark": ["beech_log", "beech_log_fold", "beech_log_lichen"], "rare": "beech_log_fungus",
                   "thin": [("beech_thin", 5), ("beech_thin_fold", 2), ("beech_thin_lichen", 2)], "fence": "wattle"}}

DIRS = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}


def write(path, obj):
    p = RES / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(obj, indent=2) + "\n")


def add_tag(path, values):
    """Add to a tag file that another part of the build may have written."""
    p = RES / path; old = json.loads(p.read_text())["values"] if p.exists() else []
    write(path, {"replace": False, "values": old + [v for v in values if v not in old]})


def picture(path, rows):
    from gen_assets import png
    png(path, [[wood_art.rgba(v) for v in row] for row in rows])


def renamed(text, wood):
    return re.sub(r"minecraft:((?:[a-z_]+/)*(?:stripped_|potted_)?)" + LIKE + r"(?=[_\"])", rf"{NS}:\1{wood}", text)


def copied(wood, lang):
    """Vanilla birch's models, drops, recipes and tags under our names."""
    z = zipfile.ZipFile(JAR); names = z.namelist(); blocks = set()
    part = re.compile(rf"(^|_|/)(stripped_|potted_)?{LIKE}_")
    for n in names:
        if not n.endswith(".json") or LATER.search(n) or not part.search(n): continue
        if not re.match(r"assets/minecraft/(blockstates|models|items)/|data/minecraft/(loot_table/blocks|recipe|advancement/recipes)/", n): continue
        if "/block/" + LIKE + "_leaves" in n or "/items/" + LIKE + "_leaves" in n: continue
        out = n.replace("/minecraft/", f"/{NS}/", 1).replace(LIKE + "_", wood + "_")
        write(out, json.loads(renamed(z.read(n).decode(), wood)))
        if "/blockstates/" in n: blocks.add(Path(out).stem)
    for n in names:
        if not re.match(r"data/minecraft/tags/(block|item)/.*json$", n): continue
        mine = [v for v in json.loads(z.read(n))["values"] if isinstance(v, str) and re.search(rf"[:_]{LIKE}_", v) and not LATER.search(v)]
        if not mine: continue
        if f"/{LIKE}_logs.json" in n: write(n.replace("/minecraft/", f"/{NS}/", 1).replace(LIKE, wood), {"replace": False, "values": [renamed(f'"{v}"', wood).strip('"') for v in mine]})
        else: add_tag(n, [renamed(f'"{v}"', wood).strip('"') for v in mine])
    for b in blocks: lang[f"block.{NS}.{b}"] = b.replace("_", " ").title()
    return blocks


def bark(wood, w):
    """Each side of a log has its own piece of bark, and logs are turned at random, so a trunk never repeats."""
    b = w["bark"]; tex = lambda n: f"{NS}:block/{n}"
    sides = [("a", [b[0], b[1], b[0], b[2]], 6), ("b", [b[2], b[0], b[0], b[1]], 5), ("c", [b[0], b[0], b[2], b[0]], 5), *([("rare", [w["rare"], b[0], b[2], b[0]], 0)] if "rare" in w else [])]
    for block, end in ((f"{wood}_log", f"{wood}_log_top"), (f"{wood}_wood", None)):
        variants = {"axis=y": [], "axis=x": [], "axis=z": []}
        for name, faces, weight in sides:
            model = f"{block}_{name}"
            write(f"assets/{NS}/models/block/{model}.json", {"parent": "minecraft:block/cube", "textures": {
                **{d: tex(f) for d, f in zip(("north", "east", "south", "west"), faces)}, "particle": tex(b[0]), "up": tex(end or b[0]), "down": tex(end or b[0])}})
            for axis, turn in (("axis=y", {}), ("axis=x", {"x": 90, "y": 90}), ("axis=z", {"x": 90})):
                for y in (0, 90, 180, 270) if axis == "axis=y" else (0, 180):
                    if name == "rare" and (axis != "axis=y" or block != f"{wood}_log"): continue
                    v = {"model": tex(model), **turn}
                    if (a := (turn.get("y", 0) + y) % 360): v["y"] = a
                    variants[axis].append({**v, "weight": weight * 6 if weight else 1})
        write(f"assets/{NS}/blockstates/{block}.json", {"variants": variants})


def thin(wood, w, lang):
    """Thin logs as for any wood (gen_assets.thin_log), but the bark runs on along a stem instead of starting again in each arm."""
    import gen_assets as g
    ids = [g.thin_log(log, f"{wood}_planks", lang, NS) for log in (f"{wood}_log", f"stripped_{wood}_log")]
    for name in (f"thin_{wood}_log", f"thin_stripped_{wood}_log"):       # ours, so no need to ask whether the mod is there
        for p in list((RES / "data" / NS).glob(f"*/**/*{name}*.json")):
            d = json.loads(p.read_text()); d.pop("fabric:load_conditions", None); p.write_text(json.dumps(d, indent=2) + "\n")
    template = json.loads((RES / f"assets/{NS}/models/block/template_thin_log_arm_down.json").read_text())
    for f, face in template["elements"][0]["faces"].items():
        if f in ("north", "south", "east", "west"): face["uv"] = [5, 11, 11, 16]
    write(f"assets/{NS}/models/block/template_thin_log_arm_down_low.json", template)
    name = f"thin_{wood}_log"; end = f"{NS}:block/{wood}_log_top"
    for d in g.DIRS:
        for n, (pic, _) in enumerate(w["thin"]):
            write(f"assets/{NS}/models/block/{name}_cap_{d}_bark_{n}.json", {"parent": f"{NS}:block/template_thin_log_cap_{d}_bark", "textures": {"side": f"{NS}:block/{pic}", "end": end}})
        write(f"assets/{NS}/models/block/{name}_arm_{d}.json", {"parent": f"{NS}:block/template_thin_log_arm_{d}" + ("_low" if d == "down" else ""),
                                                             "textures": {"side": f"{NS}:block/{w['thin'][0][0]}", "end": end}})
    state = g.blockstate(name)
    for part in state["multipart"]:
        m = part["apply"]["model"]
        if m.endswith("_bark"): part["apply"] = [{"model": f"{m}_{n}", "weight": k} for n, (_, k) in enumerate(w["thin"])]
    write(f"assets/{NS}/blockstates/{name}.json", state)
    write(f"assets/{NS}/models/block/{name}_item.json", {"parent": f"{NS}:block/template_thin_log_item", "textures": {"side": f"{NS}:block/{w['thin'][1][0]}", "end": end}})
    for kind in ("block", "item"):
        for t in ("logs", "logs_that_burn"): add_tag(f"data/minecraft/tags/{kind}/{t}.json", [f"{NS}:thin_{wood}_log", f"{NS}:thin_stripped_{wood}_log"])
    add_tag("data/minecraft/tags/block/mineable/axe.json", [f"{NS}:thin_{wood}_log", f"{NS}:thin_stripped_{wood}_log"])


def box(a, b, side, top):
    """A box whose sides show the picture where they stand, so neighbouring poles differ."""
    (x0, y0, z0), (x1, y1, z1) = a, b
    f = lambda u0, u1: {"uv": [u0, 16 - y1, u1, 16 - y0], "texture": side}
    return {"from": list(a), "to": list(b), "faces": {
        "north": f(z0 + 4, z0 + 4 + x1 - x0), "south": f(z0 + 7, z0 + 7 + x1 - x0), "west": f(z0, z1), "east": f(z0 + 8, z1 + 8),
        "up": {"uv": [6, 6, 6 + x1 - x0, 6 + z1 - z0], "texture": top}, "down": {"uv": [6, 6, 6 + x1 - x0, 6 + z1 - z0], "texture": top}}}


def pole_fence(wood):
    """A coyote fence: unpeeled poles set side by side at uneven heights and lashed to a rail."""
    tex = {"side": f"{NS}:block/{wood}_poles", "rail": f"{NS}:block/stripped_{wood}_log", "top": f"{NS}:block/stripped_{wood}_log_top", "particle": f"{NS}:block/{wood}_log"}
    base = {"parent": "minecraft:block/block", "textures": tex}
    post = [box((6, 0, 6), (10, 16, 10), "#side", "#top")]
    write(f"assets/{NS}/models/block/{wood}_fence_post.json", {**base, "elements": post})
    rail = lambda z0, z1: {"from": [9, 9, z0], "to": [10, 11, z1], "faces": {f: {"uv": [0, 4, 8, 6], "texture": "#rail"} for f in ("east", "west", "up", "down")}}
    looks = [[(7, 14), (7, 16), (7, 13)], [(7, 16), (7, 13), (7, 15)], [(7, 13), (7, 15), (7, 14)], [(7, 15), (7, 14), (7, 16)]]
    for n, poles in enumerate(looks):
        write(f"assets/{NS}/models/block/{wood}_fence_side_{n}.json", {**base, "elements": [
            box((x, 0, k * 2), (x + 2, top, k * 2 + 2), "#side", "#top") for k, (x, top) in enumerate(poles)] + [rail(0, 6)]})
    write(f"assets/{NS}/blockstates/{wood}_fence.json", {"multipart": [{"apply": {"model": f"{NS}:block/{wood}_fence_post"}}] + [
        {"when": {d: "true"}, "apply": [{"model": f"{NS}:block/{wood}_fence_side_{n}", **turn} for n in range(len(looks))]} for d, turn in DIRS.items()]})
    write(f"assets/{NS}/models/block/{wood}_fence_inventory.json", {"parent": "minecraft:block/fence_inventory", "textures": tex, "elements": [
        box((6, 0, 0), (10, 16, 4), "#side", "#top"), box((6, 0, 12), (10, 16, 16), "#side", "#top")] + [
        box((x, 0, 4 + k * 2), (x + 2, top, 6 + k * 2), "#side", "#top") for k, (x, top) in enumerate(looks[0] + looks[1][:1])] + [rail(4, 12)]})


def fences(wood, style):
    """The other fences, built of boxes (from, to, picture) that run north from the post to the block's edge; the item shows the run
    mirrored between two posts."""
    tex = lambda n: f"{NS}:block/{n}"
    stripped, log = f"stripped_{wood}_log", f"{wood}_log"
    if style == "pickets":                  # sawn boards with a neck and a head, on two rails
        side, post = stripped, stripped
        board = lambda z, top: [((7.5, 1, z), (8.5, top - 3, z + 2.4)), ((7.5, top - 3, z + .7), (8.5, top - 1.8, z + 1.7)), ((7.5, top - 1.8, z + .1), (8.5, top - .6, z + 2.3)), ((7.5, top - .6, z + .7), (8.5, top, z + 1.7))]
        looks = [board(.3, a) + board(3.3, b) + [((8.5, y, 0), (9.3, y + 1.5, 6)) for y in (3, 9)] for a, b in ((15, 15), (15, 14.6), (14.7, 15))]
        top = 16
    elif style == "fret":                   # a balustrade of square frets, as round a courtyard gallery
        side = post = "elm_lacquer"
        looks = [[((7, 1, 0), (9, 2.5, 6)), ((6.8, 14, 0), (9.2, 15.2, 6)), ((7.5, 2.5, 0), (8.5, 5, 1)), ((7.5, 11, 0), (8.5, 14, 1)), ((7.5, 5, 0), (8.5, 6, 4)), ((7.5, 10, 0), (8.5, 11, 4)),
                  ((7.5, 6, 3), (8.5, 10, 4)), ((7.5, 7.5, 4), (8.5, 8.5, 6))]]
        top = 16
    else:                                   # wattle: withies woven round stakes
        side, post = "beech_wattle", log
        looks = [[((7.2, 0, 0), (8.8, h, 6)), ((6.8, 0, z), (9.2, t, z + 1.6))] for h, t, z in ((13, 15.5, 1.5), (13, 14.5, 2.2), (12.2, 15, 1.2))]
        top = 15
    def solid(a, b):
        (x0, y0, z0), (x1, y1, z1) = a, b; dz, dx = z1 - z0, x1 - x0; u = z0 % 8
        stake = style == "wattle" and dx > 2                # the stakes are bark, the rest woven
        t = "#post" if stake else "#side"; f = {"texture": t}
        return {"from": list(a), "to": list(b), "faces": {
            "west": {"uv": [u, 16 - y1, u + dz, 16 - y0], **f}, "east": {"uv": [u, 16 - y1, u + dz, 16 - y0], **f},
            "north": {"uv": [x0 - 4, 16 - y1, x1 - 4, 16 - y0], **f}, "south": {"uv": [x0 - 4, 16 - y1, x1 - 4, 16 - y0], **f},
            "up": {"uv": [6, 4, 6 + dx, 4 + dz], "texture": "#top" if stake else t}, "down": {"uv": [6, 4, 6 + dx, 4 + dz], "texture": t}}}
    textures = {"side": tex(side), "post": tex(post), "top": tex(stripped + "_top" if style != "fret" else post), "particle": tex(side)}
    base = {"parent": "minecraft:block/block", "textures": textures}
    upright = lambda z: box((6, 0, z), (10, top, z + 4), "#post", "#top")
    write(f"assets/{NS}/models/block/{wood}_fence_post.json", {**base, "elements": [upright(6)]})
    for n, look in enumerate(looks): write(f"assets/{NS}/models/block/{wood}_fence_side_{n}.json", {**base, "elements": [solid(a, b) for a, b in look]})
    write(f"assets/{NS}/blockstates/{wood}_fence.json", {"multipart": [{"apply": {"model": f"{NS}:block/{wood}_fence_post"}}] + [
        {"when": {d: "true"}, "apply": [{"model": f"{NS}:block/{wood}_fence_side_{n}", **turn} for n in range(len(looks))]} for d, turn in DIRS.items()]})
    half = [((x0, y0, z0), (x1, y1, min(z1, 4))) for (x0, y0, z0), (x1, y1, z1) in looks[0] if z0 < 4]
    run = [solid((*a[:2], 8 + a[2]), (*b[:2], 8 + b[2])) for a, b in half] + [solid((*a[:2], 8 - b[2]), (*b[:2], 8 - a[2])) for a, b in half]
    write(f"assets/{NS}/models/block/{wood}_fence_inventory.json", {"parent": "minecraft:block/fence_inventory", "textures": textures, "elements": [upright(0), upright(12)] + run})


def generate(lang):
    for wood, w in WOODS.items():
        copied(wood, lang)
        for name, rows in w["art"]().items(): picture(f"assets/{NS}/textures/block/{name}.png", rows)
        door = w["art"](); top, bottom = door[f"{wood}_door_top"], door[f"{wood}_door_bottom"]
        both = top + bottom                             # the item: the door at half size, every second pixel, kept in the middle
        item = [[None] * 16 for _ in range(16)]
        for y in range(16):
            for x in range(8): item[y][x + 4] = both[y * 2 + (1 if y in (0, 15) else 0)][min(15, x * 2 + (1 if x > 3 else 0))]
        picture(f"assets/{NS}/textures/item/{wood}_door.png", item)
        bark(wood, w); thin(wood, w, lang)
        if w["fence"] == "poles": pole_fence(wood)
        else: fences(wood, w["fence"])
        leaf = f"{wood}_leaves"
        write(f"assets/{NS}/models/block/{leaf}.json", {"parent": "minecraft:block/leaves", "textures": {"all": f"{NS}:block/{leaf}"}})
        write(f"assets/{NS}/items/{leaf}.json", {"model": {"type": "minecraft:model", "model": f"{NS}:block/{leaf}", "tints": [{"type": "minecraft:constant", "value": w["leaf"] - (1 << 24)}]}})
        second = f"{wood}_{w['second']}"
        write(f"assets/{NS}/models/block/{second}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"{NS}:block/{second}"}})
        write(f"assets/{NS}/blockstates/{second}.json", {"variants": {"": {"model": f"{NS}:block/{second}"}}})
        write(f"assets/{NS}/items/{second}.json", {"model": {"type": "minecraft:model", "model": f"{NS}:block/{second}"}})
        write(f"data/{NS}/loot_table/blocks/{second}.json", {"type": "minecraft:block", "pools": [{"rolls": 1.0, "conditions": [{"condition": "minecraft:survives_explosion"}], "entries": [{"type": "minecraft:item", "name": f"{NS}:{second}"}]}]})
        write(f"data/{NS}/recipe/{second}.json", {"type": "minecraft:crafting_shaped", "category": "building", "key": {"#": f"{NS}:{wood}_slab"}, "pattern": ["#", "#"], "result": {"id": f"{NS}:{second}", "count": 1}})
        add_tag("data/minecraft/tags/block/mineable/axe.json", [f"{NS}:{second}"])
        lang[f"block.{NS}.{second}"] = second.replace("_", " ").title()
