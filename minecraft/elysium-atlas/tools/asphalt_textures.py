"""Textures, models and drops of the asphalt blocks (road/Asphalt.java).

usage: python3 tools/asphalt_textures.py      (needs numpy and pillow; writes into src/main/resources)

Each shade is fine grain with a few stones showing, more of them the longer the sun has had it, and no edge or joint, so
that a road reads as one sheet. Three pictures per shade, turned four ways, keep the grain from repeating; the third has a
hairline crack and is rare.
"""
import json
from pathlib import Path
import numpy as np
from PIL import Image

RES = Path(__file__).parent.parent / "src/main/resources"
SHADES = {"dark_asphalt": ((70, 71, 74), 3.0, 0.05, "Dark Asphalt"),
          "worn_asphalt": ((98, 98, 97), 3.5, 0.09, "Worn Asphalt"),
          "bleached_asphalt": ((127, 125, 120), 4.0, 0.13, "Bleached Asphalt")}

def texture(rng, colour, grain, stones, crack):
    a = np.repeat(rng.normal(0, grain, (16, 16, 1)), 3, 2) + colour
    show = rng.random((16, 16))
    a[show < stones] += rng.uniform(8, 17, ((show < stones).sum(), 1))
    a[show > 1 - stones] -= rng.uniform(6, 13, ((show > 1 - stones).sum(), 1))
    if crack:
        y = 8.0
        for x in range(16):
            a[int(y) % 16, x] -= 20
            y += rng.uniform(-1, 1) if x < 13 else (8 - y) / (16 - x)
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))

def write(path, data):
    path = RES / path; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(json.dumps(data, indent=2) + "\n")

rng = np.random.default_rng(66)
for name, (colour, grain, stones, title) in SHADES.items():
    models = []
    for i, (tail, weight) in enumerate((("", 6), ("_b", 6), ("_c", 1))):
        texture(rng, colour, grain, stones, i == 2).save(RES / f"assets/elysium_atlas/textures/block/{name}{tail}.png")
        write(f"assets/elysium_atlas/models/block/{name}{tail}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"elysium_atlas:block/{name}{tail}"}})
        models += [{"model": f"elysium_atlas:block/{name}{tail}", "weight": weight, **({"y": y} if y else {})} for y in (0, 90, 180, 270)]
    write(f"assets/elysium_atlas/blockstates/{name}.json", {"variants": {"": models}})
    write(f"assets/elysium_atlas/items/{name}.json", {"model": {"type": "minecraft:model", "model": f"elysium_atlas:block/{name}"}})
    write(f"data/elysium_atlas/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"elysium_atlas:{name}"}]}]})
lang = RES / "assets/elysium_atlas/lang/en_us.json"; words = json.loads(lang.read_text())
words |= {f"block.elysium_atlas.{n}": s[3] for n, s in SHADES.items()}
lang.write_text(json.dumps(words, indent=2, ensure_ascii=False) + "\n")
tag = RES / "data/minecraft/tags/block/mineable/pickaxe.json"; mine = json.loads(tag.read_text())
mine["values"] += [v for n in SHADES if (v := f"elysium_atlas:{n}") not in mine["values"]]
tag.write_text(json.dumps(mine, indent=2) + "\n")
