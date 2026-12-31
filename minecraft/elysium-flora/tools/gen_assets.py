"""Write elysium_flora's generated resources: blockstates, models, item definitions, lang, loot tables,
recipes, tags and the test tree features. Run from anywhere; it writes into ../src/main/resources.

Everything for a wood comes from its full log, vanilla's or a flora mod's: textures are the log's own side and top (cropped by UV),
so resource packs that retexture logs also retexture thin logs. Edit this script, not the JSON it writes.

    python3 tools/gen_assets.py
"""
import json
import math
import random
import struct
import zlib
import shutil
from pathlib import Path

import own_woods

NS = "elysium_flora"
RES = Path(__file__).resolve().parent.parent / "src" / "main" / "resources"

# (wood, planks). Same order as ElysiumFlora.WOODS. No pale oak.
WOODS = [("oak", "oak_planks"), ("spruce", "spruce_planks"), ("birch", "birch_planks"),
         ("jungle", "jungle_planks"), ("acacia", "acacia_planks"), ("dark_oak", "dark_oak_planks"),
         ("mangrove", "mangrove_planks"), ("cherry", "cherry_planks")]

# The same for woods of the flora mods, by mod: ElysiumFlora.MOD_WOODS. The blocks exist only where that mod is loaded, so all
# their data asks for it.
MOD_WOODS = {"biomesoplenty": ["pine", "fir", "willow", "mahogany", "palm", "dead"], "wilderwild": ["maple", "cypress"],
             "terrestria": ["redwood", "hemlock", "yucca_palm"]}

DIRS = ["north", "south", "east", "west", "up", "down"]
OPP = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "down", "down": "up"}

# Arms: 6 px square, 5 px long, from the core (5..11) to the block face. The end shows where the arm holds something
# narrower, such as a lantern; ThinLogBlock.skipRendering leaves it out where two thin logs meet.
ARM_BOX = {
    "north": ([5, 5, 0], [11, 11, 5]), "south": ([5, 5, 11], [11, 11, 16]),
    "west": ([0, 5, 5], [5, 11, 11]), "east": ([11, 5, 5], [16, 11, 11]),
    "down": ([5, 0, 5], [11, 5, 11]), "up": ([5, 11, 5], [11, 16, 11]),
}
# A 6 x 5 strip of bark. The log side texture's grain runs along v; rotate it 90 where the arm runs across v.
STRIP = [5, 0, 11, 5]


def arm_faces(d):
    faces = {d: {"uv": [5, 5, 11, 11], "texture": "#end", "cullface": d}}
    for f in DIRS:
        if f in (d, OPP[d]):
            continue
        face = {"uv": STRIP, "texture": "#side"}
        if d in ("east", "west"):
            face["rotation"] = 90          # every side face of an x arm has u along x
        elif d in ("north", "south") and f in ("east", "west"):
            face["rotation"] = 90          # side faces of a z arm have u along z; top and bottom have v along z
        faces[f] = face
    return faces


def cap(d, texture):
    """One face of the 6 px core, shown when nothing is joined on that side."""
    return {"parent": "minecraft:block/block", "textures": {"particle": "#side"},
            "elements": [{"from": [5, 5, 5], "to": [11, 11, 11],
                          "faces": {d: {"uv": [5, 5, 11, 11], "texture": texture}}}]}


def write(path, obj):
    p = RES / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(obj, indent=2) + "\n")


def templates():
    for d in DIRS:
        write(f"assets/{NS}/models/block/template_thin_log_arm_{d}.json", {
            "parent": "minecraft:block/block", "textures": {"particle": "#side"},
            "elements": [{"from": ARM_BOX[d][0], "to": ARM_BOX[d][1], "faces": arm_faces(d)}]})
        write(f"assets/{NS}/models/block/template_thin_log_cap_{d}_bark.json", cap(d, "#side"))
        write(f"assets/{NS}/models/block/template_thin_log_cap_{d}_end.json", cap(d, "#end"))
    # Inventory and hand: an upright pole.
    write(f"assets/{NS}/models/block/template_thin_log_item.json", {
        "parent": "minecraft:block/block", "textures": {"particle": "#side"},
        "elements": [{"from": [5, 0, 5], "to": [11, 16, 11], "faces": {
            "north": {"uv": [5, 0, 11, 16], "texture": "#side"}, "south": {"uv": [5, 0, 11, 16], "texture": "#side"},
            "east": {"uv": [5, 0, 11, 16], "texture": "#side"}, "west": {"uv": [5, 0, 11, 16], "texture": "#side"},
            "up": {"uv": [5, 5, 11, 11], "texture": "#end"}, "down": {"uv": [5, 5, 11, 11], "texture": "#end"}}}]})


def blockstate(name):
    parts = []
    for d in DIRS:
        parts.append({"when": {d: "true"}, "apply": {"model": f"{NS}:block/{name}_arm_{d}"}})
        # A free face shows end grain when the log runs through it (the tip of a pole or branch), bark otherwise.
        parts.append({"when": {d: "false", OPP[d]: "true"}, "apply": {"model": f"{NS}:block/{name}_cap_{d}_end"}})
        parts.append({"when": {d: "false", OPP[d]: "false"}, "apply": {"model": f"{NS}:block/{name}_cap_{d}_bark"}})
    return {"multipart": parts}


