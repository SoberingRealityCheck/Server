#!/usr/bin/env python3
"""Paint the regional animal skins (skins.yaml) over Naturalist's and Minecraft's textures, keeping their shading.

usage: make_skins.py NATURALIST_JAR MINECRAFT_CLIENT_JAR   (needs Pillow)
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
    # a little stronger than life, so it reads apart from the Eastern at play distance
    "turkey_rio_grande": dict(tips=(240, 204, 138), body=(108, 80, 48), wing_bar=(176, 146, 104)),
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


def everything(img): return [(0, 0, img.width, img.height)]


def recolour(base, choose):
    """choose(pixel) -> (colour, mean lightness of the pixels it stands for), or None to leave the pixel."""
    img = base.copy()
    for x, y, p in list(pixels(img, (0, 0, img.width, img.height))):
        c = choose(p)
        if c:
            k = min(1.7, max(0.5, 1 + (lum(p) / c[1] - 1) * 0.8))
            img.putpixel((x, y), tuple(min(255, round(v * k)) for v in c[0]) + (p[3],))
    return img


def noise(x, y):
    """A fixed pseudo-random number in 0..1 for a pixel or cell."""
    return ((x * 374761393 + y * 668265263) ^ (x * y * 2246822519 + 3266489917)) % 1009 / 1009


def cinnamon_bear(base):
    """The brown colour phase of the black bear, common in the West; the muzzle stays as it is."""
    return recolour(base, lambda p: ((140, 82, 46), 30) if lum(p) < 75 and max(p[:3]) - min(p[:3]) < 30 and lum(p) > 6 else None)


def feral_hog(base):
    """Black hog blotched with grey-brown, from the Boar."""
    img = recolour(base, lambda p: ((50, 44, 42), 60) if 25 < lum(p) < 110 and p[0] < 140 else None)
    for x, y, p in list(pixels(img, (0, 0, 64, 64))):
        if lum(p) < 70 and noise((x + y // 2) // 3, y // 2) < 0.14:
            img.putpixel((x, y), (min(255, p[0] + 52), min(255, p[1] + 36), min(255, p[2] + 24), p[3]))
    return img


def javelina(base):
    """Collared peccary: grizzled grey with a pale collar, no long tusks."""
    img = recolour(base, lambda p: ((104, 100, 96), 60) if 25 < lum(p) < 110 and p[0] < 140 else None)
    img = recolour(img, lambda p: ((120, 114, 106), 210) if lum(p) > 170 and p[0] > p[2] + 40 else None)  # tusks
    body = box(0, 0, 10, 16, 9)
    for name in ("right", "front", "left", "back"):
        x, y, w, h = body[name]
        tint(img, [(x, y + 2, w, 2)], (214, 204, 184), keep=lambda p: False, contrast=0.4)
    return img


def longhorn(base):
    """Texas Longhorn: rust-red with cream blotches."""
    return recolour(base, lambda p: None if p[0] > p[2] + 50 and lum(p) > 130 else
                    ((232, 214, 182), 165) if lum(p) > 110 else ((158, 82, 42), 55) if lum(p) > 30 else None)


def hereford(base):
    """Hereford: solid deep red with a white face."""
    img = base.copy()
    for x, y, p in list(pixels(base, (0, 0, base.width, base.height))):
        if lum(p) > 30 and not (p[0] > p[2] + 50 and lum(p) > 130):  # not the eyes, hooves or pink
            k = 0.93 + 0.14 * noise(x, y // 2)
            img.putpixel((x, y), (round(126 * k), round(52 * k), round(32 * k), p[3]))
    head = box(0, 0, 8, 8, 6)
    tint(img, list(head.values()), (232, 226, 214), contrast=0.25,
         keep=lambda p: lum(p) < 35)
    return img


def red_wattle(base):
    """Red Wattle, a Texas heritage pig."""
    return recolour(base, lambda p: ((150, 76, 48), 160) if lum(p) > 80 and p[0] > p[2] + 20 else None)


def rocky_wolf(base):
    """Grizzled grey-tan wolf of the northern Rockies (the black phase is Minecraft's own black wolf)."""
    img = recolour(base, lambda p: ((98, 94, 88), 205) if lum(p) > 110 else None)
    for x, y, p in list(pixels(img, (0, 0, img.width, img.height))):
        if noise(x, y // 2) < 0.16 and 90 < lum(p) < 180:
            img.putpixel((x, y), (round(p[0] * 0.8), round(p[1] * 0.8), round(p[2] * 0.8), p[3]))
    return img


def rabbit(base, coat, ear_tip=None, tail=None):
    img = recolour(base, lambda p: (coat, 140) if lum(p) > 45 else None)
    if ear_tip:
        for u in (26, 32):
            ear = box(u, 0, 2, 5, 1)
            tint(img, [ear["top"]] + [(x, y, w, 2) for x, y, w, h in (ear[n] for n in ("right", "front", "left", "back"))],
                 ear_tip, keep=lambda p: False, contrast=0.3)
    if tail:
        tint(img, list(box(20, 16, 4, 4, 4).values()), tail, keep=lambda p: False, contrast=0.3)
    return img


RABBIT = {
    "rabbit_jack": dict(coat=(164, 146, 120), ear_tip=(28, 24, 22), tail=(52, 44, 38)),  # black-tailed jackrabbit
    "rabbit_cottontail": dict(coat=(128, 102, 78), tail=(242, 240, 234)),
}


def main(naturalist, client):
    z, mc = zipfile.ZipFile(naturalist), zipfile.ZipFile(client)
    png = lambda jar, path: Image.open(io.BytesIO(jar.read(path))).convert("RGBA")
    load = lambda n: png(z, f"assets/naturalist/textures/entity/{n}.png")
    vanilla = lambda n: png(mc, f"assets/minecraft/textures/entity/{n}.png")
    OUT.mkdir(parents=True, exist_ok=True)
    save = lambda img, name: img.save(OUT / f"{name}.png")
    for name, kw in DEER.items():
        save(deer(load("deer/deer"), **kw), name)
        fawn = load("deer/deer_baby")
        tint(fawn, [(0, 0, 32, 32)], kw["coat"], keep=lambda p: lum(p) < 35 or lum(p) > 215)
        save(fawn, f"{name}_baby")
    for name, kw in TURKEY.items():
        save(turkey(load("turkey"), **kw), name)
    save(vulture_black(load("vulture")), "vulture_black")
    save(cinnamon_bear(load("black_bear/black_bear")), "black_bear_cinnamon")
    save(cinnamon_bear(load("black_bear/black_bear_baby")), "black_bear_cinnamon_baby")
    save(feral_hog(load("boar")), "boar_feral")
    save(javelina(load("boar")), "boar_javelina")
    for name, paint, src in (("cow_longhorn", longhorn, "cow/cow_temperate"), ("cow_hereford", hereford, "cow/cow_temperate"),
                             ("pig_red_wattle", red_wattle, "pig/pig_temperate")):
        save(paint(vanilla(src)), name)
        save(paint(vanilla(src + "_baby")), f"{name}_baby")
    for name, src in (("wolf_rocky", "wolf/wolf"), ("wolf_black", "wolf/wolf_black")):
        for state in ("", "_angry", "_tame"):
            for age in ("", "_baby"):
                img = vanilla(src + state + age)
                save(rocky_wolf(img) if name == "wolf_rocky" else img, name + state + age)
    for name, kw in RABBIT.items():
        save(rabbit(vanilla("rabbit/rabbit_brown"), **kw), name)
        baby = vanilla("rabbit/rabbit_brown_baby")
        save(recolour(baby, lambda p: (kw["coat"], 140) if lum(p) > 45 else None), f"{name}_baby")
    print(f"wrote {len(list(OUT.glob('*.png')))} textures to {OUT}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
