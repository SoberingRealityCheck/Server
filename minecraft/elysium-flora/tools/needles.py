#!/usr/bin/env python3
"""Neutral grey needles for minecraft:spruce_leaves, as a small resource pack that loads over Matcha's; and jungle leaves without fruit.

usage: needles.py      writes ../../client-overrides/global_packs/required_resources/elysium-needles

Matcha's own spruce leaf is painted brown. Our season palettes multiply a green onto a neutral texture of vanilla's
brightness (126), so on that brown every pinyon, fir and spruce came out brown-gold or black. The leaf keeps Matcha's bushy
model (block/cross_leaves: a cube with four crossed cards, whose upper and lower halves are "outer_top" and "outer_bottom").

Matcha paints yellow fruit on the crossed cards of its jungle leaves, which some sixteen of our trees are built from, palms
and maples among them. Those cards take Matcha's oak ones instead, grey and without fruit.
"""
import json, math, pathlib, random
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parents[2] / "client-overrides/global_packs/required_resources/elysium-needles"
SHADES = {"tip": 88, "stem": 164, "in": 132, "out": 108}
MEAN = 126                                          # vanilla's average, which the palettes are tuned to


def spray(px, x, y, size, wrap, r):
    """A shoot seen from outside: a pale stem with needles slanting down off both sides under a dark tip."""
    def put(i, j, shade):
        at = (i % wrap, j % wrap) if wrap else (i, j)
        if shade in ("in", "out") and r.random() < 0.22: return
        if wrap or 0 <= i < 32 and 0 <= j < 32: px[at] = SHADES[shade] + r.randint(-7, 7)
    put(x, y, "tip")
    for k in range(1, 4):
        put(x, y + k, "stem")
        put(x - 1, y + k, "in" if k % 2 else "out"); put(x + 1, y + k, "in" if k % 2 else "out")
    if size > 1:
        put(x, y + 4, "stem"); put(x - 2, y + 3, "out"); put(x + 2, y + 3, "out")


def save(px, side, name):
    level = MEAN / (sum(px.values()) / len(px))
    image = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    for at, v in px.items():
        g = min(255, round(v * level)); image.putpixel(at, (g, g, g, 255))
    path = OUT / "assets/elysium_needles/textures/block" / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True); image.save(path)
    return len(px) / side ** 2


def spread(place, gap, r):
    """The try furthest from the shoots so far, so that they neither clump nor line up."""
    done = []
    while True:
        best = max((place(r) for _ in range(12)), key=lambda p: min((gap(p, q) for q in done), default=0))
        done.append(best); yield best


def leaf(seed, cover):
    """The cube's faces: shoots all over, tiling at the edges."""
    r, px = random.Random(seed), {}
    gap = lambda p, q: math.hypot(*(min(abs(a - b), 16 - abs(a - b)) for a, b in zip(p, q)))
    for x, y in spread(lambda r: (r.randrange(16), r.randrange(16)), gap, r):
        spray(px, x, y, r.choice((1, 2, 2)), 16, r)
        if len(px) >= cover * 256: return px


def card(seed, cover, low):
    """A crossed card: shoots along an arch, so that the block's outline is ragged. The lower card hangs further down."""
    r, px = random.Random(seed), {}
    def place(r):
        a, d = r.uniform(0.02, 0.98) * math.pi, r.uniform(0.55, 1)
        return round(16 - 15 * d * math.cos(a)), round((28 if low else 17) - 16 * d * math.sin(a))
    for x, y in spread(place, math.dist, r):
        spray(px, x, y, r.choice((1, 2)), 0, r)
        if len(px) >= cover * 1024: return px


if __name__ == "__main__":
    print("faces %.2f, cards %.2f %.2f covered" % (save(leaf(11, 0.62), 16, "needles"), save(card(12, 0.25, False), 32, "needles_outer_top"),
                                                   save(card(13, 0.25, True), 32, "needles_outer_bottom")))
    model = OUT / "assets/minecraft/models/block/spruce_leaves.json"
    model.parent.mkdir(parents=True, exist_ok=True)
    model.write_text(json.dumps({"parent": "minecraft:block/cross_leaves", "textures": {
        "all": "elysium_needles:block/needles", "outer_top": "elysium_needles:block/needles_outer_top", "outer_bottom": "elysium_needles:block/needles_outer_bottom"}}, indent=1) + "\n")
    model.with_name("jungle_leaves.json").write_text(json.dumps({"parent": "minecraft:block/cross_leaves", "textures": {
        "all": "minecraft:block/jungle_leaves", "outer_top": "minecraft:block/oak_leaves_outer_top", "outer_bottom": "minecraft:block/oak_leaves_outer_bottom"}}, indent=1) + "\n")
    text = json.loads((OUT.parent / "elysium-season-text/pack.mcmeta").read_text())
    text["pack"]["description"] = "Neutral needles for spruce leaves and no fruit on jungle leaves, for our season colours"
    (OUT / "pack.mcmeta").write_text(json.dumps(text, indent=1) + "\n")
