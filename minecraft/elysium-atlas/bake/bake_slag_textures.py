#!/usr/bin/env python3
"""Draw the slag terraces' block textures and write their block states, models and loot tables. Seeded, so reruns match."""
import json
import math
import random
from pathlib import Path

from PIL import Image

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS, DATA = RES / "assets/elysium_atlas", RES / "data/elysium_atlas"
N = 16


def field(rng, cell):
    """Tileable value noise on a 16 px square."""
    g = N // cell
    v = [[rng.random() for _ in range(g)] for _ in range(g)]
    def at(x, y):
        i, j, fx, fy = x // cell % g, y // cell % g, x % cell / cell, y % cell / cell
        a = v[j][i] * (1 - fx) + v[j][(i + 1) % g] * fx
        b = v[(j + 1) % g][i] * (1 - fx) + v[(j + 1) % g][(i + 1) % g] * fx
        return a * (1 - fy) + b * fy
    return at


def paint(seed, ramp, grain=0.5, pits=0, pit=(20, 16, 16)):
    """A mottled rock from a dark-to-light ramp, with a few dark gas bubbles."""
    rng = random.Random(seed)
    big, small = field(rng, 4), field(rng, 2)
    im = Image.new("RGB", (N, N))
    for y in range(N):
        for x in range(N):
            v = (1 - grain) * big(x, y) + grain * small(x, y) + (rng.random() - 0.5) * 0.3
            im.putpixel((x, y), ramp[max(0, min(len(ramp) - 1, int(v * len(ramp))))])
    for _ in range(pits):
        x, y = rng.randrange(N), rng.randrange(N)
        im.putpixel((x, y), pit)
        im.putpixel((x, (y + 1) % N), ramp[-1])
    return im


def cells(seed, k):
    """Distance to the nearest cell border of k tileable points: cracks."""
    rng = random.Random(seed)
    pts = [(rng.random() * N, rng.random() * N) for _ in range(k)]
    def at(x, y):
        d = sorted(math.hypot(min(abs(x - a), N - abs(x - a)), min(abs(y - b), N - abs(y - b))) for a, b in pts)
        return d[1] - d[0]
    return at


def cracked(base, seed, k, width, colour):
    at = cells(seed, k)
    for y in range(N):
        for x in range(N):
            d = at(x, y)
            if d < width:
                base.putpixel((x, y), colour(d / width))
    return base


SLAG = [(92, 86, 84), (108, 100, 96), (122, 113, 106), (136, 125, 115), (150, 140, 128)]
CLINKER = [(28, 25, 30), (38, 33, 38), (50, 42, 46), (64, 52, 52)]
RUST = [(66, 46, 40), (80, 52, 42), (94, 60, 44), (108, 70, 48), (118, 84, 62)]


