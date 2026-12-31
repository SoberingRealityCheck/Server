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


def deer(base, coat, belly, legs, head, muzzle, antlers, tail, tail_tip, rump=None, spots=None, forehead=None, eye_ring=None):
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
    if spots:
        for f in ("right", "left", "top"):
            x0, y0 = BODY[f][:2]
            for x, y, p in list(pixels(img, BODY[f])):
                if (y - y0) % 3 == 1 and (x - x0 + (y - y0)) % 3 == 0 and lum(p) < 190: img.putpixel((x, y), spots + (p[3],))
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
    # the big northern form in its grey winter coat: dark, with a pale muzzle and dark forehead
    "deer_whitetail_northern": dict(coat=(110, 98, 88), belly=(218, 212, 200), legs=(120, 98, 78), head=(106, 94, 84),
                                    muzzle=(208, 200, 188), antlers=(196, 170, 130), tail=(92, 68, 52), tail_tip=(242, 240, 234),
                                    forehead=(70, 56, 46)),
    # smaller-bodied Hill Country form: paler and greyer, pale eye ring
    "deer_whitetail_texas": dict(coat=(156, 134, 108), belly=(228, 218, 196), legs=(160, 134, 104), head=(142, 122, 100),
                                 muzzle=(218, 208, 190), antlers=(220, 204, 170), tail=(124, 104, 84), tail_tip=(240, 238, 230),
                                 eye_ring=(232, 222, 200)),
    # mule deer: grey-brown, big white rump, white tail with a black tip, dark forehead
    "deer_mule": dict(coat=(122, 112, 100), belly=(192, 182, 164), legs=(132, 116, 98), head=(128, 118, 108),
                      muzzle=(206, 200, 188), antlers=(190, 168, 130), tail=(228, 224, 212), tail_tip=(34, 30, 28),
                      rump=(232, 228, 214), forehead=(66, 54, 46)),
    # Columbian black-tailed deer of the wet coast: dark brown, small pale rump, the tail nearly all black
    "deer_blacktail": dict(coat=(96, 78, 62), belly=(178, 162, 142), legs=(92, 72, 56), head=(92, 76, 62),
                           muzzle=(186, 174, 158), antlers=(164, 138, 102), tail=(38, 32, 30), tail_tip=(30, 26, 26),
                           forehead=(50, 40, 34)),
    # Coues deer of the Southwest's mountains: small, grizzled pale grey, white around the eyes
    "deer_coues": dict(coat=(144, 136, 128), belly=(230, 226, 216), legs=(156, 144, 130), head=(134, 128, 122),
                       muzzle=(222, 216, 206), antlers=(208, 190, 156), tail=(150, 122, 96), tail_tip=(244, 242, 236),
                       eye_ring=(184, 178, 170)),
    # the small whitetails of the tropics: thin, reddish tan all year
    "deer_whitetail_tropical": dict(coat=(150, 98, 64), belly=(226, 206, 176), legs=(152, 108, 76), head=(128, 94, 70),
                                    muzzle=(206, 184, 154), antlers=(206, 180, 138), tail=(134, 80, 46), tail_tip=(240, 236, 226)),
    # axis deer, brought to Hawaii in the 1860s: chestnut with rows of white spots and a white throat
    "deer_axis": dict(coat=(150, 96, 58), belly=(228, 218, 198), legs=(150, 108, 74), head=(136, 96, 66),
                      muzzle=(214, 200, 180), antlers=(176, 144, 104), tail=(110, 70, 46), tail_tip=(236, 232, 222),
                      spots=(228, 214, 190)),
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
    # the ocellated turkey of Yucatan: green-bronze, with blue tail tips
    "turkey_ocellated": dict(tips=(92, 150, 176), body=(52, 84, 70), wing_bar=(212, 206, 192)),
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
    return recolour(base, lambda p: ((104, 76, 60), 30) if lum(p) < 75 and max(p[:3]) - min(p[:3]) < 30 and lum(p) > 6 else None)


def spirit_bear(base):
    """The white Kermode bear of British Columbia: a black bear with a cream coat, not an albino."""
    return recolour(base, lambda p: ((206, 194, 166), 30) if lum(p) < 75 and max(p[:3]) - min(p[:3]) < 30 and lum(p) > 6 else None)


