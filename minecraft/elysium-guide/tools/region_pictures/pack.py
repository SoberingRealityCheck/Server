"""Cuts screenshots down to the guide's region pictures.

pack.py SHOTS reads SHOTS/<view>.png for every line of views.txt and writes
<ecoregion id>.jpg at 384 x 192. Views without a screenshot are listed, and keep their old picture.
"""
import os
import re
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../../src/main/resources/assets/elysium_guide/regions")
SIZE = (384, 192)  # Photos.REGION_W, REGION_H

shots, missing, total = sys.argv[1], [], 0
os.makedirs(OUT, exist_ok=True)
for line in open(os.path.join(HERE, "views.txt")):
    if not line.strip() or line.startswith("#"):
        continue
    view = line.split(":")[0]
    shot = os.path.join(shots, view + ".png")
    if not os.path.exists(shot):
        missing.append(view)
        continue
    im = Image.open(shot).convert("RGB")
    w, h = im.size
    left, top, wide = 0, round(h * 0.08), w  # a little less sky than ground
    if "crop=" in line:
        left, top, wide = map(int, line.split("crop=")[1].split(","))
    out = os.path.join(OUT, re.match(r"r(\d+)", view).group(1) + ".jpg")
    im.crop((left, top, left + wide, top + wide // 2)).resize(SIZE, Image.LANCZOS).save(out, quality=86, optimize=True)
    total += os.path.getsize(out)
print(total // 1000, "KB written; no screenshot for:", " ".join(missing) or "none")