def textures():
    out = {"slag": paint(1, SLAG, pits=4), "clinker_slag": paint(2, CLINKER, 0.7, pits=6), "rust_slag": paint(3, RUST, 0.6, pits=7)}
    glass = paint(4, [(14, 11, 20), (20, 16, 28), (28, 22, 36)], 0.2)
    rng = random.Random(4)
    for _ in range(5):                                  # conchoidal glints
        x, y = rng.randrange(N), rng.randrange(N)
        for i in range(rng.randint(2, 4)):
            glass.putpixel(((x + i) % N, (y + i // 2) % N), (112, 96, 138) if i == 1 else (64, 52, 84))
    out["glassy_slag"] = glass
    frames = []
    for f in range(8):                                  # the crust breathes
        heat = 0.5 + 0.5 * math.sin(2 * math.pi * f / 8)
        frames.append(cracked(paint(5, CLINKER, 0.6), 5, 5, 0.75 + 0.3 * heat,
                              lambda t: (int(250 - 90 * t), int(120 - 90 * t + 30 * heat), int(30 - 20 * t))))
    strip = Image.new("RGB", (N, N * 8))
    for i, im in enumerate(frames):
        strip.paste(im, (0, i * N))
    out["glowing_slag"] = strip
    out["slag_crust"] = cracked(paint(6, [(96, 88, 82), (112, 102, 92), (126, 114, 100)], 0.6), 6, 6, 0.9, lambda t: (44, 32, 30))
    seamed = paint(7, SLAG, pits=4)
    rng = random.Random(7)
    for colour, light in (((196, 140, 116), (232, 196, 170)), ((190, 104, 66), (232, 150, 96)), ((208, 172, 70), (250, 226, 130))):
        x, y = rng.randrange(N), rng.randrange(N)
        for dx, dy, c in ((0, 0, light), (1, 0, colour), (0, 1, colour), (1, 1, colour), (2, 1, colour), (-1, 0, (40, 32, 30))):
            seamed.putpixel(((x + dx) % N, (y + dy) % N), c)
    out["seamed_slag"] = seamed
    plate = paint(8, [(74, 46, 36), (98, 56, 38), (112, 68, 44), (108, 84, 70)], 0.4)
    for i in range(N):
        plate.putpixel((i, 0), (52, 34, 30)); plate.putpixel((i, 15), (140, 98, 70))
        plate.putpixel((0, i), (52, 34, 30)); plate.putpixel((15, i), (84, 54, 42))
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        plate.putpixel((x, y), (168, 128, 98)); plate.putpixel((x, y + 1), (46, 28, 24))
    out["rusted_plate"] = plate
    top = paint(9, CLINKER, 0.6)
    for y in range(N):
        for x in range(N):
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 5.5:
                top.putpixel((x, y), (255, 150, 60) if d < 2 and (x + y) % 2 else (12, 8, 10) if (x % 3) else (90, 62, 46))
            elif d < 7:
                top.putpixel((x, y), (206, 170, 62))     # sulphur round the lip
    out["slag_vent_top"] = top
    # copper slag: a green-blue glass full of bubbles
    copper = paint(11, [(18, 70, 72), (26, 98, 92), (40, 128, 112), (62, 156, 132), (104, 188, 158)], 0.45, pits=5, pit=(10, 40, 46))
    out["copper_slag"] = cracked(copper, 11, 5, 0.6, lambda t: (20, 56, 60))
    # sulphur bloom over dark rock
    sulphur = paint(12, [(78, 66, 44), (132, 112, 40), (188, 160, 44), (218, 194, 62), (236, 222, 120)], 0.6, pits=4, pit=(60, 46, 30))
    out["sulphur_slag"] = sulphur
    # heat-tempered skin: dark iron blooming into the oxide colours in soft patches, straw inside blue
    rng = random.Random(13)
    big, small = field(rng, 8), field(rng, 4)
    oxide = [(46, 40, 46), (54, 46, 58), (58, 66, 104), (66, 96, 136), (92, 70, 122), (126, 70, 82), (160, 108, 66), (178, 148, 92)]
    tempered = Image.new("RGB", (N, N))
    for y in range(N):
        for x in range(N):
            v = 0.7 * big(x, y) + 0.3 * small(x, y)
            c = oxide[max(0, min(len(oxide) - 1, int((v - 0.2) / 0.6 * len(oxide))))]
            j = rng.randint(-8, 8)
            tempered.putpixel((x, y), tuple(max(0, min(255, k + j)) for k in c))
    out["tempered_slag"] = tempered
    out["ember_slag"] = cracked(paint(14, CLINKER, 0.6), 14, 6, 0.8, lambda t: (int(170 - 90 * t), int(44 - 24 * t), int(22 - 8 * t)))
    return out


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def main():
    tex = ASSETS / "textures/block"
    tex.mkdir(parents=True, exist_ok=True)
    for name, im in textures().items():
        im.save(tex / f"{name}.png")
    write(tex / "glowing_slag.png.mcmeta", {"animation": {"frametime": 12, "interpolate": True}})
    blocks = ["slag", "clinker_slag", "rust_slag", "glassy_slag", "glowing_slag", "slag_crust", "seamed_slag", "rusted_plate", "slag_vent",
              "copper_slag", "sulphur_slag", "tempered_slag", "ember_slag"]
    for name in blocks:
        ref = f"elysium_atlas:block/{name}"
        turned = [{"model": ref, "x": x, "y": y} for x in (0, 180) for y in (0, 90, 180, 270)]   # hides the repeat
        state = turned if name not in ("rusted_plate", "slag_vent") else {"model": ref}
        write(ASSETS / f"blockstates/{name}.json", {"variants": {"": state}})
        write(ASSETS / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": ref}})
        model = ({"parent": "minecraft:block/cube_bottom_top", "textures": {
            "top": "elysium_atlas:block/slag_vent_top", "side": "elysium_atlas:block/clinker_slag", "bottom": "elysium_atlas:block/clinker_slag"}}
            if name == "slag_vent" else {"parent": "minecraft:block/cube_all", "textures": {"all": ref}})
        write(ASSETS / f"models/block/{name}.json", model)
        drop = [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"elysium_atlas:{name}"}]}]
        if name == "seamed_slag":
            drop = [{"rolls": {"type": "minecraft:uniform", "min": 1, "max": 3}, "entries": [
                {"type": "minecraft:item", "name": item, "weight": weight, "functions": [
                    {"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": low, "max": high}}]}
                for item, weight, low, high in (("minecraft:iron_nugget", 5, 2, 5), ("minecraft:raw_copper", 4, 1, 3),
                                                ("minecraft:gold_nugget", 2, 2, 5))]}]
        if name == "slag_crust":
            drop = []
        write(DATA / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": drop})
    tag = RES / "data/minecraft/tags/block/mineable/pickaxe.json"
    write(tag, {"replace": False, "values": [f"elysium_atlas:{n}" for n in blocks]})
    lang = ASSETS / "lang/en_us.json"
    names = json.loads(lang.read_text())
    for name in blocks:
        names[f"block.elysium_atlas.{name}"] = name.replace("_", " ").title()
    names["biome.elysium_atlas.slag_terraces"] = "Slag Terraces"
    lang.write_text(json.dumps(names, indent=2, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
