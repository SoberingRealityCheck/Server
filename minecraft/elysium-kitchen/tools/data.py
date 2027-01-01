#!/usr/bin/env python3
"""Writes larder.json, signatures.json, lessons.json, recipes, tags, names, models and textures of elysium_kitchen.

usage: data.py MATCHA_RESOURCE_PACK.zip CLIENT.jar MODS_FOLDER      (the jars and the pack are only read for colors and art)

The pictures are Matcha's own, taken apart: the bowl, jar or dough stays as it is, and the food in it is split into three grey
layers that the game tints with the colors of what went in (Method.tints).
"""
import collections, colorsys, io, json, pathlib, sys, zipfile
import yaml
from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
RES = HERE.parent / "src/main/resources"
ID = "elysium_kitchen"
A = RES / f"assets/{ID}"
TITLES = {"stew": "Stew", "skewer": "Skewer", "flatbread": "Filled Flatbread", "trail_cake": "Trail Cake", "preserve": "Preserve", "tea": "Blended Tea",
          "raw_skewer": "Raw Skewer", "snake_meat": "Snake Meat", "cooked_snake_meat": "Cooked Snake Meat"}
TOOLTIPS = {"flavor": "Flavor: %s", "cleansing": "Cleansing", "roast": "Cook over a fire"}
VESSEL = {"stew": "minecraft:bowl", "skewer": "minecraft:stick", "flatbread": "minecraft:bread", "preserve": "minecraft:glass_bottle", "tea": "minecraft:potion",
          "trail_cake": ["minecraft:sugar", "minecraft:honey_bottle"]}
MEAT = ["deer", "elk", "pronghorn", "rabbit", "goat", "snake", "lizard", "duck", "turkey", "cow", "pig", "boar", "chicken", "sheep", "trout", "catfish", "bass", "salmon", "cod"]
GRAIN = ["Achnatherum", "Leymus", "Sporobolus", "Avena", "Panicum", "Hesperostipa"]
# What the recipe book shows for a way of cooking, and what has to be recorded first ("*" is anything at all).
METHODS = {
    "stew": (["#hearty", "#garden", "#garden"], [["*"]]),
    "skewer": (["#roast", "#garden"], [MEAT]),
    "flatbread": (["#hearty", "#garden"], [["*"]]),
    "trail_cake": (["#kind/nut", "#kind/fruit"], [["Pinus", "Quercus", *GRAIN]]),
    "preserve": (["#kind/fruit", "#kind/fruit"], [["Opuntia", "Juniperus", "Vaccinium", "Rubus", "Gaylussacia", "Berberis"]]),
    "tea": (["#kind/herb", "#steep"], [["Artemisia", "Ephedra", "Juniperus", "Salvia", "Monarda", "Echinacea", "Chamerion"]]),
}
HEARTY = ("meat", "fish", "egg", "mushroom", "starch")


