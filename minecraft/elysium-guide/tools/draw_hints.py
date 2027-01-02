#!/usr/bin/env python3
"""Draws the small margin drawings of a study page: textures/gui/hints.png, one row of 64 px cells in Study.ICONS order.

White with alpha, so the page tints them: faint pencil while a part is missing, ink once it is earned.
"""
import math, os, random
from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/assets/elysium_guide/textures/gui/hints.png")
ORDER = ["woods", "edge", "open", "water", "rock", "ridge", "dry", "snow", "dawn", "day", "dusk", "night",
         "spring", "summer", "autumn", "winter", "acorn", "cone", "pear", "cattail", "bark", "coin",
         "tea", "berry", "sage", "root", "agave", "spores", "track"]
CELL, K = 64, 6


class Pen:
    """Strokes with a slightly unsteady hand and a pressure that swells in the middle. Coordinates 0 to 32."""
    def __init__(self, name):
        self.r = random.Random(name)
        self.im = Image.new("L", (CELL * K, CELL * K))
        self.d = ImageDraw.Draw(self.im)

    def line(self, pts, width=1.7):
        s, path = CELL * K / 32, []
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            n = max(2, int(math.dist((x0, y0), (x1, y1)) * 4))
            path += [(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) for i in range(n)]
        path.append(pts[-1])
        a, b, c, e = (self.r.uniform(0, 6.3) for _ in range(4))
        for i, (x, y) in enumerate(path):
            t = i / max(1, len(path) - 1)
            x += 0.22 * math.sin(i * 0.17 + a) + 0.1 * math.sin(i * 0.53 + b)
            y += 0.22 * math.sin(i * 0.15 + c) + 0.1 * math.sin(i * 0.47 + e)
            w = width * (0.62 + 0.5 * math.sin(math.pi * min(1, max(0.08, t * 0.9 + 0.1)))) * s / 2
            self.d.ellipse((x * s - w, y * s - w, x * s + w, y * s + w), fill=255)

    def arc(self, cx, cy, r, a0, a1, width=1.7, ry=None):
        n = max(6, int(abs(a1 - a0) / 9))
        self.line([(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + (ry or r) * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)], width)

    def tree(self, x, foot, tall):
        self.line([(x, foot), (x, foot - tall)], 1.4)
        for i in range(4):
            y, half = foot - tall + 1 + i * tall * 0.21, 1.4 + i * tall * 0.075
            self.line([(x - half, y + 2.4), (x, y), (x + half, y + 2.4)], 1.4)

    def grass(self, x, foot, n, tall):
        for i in range(n):
            lean = (i - (n - 1) / 2) * 1.5
            self.line([(x + lean * 0.25, foot), (x + lean * 0.6, foot - tall * 0.6), (x + lean * 1.6, foot - tall)], 1.3)


