#!/usr/bin/env python3
"""Draws our 16x16 item icons.

usage: item_sprites.py CLIENT.jar RELIABLE_GLIDERS.jar MATCHA_RESOURCES.zip

Drawn here as text, one letter a pixel, '.' clear. The game's own rules are followed: light from the top left,
an outline in a dark shade of the item's own colour (never black all round), three to five shades per material.
Colours and shapes come from vanilla and Matcha items, so ours sit beside theirs. The carbon fiber, Lethe bucket,
way-home bone and carbon glider are repainted from the game's, Matcha's and Reliable Gliders' drawings.
"""
import io
import re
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
    # back items hang as the elytra does: lopsided like the worn cloth, few folds, one dark edge. The weave of each dye is
    # laid over them by weaves(). A wound scarf and a torn length blown to one side
    "elysium_cloaks/cape": ({"a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
................
......aaaaaaa...
.....aeeddccba..
.....abbaaaabba.
....aeaccbbbaca.
....aefdaaaacba.
...aeeddccbbaca.
...aefdcdcbbaca.
..aeeddcdcbacba.
..aefddcdcbabaa.
.aeeddcdccba.ba.
.adddccbbbba.a..
aeeddacbbba.....
aeedaadcba......
.aea..acba......
..a....aa.......
"""),
    # a hood over dark, one shoulder draped
    "elysium_cloaks/cloak": ({"x": "262626", "a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
.....aaaaaa.....
....aeeedcca....
...aefeddccba...
...aeaaaaabca...
..aeaxxxxxaba...
..aeaxxxxxaca...
..adaxxxxxaca...
..aedaxxxaccba..
.aeeddaaaccbba..
.aefedc..bbacca.
aeeeddcdcbba.aba
aeefddcdccba.aba
aeeeddcdcbba..a.
aedaddccabca....
.aa.adca.aba....
.....aa...a.....
"""),
    "elysium_cloaks/cloak_overlay": ({"h": "cdb98f", "H": "ebddb8"}, """
................
................
................
................
................
................
................
................
................
.......hH.......
................
................
................
................
................
................
"""),
    # the same with its hood in a heap round the neck
    "elysium_cloaks/cloak_down": ({"x": "262626", "a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
................
................
.....aaaaaa.....
...aaexxxxcaa...
..aefeaxxaccba..
..aefeeaaccbca..
..aabeeddcbaba..
.aedaaaaaaabcca.
.aefedcccbbacca.
.aeeddc..bba.aba
aeeeddcdcbba.aba
aeefddcdccba.aba
aeeeddcdcbba..a.
aedaddccabca....
.aa.adca.aba....
.....aa...a.....
"""),
    "elysium_cloaks/cloak_down_overlay": ({"h": "cdb98f", "H": "ebddb8"}, """
................
................
................
................
................
................
................
................
................
.......hH.......
................
................
................
................
................
................
"""),
    # a poncho, longer on the left
    "elysium_cloaks/serape": ({"x": "262626", "a": "4a4a4a", "b": "6e6e6e", "c": "959595", "d": "bcbcbc", "e": "dedede", "f": "ffffff"}, """
................
.....aaaaaa.....
....aexxxxca....
...aefaaaaccaa..
..aefeedddccbba.
..aeeeddddccbba.
.aeeeeddddccccba
.aeeeeddddccccba
.aeeeeddddccccba
aeeeeedddcccccba
aefeeddddccccbaa
aeeeedddcccbaa..
aeeedddccbaa....
aaaaaaaaaa......
................
................
"""),
    "elysium_cloaks/serape_overlay": ({"w": "cfc4ab", "v": "a2977f"}, """
................
................
................
................
................
................
................
................
................
................
................
..............v.
............v.v.
..........w.v...
.w.w.w.w.w......
.w...w...w......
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


# --- the back items' weaves: one icon for each of the sixteen dyes and for undyed cloth, from the mod's own patterns ---

# the cloth's rows the weave covers on each icon, and how strongly its threads show
WOVEN = {"cape": (10, 15, 1.0), "cloak": (10, 14, 0.75), "cloak_down": (10, 14, 0.75), "serape": (4, 13, 1.0)}
UNDYED = {"cape": 0xB9A98C, "cloak": 0x6E5440, "cloak_down": 0x6E5440, "serape": 0xB98A46}
DYES = {"white": 0xF9FFFE, "orange": 0xF9801D, "magenta": 0xC74EBD, "light_blue": 0x3AB3DA, "yellow": 0xFED83D, "lime": 0x80C71F,
        "pink": 0xF38BAA, "gray": 0x474F52, "light_gray": 0x9D9D97, "cyan": 0x169C9C, "purple": 0x8932B8, "blue": 0x3C44AA,
        "brown": 0x835432, "green": 0x5E7C16, "red": 0xB02E26, "black": 0x1D1D21}


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


def soft(code):
    """A dye on an icon: keep in step with Weave.faded and ClothTint."""
    c = rgb(f"{code:06x}")
    grey = round(c[0] * 0.3 + c[1] * 0.59 + c[2] * 0.11)
    worn = tuple(round(v * 0.95) for v in mix(mix(c, (grey,) * 3, 0.4), (0xA8, 0x9A, 0x84), 0.2))
    return mix(worn, (0xFF, 0xFF, 0xFF), 0.24)


def patterns():
    source = (ROOT / "elysium-cloaks/src/main/java/dev/elysium/cloaks/client/Pattern.java").read_text()
    old = {n: rgb(c) for n, c in re.findall(r"([A-Z]+) = 0x([0-9A-F]{6})", source)}
    found = {}
    for name, a, b, rest in re.findall(r"^    ([A-Z_]+)\(Old\.(\w+), Old\.(\w+), (.*)\)[,;]$", source, re.M):
        rows, *figure = re.findall(r'"([^"]*)"', rest)
        found[name.lower()] = (old[a], old[b], rows, figure)
    assert set(found) == set(DYES) | {"undyed"}, found.keys()
    return found, old


def weaves():
    found, old = patterns()
    for item, (top, end, strength) in WOVEN.items():
        shades, cloth = SPRITES[f"elysium_cloaks/{item}"]
        trim = SPRITES.get(f"elysium_cloaks/{item}_overlay")
        rows = cloth.split()
        for name, (a, b, stripes, figure) in found.items():
            dye = soft(DYES.get(name, UNDYED[item]))
            icon = draw(*trim) if trim else Image.new("RGBA", (16, 16))
            if item == "serape":
                # the blanket's own order of stripes and figures, begun where the figures show whole
                lines = [line for c in stripes for line in (figure if c == "M" else [c])]
                while lines[0] == "." or len(lines) > end - top + 3:
                    lines = lines[1:]
            else:
                lines = ["b"] + figure[:4]
            for y in range(top, end):
                line = lines[(y - top) % len(lines)]
                for x, dot in enumerate(rows[y]):
                    thread = line[x % len(line)]
                    if thread == "." or dot not in "bcdef":
                        continue
                    colour = {"a": a, "b": b}[thread]
                    if sum((p - q) ** 2 for p, q in zip(colour, dye)) < 60 ** 2:       # never lost against the dye
                        far = sum((p - q) ** 2 for p, q in zip(old["CREAM"], dye)) >= 90 ** 2
                        colour = old["CREAM" if far else "CHARCOAL"]
                    light = {"b": 0.62, "c": 0.78, "d": 0.92, "e": 1.05, "f": 1.12}[dot]
                    icon.putpixel((x, y), tuple(min(255, round(v * light)) for v in mix(dye, colour, strength)) + (255,))
            icon.save(folder("elysium_cloaks") / f"{item}_{name}.png")


def main():
    for name, (colours, rows) in SPRITES.items():
        mod, item = name.split("/")
        if item.endswith("_overlay") and mod == "elysium_cloaks":
            continue        # part of every weave
        folder(mod).mkdir(parents=True, exist_ok=True)
        draw(colours, rows).save(folder(mod) / f"{item}.png")
    weaves()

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
