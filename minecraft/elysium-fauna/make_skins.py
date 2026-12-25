#!/usr/bin/env python3
"""Paint the regional animal skins (skins.yaml) over Naturalist's textures, keeping their shading.

usage: make_skins.py NATURALIST_JAR   (needs Pillow)
"""
import io, sys, zipfile
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parent / "textures"


def lum(p): return 0.299 * p[0] + 0.587 * p[1] + 0.114 * p[2]


def box(u, v, w, h, d):
    """The six face rectangles (x, y, width, height) of a model box at texture offset u, v."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def pixels(img, rect):
    x0, y0, w, h = rect
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            p = img.getpixel((x, y))
            if p[3]: yield x, y, p


def tint(img, rects, colour, keep=lambda p: lum(p) < 35, contrast=0.8):
    """Recolour the rectangles to `colour`, carrying over each pixel's light and dark around their mean."""
    px = [q for r in rects for q in pixels(img, r) if not keep(q[2])]
    if not px: return
    mean = sum(lum(p) for _, _, p in px) / len(px)
    for x, y, p in px:
        k = 1 + (lum(p) / mean - 1) * contrast
        img.putpixel((x, y), tuple(min(255, round(c * k)) for c in colour) + (p[3],))


def faces(b, *names): return [b[n] for n in (names or b)]


# Naturalist 2.0.6 DeerModel boxes
BODY, HEAD, MUZZLE = box(0, 0, 10, 10, 18), box(41, 29, 6, 15, 6), box(44, 5, 4, 3, 4)
LEGS, TAIL, EARS = box(1, 48, 3, 14, 4), box(5, 11, 4, 4, 2), box(1, 6, 3, 2, 1)
ANTLERS = [box(0, 29, 10, 8, 10), box(0, 0, 2, 2, 2)]


