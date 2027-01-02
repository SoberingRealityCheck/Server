#!/usr/bin/env python3
"""Draw the haze that creeps in from the edges of the view: heat_haze.png. usage: gen_assets.py (needs numpy, Pillow)"""
import pathlib
import numpy as np
from PIL import Image

W, H = 256, 144
rng = np.random.default_rng(7)


def noise(across, down):
    small = rng.random((down + 1, across + 1)).astype(np.float32)
    return np.asarray(Image.fromarray(small).resize((W, H), Image.BICUBIC))


y, x = np.mgrid[0:H, 0:W]
u, v = np.abs((x + 0.5) / W * 2 - 1), np.abs((y + 0.5) / H * 2 - 1)
edge = (u ** 3.2 + v ** 3.2) ** (1 / 3.2)  # 1 along the sides, more in the corners
# tongues that lick inwards, taller than wide
edge = edge + 0.20 * (noise(22, 7) - 0.5) + 0.12 * (noise(48, 16) - 0.5)
t = np.clip((edge - 0.62) / 0.55, 0, 1)
alpha = np.floor(t ** 1.5 * 14) / 14 * 0.85  # in steps, like the game's own overlays
hot, deep = np.array([255, 196, 92]), np.array([214, 62, 14])
color = hot + (deep - hot) * np.clip(t * 1.25, 0, 1)[..., None]
out = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_heat/textures/misc/heat_haze.png"
Image.fromarray(np.dstack([color, alpha * 255]).astype(np.uint8), "RGBA").save(out)
print("wrote", out)