def glacier_bear(base):
    """The blue-grey glacier bear of the Yakutat and Glacier Bay ice."""
    return recolour(base, lambda p: ((97, 99, 105), 30) if lum(p) < 75 and max(p[:3]) - min(p[:3]) < 30 and lum(p) > 6 else None)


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


# Minecraft's CowModel: the body lies on its side, so its "front" face is the belly, "back" the spine,
# "top" the chest and "bottom" the rump; on the flanks columns run from back to belly
COW_HEAD, COW_MUZZLE, COW_BODY, COW_LEG = box(0, 0, 8, 8, 6), box(1, 33, 6, 3, 1), box(18, 4, 12, 18, 10), box(0, 16, 4, 12, 4)
# shaders push colour hard, so coats are painted duller than they look in photos
PINK = lambda p: p[0] > p[2] + 50 and lum(p) > 130  # udder, ears
EYE = lambda p: lum(p) < 35


def longhorn(base):
    """Texas Longhorn: dull red-brown and cream patches, freckled where they meet."""
    img = recolour(base, lambda p: None if PINK(p) else ((206, 196, 176), 165) if lum(p) > 110
                   else ((124, 84, 64), 55) if lum(p) > 30 else None)
    body = [r for r in COW_BODY.values()]
    for r in body:
        for x, y, p in list(pixels(img, r)):
            n = noise(x, y)
            if lum(p) > 150 and n < 0.20: img.putpixel((x, y), (142, 100, 78, 255))
            elif lum(p) <= 150 and n > 0.88: img.putpixel((x, y), (198, 186, 164, 255))
    return img


def hereford(base):
    """Hereford: dark mahogany with a white face, crest, chest, belly and socks."""
    calf = base.getpixel(COW_BODY["front"][:2])[3] == 0  # the calf has its own, smaller model
    img = base.copy()
    red, white = (82, 46, 38), (216, 208, 194)
    tint(img, [(0, 0, *img.size)], red, keep=lambda p: EYE(p) or PINK(p), contrast=0.45)

    def paint(rect, test, colour=white):
        x0, y0 = rect[:2]
        for x, y, p in list(pixels(base, rect)):
            if test(x - x0, y - y0):
                k = 1 + 0.08 * (noise(x, y) - 0.5)
                img.putpixel((x, y), tuple(min(255, round(c * k)) for c in colour) + (p[3],))

    everywhere = lambda x, y: True
    if calf:  # BabyCowModel: head, muzzle, upright body, four legs
        head = box(0, 18, 6, 6, 5)
        paint(head["front"], everywhere)
        paint(head["top"], everywhere)
        paint(head["bottom"], everywhere)
        paint(box(0, 0, 8, 6, 12)["bottom"], everywhere)
        for u, v in ((22, 18), (34, 18), (22, 27), (34, 27)):
            leg = box(u, v, 3, 6, 3)
            for f in ("front", "back", "right", "left"): paint(leg[f], lambda x, y: 3 <= y <= 4)
        ex, ey = head["front"][:2]
        for x, y, p in list(pixels(base, head["front"])):
            if EYE(p): img.putpixel((x, y), (34, 26, 24, 255))
        tint(img, list(box(12, 29, 4, 3, 1).values()), (184, 150, 140), keep=EYE, contrast=0.4)
        return img
    paint(COW_HEAD["front"], everywhere)
    paint(COW_HEAD["top"], lambda x, y: 1 <= x <= 6)
    paint(COW_HEAD["right"], lambda x, y: x >= 4 or (y >= 6 and x >= 2))
    paint(COW_HEAD["left"], lambda x, y: x <= 1 or (y >= 6 and x <= 3))
    paint(COW_HEAD["bottom"], everywhere)
    paint(COW_BODY["top"], lambda x, y: 2 <= x <= 9)                      # chest
    paint(COW_BODY["front"], lambda x, y: 2 <= x <= 9 or y < 5)           # belly
    paint(COW_BODY["right"], lambda x, y: x >= 9 - (y % 5 == 2))
    paint(COW_BODY["left"], lambda x, y: x <= (y % 5 == 2))
    paint(COW_BODY["back"], lambda x, y: y < 5 and 4 <= x <= 7)           # crest over the shoulders
    for f in ("front", "back", "right", "left"):
        paint(COW_LEG[f], lambda x, y: 8 <= y <= 10)
        paint(COW_LEG[f], lambda x, y: y == 11, (52, 44, 40))
    # face: dark eyes with a red patch above, pale pink-grey muzzle
    ex, ey = COW_HEAD["front"][:2]
    for x in (0, 1, 6, 7):
        img.putpixel((ex + x, ey + 3), ((34, 26, 24) if x in (1, 6) else (120, 84, 72)) + (255,))
        img.putpixel((ex + x, ey + 2), red + (255,))
    tint(img, list(COW_MUZZLE.values()), (184, 150, 140), keep=EYE, contrast=0.4)
    return img


