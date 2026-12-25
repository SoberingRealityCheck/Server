"""Paint the Unstable Core: a pulsing ember in a broken metal cage. Writes the textures and the 3D model.
The glow is seeded noise, so another seed gives another core."""
import json
import math
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_thermal"
FRAMES, SEED = 16, 7


def textures():
    rng = random.Random(SEED)
    phase = [[rng.random() * math.tau for _ in range(16)] for _ in range(16)]
    ember = Image.new("RGBA", (16, 16 * FRAMES))
    spec = Image.new("RGBA", (16, 16 * FRAMES))  # labPBR: alpha below 255 is emission
    for f in range(FRAMES):
        pulse = 0.5 + 0.5 * math.sin(math.tau * f / FRAMES)
        for y in range(16):
            for x in range(16):
                flicker = 0.5 + 0.5 * math.sin(phase[y][x] + math.tau * f / FRAMES * 2)
                heat = min(1.0, 0.25 + 0.45 * pulse + 0.4 * flicker)
                ember.putpixel((x, f * 16 + y), (255, int(70 + 170 * heat), int(10 + 150 * heat ** 3), 255))
                spec.putpixel((x, f * 16 + y), (0, 0, 0, int(120 + 134 * heat)))
    metal = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = 52 + rng.randrange(26) + (18 if y % 5 == 0 else 0)
            metal.putpixel((x, y), (v, v + 2, v + 8, 255))
    tex = OUT / "textures/item"
    ember.save(tex / "core_glow.png")
    spec.save(tex / "core_glow_s.png")
    metal.save(tex / "core_metal.png")
    anim = json.dumps({"animation": {"frametime": 2, "interpolate": True}})
    (tex / "core_glow.png.mcmeta").write_text(anim)
    (tex / "core_glow_s.png.mcmeta").write_text(anim)


def box(a, b, tex, glow=0):
    faces = {d: {"texture": tex, "uv": [4, 4, 12, 12]} for d in ("north", "south", "east", "west", "up", "down")}
    el = {"from": a, "to": b, "faces": faces}
    if glow:
        el["light_emission"] = glow
    return el


def model():
    els = [box([5, 5, 5], [11, 11, 11], "#glow", 15)]
    for x in (3.5, 11):
        for z in (3.5, 11):
            els.append(box([x, 3.5, z], [x + 1.5, 12.5, z + 1.5], "#metal"))
    for y in (2.5, 12):
        els.append(box([4, y, 4], [12, y + 1.5, 12], "#metal"))
    (OUT / "models/item/unstable_core.json").write_text(json.dumps({
        "parent": "minecraft:block/block",
        "textures": {"glow": "elysium_thermal:item/core_glow", "metal": "elysium_thermal:item/core_metal",
                     "particle": "elysium_thermal:item/core_glow"},
        "display": {"gui": {"rotation": [30, 45, 0], "scale": [0.9, 0.9, 0.9]}},
        "elements": els,
    }, indent=1))


textures()
model()
