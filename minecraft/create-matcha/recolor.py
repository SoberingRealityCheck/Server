#!/usr/bin/env python3
"""Recolour Create's art into Matcha's metals.

    recolor.py OUT_DIR ASSETS_DIR [ASSETS_DIR ...]

Each ASSETS_DIR holds namespaces (create/, aeronautics/ ...). The result is the
body of a resource pack. It is made from art we may not redistribute, so it is
built privately and never committed.

Create paints every brass part from one set of colours and every andesite part
from another. We find those exact colours and move them, by brightness, onto
the colours Matcha uses for its own ingots. Wood, copper, glass, stone and
lights are not touched.
"""
import colorsys
import json
import os
import sys
from pathlib import Path

import numpy as np
from PIL import Image

HERE = Path(__file__).parent


def rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def lum(c):
    return (np.asarray(c, float) * (0.299, 0.587, 0.114)).sum(-1)


def gradient(stops, t):
    """Colour at brightness rank t (0 dark .. 1 light) along evenly read stops."""
    stops = np.array([rgb(s) for s in stops], float)
    pos = np.linspace(0, 1, len(stops))
    return np.stack([np.interp(t, pos, stops[:, i]) for i in range(3)], -1)


def match(px, metal):
    """Which pixels (N,3 ints) are painted in this metal."""
    src = np.array([rgb(c) for c in metal["source"]], int)
    dist = np.abs(px[:, None, :] - src[None]).max(-1).min(-1)
    hit = dist <= metal["tolerance"]
    rule = metal.get("tint_rule")
    if rule:
        r, g, b = px[:, 0], px[:, 1], px[:, 2]
        top, low = px.max(-1), px.min(-1)
        sat = (top - low) / np.maximum(top, 1)
        hit |= ((g >= r) & (g >= b) & (sat >= rule["min_sat"]) & (sat <= rule["max_sat"])
                & (r >= b - rule["blue_slack"]))
    loose = metal.get("loose")
    if loose:
        # For art painted outside the shared set: anything of this hue.
        hsv = np.array([colorsys.rgb_to_hsv(*(p / 255)) for p in px]).reshape(-1, 3)
        hue = hsv[:, 0] * 360
        a, b = loose["hue"]
        near = (hue >= a) & (hue <= b) if a <= b else (hue >= a) | (hue <= b)
        hit |= (near & (hsv[:, 1] >= loose["min_sat"]) & (hsv[:, 2] >= loose["min_val"]))
    return hit


def recolour(img, metals, use):
    im = np.array(img.convert("RGBA"))
    flat = im.reshape(-1, 4)
    seen = flat[:, 3] > 0
    px = flat[:, :3].astype(int)
    out = flat.copy()
    done = np.zeros(len(flat), bool)
    count = {}
    for name in use:
        m = metals[name]
        hit = match(px, m) & seen & ~done
        if hit.any():
            lo, hi = m["range"]
            t = np.clip((lum(px[hit]) - lo) / (hi - lo), 0, 1)
            out[hit, :3] = gradient(m["target"], t).round()
            done |= hit
        count[name] = int(hit.sum())
    return Image.fromarray(out.reshape(im.shape), "RGBA"), count


def rules_for(rel, cfg):
    for rule in cfg["files"]:
        if any(rel == p or rel.startswith(p.rstrip("*")) and p.endswith("*") for p in rule["match"]):
            return rule["metals"]
    return cfg["default"]


def main():
    out, sources = Path(sys.argv[1]), [Path(p) for p in sys.argv[2:]]
    cfg = json.loads(Path(os.environ.get("PALETTE", HERE / "palette.json")).read_text())
    changed = {}
    for assets in sources:
        for png in sorted(assets.glob("*/textures/**/*.png")):
            rel = png.relative_to(assets).as_posix()
            use = rules_for(rel.replace("/textures/", "/", 1), cfg)
            if not use:
                continue
            img = Image.open(png)
            new, count = recolour(img, cfg["metals"], use)
            if sum(count.values()) < cfg["min_pixels"]:
                continue
            dst = out / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            new.save(dst)
            meta = png.with_name(png.name + ".mcmeta")
            if meta.exists():
                (dst.parent / meta.name).write_bytes(meta.read_bytes())
            changed[rel] = count
    print(f"{len(changed)} textures recoloured")
    for name in cfg["metals"]:
        print(f"  {name}: {sum(1 for c in changed.values() if c.get(name))} files")


if __name__ == "__main__":
    main()
