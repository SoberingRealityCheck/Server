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
                   "bark": ["aspen_log", "aspen_log_eye", "aspen_log_brow"], "rare": "aspen_log_carved",
                   "thin": [("aspen_thin", 6), ("aspen_thin_eye", 2), ("aspen_thin_brow", 3)], "fence": "poles"}}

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
    sides = [("a", [b[0], b[1], b[0], b[2]], 6), ("b", [b[2], b[0], b[0], b[1]], 5), ("c", [b[0], b[0], b[2], b[0]], 5), ("rare", [w["rare"], b[0], b[2], b[0]], 0)]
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
    tex = {"side": f"{NS}:block/{wood}_log_eye", "rail": f"{NS}:block/stripped_{wood}_log", "top": f"{NS}:block/stripped_{wood}_log_top", "particle": f"{NS}:block/{wood}_log"}
    base = {"parent": "minecraft:block/block", "textures": tex}
    post = [box((6, 0, 6), (10, 16, 10), "#side", "#top")]
    write(f"assets/{NS}/models/block/{wood}_fence_post.json", {**base, "elements": post})
    rail = lambda z0, z1: {"from": [9, 10, z0], "to": [10, 11.5, z1], "faces": {f: {"uv": [0, 4, 8, 5.5], "texture": "#rail"} for f in ("east", "west", "up", "down")}}
    looks = [[(7, 14.5), (6.8, 16), (7.2, 13)], [(7.2, 16), (7, 13.5), (6.8, 15)], [(6.8, 12.5), (7.1, 14), (7, 15.5)], [(7, 15.5), (7.2, 14.5), (6.8, 12)]]
    for n, poles in enumerate(looks):
        write(f"assets/{NS}/models/block/{wood}_fence_side_{n}.json", {**base, "elements": [
            box((x, 0, k * 2 + .1), (x + 1.8, top, k * 2 + 1.9), "#side", "#top") for k, (x, top) in enumerate(poles)] + [rail(0, 6)]})
    write(f"assets/{NS}/blockstates/{wood}_fence.json", {"multipart": [{"apply": {"model": f"{NS}:block/{wood}_fence_post"}}] + [
        {"when": {d: "true"}, "apply": [{"model": f"{NS}:block/{wood}_fence_side_{n}", **turn} for n in range(len(looks))]} for d, turn in DIRS.items()]})
    write(f"assets/{NS}/models/block/{wood}_fence_inventory.json", {"parent": "minecraft:block/fence_inventory", "textures": tex, "elements": [
        box((6, 0, 0), (10, 16, 4), "#side", "#top"), box((6, 0, 12), (10, 16, 16), "#side", "#top")] + [
        box((x, 0, 4 + k * 2 + .1), (x + 1.8, top, 4 + k * 2 + 1.9), "#side", "#top") for k, (x, top) in enumerate(looks[0] + looks[1][:1])] + [rail(4, 12)]})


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