def needs(mod, obj):
    return obj if mod == "minecraft" else {"fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [mod]}], **obj}


def thin_log(log, planks, lang, mod="minecraft"):
    name = f"thin_{log}"
    # Acacia is the grey twig on beeches; its orange end grain shows as bright dots in a crown, so it ends in bark.
    end = log if log == "acacia_log" else f"{log}_top"
    tex = {"side": f"{mod}:block/{log}", "end": f"{mod}:block/{end}"}
    for d in DIRS:
        write(f"assets/{NS}/models/block/{name}_arm_{d}.json",
              {"parent": f"{NS}:block/template_thin_log_arm_{d}", "textures": tex})
        for kind in ("bark", "end"):
            write(f"assets/{NS}/models/block/{name}_cap_{d}_{kind}.json",
                  {"parent": f"{NS}:block/template_thin_log_cap_{d}_{kind}", "textures": tex})
    write(f"assets/{NS}/models/block/{name}_item.json",
          {"parent": f"{NS}:block/template_thin_log_item", "textures": tex})
    write(f"assets/{NS}/blockstates/{name}.json", blockstate(name))
    write(f"assets/{NS}/items/{name}.json",
          {"model": {"type": "minecraft:model", "model": f"{NS}:block/{name}_item"}})
    lang[f"block.{NS}.{name}"] = "Thin " + log.replace("_", " ").title()

    write(f"data/{NS}/loot_table/blocks/{name}.json", needs(mod, {
        "type": "minecraft:block", "random_sequence": f"{NS}:blocks/{name}",
        "pools": [{"rolls": 1.0, "bonus_rolls": 0.0, "conditions": [{"condition": "minecraft:survives_explosion"}],
                   "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}]}]}))

    # 1:1 both ways, side by side: one alone makes planks, and Matcha turns two stacked logs into sticks.
    write(f"data/{NS}/recipe/{name}_from_{log}.json", needs(mod, {
        "type": "minecraft:crafting_shaped", "category": "building", "group": "thin_logs",
        "key": {"#": f"{mod}:{log}"}, "pattern": ["##"], "result": {"id": f"{NS}:{name}", "count": 2}}))
    write(f"data/{NS}/recipe/{log}_from_{name}.json", needs(mod, {
        "type": "minecraft:crafting_shaped", "category": "building", "group": "thin_logs",
        "key": {"#": f"{NS}:{name}"}, "pattern": ["##"], "result": {"id": f"{mod}:{log}", "count": 2}}))
    # Same planks as a full log.
    write(f"data/{NS}/recipe/{planks}_from_{name}.json", needs(mod, {
        "type": "minecraft:crafting_shapeless", "category": "building", "group": "planks",
        "ingredients": [f"{NS}:{name}"], "result": {"id": f"{mod}:{planks}", "count": 4}}))
    return f"{NS}:{name}" if mod == "minecraft" else {"id": f"{NS}:{name}", "required": False}


def tags(ids):
    # Block #logs: leaves next to a thin log do not decay, axes mine it fast, and full logs join it.
    for t in ("logs", "logs_that_burn"):
        write(f"data/minecraft/tags/block/{t}.json", {"replace": False, "values": ids})
        # Item #logs and #logs_that_burn: fuel and charcoal. Not #oak_logs etc., which would add a planks recipe.
        write(f"data/minecraft/tags/item/{t}.json", {"replace": False, "values": ids})
    write("data/minecraft/tags/block/mineable/axe.json", {"replace": False, "values": ids})
    # What a thin log reaches out to (ThinLogBlock.attaches knows lanterns, torches, chains, signs and buttons by class).
    for t, values in {
        "stands_on_thin_logs": ["#minecraft:candles", "#minecraft:flower_pots", "#minecraft:wool_carpets",
                                "#minecraft:pressure_plates"],
        "hangs_from_thin_logs": ["#minecraft:ceiling_hanging_signs", "minecraft:spore_blossom"],
        "not_joined_by_thin_logs": ["#minecraft:substrate_overworld", "#minecraft:dirt", "#minecraft:sand", "#minecraft:leaves", "minecraft:gravel",
                                    "minecraft:clay", "minecraft:farmland", "minecraft:dirt_path", "minecraft:snow_block",
                                    "minecraft:powder_snow"],
    }.items():
        write(f"data/{NS}/tags/block/{t}.json", {"replace": False, "values": values})


# --- maple leaves ----------------------------------------------------------------------------------
def maple_texture(seed):
    """Small five-pointed maple leaves lying over one another, sky between them. Grey: the atlas tints it by region and season, and
    its mean is that of vanilla's oak leaves, so maples are as bright as oaks under the same colour."""
    rng = random.Random(seed)
    shape = ["..#..", "#.#.#", ".###.", "#####", "..#.."]
    img = [[None] * 16 for _ in range(16)]
    for shade in [.58] * 6 + [.8] * 4 + [1.0] * 4 + [1.25] * 3:                # deep leaves first, sunlit ones on top
        ox, oy, turn = rng.randrange(16), rng.randrange(16), rng.randrange(4)
        for y in range(5):
            for x in range(5):
                a, b = x, y
                for _ in range(turn): a, b = b, 4 - a
                if shape[b][a] == "#": img[(oy + y) % 16][(ox + x) % 16] = shade * (.8 if a == 2 and b > 1 else 1) * rng.uniform(.95, 1.05)
    lit = [v for row in img for v in row if v is not None]; k = .566 * 255 / (sum(lit) / len(lit))
    return [[(0, 0, 0, 0) if v is None else (min(255, round(v * k)),) * 3 + (255,) for v in row] for row in img]


def maple_leaves(name, seed, lang):
    """Maple leaves that take a colour; red maples have their own, to turn red beside sugar maples' gold. Both flora mods' maples are red, orange or yellow all year."""
    png(f"assets/{NS}/textures/block/{name}.png", maple_texture(seed))
    write(f"assets/{NS}/models/block/{name}.json", {"parent": "minecraft:block/leaves", "textures": {"all": f"{NS}:block/{name}"}})
    write(f"assets/{NS}/blockstates/{name}.json", {"variants": {"": {"model": f"{NS}:block/{name}"}}})
    write(f"assets/{NS}/items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{NS}:block/{name}",
                                                       "tints": [{"type": "minecraft:constant", "value": 0x5E8A3A - (1 << 24)}]}})
    lang[f"block.{NS}.{name}"] = name.replace("_", " ").title()
    whole = {"condition": "minecraft:any_of", "terms": [
        {"condition": "minecraft:match_tool", "predicate": {"items": "minecraft:shears"}},
        {"condition": "minecraft:match_tool", "predicate": {"predicates": {"minecraft:enchantments": [{"enchantments": "minecraft:silk_touch", "levels": {"min": 1}}]}}}]}
    by_fortune = lambda chances: {"condition": "minecraft:table_bonus", "enchantment": "minecraft:fortune", "chances": chances}
    broken = {"condition": "minecraft:inverted", "term": whole}
    write(f"data/{NS}/loot_table/blocks/{name}.json", needs("wilderwild", {"type": "minecraft:block", "random_sequence": f"{NS}:blocks/{name}", "pools": [
        {"rolls": 1.0, "bonus_rolls": 0.0, "conditions": [whole], "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}]},
        {"rolls": 1.0, "bonus_rolls": 0.0, "conditions": [broken, {"condition": "minecraft:survives_explosion"}, by_fortune([.05, .0625, .083333336, .1])],
         "entries": [{"type": "minecraft:item", "name": f"wilderwild:{c}_maple_sapling"} for c in ("red", "orange", "yellow")]},
        {"rolls": 1.0, "bonus_rolls": 0.0, "conditions": [broken, by_fortune([.02, .022222223, .025, .033333335, .1])],
         "entries": [{"type": "minecraft:item", "name": "minecraft:stick", "functions": [
             {"function": "minecraft:set_count", "add": False, "count": {"type": "minecraft:uniform", "min": 1.0, "max": 2.0}}, {"function": "minecraft:explosion_decay"}]}]}]}))


# --- sagebrush ----------------------------------------------------------------------------------
def png(path, pixels):
    """An RGBA PNG from rows of (r, g, b, a), with the standard library only."""
    def chunk(tag, data): return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))
    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in pixels)
    p = RES / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(pixels[0]), len(pixels), 8, 6, 0, 0, 0))
                  + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def sage_texture(seed):
    """Woody stems fanning from the ground under a ragged dome of small silver grey-green leaves."""
    rng = random.Random(seed)
    img = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    wood = [(92, 78, 64, 255), (116, 100, 82, 255)]
    for top in (2, 5, 8, 11, 13):                       # stems, from the root at the bottom centre
        for y in range(15, 7, -1):
            x = round(7.5 + (top - 7.5) * (15 - y) / 7)
            img[y][x] = wood[(x + y) % 2]
    leaf = [(82, 85, 58, 255), (106, 110, 76, 255), (130, 134, 95, 255), (156, 159, 118, 255)]     # as red as it is green, like the photos (Jemez, Steens Mountain)
    clumps = [(3, 10, 3), (12, 10, 3), (7, 7, 4), (10, 6, 3), (4, 6, 2), (8, 11, 3), (13, 8, 2), (2, 12, 2)]
    for cx, cy, r in clumps:
        for y in range(16):
            for x in range(16):
                if (x - cx) ** 2 + (y - cy) ** 2 <= r * r and rng.random() < .72:
                    light = 2 - (y - cy) / r * 1.3 + rng.uniform(-.8, .8)      # sunlit on top
                    img[y][x] = leaf[max(0, min(3, int(light)))]
    return img