def dump(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


class Art:
    def __init__(self, pack, client, mods):
        self.zips = [zipfile.ZipFile(pack), zipfile.ZipFile(client), *map(zipfile.ZipFile, sorted(pathlib.Path(mods).glob("*.jar")))]
        self.names = [set(z.namelist()) for z in self.zips]

    def get(self, item):
        ns, name = item.split(":")
        own = HERE.parents[1] / f"elysium-forage/src/main/resources/assets/{ns}/textures/item/{name}.png"
        if own.exists(): return Image.open(own).convert("RGBA")
        path = f"assets/{ns}/textures/item/{name}.png"
        for z, names in zip(self.zips, self.names):
            if path in names:
                im = Image.open(io.BytesIO(z.read(path))).convert("RGBA")
                return im.crop((0, 0, 16, 16))
        sys.exit(f"larder.yaml: no texture for {item}, give it a tint")


def main_color(im):
    """The color a picture is remembered by: its more vivid pixels, lightened so that shading has room."""
    px = [p for p in (im.getpixel((x, y)) for x in range(16) for y in range(16)) if p[3] > 128]
    px.sort(key=lambda p: -(max(p[:3]) - min(p[:3])) * max(p[:3]))
    px = px[:max(4, len(px) // 3)]
    h, l, s = colorsys.rgb_to_hls(*(sum(p[i] for p in px) / len(px) / 255 for i in range(3)))
    return "#" + "".join(f"{round(c * 255):02x}" for c in colorsys.hls_to_rgb(h, min(0.68, l * 1.2), s))


def grey(pixels, part):
    """These pixels as one grey layer, brightest at white, never so dark that the tint is lost."""
    im = Image.new("RGBA", (16, 16))
    lum = {xy: sum(pixels[xy][:3]) / 765 for xy in part}
    top = max(lum.values(), default=1) or 1
    for xy, l in lum.items(): im.putpixel(xy, (*[round(255 * (0.42 + 0.58 * l / top))] * 3, 255))
    return im


def layers(im, fixed):
    """Splits a picture into what stays and three layers of food: most of it, its brightest pieces and its darkest flecks."""
    px = {(x, y): im.getpixel((x, y)) for x in range(16) for y in range(16) if im.getpixel((x, y))[3] > 60}
    stay = Image.new("RGBA", (16, 16))
    food = [xy for xy in px if not fixed(xy, px[xy])]
    for xy in px:
        if xy not in food: stay.putpixel(xy, px[xy])
    # By hue and light together: neighbors of one color in the original stay one piece.
    colors = collections.Counter(px[xy][:3] for xy in food)
    order = sorted(colors, key=lambda c: (colorsys.rgb_to_hsv(*(v / 255 for v in c))[0], sum(c)))
    total, run, group = len(food), 0, {}
    for c in order:
        group[c] = 0 if run < total * 0.5 else 1 if run < total * 0.78 else 2
        run += colors[c]
    return [stay] + [grey(px, [xy for xy in food if group[px[xy][:3]] == i]) for i in range(3)]


def common(art, names):
    """Whether a pixel is the same in all of these pictures: the vessel they share."""
    ims = [art.get(f"matcha:{n}") for n in names]
    return lambda xy, c: sum(im.getpixel(xy) == c for im in ims) >= len(ims) - 1


def cake(im):
    """The cookie keeps its crumb. What was chocolate is three colors by turns, each piece a little larger than it was."""
    dark = lambda p: p[3] and sum(p[:3]) < 200
    inside = lambda x, y: all(im.getpixel((x + i, y + j))[3] for i, j in ((0, 1), (1, 0), (0, -1), (-1, 0)))
    chips = [(x, y) for y in range(1, 15) for x in range(1, 15) if dark(im.getpixel((x, y))) and inside(x, y)]
    out, done = [im.copy()] + [Image.new("RGBA", (16, 16)) for _ in range(3)], set()
    for i, (x, y) in enumerate(chips):
        for xy, l in (((x, y), 255), ((x + 1, y), 225), ((x, y + 1), 190)):
            if xy not in done and inside(*xy): out[1 + i % 3].putpixel(xy, (l, l, l, 255)); done.add(xy)
    return out


def skewer(art):
    """Three chunks on the game's own stick."""
    stay, body, piece, fleck = (Image.new("RGBA", (16, 16)) for _ in range(4))
    for i in range(1, 15):
        stay.putpixel((i, 15 - i), (0x89, 0x67, 0x27, 255))
        if i < 14: stay.putpixel((i + 1, 15 - i), (0x49, 0x36, 0x15, 255))
    shade = ["..ww.", ".wmmd", "wmmmd", "mmmdd", ".ddd."]
    tone = {"w": 255, "m": 205, "d": 140}
    for im, (x0, y0) in ((body, (2, 9)), (piece, (5, 5)), (fleck, (9, 2))):
        for y, row in enumerate(shade):
            for x, ch in enumerate(row):
                if ch in tone: im.putpixel((x0 + x, y0 + y), (*[tone[ch]] * 3, 255))
    return [stay, body, piece, fleck]


def recolor(im, ramp, only=lambda c: True):
    """Repaints the matching pixels along a ramp, dark to light, keeping the shading."""
    ramp = [tuple(bytes.fromhex(c[1:])) for c in ramp]
    px = [(x, y) for x in range(16) for y in range(16) if im.getpixel((x, y))[3] and only(im.getpixel((x, y)))]
    lum = {xy: sum(im.getpixel(xy)[:3]) for xy in px}
    lo, hi = min(lum.values()), max(lum.values())
    out = im.copy()
    for xy, l in lum.items(): out.putpixel(xy, (*ramp[min(len(ramp) - 1, int((l - lo) / max(1, hi - lo) * len(ramp)))], 255))
    return out


def main():
    art = Art(*sys.argv[1:4])
    larder = yaml.safe_load((HERE / "larder.yaml").read_text())
    signs = yaml.safe_load((HERE / "signatures.yaml").read_text())
    words = {e["word"] for e in larder.values()}
    for k, s in signs.items():
        if set(s["words"]) - words: sys.exit(f"{k}: not in the larder: {set(s['words']) - words}")

    dump(RES / f"{ID}/larder.json", {k: {**{f: e[f] for f in ("kind", "word", "halves", "flavor") if f in e},
                                         "tint": e.get("tint") or main_color(art.get(k))} for k, e in larder.items()})
    steps = collections.defaultdict(list)
    for s in signs.values():
        if ("needs" in s) == ("earned" in s): raise SystemExit(f"{s['name']}: give it either needs or earned")
        for eco, at in s.get("earned", {}).items(): steps[eco].append(at)
    for eco, at in steps.items():
        if sorted(at) != [50, 75, 100]: raise SystemExit(f"region {eco}: one dish each at 50, 75 and 100, not {sorted(at)}")

    words = json.loads(art.zips[0].read("assets/minecraft/lang/en_us.json"))
    dump(RES / f"{ID}/names.json", {k: v for k, v in words.items() if k.startswith(("item.kleispack.", "item.minecraft.")) and k.count(".") == 2})

    # Tags for the recipe book. Items that only a model tells apart can't be in one; they work all the same.
    tags = collections.defaultdict(list)
    def slug(word): return word.lower().replace(" ", "_")
    for k, e in larder.items():
        if k.startswith("matcha:"): k = {"matcha:nopales": "minecraft:green_dye"}.get(k)
        if k is None: continue
        both = [e["raw"], k] if "raw" in e else [k]
        tags["word/" + slug(e["word"])].append(k)
        tags["roast/" + slug(e["word"])] += both
        tags["kind/" + e["kind"]].append(k)
        if e["kind"] in HEARTY: tags["hearty"].append(k)
        if e["kind"] in ("meat", "fish", "mushroom"): tags["roast"] += both
        if e["kind"] in ("nut", "fruit", "vegetable", "herb", "starch"): tags["garden"].append(k)
        if e["kind"] in ("fruit", "flower"): tags["steep"].append(k)
    for name, items in tags.items():
        dump(RES / f"data/{ID}/tags/item/{name}.json", {"values": [i if i.startswith("minecraft:") else {"id": i, "required": False} for i in items]})

    R = RES / "data/minecraft/recipe/zz_kitchen"        # last in the order of ids, so every other recipe comes first
    lessons = {}
    tint = {e["word"]: json.loads((RES / f"{ID}/larder.json").read_text())[k]["tint"] for k, e in larder.items()}
    def look(sign):       # how the recipe book shows a named dish
        if not sign: return {}
        colors = [int(tint[w][1:], 16) for w in (signs[sign]["words"] * 3)[:3]]
        return {"components": {"minecraft:item_name": {"text": signs[sign]["name"]}, "minecraft:custom_model_data": {"colors": colors}}}
    dump(RES / f"{ID}/signatures.json", {k: {**{f: s[f] for f in ("name", "method", "words", "earned") if f in s}, "colors": look(k)["components"]["minecraft:custom_model_data"]["colors"]} for k, s in signs.items()})
    dish = lambda method, shown, sign="": {"type": f"{ID}:dish", "method": method, "vessel": VESSEL[method], "shown": shown, **({"signature": sign} if sign else {}),
                                           "result": {"id": f"{ID}:{method}", "count": 3 if method == "trail_cake" else 1, **look(sign)}}
    for m, (shown, needs) in METHODS.items():
        dump(R / f"{m}.json", dish(m, ["#" + ID + ":" + s[1:] for s in shown]))
        lessons[f"minecraft:zz_kitchen/{m}"] = needs
    for k, s in signs.items():
        least = {"stew": 3, "tea": 2, "skewer": 2, "flatbread": 2, "trail_cake": 2, "preserve": 2}[s["method"]]
        w = s["words"] + s["words"][-1:] * (least - len(s["words"]))
        dump(R / f"dish/{k}.json", dish(s["method"], [f"#{ID}:{'roast' if s['method'] == 'skewer' else 'word'}/{slug(x)}" for x in w], k))
        if "needs" in s: lessons[f"minecraft:zz_kitchen/dish/{k}"] = s["needs"]
    flour = {"id": "minecraft:enderman_spawn_egg", "count": 1, "components": {"!minecraft:entity_data": {}, "minecraft:custom_data": {"version": 1}}}
    dump(R.parent / "flour_from_wild_grain.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "ingredients": ["elysium_forage:wild_grain"] * 3, "result": flour})
    lessons["minecraft:flour_from_wild_grain"] = [[*GRAIN]]
    dump(RES / f"{ID}/lessons.json", lessons)
    dump(RES / f"data/{ID}/advancement/held_back.json", {"criteria": {"never": {"trigger": "minecraft:impossible"}}, "rewards": {"recipes": [*lessons, *(f"minecraft:zz_kitchen/dish/{k}" for k, s in signs.items() if "earned" in s)]}})

    for kind, time in (("campfire", 300), ("oven", 200), ("smoker", 100)):
        dump(RES / f"data/{ID}/recipe/skewer_{kind}.json", {"type": f"{ID}:roast_{kind}", "category": "food", "cookingtime": time, "experience": 0.35,
                                                            "ingredient": f"{ID}:raw_skewer", "result": {"id": f"{ID}:skewer"}})
        dump(RES / f"data/{ID}/recipe/snake_{kind}.json", {"type": "minecraft:" + {"campfire": "campfire_cooking", "oven": "smelting", "smoker": "smoking"}[kind], "category": "food",
                                                           "cookingtime": time, "experience": 0.35, "ingredient": f"{ID}:snake_meat", "result": {"id": f"{ID}:cooked_snake_meat"}})

    # ---- pictures
    bowl = common(art, ["bokguk", "ramen", "green_curry", "oatmeal"])
    glass = lambda xy, c: c[2] > c[0] + 8 and c[2] > 110
    pictures = {
        "stew": layers(art.get("matcha:bokguk"), bowl),
        "preserve": layers(art.get("matcha:pumpkin_jam"), lambda xy, c: c[0] < c[2] + 40),
        "tea": layers(art.get("matcha:honey_ginger_tea"), glass),
        "flatbread": layers(art.get("matcha:sweet_berry_danish"), lambda xy, c: not (c[0] > 90 and c[2] > c[1] - 4)),
        "trail_cake": cake(art.get("matcha:chocolate_chip_cookie")),
        "skewer": skewer(art), "raw_skewer": skewer(art)}
    defaults = [0xc08a4a, 0xa8553a, 0x6f9a3c]
    for name, ims in pictures.items():
        for i, im in enumerate(ims):
            p = A / f"textures/item/{name}_{i}.png"
            p.parent.mkdir(parents=True, exist_ok=True)
            im.save(p)
        dump(A / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {f"layer{i}": f"{ID}:item/{name}_{i}" for i in range(4)}})
        dump(A / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{name}", "tints": [
            {"type": "minecraft:constant", "value": 0xffffff}, *[{"type": "minecraft:custom_model_data", "index": i, "default": d} for i, d in enumerate(defaults)]]}})
    for name, ramp in (("snake_meat", ["#5b2430", "#8c3d4a", "#b9606a", "#dd8f90", "#f2bcb4"]), ("cooked_snake_meat", ["#4a2413", "#7a4020", "#a8633a", "#c98a5c", "#e6b98a"])):
        recolor(art.get("naturalist:lizard_tail"), ramp).save(A / f"textures/item/{name}.png")
        dump(A / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{ID}:item/{name}"}})
        dump(A / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{name}"}})
    dump(A / "lang/en_us.json", {**{f"item.{ID}.{k}": v for k, v in TITLES.items()}, **{f"tooltip.{ID}.{k}": v for k, v in TOOLTIPS.items()}})
    print(f"{len(larder)} ingredients, {len(METHODS)} ways to cook, {len(signs)} named dishes")


if __name__ == "__main__":
    main()
