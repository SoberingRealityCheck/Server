"""Bison textures: the vanilla cold-climate cow (shaggy, horned) recoloured dark brown, head darkest, horns kept dull.
usage: make_bison.py CLIENT_JAR   (needs Pillow)"""
import io, sys, zipfile
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/textures/entity"
jar = zipfile.ZipFile(sys.argv[1])
for src, dst in (("cow_cold", "bison"), ("cow_cold_baby", "bison_baby")):
    im = Image.open(io.BytesIO(jar.read(f"assets/minecraft/textures/entity/cow/{src}.png"))).convert("RGBA")
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = px[x, y]
            if not a: continue
            lum = (0.3 * r + 0.59 * g + 0.11 * b) / 255
            k = 0.62 + 0.55 * lum                                # flatten the cow's patches into one coat
            coat = (78, 52, 34)
            if x < im.width // 2 and y < im.height // 4: coat = (48, 34, 24)     # head
            px[x, y] = (*(min(255, int(c * k)) for c in coat), a)
    im.save(OUT / f"{dst}.png")