def rabbit_texture(seed):
    """A tight mound of thin upright twigs. The atlas tints it by season (variants/db/seasons/species_phenology.yaml): green in
    summer, gold in bloom, straw after. The tips take the tint as it is, the foot is darker and stays greener."""
    rng = random.Random(seed * 7)
    img = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    twig = [(118, 134, 104, 255), (160, 178, 146, 255), (206, 216, 192, 255), (244, 246, 236, 255)]
    for _ in range(30):
        lean = rng.uniform(-1, 1); root = 7.5 + lean * 1.6; length = rng.uniform(6.5, 13.5) * (1 - .25 * lean * lean)
        for k in range(int(length)):
            x, y = round(root + lean * k * .62), 15 - k
            if 0 <= x < 16 and y >= 0: img[y][x] = twig[max(0, min(3, int(k / 13 * 3.2 + rng.uniform(-.5, 1.1))))]
        if rng.random() < .16 and 0 <= x < 16 and y >= 0: img[y][x] = (255, 255, 250, 255)
    return img


def palmetto_texture(seed):
    """One saw palmetto fan: a bare stalk, then stiff blades spreading from its tip with sky between them."""
    rng = random.Random(seed * 13)
    img = [[(0, 0, 0, 0)] * 32 for _ in range(32)]
    green = [(68, 92, 52, 255), (90, 118, 66, 255), (115, 143, 82, 255), (143, 164, 98, 255)]
    dry = (168, 148, 92, 255)
    def put(x, y, c):
        if 0 <= round(x) < 32 and 0 <= round(y) < 32: img[round(y)][round(x)] = c
    hub = 20 + rng.randint(-1, 1)
    for y in range(hub, 32):
        put(15, y, (104, 112, 62, 255)); put(16, y, (128, 134, 76, 255))
    blades = 13
    for i in range(blades):
        a = math.radians(-105 + 210 * i / (blades - 1) + rng.uniform(-5, 5))
        length = rng.uniform(14, 19) - 3 * abs(a) / 1.9
        shade, old = rng.randint(1, 2), rng.random() < .12
        for k in range(int(length * 2)):
            t = k / (length * 2)
            x = 15.5 + math.sin(a) * length * t
            y = hub - math.cos(a) * length * t + 2.5 * t * t * abs(math.sin(a))      # the side blades sag
            c = dry if old and t > .55 else green[min(3, max(0, shade + (1 if t > .7 else -1 if t < .3 else 0)))]
            put(x, y, c)
            if .12 < t < .68: put(x + math.cos(a), y + math.sin(a), green[shade - 1])   # blades are widest in the middle
    return img


