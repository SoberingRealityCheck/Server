#!/usr/bin/env python3
"""Paint the pigeon texture (a rock dove) over the box layout of Birds and Flocks' cloud dove model."""
from pathlib import Path
import random

from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_pigeons/textures/entity/pigeon.png"

SLATE = (126, 136, 152)
rng = random.Random(7)
img = Image.new("RGBA", (64, 64), SLATE + (255,))


def fill(x, y, w, h, colour, speckle=6):
    for j in range(y, y + h):
        for i in range(x, x + w):
            d = rng.randint(-speckle, speckle)
            img.putpixel((i, j), tuple(max(0, min(255, c + d)) for c in colour) + (255,))


fill(0, 0, 24, 16, (122, 132, 148), 9)    # body
fill(0, 16, 22, 12, (82, 90, 110))        # head: darker slate
fill(24, 0, 16, 10, (158, 166, 180))      # wings: pale grey...
for x in (29, 33):                        # ...with the rock dove's two dark bars
    fill(x, 0, 2, 10, (52, 54, 66), 3)
fill(24, 10, 14, 10, (96, 102, 118))      # wingtips
fill(35, 10, 3, 10, (52, 54, 66), 3)
fill(24, 20, 16, 10, (130, 138, 154))     # tail, dark end band
fill(24, 26, 16, 3, (48, 50, 62), 3)
for j in range(24, 32):                   # chest and neck: green to purple sheen
    for i in range(40, 48):
        base = (72, 122, 104) if j < 28 else (118, 90, 132)
        fill(i, j, 1, 1, base, 14)
fill(48, 0, 8, 8, (58, 54, 60), 3)        # beak
fill(56, 0, 8, 8, (186, 92, 92), 5)       # legs
for eye in ((1, 20), (7, 20)):
    img.putpixel(eye, (232, 128, 36, 255))

OUT.parent.mkdir(parents=True, exist_ok=True)
img.save(OUT)
print("wrote", OUT)