def draw(name):
    p = Pen(name)
    ground = lambda y=26, a=4, b=28: p.line([(a, y), ((a + b) / 2, y - 0.6), (b, y)], 1.3)
    if name == "woods":
        for x, f, t in ((9, 25, 15), (17, 28, 21), (25, 25, 14)): p.tree(x, f, t)
    elif name == "edge":
        p.tree(8, 26, 19); p.tree(14, 26, 13); ground(26, 4, 29); p.grass(21, 26, 3, 5); p.grass(27, 26, 3, 4)
    elif name == "open":
        ground(25, 3, 29)
        for x, t in ((7, 8), (15, 12), (24, 9)): p.grass(x, 25, 5, t)
    elif name == "water":
        for y, a, b in ((12, 6, 26), (18, 3, 29), (24, 8, 24)):
            p.line([(a + (b - a) * i / 16, y + 1.3 * math.sin(i * math.pi / 2)) for i in range(17)], 1.6)
    elif name == "rock":
        p.line([(4, 26), (7, 16), (13, 12), (18, 17), (21, 26), (4, 26)]); p.line([(13, 12), (12, 19), (15, 26)], 1.2)
        p.line([(18, 18), (23, 16), (28, 21), (28, 26), (21, 26)], 1.5)
    elif name == "ridge":
        p.line([(2, 27), (10, 13), (13, 16), (19, 6), (30, 27)]); p.line([(19, 6), (18, 13), (21, 17), (19, 23)], 1.2); p.line([(10, 13), (10, 19)], 1.1)
    elif name == "dry":
        p.line([(16, 27), (16, 7)], 2.4); p.line([(16, 19), (10, 18), (9.5, 12)], 2); p.line([(16, 16), (22, 15), (22.5, 9)], 2); ground(27, 6, 27)
    elif name == "snow":
        p.line([(3, 25), (9, 21), (17, 23), (24, 20), (29, 24)])
        for x, y in ((8, 9), (17, 6), (25, 11), (13, 14), (21, 15)):
            for a in (0, 60, 120): p.line([(x - 1.9 * math.cos(math.radians(a)), y - 1.9 * math.sin(math.radians(a))), (x + 1.9 * math.cos(math.radians(a)), y + 1.9 * math.sin(math.radians(a)))], 0.9)
    elif name in ("dawn", "dusk"):
        p.arc(16, 21, 6.5, 180, 360); p.line([(3, 21.5), (29, 21.5)])
        for a in (200, 235, 270, 305, 340): p.line([(16 + r * math.cos(math.radians(a)), 21 + r * math.sin(math.radians(a))) for r in (9, 12.5)], 1.4)
        up = name == "dawn"
        p.line([(16, 30 if up else 24.5), (16, 24.5 if up else 30)], 1.4); y, d = (24.5, 2.4) if up else (30, -2.4)
        p.line([(13.6, y + d), (16, y), (18.4, y + d)], 1.4)
    elif name in ("day", "summer"):
        p.arc(16, 16, 5.6, 0, 360)
        for i in range(8 if name == "day" else 12):
            a = i * math.tau / (8 if name == "day" else 12) + 0.2; far = 12.5 if name == "day" or i % 2 else 14.5
            p.line([(16 + 8.4 * math.cos(a), 16 + 8.4 * math.sin(a)), (16 + far * math.cos(a), 16 + far * math.sin(a))], 1.4)
    elif name == "night":
        p.arc(15, 16, 10, 40, 320); p.arc(20.5, 16, 7.4, 58, 302)
        for x, y in ((25, 9), (28, 19)): p.line([(x - 1.4, y), (x + 1.4, y)], 1); p.line([(x, y - 1.4), (x, y + 1.4)], 1)
    elif name == "spring":
        p.line([(16, 29), (15.5, 22), (16, 15)], 1.5); p.line([(16, 25), (10, 20.5), (9.5, 24), (16, 26)], 1.3)
        for i in range(5):
            a = math.radians(-90 + 72 * i); p.arc(16 + 4.6 * math.cos(a), 10.5 + 4.6 * math.sin(a), 2.8, 0, 360, 1.3)
        p.arc(16, 10.5, 1.3, 0, 360, 1.3)
    elif name == "autumn":
        side = [(16, 4), (18.5, 9), (22, 8), (21.5, 13), (27.5, 13.5), (23.5, 18), (24.5, 21), (18, 21.5), (16, 24)]
        p.line(side, 1.5); p.line([(32 - x, y) for x, y in side], 1.5); p.line([(16, 9), (16, 30)], 1.3)
        p.line([(16, 19), (21, 15)], 1); p.line([(16, 19), (11, 15)], 1)
    elif name == "winter":
        for a in (90, 150, 210, 270, 330, 390):
            c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
            p.line([(16, 16), (16 + 12 * c, 16 + 12 * s)], 1.5)
            for t in (-35, 35): p.line([(16 + 7 * c, 16 + 7 * s), (16 + 7 * c + 4 * math.cos(math.radians(a + t)), 16 + 7 * s + 4 * math.sin(math.radians(a + t)))], 1.2)
    elif name == "acorn":
        p.arc(16, 13, 8, 180, 360, 1.7, 6); p.line([(8, 13), (16, 15), (24, 13)], 1.5); p.line([(16, 7), (17.5, 3)], 1.7)
        p.line([(9.5, 14), (10, 20), (13, 25), (16, 28.5), (19, 25), (22, 20), (22.5, 14)], 1.6)
        for x in (12, 16, 20): p.line([(x, 9), (x + 1, 12)], 1)
    elif name == "cone":
        p.line([(16, 4), (10, 10), (7.5, 18), (10, 25), (16, 28), (22, 25), (24.5, 18), (22, 10), (16, 4)], 1.5)
        for y, h in ((10, 5), (15, 7.5), (20, 7.8), (25, 5.5)):
            for i in range(3):
                x = 16 - h + h * 2 * i / 3; p.arc(x + h / 3, y - 1, h / 3, 0, 180, 1.2, 2.6)
    elif name == "pear":
        p.arc(13, 21, 6.5, 0, 360, 1.7, 8); p.arc(22, 11.5, 4.6, 0, 360, 1.6, 6); p.arc(9.5, 9.5, 2.3, 0, 360, 1.4, 3.2); p.arc(24.5, 3.6, 1.5, 0, 360, 1.2, 2)
        for x, y in ((11, 18), (15, 17), (12, 23), (16, 24), (22, 10), (21, 14)): p.line([(x - 1, y), (x + 1, y)], 0.9); p.line([(x, y - 1), (x, y + 1)], 0.9)
    elif name == "cattail":
        for x, t in ((12, 9), (20, 5)):
            p.line([(16, 29), (x, t + 9), (x, t - 3)], 1.3)
            for dx in (-1.1, 0, 1.1): p.line([(x + dx, t), (x + dx, t + 8)], 1.9)
        p.line([(15, 29), (8, 20), (5, 12)], 1.3); p.line([(17, 29), (25, 21), (28, 14)], 1.3)
    elif name == "bark":
        p.line([(11, 3), (10.5, 16), (11, 29)], 1.8); p.line([(21, 3), (21.5, 16), (21, 29)], 1.8)
        for x, y, w in ((12, 7, 4), (17, 11, 3), (12, 24, 3.5), (17, 27, 3)): p.line([(x, y), (x + w, y)], 1.6)
        p.line([(13, 14), (15.5, 13), (18.5, 14.5), (18, 18), (16, 21), (13.5, 19.5), (13, 14)], 1.3)
        p.line([(15, 15), (15, 19)], 1); p.line([(17, 15), (16.6, 18.5)], 1)
    elif name == "coin":
        p.arc(16, 16, 10.5, 0, 360, 1.8, 10.5); p.arc(16, 16, 8, 0, 360, 1, 8)
        p.line([(16, 10), (12.5, 16), (16, 22), (19.5, 16), (16, 10)], 1.4)
        for x, y in ((27.5, 5.5), (30, 10)): p.line([(x - 1.5, y), (x + 1.5, y)], 1); p.line([(x, y - 1.5), (x, y + 1.5)], 1)
    elif name == "tea":
        p.line([(6, 28), (13, 20), (24, 7)], 1.4)
        for x, y, a in ((13, 20, -95), (13, 20, 12), (18, 14, -110), (18, 14, 20), (23, 8, -52)):
            c, s = math.cos(math.radians(a)), math.sin(math.radians(a)); n = (-s, c)
            for k in (-1, 1): p.line([(x, y), (x + 4 * c + 2.3 * k * n[0], y + 4 * s + 2.3 * k * n[1]), (x + 9 * c, y + 9 * s)], 1.3)
    elif name == "berry":
        for x, y, r in ((11, 20, 5), (21, 21, 5.4), (16, 12, 4.6)):
            p.arc(x, y, r, 0, 360, 1.6); p.line([(x - 1.3, y + 1.5), (x, y + 0.2), (x + 1.3, y + 1.5)], 1)
        p.line([(16, 7.4), (18, 3)], 1.4); p.line([(18, 3.5), (23, 3), (27, 7), (22, 8), (18, 3.5)], 1.3)
    elif name == "sage":
        p.line([(16, 29), (16, 6)], 1.5)
        for y in (25, 20, 15, 10):
            for k in (-1, 1):
                w = 4 + (y - 6) * 0.28
                p.line([(16, y), (16 + k * w * 0.6, y - 4.6), (16 + k * w, y - 5)], 2)
        p.line([(16, 7), (16, 3)], 2.2)
    elif name == "track":
        # A canid's: four toes and a pad, the claws just marked.
        p.line([(10.5, 24), (12.5, 19), (16, 17), (19.5, 19), (21.5, 24), (19, 26.5), (16, 25), (13, 26.5), (10.5, 24)], 1.8)
        for x, y in ((8, 16), (12.6, 9.5), (19.4, 9.5), (24, 16)):
            p.arc(x, y, 2.3, 0, 360, 1.7, 3.4); p.line([(x, y - 5.2), (x + (x - 16) * 0.05, y - 6.8)], 1.1)
    elif name == "root":
        for k in (-1, 1): p.line([(16, 9), (16 + k * 4.5, 13), (16 + k * 3.4, 20), (16 + k * 1.2, 26), (16.5, 30)], 1.6)
        for x, y, dx in ((12.3, 17, -5), (19.6, 19, 5), (13.5, 23, -4)): p.line([(x, y), (x + dx, y + 3)], 1.1)
        for a in (-150, -115, -90, -62, -30): p.line([(16, 9), (16 + 8 * math.cos(math.radians(a)), 9 + 7 * math.sin(math.radians(a)))], 1.4)
    elif name == "agave":
        for a, n in ((-172, 11), (-150, 14), (-122, 17), (-90, 20), (-58, 17), (-30, 14), (-8, 11)):
            c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
            for k in (-1, 1): p.line([(16 - 1.6 * k * s, 26 + 1.6 * k * c), (16 + n * 0.5 * c - 1.8 * k * s, 26 + n * 0.5 * s + 1.8 * k * c), (16 + n * c, 26 + n * s)], 1.2)
        ground(28, 6, 26)
    elif name == "spores":
        p.line([(9, 29), (13, 20), (18, 11), (25, 4)], 1.5)
        for i in range(7):
            t = i / 7; x, y, w = 11 + 13 * t, 25 - 20 * t, 8.5 * (1 - t) + 1.5
            p.line([(x, y), (x - w * 0.8, y - w * 0.55)], 1.5); p.line([(x, y), (x + w * 0.85, y + w * 0.35)], 1.5)
        for x, y in ((22, 25), (25, 21), (27, 27), (18, 29)): p.arc(x, y, 0.5, 0, 360, 1.1)
    return p.im.filter(ImageFilter.GaussianBlur(1.6)).resize((CELL, CELL), Image.LANCZOS)


def main():
    sheet = Image.new("RGBA", (CELL * len(ORDER), CELL), (255, 255, 255, 0))
    for i, name in enumerate(ORDER):
        white = Image.new("RGBA", (CELL, CELL), (255, 255, 255, 255))
        white.putalpha(draw(name))
        sheet.paste(white, (i * CELL, 0))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    sheet.save(OUT)
    print("wrote", OUT)


if __name__ == "__main__":
    main()