def palmetto():
    """A clump of fans leaning outward from one foot, about two blocks across: planes that reach past their own block."""
    def fan(a, b, faces, axis=None, angle=0, origin=(8, 0, 8)):
        e = {"from": a, "to": b, "shade": False, "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#fan"} for f in faces}}
        if axis: e["rotation"] = {"origin": list(origin), "axis": axis, "angle": angle}
        return e
    ns, we = ("north", "south"), ("west", "east")
    layouts = [
        [fan([-6, 0, 6], [18, 22, 6], ns, "x", -22.5), fan([0, 0, 11], [22, 19, 11], ns, "x", 45), fan([5, 0, -3], [5, 20, 19], we, "z", 22.5),
         fan([12, 0, -4], [12, 17, 16], we, "z", -45), fan([-3, 0, 8], [19, 24, 8], ns, "y", 45)],
        [fan([-3, 0, 4], [21, 18, 4], ns, "x", -45), fan([-5, 0, 10], [17, 23, 10], ns, "x", 22.5), fan([4, 0, -2], [4, 18, 18], we, "z", 45),
         fan([11, 0, -2], [11, 22, 20], we, "z", -22.5), fan([-2, 0, 8], [18, 21, 8], ns, "y", -45)],
    ]
    for elements in layouts:                    # waist to chest high over the tall grass; the game allows -16 to 32
        for e in elements:
            for end in ("from", "to"):
                x, y, z = e[end]
                e[end] = [round(max(-16, min(32, 8 + (x - 8) * 1.4)), 2), round(min(32, y * 1.35), 2), round(max(-16, min(32, 8 + (z - 8) * 1.4)), 2)]
    variants = []
    for i, elements in enumerate(layouts):
        png(f"assets/{NS}/textures/block/palmetto_{i}.png", palmetto_texture(i + 1))
        write(f"assets/{NS}/models/block/palmetto_{i}.json", {"ambientocclusion": False,
              "textures": {"fan": f"{NS}:block/palmetto_{i}", "particle": f"{NS}:block/palmetto_{i}"}, "elements": elements})
        variants += [{"model": f"{NS}:block/palmetto_{i}", **({"y": y} if y else {})} for y in (0, 90, 180, 270)]
    write(f"assets/{NS}/blockstates/palmetto.json", {"variants": {"": variants}})


def red_earth_texture(seed):
    """Fine orange-red desert soil: soft wrapping mottles, a little grit, a few pale and dark crumbs."""
    rng = random.Random(seed)
    waves = [(rng.randint(-2, 2), rng.randint(1, 3), rng.uniform(0, 6.28)) for _ in range(5)]      # whole waves, so it tiles
    img = []
    for y in range(16):
        row = []
        for x in range(16):
            k = sum(math.sin((a * x + b * y) * math.pi / 8 + p) for a, b, p in waves) * 2.6 + rng.uniform(-9, 9)
            r = rng.random()
            if r < .05: k += 18
            elif r > .94: k -= 22
            row.append(tuple(max(0, min(255, round(c + k * s))) for c, s in ((161, 1), (93, .8), (59, .65))) + (255,))
        img.append(row)
    return img


def red_rock_texture(seed):
    """Fine-grained red sandstone, the colour of the Jemez cliffs: faint level bedding lines that waver, little contrast."""
    rng = random.Random(seed)
    lines = [rng.gauss(0, 5) for _ in range(16)]
    waves = [(rng.choice((-1, 1)), rng.randint(1, 2), rng.uniform(0, 6.28)) for _ in range(3)]
    p = rng.uniform(0, 6.28)
    img = []
    for y in range(16):
        row = []
        for x in range(16):
            bed = lines[(y + round(.7 * math.sin(x * math.pi / 8 + p))) % 16]
            k = bed + sum(math.sin((a * x + b * y) * math.pi / 8 + q) for a, b, q in waves) * 1.6 + rng.uniform(-4, 4)
            row.append(tuple(max(0, min(255, round(c + k * s))) for c, s in ((164, 1), (82, .75), (57, .6))) + (255,))
        img.append(row)
    return img


def desert_earth_texture(seed, base=(150, 130, 105), stones=(15, 21)):
    """Tan gravelly desert floor: pale soil under a loose scatter of small stones, each lit from one side."""
    rng = random.Random(seed)
    waves = [(rng.randint(-2, 2), rng.randint(1, 3), rng.uniform(0, 6.28)) for _ in range(4)]      # whole waves, so it tiles
    k = [[sum(math.sin((a * x + b * y) * math.pi / 8 + p) for a, b, p in waves) * 1.8 + rng.uniform(-6, 6) for x in range(16)] for y in range(16)]
    for _ in range(rng.randint(*stones)):
        x, y, wide, tone = rng.randrange(16), rng.randrange(16), rng.random() < .45, rng.uniform(-14, 16)
        for dx in range(1 + wide):
            k[y][(x + dx) % 16] = tone + 9
            k[(y + 1) % 16][(x + dx) % 16] = tone - 17
    return [[tuple(max(0, min(255, round(c + v * s))) for c, s in zip(base, (1, .95, .85))) + (255,) for v in row] for row in k]


def stony_desert_texture(seed): return desert_earth_texture(seed, (126, 107, 86), (22, 30))       # brown Sonoran slopes


def granite_sand_texture(seed):
    """Rotted granite: pale grey grit, the floor of Baja's boulder fields."""
    rng = random.Random(seed)
    k = [[rng.uniform(-8, 8) + (13 if rng.random() < .1 else -20 if rng.random() < .08 else 0) for x in range(16)] for y in range(16)]
    return [[tuple(max(0, min(255, round(c + v * s))) for c, s in ((184, 1), (174, 1), (152, .95))) + (255,) for v in row] for row in k]


def pale_granite_texture(seed): return weathered_granite_texture(seed, (178, 172, 156), .4)


