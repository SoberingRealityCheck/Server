"""Paints the longlegs' two textures. Our own pixels, seeded: run to remake them."""
import random, sys
from pathlib import Path
from PIL import Image

out = Path(__file__).parent.parent / "src/main/resources/assets/elysium_longlegs/textures/entity"
r = random.Random(7)

hide = Image.new("RGBA", (16, 16))
for x in range(16):
    for y in range(16):
        base = r.choice([(10, 24, 32), (13, 32, 40), (8, 18, 26), (17, 40, 47)])
        if r.random() < 0.05:
            base = (24, 96, 104)          # a fleck
        hide.putpixel((x, y), (*base, 255))
hide.save(out / "hide.png")

glow = Image.new("RGBA", (16, 16))
for x in range(16):
    for y in range(16):
        glow.putpixel((x, y), (*r.choice([(96, 230, 220), (60, 200, 205), (150, 250, 232)]), 255))
glow.save(out / "glow.png")
