#!/usr/bin/env python3
"""Reproject one wide screenshot onto the six faces of the title-screen cube map.

The title screen is a cube seen from the inside by a camera at its centre. A
screenshot is a flat (pinhole) projection of part of the same view. So for every
pixel of every face: take the 3D ray through it, rotate the ray into the
screenshot camera, and project it to find the screenshot pixel it came from.

usage: bake_panorama.py SHOT.png OUT_DIR [--fov 110] [--pitch 22] [--size 1024]
  --fov    vertical field of view of the shot (Quake Pro = 110)
  --pitch  how far the shot camera looked up, in degrees (read off the horizon:
           atan((horizon_row - height/2) / focal_length))
"""
import argparse
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter


def rays(face, a, b):
    """World direction (x right, y up, z ahead) of face pixel (a right, b down)."""
    one = np.ones_like(a)
    return [(a, -b, one), (one, -b, -a), (-a, -b, -one),
            (-one, -b, a), (a, one, b), (a, -one, -b)][face]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("shot", type=Path)
    ap.add_argument("out", type=Path)
    ap.add_argument("--fov", type=float, default=110)
    ap.add_argument("--pitch", type=float, default=22)
    ap.add_argument("--size", type=int, default=1024)
    args = ap.parse_args()

    shot = np.asarray(Image.open(args.shot).convert("RGB"), np.float32)
    h, w, _ = shot.shape
    focal = (h / 2) / np.tan(np.radians(args.fov / 2))  # in pixels
    cos, sin = np.cos(np.radians(args.pitch)), np.sin(np.radians(args.pitch))
    t = (np.arange(args.size, dtype=np.float32) + 0.5) / args.size * 2 - 1
    a, b = np.meshgrid(t, t)
    args.out.mkdir(parents=True, exist_ok=True)

    for face in range(6):
        x, y, z = rays(face, a, b)
        depth = z * cos + y * sin          # distance along the shot camera's axis
        up = y * cos - z * sin
        ahead = np.maximum(depth, 0.05)    # rays behind the camera get pushed to an edge
        u = w / 2 + focal * x / ahead - 0.5
        v = h / 2 - focal * up / ahead - 0.5
        # Pixels the shot never saw repeat its nearest edge, blurred below.
        outside = np.maximum.reduce([-u, u - (w - 1), -v, v - (h - 1), (depth <= 0.05) * 1e4])
        u, v = np.clip(u, 0, w - 1.001), np.clip(v, 0, h - 1.001)
        i, j = u.astype(int), v.astype(int)
        fu, fv = (u - i)[..., None], (v - j)[..., None]
        top = shot[j, i] * (1 - fu) + shot[j, i + 1] * fu
        bottom = shot[j + 1, i] * (1 - fu) + shot[j + 1, i + 1] * fu
        sharp = Image.fromarray((top * (1 - fv) + bottom * fv + 0.5).astype(np.uint8))
        soft = sharp.resize((args.size // 8,) * 2, Image.BILINEAR)
        soft = soft.filter(ImageFilter.GaussianBlur(6)).resize(sharp.size, Image.BICUBIC)
        mask = Image.fromarray((np.clip(outside / 60, 0, 1) * 255).astype(np.uint8))
        Image.composite(soft, sharp, mask).save(args.out / f"panorama_{face}.png")


if __name__ == "__main__":
    main()