def weathered_granite_texture(seed, base=(176, 157, 132), rust=1.0):
    """Desert granite: tan, coarse-grained, with pale feldspar, a few dark mica flecks and a soft rusty bloom."""
    rng = random.Random(seed)
    waves = [(rng.randint(-1, 1), rng.randint(1, 2), rng.uniform(0, 6.28)) for _ in range(3)]      # whole waves, so it tiles
    img = []
    for y in range(16):
        row = []
        for x in range(16):
            bloom = sum(math.sin((a * x + b * y) * math.pi / 8 + p) for a, b, p in waves)
            k, r = bloom * 1.5 + rng.uniform(-6, 6), rng.random()
            if r < .13: k += 15
            elif r > .93: k -= 30
            row.append(tuple(max(0, min(255, round(c + k * s + bloom * w))) for c, s, w in zip(base, (1, 1, 1), (rust, 0, -1.5 * rust))) + (255,))
        img.append(row)
    return img


def salt_crust_texture(seed):
    """Dried salt: off-white plates between raised, slightly brighter rims, with a little tan dust."""
    rng = random.Random(seed)
    seeds = [(rng.uniform(0, 16), rng.uniform(0, 16), rng.uniform(-5, 4)) for _ in range(5)]
    img = []
    for y in range(16):
        row = []
        for x in range(16):
            near = sorted((min(abs(x - a), 16 - abs(x - a)) ** 2 + min(abs(y - b), 16 - abs(y - b)) ** 2, t) for a, b, t in seeds)
            rim = near[1][0] ** .5 - near[0][0] ** .5 < .9
            k = (6 if rim else near[0][1]) + rng.uniform(-3, 3) - (12 if rng.random() < .06 else 0)
            row.append(tuple(max(0, min(255, round(c + k * s))) for c, s in ((222, 1), (209, 1.1), (187, 1.3))) + (255,))
        img.append(row)
    return img


GROUND_TAGS = {}