def deer(base, coat, belly, legs, head, muzzle, antlers, tail, tail_tip, rump=None, forehead=None, eye_ring=None):
    img = base.copy()
    tint(img, faces(BODY, "top", "right", "left", "front", "back"), coat)
    tint(img, faces(BODY, "bottom"), belly)
    tint(img, faces(LEGS), legs)
    tint(img, faces(HEAD), head)
    tint(img, faces(MUZZLE), muzzle)
    tint(img, faces(EARS), head)
    tint(img, [r for b in ANTLERS for r in b.values()], antlers)
    tint(img, faces(TAIL), tail)
    tx, ty, tw, th = TAIL["back"]
    tint(img, [(tx, ty + th // 2, tw, th - th // 2)], tail_tip, keep=lambda p: False)
    if rump:
        x, y, w, h = BODY["back"]
        tint(img, [(x + 1, y, w - 2, h - 2)], rump, keep=lambda p: False, contrast=0.5)
    if forehead:
        tint(img, faces(HEAD, "top"), forehead)
    if eye_ring:  # the pixels around the eyes, which sit on the front of the head box
        x, y, w, h = HEAD["front"]
        eyes = [(px, py) for px, py, p in pixels(img, HEAD["front"]) if lum(p) > 230 or lum(p) < 35]
        for ex, ey in eyes:
            for nx, ny in ((ex, ey - 1), (ex, ey + 1)):
                if y <= ny < y + h and (nx, ny) not in eyes: img.putpixel((nx, ny), eye_ring + (255,))
    return img


DEER = {
    # warm grey-brown, cream belly, brown tail with white edge
    "deer_whitetail_eastern": dict(coat=(142, 104, 72), belly=(222, 206, 176), legs=(134, 100, 72), head=(130, 100, 74),
                                   muzzle=(196, 170, 138), antlers=(214, 190, 150), tail=(132, 82, 48), tail_tip=(238, 234, 224)),
    # smaller-bodied Hill Country form: paler and greyer, pale eye ring
    "deer_whitetail_texas": dict(coat=(156, 134, 108), belly=(228, 218, 196), legs=(160, 134, 104), head=(142, 122, 100),
                                 muzzle=(218, 208, 190), antlers=(220, 204, 170), tail=(124, 104, 84), tail_tip=(240, 238, 230),
                                 eye_ring=(232, 222, 200)),
    # mule deer: grey-brown, big white rump, white tail with a black tip, dark forehead
    "deer_mule": dict(coat=(122, 112, 100), belly=(192, 182, 164), legs=(132, 116, 98), head=(128, 118, 108),
                      muzzle=(206, 200, 188), antlers=(190, 168, 130), tail=(228, 224, 212), tail_tip=(34, 30, 28),
                      rump=(232, 228, 214), forehead=(66, 54, 46)),
    # elk: tawny body, dark neck, head and legs, cream rump
    "deer_elk": dict(coat=(172, 134, 90), belly=(104, 74, 50), legs=(76, 52, 36), head=(78, 52, 36),
                     muzzle=(128, 100, 76), antlers=(150, 118, 80), tail=(222, 196, 148), tail_tip=(222, 196, 148),
                     rump=(224, 200, 152)),
}


def turkey(base, tips, body, wing_bar=None):
    """Subspecies are told apart by the colour of the tail tips and rump."""
    img = base.copy()
    tail, wing, trunk = box(0, 36, 11, 6, 2), box(43, 19, 1, 9, 7), box(0, 14, 9, 10, 12)
    tint(img, faces(trunk) + faces(wing), body, contrast=1.0)
    fan = (0, 47, 50, 17)  # the flat fan, both sides
    for x, y, p in list(pixels(img, fan)) + [q for r in tail.values() for q in pixels(img, r)]:
        if lum(p) > 110:  # the pale band
            k = lum(p) / 170
            img.putpixel((x, y), tuple(min(255, round(c * k)) for c in tips) + (p[3],))
    if wing_bar:
        for name in ("right", "left"):
            x, y, w, h = wing[name]
            for row in (y + 3, y + 6):
                for i in range(x + 1, x + w):
                    img.putpixel((i, row), wing_bar + (255,))
    return img


TURKEY = {
    "turkey_eastern": dict(tips=(150, 78, 36), body=(46, 36, 30)),
    "turkey_rio_grande": dict(tips=(208, 164, 100), body=(62, 48, 34)),
    "turkey_merriams": dict(tips=(240, 234, 214), body=(28, 30, 36), wing_bar=(190, 188, 180)),
}


def vulture_black(base):
    """Black all over, bare grey head, a pale patch under each wing tip."""
    img = base.copy()
    feet = set((x, y) for r in box(46, 15, 3, 2, 3).values() for x, y, _ in pixels(img, r))
    for y in range(img.height):
        for x in range(img.width):
            p = img.getpixel((x, y))
            if not p[3] or lum(p) < 25 or lum(p) > 235: continue
            r, g, b = p[:3]
            if (x, y) in feet: c, k = (150, 146, 136), lum(p) / 100
            elif r > 110 and r > g * 1.3: c, k = (98, 92, 88), lum(p) / 150      # bare skin
            else: c, k = (30, 29, 31), min(1.6, max(0.6, lum(p) / 70))           # feathers and ruff
            img.putpixel((x, y), tuple(min(255, round(v * k)) for v in c) + (p[3],))
    x, y, w, h = box(0, 0, 13, 1, 9)["bottom"]
    tint(img, [(x + w - 5, y, 5, h)], (186, 182, 172), keep=lambda p: False)
    return img


def main(jar):
    z = zipfile.ZipFile(jar)
    load = lambda n: Image.open(io.BytesIO(z.read(f"assets/naturalist/textures/entity/{n}.png"))).convert("RGBA")
    OUT.mkdir(parents=True, exist_ok=True)
    for name, kw in DEER.items():
        deer(load("deer/deer"), **kw).save(OUT / f"{name}.png")
        fawn = load("deer/deer_baby")
        tint(fawn, [(0, 0, 32, 32)], kw["coat"], keep=lambda p: lum(p) < 35 or lum(p) > 215)
        fawn.save(OUT / f"{name}_baby.png")
    for name, kw in TURKEY.items():
        turkey(load("turkey"), **kw).save(OUT / f"{name}.png")
    vulture_black(load("vulture")).save(OUT / "vulture_black.png")
    print(f"wrote {len(list(OUT.glob('*.png')))} textures to {OUT}")


if __name__ == "__main__":
    main(sys.argv[1])