# Minecraft's PigModel, laid out like the cow's
PIG_HEAD, PIG_SNOUT, PIG_BODY, PIG_LEG = box(0, 0, 8, 8, 8), box(16, 16, 4, 3, 1), box(28, 8, 10, 16, 8), box(0, 16, 4, 6, 4)


def red_wattle(base):
    """Red Wattle, a Texas heritage pig: brick-brown with darker patches, dark hooves and two neck wattles."""
    img = base.copy()
    tint(img, [(0, 0, *img.size)], (134, 88, 68), keep=lambda p: EYE(p) or (min(p[:3]) > 225), contrast=1.3)
    if img.width == 32:  # the piglet: same coat, a few darker patches
        for x, y, p in list(pixels(img, (0, 0, 32, 32))):
            if lum(p) > 40 and noise(x // 2 + 3, y // 2) < 0.14:
                img.putpixel((x, y), (round(p[0] * 0.66), round(p[1] * 0.64), round(p[2] * 0.64), p[3]))
        return img
    for part in (PIG_BODY, PIG_HEAD):
        for name, rect in part.items():
            if part is PIG_HEAD and name == "front": continue
            for x, y, p in list(pixels(img, rect)):
                if noise(x // 2 + 3, (y + x // 3) // 2) < 0.17:
                    img.putpixel((x, y), (round(p[0] * 0.64), round(p[1] * 0.62), round(p[2] * 0.62), p[3]))
    for f in ("front", "back", "right", "left"):
        x, y, w, h = PIG_LEG[f]
        tint(img, [(x, y + h - 2, w, 2)], (56, 40, 36), keep=lambda p: False, contrast=0.4)
    tint(img, list(PIG_SNOUT.values()), (164, 116, 104), keep=lambda p: lum(p) < 110, contrast=0.6)
    # wattles: a pale tassel with its shadow, low on each side of the jaw
    for face, columns in (("right", (5, 4)), ("left", (2, 3)), ("front", (0, 1))):
        x0, y0 = PIG_HEAD[face][:2]
        for dy in (4, 5, 6, 7):
            img.putpixel((x0 + columns[0], y0 + dy), (190, 140, 118, 255))
            img.putpixel((x0 + columns[1], y0 + dy), (64, 40, 34, 255))
    x0, y0 = PIG_HEAD["front"][:2]
    for dy in (4, 5, 6, 7):
        img.putpixel((x0 + 7, y0 + dy), (190, 140, 118, 255))
        img.putpixel((x0 + 6, y0 + dy), (64, 40, 34, 255))
    return img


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
    "rabbit_desert": dict(coat=(156, 136, 110), tail=(242, 240, 234)),  # pale, with thin fur
    # hares that change coat: elysium-north tells the game's texture rules which half of the year it is
    "rabbit_snowshoe": dict(coat=(116, 92, 72), ear_tip=(40, 32, 28), tail=(196, 186, 172)),
    "rabbit_snowshoe_winter": dict(coat=(228, 226, 222), ear_tip=(48, 42, 40), tail=(240, 240, 238)),
    "rabbit_arctic": dict(coat=(136, 132, 128), ear_tip=(34, 32, 32), tail=(238, 238, 236)),
    "rabbit_arctic_winter": dict(coat=(234, 234, 234), ear_tip=(30, 28, 30), tail=(244, 244, 244)),
    "rabbit_cottontail_eastern": dict(coat=(104, 84, 68), tail=(242, 240, 234)),  # redder and darker than the mountain one
}


# Naturalist 2.0.6 SnakeModel: the body and tail boxes (their length runs along d), the head, and the neck
SNAKE_BODY = [box(13, 16, 4, 3, 6), box(32, 11, 4, 3, 6), box(48, 7, 2, 2, 6)]
SNAKE_HEAD = [box(21, 0, 4, 2, 6), box(12, 46, 6, 2, 6), box(0, 0, 4, 2, 6), box(37, 46, 6, 2, 6)]
SNAKE_SKULL = box(31, 21, 6, 2, 6)  # the top of the head
# LizardModel and LizardTailModel
LIZARD_BODY, LIZARD_TAIL, LIZARD_NECK = box(0, 0, 6, 4, 10), box(28, 35, 3, 3, 10), box(8, 19, 6, 2, 6)
LONE_TAIL = box(0, 0, 3, 3, 10)


def dab(img, rect, colour, test):
    """Paint `colour` on the opaque pixels of rect where test(column, row), counted from its corner."""
    x0, y0 = rect[:2]
    for x, y, p in list(pixels(img, rect)):
        if test(x - x0, y - y0): img.putpixel((x, y), colour + (p[3],))


def along(b, colour, top, side):
    """A pattern down a box: top(across, along) on its back, side(along, down) on both flanks."""
    yield b["top"], colour, top
    for f in ("right", "left"): yield b[f], colour, side


def snake(base, coat, blotch=None, edge=None, spacing=3, bands=None, diamond=False, stripe=None, throat=None):
    # recolour all but the eyes and the pink tongue, keeping the shading
    img = base.copy()
    tint(img, [(0, 0, *img.size)], coat, keep=lambda p: lum(p) < 35 or p[2] > p[1] + 15, contrast=0.5)
    if throat:
        for b in SNAKE_BODY + SNAKE_HEAD: dab(img, b["bottom"], throat, lambda x, y: True)
    if stripe:  # one line down the back and one low on each flank
        for b in SNAKE_BODY:
            w = b["top"][2]
            for r, c, test in along(b, stripe, lambda x, y: x in ((w - 1) // 2, w // 2), lambda x, y: y == 1): dab(img, r, c, test)
    if not blotch: return img
    for b in SNAKE_BODY:
        mid = b["top"][2] // 2
        if diamond:  # a dark diamond with a pale rim
            d = lambda x, y: abs(x - mid + 0.5) + abs(y % spacing - 1)
            jobs = list(along(b, blotch, lambda x, y: d(x, y) <= 1, lambda x, y: x % spacing == 1 and y == 0))
            jobs += [(b["top"], edge, lambda x, y: d(x, y) == 1.5)]
        else:        # a row of blotches down the back, small spots on the flanks
            jobs = list(along(b, blotch, lambda x, y: 0 < x < b["top"][2] - 1 and y % spacing < spacing - 1,
                              lambda x, y: x % spacing == 0 and y == 1))
            if b["top"][2] <= 2: jobs.append((b["top"], blotch, lambda x, y: y % spacing == 0))
        for r, c, test in jobs: dab(img, r, c, test)
    for h in SNAKE_HEAD:  # two stripes back through the eyes
        dab(img, h["top"], blotch, lambda x, y: x in (0, h["top"][2] - 1) and y > 1)
    top = SNAKE_SKULL["top"]  # a dark patch between the eyes, splitting into two stripes down the neck
    dab(img, top, blotch, lambda x, y: (x in (1, 4) and y < 4) or (x in (2, 3) and y in (1, 2, 4)))
    if edge:
        dab(img, top, edge, lambda x, y: x in (0, 5) and y < 4)
    if bands:  # black and white rings before the rattle
        b = SNAKE_BODY[2]
        for f, r in b.items():
            if f in ("front", "back"): continue
            for k, c in enumerate(bands):
                dab(img, r, c, lambda x, y: (y if f in ("top", "bottom") else x) % 2 == k)
    return img


SNAKE = {
    "snake_diamondback": dict(coat=(128, 112, 96), blotch=(48, 36, 30), edge=(206, 192, 162), diamond=True,
                              spacing=3, bands=((28, 24, 22), (232, 228, 216))),
    "snake_prairie": dict(coat=(148, 146, 98), blotch=(84, 74, 46), spacing=3),
    "snake_bullsnake": dict(coat=(214, 176, 92), blotch=(70, 46, 28), spacing=2),
    # black bands on yellow-grey, and an all-black tail before the rattle
    "snake_timber": dict(coat=(138, 126, 98), blotch=(34, 28, 26), spacing=3, bands=((26, 22, 22), (26, 22, 22))),
    "snake_black_rat": dict(coat=(44, 42, 44), throat=(196, 190, 178)),
    "snake_garter": dict(coat=(62, 62, 48), stripe=(204, 190, 112), throat=(176, 178, 140)),
    # boa: brown saddles on tan; the islands' boas are darker and plainer
    "snake_boa": dict(coat=(168, 142, 112), blotch=(84, 50, 38), edge=(208, 188, 152), spacing=4, bands=((116, 52, 38), (190, 160, 122))),
    "snake_boa_dark": dict(coat=(112, 88, 66), blotch=(58, 42, 34), spacing=3),
    "snake_pine": dict(coat=(166, 156, 138), blotch=(44, 38, 36), spacing=3),
}


def lizard(base, coat, legs=None, collar=None, spots=None, stripes=None, blotches=None, tail=None):
    img = base.copy()
    eyes = lambda p: lum(p) < 35 or p[0] > p[1] + 90
    tint(img, [(0, 0, *img.size)], coat, keep=eyes, contrast=0.5)
    lone = img.width == 32  # the dropped tail has its own small texture
    boxes = [LONE_TAIL] if lone else [LIZARD_BODY, LIZARD_TAIL]
    if tail:
        tint(img, list((LONE_TAIL if lone else LIZARD_TAIL).values()), tail, contrast=0.5)
    if legs and not lone:
        tint(img, [(0, 19, 8, 3)], legs, contrast=0.4)
    for b in boxes:
        if spots:
            for r in (b["top"], b["right"], b["left"]): dab(img, r, spots, lambda x, y: (x * 2 + y * 3) % 5 == 0)
        if stripes:
            dab(img, b["top"], stripes, lambda x, y: x in (0, b["top"][2] - 2 if b["top"][2] > 3 else 2))
            for f in ("right", "left"): dab(img, b[f], stripes, lambda x, y: y == 1)
        if blotches:
            dab(img, b["top"], blotches, lambda x, y: y % 3 == 1 and x != b["top"][2] // 2)
    if collar and not lone:  # two black rings behind the head
        for f, r in LIZARD_NECK.items():
            if f in ("front", "back"): continue
            dab(img, r, collar, lambda x, y: (y if f in ("top", "bottom") else x) in (1, 3))
    return img


LIZARD = {
    "lizard_collared": dict(coat=(70, 122, 120), legs=(160, 146, 80), collar=(20, 20, 22), spots=(178, 196, 164),
                            tail=(150, 150, 96)),
    "lizard_horned": dict(coat=(142, 112, 86), blotches=(66, 46, 36), spots=(188, 172, 144)),
    "lizard_fence": dict(coat=(118, 110, 98), blotches=(48, 42, 38)),
    "lizard_anole": dict(coat=(98, 144, 72)),
    "lizard_whiptail": dict(coat=(62, 52, 40), stripes=(222, 208, 140), tail=(96, 122, 132)),
}

# Naturalist 2.0.6 DuckModel
DUCK_BODY, DUCK_TAIL, DUCK_NECK = box(0, 0, 6, 4, 7), box(27, 5, 4, 2, 3), box(52, 11, 3, 8, 3)
DUCK_BILL, DUCK_WING = box(26, 0, 3, 1, 3), box(42, 0, 1, 4, 6)


def duck(base, body, head, bill, crown=None, belly=None, wing_patch=None, scallop=None, neck=None):
    img = base.copy()
    eyes = lambda p: lum(p) < 35
    tint(img, faces(DUCK_BODY) + faces(DUCK_TAIL) + faces(DUCK_WING), body, keep=eyes, contrast=0.4)
    tint(img, faces(DUCK_NECK), head, keep=eyes, contrast=0.3)
    tint(img, faces(DUCK_BILL), bill, keep=eyes, contrast=0.2)
    if neck:  # the lower neck differs from the face
        for f in ("front", "back", "right", "left"):
            dab(img, DUCK_NECK[f], neck, lambda x, y: y > 4)
    if crown:
        dab(img, DUCK_NECK["top"], crown, lambda x, y: True)
        for f in ("front", "back", "right", "left"): dab(img, DUCK_NECK[f], crown, lambda x, y: y == 0)
    if scallop:
        for r in (DUCK_BODY["top"], DUCK_BODY["right"], DUCK_BODY["left"], DUCK_BODY["front"]):
            dab(img, r, scallop, lambda x, y: (x + 2 * y) % 4 == 0)
    if belly:
        dab(img, DUCK_BODY["bottom"], belly, lambda x, y: True)
        for f in ("right", "left", "front", "back"): dab(img, DUCK_BODY[f], belly, lambda x, y: y > 1)
    if wing_patch:
        for f in ("right", "left"): dab(img, DUCK_WING[f], wing_patch, lambda x, y: y == 1)
    return img


DUCK = {
    # mottled duck: dark scalloped brown, buff head with a dark cap, yellow bill, purple wing patch
    "duck_mottled": dict(body=(88, 66, 48), head=(184, 150, 108), bill=(234, 190, 48), crown=(70, 52, 38),
                         scallop=(150, 116, 80), wing_patch=(84, 70, 150)),
    # American black duck: sooty body, paler grey-brown face, olive-yellow bill, violet wing patch
    "duck_black": dict(body=(50, 40, 35), head=(142, 124, 100), bill=(172, 168, 70), crown=(58, 46, 38),
                       scallop=(80, 64, 52), wing_patch=(92, 72, 150)),
    # black-bellied whistling duck: chestnut, grey face, red-orange bill, black belly, white wing stripe
    "duck_whistling": dict(body=(98, 62, 46), head=(146, 142, 138), bill=(212, 92, 66), crown=(94, 58, 40),
                           neck=(104, 62, 44), belly=(22, 20, 20), wing_patch=(240, 238, 232)),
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
    for name, paint in (("spirit", spirit_bear), ("glacier", glacier_bear)):
        save(paint(load("black_bear/black_bear")), f"black_bear_{name}")
        save(paint(load("black_bear/black_bear_baby")), f"black_bear_{name}_baby")
    save(feral_hog(load("boar")), "boar_feral")
    save(javelina(load("boar")), "boar_javelina")
    for name, paint, src in (("cow_longhorn", longhorn, "cow/cow_temperate"), ("cow_hereford", hereford, "cow/cow_temperate"),
                             ("pig_red_wattle", red_wattle, "pig/pig_temperate")):
        save(paint(vanilla(src)), name)
        save(paint(vanilla(src + "_baby")), f"{name}_baby")
    for name, src in (("wolf_rocky", "wolf/wolf"), ("wolf_black", "wolf/wolf_black"), ("wolf_arctic", "wolf/wolf_snowy")):
        for state in ("", "_angry", "_tame"):
            for age in ("", "_baby"):
                img = vanilla(src + state + age)
                save(rocky_wolf(img) if name == "wolf_rocky" else img, name + state + age)
    for name, kw in RABBIT.items():
        save(rabbit(vanilla("rabbit/rabbit_brown"), **kw), name)
        baby = vanilla("rabbit/rabbit_brown_baby")
        save(recolour(baby, lambda p: (kw["coat"], 140) if lum(p) > 45 else None), f"{name}_baby")
    for name, kw in SNAKE.items():
        save(snake(load("snake/rattle_snake"), **kw), name)
    for name, kw in LIZARD.items():
        save(lizard(load("lizard/brown"), **kw), name)
        save(lizard(load("lizard/brown_tail"), **kw), f"{name}_tail")
    for name, kw in DUCK.items():
        save(duck(load("duck/duck"), **kw), name)
    print(f"wrote {len(list(OUT.glob('*.png')))} textures to {OUT}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
