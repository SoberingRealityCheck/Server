#!/usr/bin/env python3
"""Draws our 16x16 item icons.

usage: item_sprites.py CLIENT.jar RELIABLE_GLIDERS.jar MATCHA_RESOURCES.zip

Drawn here as text, one letter a pixel, '.' clear. The game's own rules are followed: light from the top left,
an outline in a dark shade of the item's own colour (never black all round), three to five shades per material.
Colours and shapes come from vanilla and Matcha items, so ours sit beside theirs. The carbon fiber, Lethe bucket,
way-home bone and carbon glider are repainted from the game's, Matcha's and Reliable Gliders' drawings.
"""
import io
import sys
import zipfile
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]


def folder(mod):
    return ROOT / mod.replace("_", "-") / f"src/main/resources/assets/{mod}/textures/item"


def rgb(code):
    return tuple(bytes.fromhex(code))


SPRITES = {
    # the dyed cloth of a cape, a rolled collar and two torn tails; its border and turquoise clasp are the overlay
    "elysium_cloaks/cape": ({"a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
................
.....abbbba.....
....abeeddba....
...abeddccbba...
..abbbccccbbba..
..aeebbbbbbdca..
..aefdcbbccdcba.
.aefedccbccddba.
.aefedccbccddca.
.aeeddccbbcddca.
.aeeddcbabcddcba
.aeddccbabbcdcca
adeddcba.abcddca
adedcba...abcdca
acdaba.....abaca
.a..a.......a.a.
"""),
    # a stepped border and a turquoise set in silver
    "elysium_cloaks/cape_overlay": ({"w": "e2d6bc", "v": "b3a588", "r": "94452f", "s": "8d9098", "S": "c9ccd2", "t": "3f9c94", "T": "79cfc2"}, """
................
................
................
.......Ss.......
......STts......
......stts......
.......ss.......
................
................
................
..rrrr....rrrr..
..w.ww....w.vv..
..ww.w....wv.v..
................
................
................
"""),
    # the dyed cloth of a cloak: a hood laid back, a torn mantle, a long torn body; patches and toggle are the overlay
    "elysium_cloaks/cloak": ({"a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
.....aaaaaa.....
....abedcdba....
...abeccbbdba...
...aebaaaabca...
..aeedbaabdcba..
.aefeddccddccba.
.aeeddddccdccca.
aeedbdcbdcbdcbca
abdababaababacba
.abeddccccbccba.
.aefddccbccdcba.
.aeedddcbcdccba.
.aeeddccbcddcca.
.aedbdccbcdbdca.
.adbadcaabcabca.
..a..a....a..a..
"""),
    # two sewn patches, a stitched line and a horn toggle
    "elysium_cloaks/cloak_overlay": ({"w": "e2d6bc", "v": "b3a588", "i": "4a6480", "I": "6883a0", "m": "7a4a38", "h": "cdb98f", "H": "ebddb8", "c": "6e5238"}, """
................
................
................
................
................
......cHhc......
................
................
................
................
...IwI..........
...wiw....mvm...
...IwI....vmv...
................
................
................
"""),
    # the dyed ground of a folded striped blanket; its stripes, diamonds and fringe are the overlay
    "elysium_cloaks/serape": ({"a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
................
..aaaaaaaaaaaa..
.aeeeedddddccca.
.aefeddddddccca.
.aeeedddddcccba.
.aeeedddddcccba.
.aeeedddddcccba.
.aeeedddddcccba.
.aeeedddddcccba.
.aeeedddddcccba.
.aeeedddddcccba.
.aedddddddcccba.
.abbbbbbbbbbbba.
................
................
................
"""),
    # bands, a row of diamonds and a fringe
    "elysium_cloaks/serape_overlay": ({"w": "e2d6bc", "v": "c0b193", "k": "3a322e", "K": "4d433d", "r": "94452f", "R": "a9553c", "i": "35506e", "t": "4b8f88"}, """
................
................
..RRRrrrrrrrrr..
..wwwwwwwvvvvv..
................
..tttttttttttt..
..KKwKKwkkvkkv..
..KwRwwRwvrvvr..
..KKwKKwkkvkkv..
..tttttttttttt..
................
..wwwwwwwvvvvv..
................
..w.w.w.v.v.v...
..w.w.v.w.v.v...
....w...v...v...
"""),
    # an old world computer: a plated steel orb round a lit ring, traces running out over the shell, one pink fault light
    "elysium_gear/thinking_machine": ({
        "o": "12131a", "a": "24262e", "b": "343841", "c": "4e5259", "d": "5e656f", "e": "7c8293", "E": "b4bccd",
        "n": "052a32", "t": "0a5060", "k": "009295", "l": "29dfeb", "m": "c8fbf7", "P": "d63fa6", "Q": "ff8fd6"}, """
................
.....bbbaao.....
...bbeEedtbao...
..bdeEedckcbao..
..beedccktccbo..
.bdedcklllkcbao.
.beedklnnnlkbao.
.ktkclnmlnlktko.
.accclnllnlcbto.
.accbklnnnlkbao.
.abbcbklllkbbao.
..abbtckcbbPao..
..oakbbtbbQPao..
...ooabbbaaoo...
.....oooooo.....
................
"""),
    # the glider's wing on Matcha's template plate
    "elysium_gear/glider_upgrade_template": ({
        "a": "2c2c31", "b": "505050", "c": "5e5e5e", "d": "18181c", "e": "35353c", "f": "3f3f45",
        "w": "f5cf84", "y": "e1a93a", "z": "a96712"}, """
................
....aaaaaaaaa...
...abccccccbca..
...acccbcbbbbd..
...dbbbbwbbbbd..
...dbbbwyybbfd..
...dbfwwyyybed..
...dfwwyfyyzed..
...dbwyfffyzbd..
...dcyfbbbfzbd..
...dbbbbbbbcfd..
...dfbbcccbbed..
...defbbffffed..
....deeffeddd...
.....ddddd......
................
"""),
    # a three-clawed grapnel in the steel of Matcha's mace, on a lead
    "elysium_gear/grappling_hook": ({
        "a": "3d3f43", "e": "1c1c1c", "f": "4e5259", "g": "5e656f", "d": "7c8293", "b": "9299ab", "c": "a3aabb",
        "P": "5e2f10", "Q": "85461b", "R": "ae734b"}, """
................
.....aaaaa......
...aabccddaaa...
..abdaeeagdbda..
..ada..abeafge..
..ae...adfgage..
.......afgeafe..
......adge.afe..
.....adge..afe..
....adge..adge..
..QRPge..adge...
.QRPQP...bge....
.QP.PQ...ee.....
.PRQQRP.........
..PPPPRQ........
................
"""),
    # our own companion: the drone's worn white shell, seen a little from the left, with the pet's blue eyes
    "elysium_sentry/pet_drone": ({
        "a": "85837a", "b": "373b35", "e": "e2dfd0", "d": "c6c2b2", "c": "a19e94", "f": "85837a", "h": "5f5d55",
        "k": "242423", "K": "3a3a3a", "g": "009295", "C": "8df1f4", "r": "84432d", "s": "9a5038"}, """
..........b.....
..........h.....
.....aaaaahb....
...aaeeedddfb...
..aeeedddsccfb..
..aeedddssccffb.
.bKKKKKKKKKkcfb.
.KKgCkKKgCKkkfhb
.KkggkKkggkkkKKk
.kKkkkkkkkkkfKhk
..bdcccccfffhKhk
KKKKKkcffffhhkkk
kkkkkkbffhhhhb..
.....bbbhhbbb...
........bb......
................
"""),
    # the trial key's shaft in steel; the ring overhead makes the bow, the station its bright middle
    "elysium_atlas/orbital_key": ({
        "a": "3d3f43", "b": "1c1c1c", "f": "4e5259", "g": "5e656f", "d": "7c8293", "e": "9299ab", "c": "a3aabb",
        "o": "cdd3de", "t": "009295", "T": "29dfeb"}, """
.....aaaaab.....
....acoeddgb....
....aea..bdb....
....ad.Tt.gb....
....ad.tt.gb....
....adb..agb....
....bgddggfb....
.....bfeafb.....
......adfb......
......aedb......
......edTb......
......aeddaa....
......aeoodb....
......deab......
......aeeeda....
......bbbbbb....
"""),
    # Matcha's book in moss-green cloth: a pressed leaf on the cover, a marker ribbon in the pages
    "elysium_guide/guidebook": ({
        "a": "2f3a1a", "b": "46562a", "d": "506230", "c": "5c7038", "e": "71894a", "f": "839c58", "g": "26310f",
        "h": "232c12", "m": "1b220d", "i": "6f6960", "j": "9e9486", "k": "80786c", "l": "bdb2a0",
        "L": "efe0a8", "v": "c9ad63", "r": "a42c2b", "R": "6f2322"}, """
................
........aaa.....
......aabcda....
....aabceLLda...
..aabceLvLLeda..
aabdceLLvLveeda.
abdeefLvLLfeecga
ahbceevLvecdggi.
hhjbcveecdggkjk.
hbljbdcdggkjjkag
.mbljbggkjjragmm
..mbljkjjkaRmm..
...mbljkggmmr...
....mbggmm..R...
.....mmm........
................
"""),
}


def draw(colours, rows):
    lines = rows.strip("\n").split("\n")
    if len(lines) != 16 or any(len(line) != 16 for line in lines):
        raise SystemExit(f"not 16 x 16: {[len(line) for line in lines]}\n{rows}")
    img = Image.new("RGBA", (16, 16))
    for y, line in enumerate(lines):
        for x, ch in enumerate(line):
            if ch != ".":
                img.putpixel((x, y), rgb(colours[ch]) + (255,))
    return img


def level(p):
    return (0.3 * p[0] + 0.59 * p[1] + 0.11 * p[2]) / 255


def ramp(shades, at):
    """The shade at 0..1 along dark-to-light shades, blended."""
    at = max(0, min(0.9999, at)) * (len(shades) - 1)
    low, high = rgb(shades[int(at)]), rgb(shades[int(at) + 1])
    return tuple(round(a + (b - a) * (at % 1)) for a, b in zip(low, high)) + (255,)


def repaint(img, colour):
    """Every solid pixel through colour(x, y, pixel)."""
    img = img.convert("RGBA")
    for y in range(img.height):
        for x in range(img.width):
            p = img.getpixel((x, y))
            if p[3]:
                img.putpixel((x, y), colour(x, y, p))
    return img


def lethe(x, y, p):
    """The river's dark, with its stars, in Matcha's iron bucket."""
    if p[2] <= max(p[0], p[1]) + 8:
        return p
    star = {(6, 4): "d9d2f7", (9, 3): "8f83d6"}.get((x, y))
    return rgb(star) + (255,) if star else ramp(["1b1440", "2f2673", "4c3f9e"], (level(p) - 0.31) * 7)


def twill(x, y, p):
    """Torn sheets of black cloth: the scrap's light and shade, with a diagonal weave over it."""
    if level(p) < 0.17:
        return ramp(["131417", "26282d"], level(p) * 6)
    return ramp(["1c1c1c", "313436", "4e5259", "7c8293", "a3aabb"], (level(p) - 0.1) * 1.9 + (-0.08, 0.0, 0.13, 0.0)[(x - y) % 4])


# cracks along the bone: gold where they are deepest, amber at the ends
CRACKS = {"ffe58a": [(12, 3), (9, 6), (5, 10)], "f2b01e": [(11, 4), (13, 3), (8, 7), (4, 11), (5, 11), (10, 5)],
          "a8620c": [(12, 2), (7, 7), (3, 11), (9, 7), (5, 12)]}
EMBERS = {spot: rgb(code) + (255,) for code, spots in CRACKS.items() for spot in spots}


def bone(lit):
    def colour(x, y, p):
        return lit and EMBERS.get((x, y)) or ramp(["14110f", "2b2522", "5b5049"], level(p) ** 1.5)
    return colour


def main():
    for name, (colours, rows) in SPRITES.items():
        mod, item = name.split("/")
        folder(mod).mkdir(parents=True, exist_ok=True)
        draw(colours, rows).save(folder(mod) / f"{item}.png")

    client, gliders, matcha = (zipfile.ZipFile(path) for path in sys.argv[1:4])

    def source(jar, space, name):
        return Image.open(io.BytesIO(jar.read(f"assets/{space}/textures/item/{name}.png")))

    atlas = folder("elysium_atlas")
    repaint(source(matcha, "minecraft", "water_bucket"), lethe).save(atlas / "lethe_bucket.png")
    repaint(source(client, "minecraft", "bone"), bone(True)).save(atlas / "charred_bone.png")
    repaint(source(client, "minecraft", "bone"), bone(False)).save(atlas / "burnt_bone.png")

    # the same glider in carbon and a paler cloth, which dye still tints
    frame, cloth = ["18181c", "333538", "5e656f", "9299ab"], ["6c6f6e", "aeb0ab", "dfe0da"]
    gear = folder("elysium_gear")
    scrap = repaint(source(client, "minecraft", "netherite_scrap"), twill)
    for spot, code in {(14, 11): "4e5259", (13, 12): "7c8293", (12, 13): "3d3f43", (11, 13): "4e5259"}.items():
        scrap.putpixel(spot, rgb(code) + (255,))       # loose threads
    scrap.save(gear / "carbon_fiber.png")
    repaint(source(gliders, "reliable_gliders", "glider_icon_frame"),
            lambda x, y, p: ramp(frame, (level(p) - 0.1) * 2.2)).save(gear / "carbon_glider_icon_frame.png")
    repaint(source(gliders, "reliable_gliders", "glider_icon_fabric"),
            lambda x, y, p: ramp(cloth, (level(p) - 0.4) * 1.8)).save(gear / "carbon_glider_icon_fabric.png")


if __name__ == "__main__":
    main()
