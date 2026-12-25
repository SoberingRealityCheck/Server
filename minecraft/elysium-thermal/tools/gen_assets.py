"""Paint the Unstable Core: a flat charge like the wind and fire charges, with a hot eye and two turning
arms in the blues of its updraft column. Writes the animated texture and a one-pixel-thick model.
The grain is seeded noise, so another seed gives another core."""
import json
import math
import random
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_thermal"
FRAMES, SEED = 8, 5
# Outline to eye. The middle three sit between the column's 0x005CC0, 0x0088E8 and 0x40C8FF.
PALETTE = [(6, 20, 52), (0, 52, 120), (0, 92, 192), (0, 136, 232), (64, 200, 255), (208, 244, 255)]
# Block light the pixels give themselves. At 15 Illuminate blooms the blue to white.
GLOW = 11
TEXTURE = "elysium_thermal:item/unstable_core"


def shade(x, y, turn, grain):
    """Palette index of one pixel, or None outside the disc."""
    d = math.hypot(x - 7.5, y - 7.5)
    if d > 6.8:
        return None
    arm = math.sin(2 * math.atan2(y - 7.5, x - 7.5) - d * 1.05 + turn)
    if d < 1.6:
        return 5
    if d > 5.9:
        return 1 if arm > 0.1 else 0
    return max(1, min(5, int(2.0 + 2.2 * arm + (1.4 if d < 3 else 0) + grain * 0.4)))


def texture():
    rng = random.Random(SEED)
    grain = [[rng.random() for _ in range(16)] for _ in range(16)]
    sheet = Image.new("RGBA", (16, 16 * FRAMES))
    for f in range(FRAMES):
        for y in range(16):
            for x in range(16):
                i = shade(x, y, math.tau * f / FRAMES, grain[y][x])
                if i is not None:
                    sheet.putpixel((x, f * 16 + y), PALETTE[i] + (255,))
    path = OUT / "textures/item/unstable_core.png"
    sheet.save(path)
    path.with_name(path.name + ".mcmeta").write_text(json.dumps({"animation": {"frametime": 2, "interpolate": True}}))
    return sheet.crop((0, 0, 16, 16))  # the silhouette is the same in every frame


def model(sprite):
    """One cube per pixel, because only a model with its own elements can light itself."""
    on = {(x, y) for x in range(16) for y in range(16) if sprite.getpixel((x, y))[3]}
    elements = []
    for x, y in sorted(on):
        face = {"texture": "#sprite", "uv": [x, y, x + 1, y + 1]}
        faces = {"north": face, "south": face}
        for side, dx, dy in (("west", -1, 0), ("east", 1, 0), ("up", 0, -1), ("down", 0, 1)):
            if (x + dx, y + dy) not in on:
                faces[side] = face
        elements.append({"from": [x, 15 - y, 7.5], "to": [x + 1, 16 - y, 8.5], "light_emission": GLOW, "faces": faces})
    (OUT / "models/item/unstable_core.json").write_text(json.dumps({
        "parent": "minecraft:item/generated",
        "gui_light": "front",
        "textures": {"sprite": TEXTURE, "particle": TEXTURE},
        "elements": elements,
    }, separators=(",", ":")))


model(texture())
