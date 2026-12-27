"""Draws the Atlas's marks for woken gates and warp towers: python3 tools/map_marks.py

Charcoal on a patch of bare paper, like the marks SketchPainter draws, with one touch of colour each: Estus gold and the
red of the tear for a gate, blue old-world light for a tower. The map finds them by their landmarks' ids, see MapMarks.
"""
from pathlib import Path
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/textures/atlas/marker"
SIZE, FINE = 64, 8
PAPER, LINE = (235, 212, 164), (46, 36, 32)
GOLD, RED, BLUE = (206, 142, 38), (140, 22, 34), (52, 116, 170)


class Sheet:
    """Lines in a square of 64 units, the middle at 32, 32."""
    def __init__(self, seed):
        self.random = random.Random(seed)
        self.image = Image.new("RGBA", (SIZE, SIZE), PAPER + (0,))

    def _lay(self, mask, colour, strength, grain):
        mask = mask.resize((SIZE, SIZE), Image.LANCZOS)
        if grain:
            noise = Image.new("L", (SIZE, SIZE))
            noise.putdata([self.random.randint(205, 255) for _ in range(SIZE * SIZE)])
            mask = ImageChops.multiply(mask, noise)
        mask = mask.point(lambda v: int(v * strength))
        self.image.alpha_composite(Image.merge("RGBA", [Image.new("L", (SIZE, SIZE), c) for c in colour] + [mask]))

    def backing(self, *points):
        mask = Image.new("L", (SIZE * FINE,) * 2)
        ImageDraw.Draw(mask).polygon([(x * FINE, y * FINE) for x, y in points], fill=255)
        mask = mask.filter(ImageFilter.GaussianBlur(2.2 * FINE)).point(lambda v: min(255, v * 2))
        self._lay(mask, PAPER, 0.93, False)

    def line(self, *points, width=2.6, colour=LINE, strength=1.0):
        """A stroke that wavers a little, and is pressed harder in its middle."""
        mask = Image.new("L", (SIZE * FINE,) * 2)
        draw = ImageDraw.Draw(mask)
        points = [(x + self.random.uniform(-0.45, 0.45), y + self.random.uniform(-0.45, 0.45)) for x, y in points]
        steps = 24
        for (x0, y0), (x1, y1) in zip(points, points[1:]):
            for i in range(steps + 1):
                t = i / steps
                r = width / 2 * (0.86 + 0.14 * self.random.random()) * FINE
                x, y = (x0 + (x1 - x0) * t) * FINE, (y0 + (y1 - y0) * t) * FINE
                draw.ellipse((x - r, y - r, x + r, y + r), fill=255)
        self._lay(mask, colour, strength, True)

    def fill(self, *points, colour, strength=1.0):
        mask = Image.new("L", (SIZE * FINE,) * 2)
        ImageDraw.Draw(mask).polygon([(x * FINE, y * FINE) for x, y in points], fill=255)
        self._lay(mask, colour, strength, True)

    def save(self, name):
        OUT.mkdir(parents=True, exist_ok=True)
        self.image.save(OUT / f"{name}.png")


def bow(x0, y0, x1, y1, out, n=7):
    """Points of a rib from its foot to the tip, bulging outwards."""
    return [(x0 + (x1 - x0) * t + out * 4 * t * (1 - t), y0 + (y1 - y0) * t) for t in (i / n for i in range(n + 1))]


def gate():
    s = Sheet(5)
    s.backing((4, 60), (8, 26), (32, 1), (56, 26), (60, 60))
    # The tear under its vault, a hearth to each side.
    s.fill((32, 26), (36, 35), (35, 46), (32, 53), (29, 46), (28, 35), colour=RED)
    s.line(*bow(12, 54, 31, 7, -5), width=3.6)
    s.line(*bow(52, 54, 34, 7, 5), width=3.6)
    s.line(*bow(22, 53, 31, 10, -3), width=2.0, strength=0.8)
    # One rib is broken, as they are.
    s.line((43, 53), (44, 44), (43.4, 35), width=2.0, strength=0.8)
    s.line((13, 35), (22, 33), width=1.5, strength=0.7)
    s.line((6, 55), (20, 56), (44, 55.5), (58, 56), width=2.8)
    s.line((14, 60), (32, 60.5), (50, 60), width=1.6, strength=0.7)
    for x in (24, 41):
        s.fill((x - 2.6, 54), (x - 1.8, 49.5), (x, 45.5), (x + 1.8, 49.5), (x + 2.6, 54), colour=GOLD)
    s.save("gate")


def tower():
    s = Sheet(8)
    s.backing((8, 62), (18, 34), (12, 4), (52, 4), (46, 34), (56, 62))
    # Shaded on one side, tapering, with the horned crown it shows on the skyline.
    s.fill((33, 25), (41, 25), (46, 57), (34, 57), colour=LINE, strength=0.62)
    s.line((18, 57), (24, 25), width=3.2)
    s.line((46, 57), (40, 25), width=3.4)
    s.line((24, 25), (17, 20), (14, 12), (17, 6), width=3.4)
    s.line((40, 25), (47, 20), (50, 12), (47, 6), width=3.4)
    s.line((17, 6), (21, 14), (27, 15), width=2.4)
    s.line((47, 6), (43, 14), (37, 15), width=2.4)
    s.line((23, 25), (41, 25), width=2.4)
    s.line((21.5, 38), (43, 39), width=1.5, strength=0.7)
    s.line((20, 47), (44, 48), width=1.5, strength=0.7)
    s.line((9, 58), (32, 57.5), (55, 58), width=2.8)
    # Its light.
    s.line((32, 21), (32, 2), width=3.0, colour=BLUE)
    s.fill((32, 14), (36, 19), (32, 24), (28, 19), colour=BLUE)
    s.save("warp_tower")


gate()
tower()
