#!/usr/bin/env python3
"""Draws the guide's charcoal lines: textures/gui/lines.png, eight rules of 800 x 16 px, then a row of eight 16 px dots.

White with alpha, four pixels to a unit of the page, so client/Pencil.java can tint them. Each rule wanders and wears
differently, like the contour lines of the map; Pencil picks one by the line's own seed.
"""
import math, os, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/assets/elysium_guide/textures/gui/lines.png")
W, H, N, K = 800, 16, 8, 3


def grain(seed, w, h):
    """The tooth of the paper: charcoal skips the hollows."""
    g = np.random.default_rng(seed).random((h, w)).astype(np.float32)
    g = np.asarray(Image.fromarray((g * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(0.8)), dtype=np.float32) / 255
    return np.clip((g - g.mean()) / g.std() * 0.16 + 0.86, 0.35, 1)


def rule(seed):
    r = random.Random(seed)
    im = Image.new("L", (W * K, H * K))
    d = ImageDraw.Draw(im)
    waves = [(r.uniform(0.5, 1.3), r.uniform(150, 420), r.uniform(0, 6.3)), (r.uniform(0.2, 0.5), r.uniform(35, 80), r.uniform(0, 6.3))]
    press = [(r.uniform(0.15, 0.3), r.uniform(90, 260), r.uniform(0, 6.3)), (0.12, r.uniform(20, 45), r.uniform(0, 6.3))]
    for i in range(0, W * K, 2):
        x = i / K
        y = H / 2 + sum(a * math.sin(x / l * 6.28 + p) for a, l, p in waves)
        w = 1.9 + sum(a * 2 * math.sin(x / l * 6.28 + p) for a, l, p in press)
        w *= min(1, 0.35 + x / 26, 0.3 + (W - x) / 40)
        d.ellipse(((x - w) * K, (y - w) * K, (x + w) * K, (y + w) * K), fill=255)
    a = np.asarray(im.filter(ImageFilter.GaussianBlur(1.6)).resize((W, H), Image.LANCZOS), dtype=np.float32)
    return a * grain(seed, W, H)


def dot(seed):
    r = random.Random(100 + seed)
    im = Image.new("L", (16 * K, 16 * K))
    d = ImageDraw.Draw(im)
    pts = [(8 + (5 + r.uniform(-0.9, 0.7)) * math.cos(t / 9 * 6.28), 8 + (5 + r.uniform(-0.9, 0.7)) * math.sin(t / 9 * 6.28)) for t in range(9)]
    d.polygon([(x * K, y * K) for x, y in pts], fill=255)
    return np.asarray(im.filter(ImageFilter.GaussianBlur(2)).resize((16, 16), Image.LANCZOS), dtype=np.float32) * grain(seed, 16, 16)


def main():
    alpha = np.zeros((H * (N + 1), W), dtype=np.float32)
    for i in range(N):
        alpha[i * H:(i + 1) * H] = rule(i)
        alpha[N * H:, i * 16:(i + 1) * 16] = dot(i)
    sheet = np.full((*alpha.shape, 4), 255, dtype=np.uint8)
    sheet[..., 3] = np.clip(alpha, 0, 255)
    Image.fromarray(sheet, "RGBA").save(OUT, optimize=True)
    print("wrote", os.path.normpath(OUT))


if __name__ == "__main__":
    main()