def ground(n, texture, seed, count, tags):
    """A full block of soil or rock with a few textures, turned at random, that drops itself."""
    variants = []
    for i in range(count):
        png(f"assets/{NS}/textures/block/{n}_{i}.png", texture(seed + i))
        write(f"assets/{NS}/models/block/{n}_{i}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"{NS}:block/{n}_{i}"}})
        variants += [{"model": f"{NS}:block/{n}_{i}", **({"y": y} if y else {})} for y in (0, 90, 180, 270)]
    write(f"assets/{NS}/blockstates/{n}.json", {"variants": {"": variants}})
    write(f"assets/{NS}/items/{n}.json", {"model": {"type": "minecraft:model", "model": f"{NS}:block/{n}_0"}})
    write(f"data/{NS}/loot_table/blocks/{n}.json", {
        "type": "minecraft:block", "random_sequence": f"{NS}:blocks/{n}",
        "pools": [{"rolls": 1.0, "entries": [{"type": "minecraft:item", "name": f"{NS}:{n}"}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    for t in tags:          # several blocks share a tag, made afresh in every run
        GROUND_TAGS.setdefault(t, []).append(f"{NS}:{n}")
        write(f"data/minecraft/tags/block/{t}.json", {"replace": False, "values": GROUND_TAGS[t]})


def shrub(name, texture, tint=None):
    """tint: the colour of the item, for a texture that the atlas tints by region and season."""
    def plane(a, b, facing, angle=None):
        e = {"from": a, "to": b, "shade": False, "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#sage", **({"tintindex": 0} if tint else {})} for f in facing}}
        if angle: e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": angle, "rescale": True}
        return e
    elements = [plane([0.8, 0, 8], [15.2, 16, 8], ("north", "south"), 45), plane([8, 0, 0.8], [8, 16, 15.2], ("west", "east"), 45),
                plane([0, 0, 4], [16, 14, 4], ("north", "south")), plane([12, 0, 0], [12, 13, 16], ("west", "east"))]
    variants = []
    for i in (0, 1):
        png(f"assets/{NS}/textures/block/{name}_{i}.png", texture(11 + i))
        write(f"assets/{NS}/models/block/{name}_{i}.json",
              {"ambientocclusion": False, "textures": {"sage": f"{NS}:block/{name}_{i}", "particle": f"{NS}:block/{name}_{i}"},
               "elements": elements})
        variants += [{"model": f"{NS}:block/{name}_{i}", **({"y": y} if y else {})} for y in (0, 90, 180, 270)]
    write(f"assets/{NS}/blockstates/{name}.json", {"variants": {"": variants}})
    write(f"assets/{NS}/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:block/{name}_0"}})
    write(f"assets/{NS}/items/{name}.json", {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}",
                                                       **({"tints": [{"type": "minecraft:constant", "value": tint - (1 << 24)}]} if tint else {})}})
    shears = {"condition": "minecraft:match_tool", "predicate": {"items": "minecraft:shears"}}
    write(f"data/{NS}/loot_table/blocks/{name}.json", {
        "type": "minecraft:block", "random_sequence": f"{NS}:blocks/{name}",
        "pools": [{"rolls": 1.0, "entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "name": f"{NS}:{name}", "conditions": [shears]},
            {"type": "minecraft:item", "name": "minecraft:stick", "functions": [
                {"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 0.0, "max": 2.0}}]}]}]}]})


# --- test trees ---------------------------------------------------------------------------------
def leaves(block):
    return {"type": "minecraft:simple_state_provider",
            "state": {"Name": block if ":" in block else f"minecraft:{block}",
                      "Properties": {"distance": "7", "persistent": "false", "waterlogged": "false"}}}


def simple(block, props=None):
    s = {"Name": block}
    if props:
        s["Properties"] = props
    return {"type": "minecraft:simple_state_provider", "state": s}


BELOW_TRUNK = {"type": "minecraft:rule_based_state_provider", "rules": [{
    "if_true": {"type": "minecraft:not", "predicate": {"type": "minecraft:matching_block_tag",
                                                      "tag": "minecraft:cannot_replace_below_tree_trunk"}},
    "then": {"type": "minecraft:simple_state_provider", "state": {"Name": "minecraft:dirt"}}}]}
# multi_stem sets thin-log faces itself. connect_thin_logs is for thin logs placed by other trunk placers
# (vanilla straight/forking ones); list it last in such a tree's decorators.
CONNECT = {"type": f"{NS}:connect_thin_logs"}


def tree(trunk, trunk_placer, foliage, foliage_placer, decorators):
    return {"type": "minecraft:tree", "config": {
        "below_trunk_provider": BELOW_TRUNK, "trunk_provider": trunk, "trunk_placer": trunk_placer,
        "foliage_provider": leaves(foliage), "foliage_placer": foliage_placer,
        "minimum_size": {"type": "minecraft:two_layers_feature_size", "limit": 1, "lower_size": 0, "upper_size": 1},
        "decorators": decorators, "ignore_vines": True}}


def multi_stem(base, rand_a, stems, spread, lean, fork):
    return {"type": f"{NS}:multi_stem", "base_height": base, "height_rand_a": rand_a, "height_rand_b": 0,
            "stems": stems, "spread": spread, "lean": lean, "fork_chance": fork}


def stubs(block, p, min_frac, length, rise):
    return {"type": f"{NS}:branch_stubs", "block": simple(f"{NS}:{block}"), "probability": p,
            "min_height_fraction": min_frac, "length": length, "rise_chance": rise}


def tones(*layers):
    """leaf_tones decorator. Each layer: (rule, tone or None, chance, extra fields)."""
    out = []
    for rule, tone, chance, *extra in layers:
        layer = {"rule": rule}
        if tone:
            layer["tone"] = tone
        if chance != 1:
            layer["chance"] = chance
        if extra:
            layer.update(extra[0])
        out.append(layer)
    return {"type": f"{NS}:leaf_tones", "layers": out}


def uniform(lo, hi):
    return {"type": "minecraft:uniform", "min_inclusive": lo, "max_inclusive": hi}


TREES = {
    # Honey mesquite (Prosopis glandulosa): 2-4 crooked stems from one root, a low flat open crown.
    "honey_mesquite": tree(simple(f"{NS}:thin_acacia_log"), multi_stem(3, 2, uniform(2, 4), 0, 0.5, 0.3),
                           "acacia_leaves", {"type": "minecraft:acacia_foliage_placer", "radius": 2, "offset": 0},
                           []),
    # Quaking aspen (Populus tremuloides): one tall straight pole, a small high crown, a few twigs below it.
    "quaking_aspen": tree(simple(f"{NS}:thin_aspen_log"), multi_stem(8, 4, 1, 0, 0.08, 0.0),
                          f"{NS}:aspen_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 2, "offset": 0, "height": 4},
                          [stubs("thin_aspen_log", 0.25, 0.5, 1, 0.3)]),
    # What a sapling of our own larch, elm and beech grows into.
    "small_larch": tree(simple(f"{NS}:thin_larch_log"), multi_stem(8, 4, 1, 0, 0.03, 0.0),
                        f"{NS}:larch_leaves", {"type": "minecraft:spruce_foliage_placer", "radius": uniform(1, 2), "offset": uniform(0, 1), "trunk_height": uniform(2, 3)},
                        [stubs("thin_larch_log", 0.2, 0.2, 1, 0.1)]),
    "small_elm": tree(simple(f"{NS}:thin_elm_log"), multi_stem(5, 3, uniform(1, 2), 0, 0.25, 0.4),
                      f"{NS}:elm_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 2, "offset": 0, "height": 3},
                      [stubs("thin_elm_log", 0.3, 0.5, 1, 0.6)]),
    "small_beech": tree(simple(f"{NS}:thin_beech_log"), multi_stem(6, 3, 1, 0, 0.05, 0.2),
                        f"{NS}:beech_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 2, "offset": 0, "height": 4},
                        [stubs("thin_beech_log", 0.35, 0.3, 2, 0.2)]),
    # Grey alder / hazel clump: 3-5 thin stems from a 3x3 stool, each with its own small leaf clump.
    "alder_clump": tree(simple(f"{NS}:thin_oak_log"), multi_stem(4, 2, uniform(3, 5), 1, 0.35, 0.2),
                        "oak_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 1, "offset": 0, "height": 2},
                        []),
    # A vanilla-sized oak (full log trunk) with thin side branches below and through the crown.
    "oak_with_branches": tree(simple("minecraft:oak_log", {"axis": "y"}),
                              {"type": "minecraft:straight_trunk_placer", "base_height": 5, "height_rand_a": 2,
                               "height_rand_b": 0},
                              "oak_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 2, "offset": 0, "height": 3},
                              [stubs("thin_oak_log", 0.4, 0.3, 2, 0.5)]),

    # --- leaf tones: one leaf block, two or three shades of its tint (tinted leaves only) --------------
    # Depth tone: light sun-facing top, dark interior. Reads at every distance, follows seasons and region tints.
    "toned_oak": tree(simple("minecraft:oak_log", {"axis": "y"}),
                      {"type": "minecraft:straight_trunk_placer", "base_height": 5, "height_rand_a": 2, "height_rand_b": 0},
                      "oak_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 3, "offset": 0, "height": 4},
                      [tones(("sun_cap", "sun", 0.9), ("shade", "shade", 1)),
                       stubs("thin_oak_log", 0.4, 0.3, 2, 0.5)]),
    # Aspen with clumps that turn early: patches of sun tone, as clone sections do in autumn.
    "toned_aspen": tree(simple(f"{NS}:thin_birch_log"), multi_stem(8, 4, 1, 0, 0.08, 0.0),
                        "birch_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 2, "offset": 0, "height": 4},
                        [tones(("patches", "sun", 0.45, {"param": 2})), stubs("thin_birch_log", 0.25, 0.5, 1, 0.3)]),
    # Pale undersides (white poplar, whitebeam): the leaf's light back shows from below.
    "pale_underside_birch": tree(simple("minecraft:birch_log", {"axis": "y"}),
                                 {"type": "minecraft:straight_trunk_placer", "base_height": 5, "height_rand_a": 2,
                                  "height_rand_b": 0},
                                 "birch_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 2, "offset": 0, "height": 3},
                                 [tones(("underside", "pale", 1), ("sunny_side", "sun", 0.5))]),
    # Spruce with a snow load: pale tops of each leaf column.
    "snow_load_spruce": tree(simple("minecraft:spruce_log", {"axis": "y"}),
                             {"type": "minecraft:straight_trunk_placer", "base_height": 6, "height_rand_a": 3, "height_rand_b": 0},
                             "spruce_leaves", {"type": "minecraft:spruce_foliage_placer", "radius": uniform(2, 3),
                                               "offset": uniform(0, 2), "trunk_height": uniform(1, 2)},
                             [tones(("sun_cap", "pale", 0.85))]),
    # Second block as an accent: blossom on the outer tips (two leaf blocks, the limit), dithered sun tone above.
    "blossom_tips_oak": tree(simple("minecraft:oak_log", {"axis": "y"}),
                             {"type": "minecraft:straight_trunk_placer", "base_height": 4, "height_rand_a": 2, "height_rand_b": 0},
                             "oak_leaves", {"type": "minecraft:blob_foliage_placer", "radius": 3, "offset": 0, "height": 3},
                             [tones(("gradient", "sun", 1),
                                    ("tips", None, 0.7, {"param": 3, "block": leaves("flowering_azalea_leaves")}))]),
}


# --- signature trees: models from build_trees.py -------------------------------------------------
FORM_WEIGHTS = {"young": 1, "mature": 4, "old": 1,     # tall woods with a few saplings: young crowns hang at eye level
                "tall": 1, "broad": 1, "leaning": 1, "crooked": 1, "forked": 1, "clump": 1, "rare": 1}
# Three models per plain form and two per shape variant (build_trees.SHAPES) or accent (ACCENTS), each weighted per
# model: about two trees in three are plain, one in four another shape, one in twelve an accent.


def leaf_litter(chance):
    states = [{"data": {"Name": "minecraft:leaf_litter", "Properties": {"facing": f, "segment_amount": str(n)}}, "weight": n}
              for n in (3, 4) for f in ("north", "east", "south", "west")]
    return {"block": {"type": "minecraft:weighted_state_provider", "entries": states}, "chance": chance}


def podzol(chance):
    return {"block": simple("minecraft:podzol", {"snowy": "false"}), "chance": chance}


# ground under the crown: soil replaces the ground block, litter lies on it
FLOORS = {
    "ozark_shortleaf_pine": {"soil": podzol(0.3), "litter": leaf_litter(0.2)},                         # 340, 341: needle and oak leaf floor
    "eastern_redbud": {"litter": leaf_litter(0.15)},
    "slash_pine": {"soil": podzol(0.5), "litter": leaf_litter(0.4)},
    "water_tupelo": {"litter": leaf_litter(0.15)},
    "blackjack_oak": {"litter": leaf_litter(0.5)},                                                      # leathery leaves lie for a year
    "plains_cottonwood": {"litter": leaf_litter(0.15)},
    "bur_oak": {"litter": leaf_litter(0.25)},
    "european_beech": {"soil": podzol(0.7), "litter": leaf_litter(0.85)},                                # deep copper litter, almost nothing grows in it
    "sessile_oak": {"soil": podzol(0.2), "litter": leaf_litter(0.4)},                                    # lighter shade, grass comes through
    "silver_fir": {"soil": podzol(0.6)},   # needles
    "live_oak": {"litter": leaf_litter(0.35)},                                                           # small leaves shed in spring, over thin grass
    "ashe_juniper": {"soil": podzol(0.45)},                                                              # brown needle duff, bare of grass
    "bald_cypress": {"litter": leaf_litter(0.2)},
    "loblolly_pine": {"soil": podzol(0.6), "litter": leaf_litter(0.5)},                                   # deep brown pine straw
    "longleaf_pine": {"soil": podzol(0.35)},                                                              # open crown, grass under it
    "post_oak": {"litter": leaf_litter(0.4)},
    "cedar_elm": {"litter": leaf_litter(0.2)},
    "eastern_red_cedar": {"soil": podzol(0.6)},
    "coast_live_oak": {"litter": leaf_litter(0.3)},                                                      # 384
    "brush_mesquite": {"litter": leaf_litter(0.08)},                                                     # 437
    "engelmann_spruce": {"soil": podzol(0.55)},                                                          # 353: dark needle duff
    "ponderosa_pine": {"soil": podzol(0.2)},                                                             # open stand, grass comes through
    "rocky_mountain_aspen": {"litter": leaf_litter(0.3)},
    "pinyon_pine": {"soil": podzol(0.15)},
    "yellowstone_lodgepole": {"soil": podzol(0.35)},                                                     # 367: needle duff
    "rocky_subalpine_fir": {"soil": podzol(0.4)},
    "coast_redwood": {"soil": podzol(0.75), "litter": leaf_litter(0.4)},                                 # deep red duff
    "giant_sequoia": {"soil": podzol(0.7), "litter": leaf_litter(0.3)},
    "sugar_pine": {"soil": podzol(0.35), "litter": leaf_litter(0.15)},
    "blue_oak": {"litter": leaf_litter(0.12)},
    "valley_oak": {"litter": leaf_litter(0.25)},
    "monterey_cypress": {"soil": podzol(0.3)},

    "sugar_maple": {"litter": leaf_litter(0.45)},
    "american_beech": {"soil": podzol(0.25), "litter": leaf_litter(0.7)},
    "tulip_tree": {"litter": leaf_litter(0.3)},
    "chestnut_oak": {"litter": leaf_litter(0.55)},                                                        # tough leaves, slow to rot
    "fraser_fir": {"soil": podzol(0.6)},
    "wolf_white_oak": {"litter": leaf_litter(0.4)},
    "pitch_pine": {"soil": podzol(0.4)},
    "american_sycamore": {"litter": leaf_litter(0.25)},
    "coast_douglas_fir": {"soil": podzol(0.45), "litter": leaf_litter(0.2)},                             # Pacific Northwest
    "western_hemlock": {"soil": podzol(0.55)},
    "western_red_cedar": {"soil": podzol(0.6), "litter": leaf_litter(0.2)},
    "sitka_spruce": {"soil": podzol(0.4)},
    "bigleaf_maple": {"litter": leaf_litter(0.45)},
    "red_alder": {"litter": leaf_litter(0.15)},
    "oregon_white_oak": {"litter": leaf_litter(0.2)},
    "western_larch": {"soil": podzol(0.25)},
    "interior_douglas_fir": {"soil": podzol(0.25)},
    "cardon": {}, "saguaro": {}, "organ_pipe": {}, "garambullo": {}, "boojum": {}, "elephant_tree": {}, "mexican_fan_palm": {},   # desert: bare ground
    "palma_china": {}, "quiote": {},
    "northern_red_maple": {"litter": leaf_litter(0.4)},
    "northern_paper_birch": {"litter": leaf_litter(0.25)},
    "northern_black_cherry": {"litter": leaf_litter(0.4)},
    "acadian_red_spruce": {"soil": podzol(0.6)},                                                         # needle duff
    "atlantic_white_cedar": {"soil": podzol(0.4)},
    "bear_oak": {"litter": leaf_litter(0.3)},
    "eastern_white_pine": {"soil": podzol(0.45)},                                                        # 344: needle duff
    "red_pine": {"soil": podzol(0.55)},
    "jack_pine": {"soil": podzol(0.15)},                                                                 # open sand shows
    "black_spruce": {"soil": podzol(0.3)},
}


def signature_trees():
    """<species> mixes the forms by FORM_WEIGHTS; <species>_<form> is one form alone. Returns the mean crown areas."""
    models = json.loads((Path(__file__).resolve().parent / "tree_models.json").read_text())
    areas = {}
    for species, table in models.items():
        entries = [(m, FORM_WEIGHTS[m.rsplit("_", 1)[0]]) for m in table]
        groups = {species: entries}
        for form in FORM_WEIGHTS:
            if any(m.startswith(form) for m, _ in entries):
                groups[f"{species}_{form}"] = [(m, 1) for m, _ in entries if m.startswith(form)]
        for name, group in groups.items():
            write(f"data/{NS}/worldgen/configured_feature/{name}.json", {"type": f"{NS}:template_tree", "config": {
                "templates": [{"data": f"{NS}:tree/{species}/{m}", "weight": w} for m, w in group], **FLOORS.get(species, {})}})
            areas[name] = round(sum(table[m]["crown_area"] * w for m, w in group) / sum(w for _, w in group))
    return areas


def main():
    shutil.rmtree(RES / "assets", ignore_errors=True)
    for d in list((RES / "data").glob("*/*")):          # structure/ holds the tree models, written by build_trees.py
        if d.name != "structure":
            shutil.rmtree(d)
    templates()
    lang, ids = {}, []
    for wood, planks in WOODS:
        for log in (f"{wood}_log", f"stripped_{wood}_log"):
            ids.append(thin_log(log, planks, lang))
    for mod, woods in MOD_WOODS.items():
        for wood in woods:
            for log in (f"{wood}_log", f"stripped_{wood}_log"):
                ids.append(thin_log(log, f"{wood}_planks", lang, mod))
    maples = {"maple_leaves": 5, "red_maple_leaves": 2}
    for name, seed in maples.items(): maple_leaves(name, seed, lang)
    for kind in ("block", "item"): write(f"data/minecraft/tags/{kind}/leaves.json", {"replace": False, "values": [f"{NS}:{name}" for name in maples]})
    tags(ids)
    for name, texture, tint in (("sagebrush", sage_texture, None), ("rabbitbrush", rabbit_texture, 0xA2B45C)):
        shrub(name, texture, tint)
        lang[f"block.{NS}.{name}"] = name.title()
    shrub("palmetto", palmetto_texture)     # item and drops; its own wider model follows
    palmetto()
    lang[f"block.{NS}.palmetto"] = "Palmetto"
    ground("red_earth", red_earth_texture, 31, 2, ("dirt", "mineable/shovel"))       # dirt: trees and dry plants grow on it
    ground("red_rock", red_rock_texture, 51, 3, ("mineable/pickaxe",))
    ground("desert_earth", desert_earth_texture, 71, 3, ("dirt", "sand", "mineable/shovel"))       # sand: cacti stand on it
    ground("stony_desert", stony_desert_texture, 171, 3, ("dirt", "sand", "mineable/shovel"))
    ground("salt_crust", salt_crust_texture, 91, 3, ("mineable/shovel",))
    ground("weathered_granite", weathered_granite_texture, 111, 3, ("mineable/pickaxe",))
    ground("granite_sand", granite_sand_texture, 131, 3, ("dirt", "sand", "mineable/shovel"))
    ground("pale_granite", pale_granite_texture, 151, 3, ("mineable/pickaxe",))
    lang[f"block.{NS}.weathered_granite"] = "Weathered Granite"
    lang[f"block.{NS}.granite_sand"] = "Granite Sand"; lang[f"block.{NS}.pale_granite"] = "Pale Granite"
    lang[f"block.{NS}.desert_earth"] = "Desert Earth"; lang[f"block.{NS}.salt_crust"] = "Salt Crust"
    lang[f"block.{NS}.stony_desert"] = "Stony Desert"
    lang[f"block.{NS}.red_earth"] = "Red Earth"; lang[f"block.{NS}.red_rock"] = "Red Rock"
    write("data/minecraft/tags/block/replaceable_by_trees.json", {"replace": False, "values": [f"{NS}:sagebrush", f"{NS}:rabbitbrush", f"{NS}:palmetto"]})
    for name, feature in TREES.items():
        write(f"data/{NS}/worldgen/configured_feature/{name}.json", feature)
    own_woods.generate(lang)
    write(f"assets/{NS}/lang/en_us.json", dict(sorted(lang.items())))
    print("signature trees, mean crown area in blocks (crown_area in the atlas plant database):", signature_trees())
    print(f"{len(ids)} thin logs, {len(TREES)} test trees -> {RES}")


if __name__ == "__main__":
    main()
