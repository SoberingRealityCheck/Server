#!/usr/bin/env python3
"""Draws the small landscapes over a species' regional paragraph: textures/gui/scapes.png, one strip of 560 x 96 px below another.

White with alpha, four pixels to a unit of the page, as the other pencil drawings. KINDS is the order of Locals.SCAPES.
"""
import math, os, random
from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/assets/elysium_guide/textures/gui/scapes.png")
W, H, K = 560, 96, 4
KINDS = ["hills", "mesa"]


class Pen:
    def __init__(self, seed):
        self.r = random.Random(seed)
        self.im = Image.new("L", (W * K, H * K))
        self.d = ImageDraw.Draw(self.im)

    def line(self, pts, width=2.2, press=255):
        path = []
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            n = max(2, int(math.dist((x0, y0), (x1, y1)) * 1.5))
            path += [(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) for i in range(n)]
        path.append(pts[-1])
        a, b, c = (self.r.uniform(0, 6.3) for _ in range(3))
        for i, (x, y) in enumerate(path):
            t = i / max(1, len(path) - 1)
            x += 0.5 * math.sin(i * 0.06 + a); y += 0.6 * math.sin(i * 0.05 + b) + 0.3 * math.sin(i * 0.19 + c)
            w = width * (0.55 + 0.5 * math.sin(math.pi * (0.1 + 0.8 * t)) + 0.12 * math.sin(i * 0.09 + c)) * K / 2
            # It fades out towards both ends of the strip.
            edge = min(1, x / 50, (W - x) / 50)
            if edge > 0: self.d.ellipse((x * K - w, y * K - w, x * K + w, y * K + w), fill=int(press * edge))

    def butte(self, x, foot, wide, tall, press=255):
        """Cliff on top, a skirt of rubble below, and the cracks between."""
        r, skirt = self.r, tall * 0.42
        top = foot - tall
        self.line([(x - wide * 0.95, foot), (x - wide * 0.55, foot - skirt), (x - wide * 0.5, top + 3), (x - wide * 0.3, top), (x + wide * 0.28, top + 1),
                   (x + wide * 0.48, top + 4), (x + wide * 0.53, foot - skirt), (x + wide * 0.9, foot)], 2.3, press)
        self.line([(x - wide * 0.55, foot - skirt), (x + wide * 0.53, foot - skirt + 1)], 1.4, press * 0.7)
        for _ in range(int(wide / 7)):
            cx = x + r.uniform(-0.42, 0.42) * wide
            self.line([(cx, top + r.uniform(4, 9)), (cx + r.uniform(-1, 1), foot - skirt - r.uniform(1, tall * 0.2))], 1.2, press * 0.75)
        for _ in range(int(wide / 8)):
            cx = x + r.uniform(-0.6, 0.6) * wide
            self.line([(cx, foot - skirt * 0.7), (cx + (cx - x) * 0.14, foot - skirt * 0.25)], 1.1, press * 0.55)

    def bush(self, x, foot, size):
        for i in range(5):
            a = math.radians(200 + i * 35)
            self.line([(x, foot), (x + size * 0.6 * math.cos(a), foot + size * 0.7 * math.sin(a)), (x + size * math.cos(a), foot + size * math.sin(a))], 1.5)

    def juniper(self, x, foot, tall):
        self.line([(x, foot), (x + 1, foot - tall * 0.45)], 2.6)
        n = 11
        self.line([(x + tall * 0.42 * math.cos(i * math.tau / n) * self.r.uniform(0.8, 1.1), foot - tall * 0.68 + tall * 0.34 * math.sin(i * math.tau / n) * self.r.uniform(0.8, 1.15)) for i in range(n + 1)], 2)
        for _ in range(5):
            cx, cy = x + self.r.uniform(-0.25, 0.25) * tall, foot - tall * self.r.uniform(0.5, 0.85)
            self.line([(cx - 3, cy + 1), (cx, cy - 1.5), (cx + 3, cy + 1)], 1.2)


def mesa():
    p = Pen("mesa")
    p.butte(118, 70, 62, 40, 150); p.butte(452, 70, 92, 34, 150); p.butte(262, 74, 112, 58); p.butte(360, 73, 26, 44)
    p.line([(8, 76), (140, 73), (300, 77), (430, 74), (552, 77)], 2)
    p.line([(170, 84), (260, 82), (330, 85)], 1.3, 150); p.line([(390, 86), (450, 84), (500, 86)], 1.3, 150)
    p.juniper(64, 88, 30); p.juniper(92, 84, 18); p.juniper(506, 88, 26)
    for x, y, s in ((150, 87, 7), (214, 90, 9), (404, 90, 8), (470, 91, 7)): p.bush(x, y, s)
    return p


def hills():
    p = Pen("hills")
    far = [(x, 52 + 9 * math.sin(x / 47) + 5 * math.sin(x / 19 + 1)) for x in range(8, 553, 12)]
    near = [(x, 72 + 6 * math.sin(x / 70 + 2)) for x in range(8, 553, 12)]
    p.line(far, 2, 160); p.line(near, 2.3)
    for x, y, s in ((60, 82, 8), (130, 86, 10), (245, 84, 8), (330, 87, 11), (420, 84, 8), (500, 86, 9)): p.bush(x, y, s)
    return p


def main():
    sheet = Image.new("RGBA", (W, H * len(KINDS)), (255, 255, 255, 0))
    for i, kind in enumerate(KINDS):
        white = Image.new("RGBA", (W, H), (255, 255, 255, 255))
        white.putalpha(globals()[kind]().im.filter(ImageFilter.GaussianBlur(1.4)).resize((W, H), Image.LANCZOS))
        sheet.paste(white, (0, i * H))
    sheet.save(OUT, optimize=True)


if __name__ == "__main__":
    main()
