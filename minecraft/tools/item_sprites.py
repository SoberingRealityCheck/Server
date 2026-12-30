#!/usr/bin/env python3
"""Draws our 16x16 item icons.

usage: item_sprites.py CLIENT.jar RELIABLE_GLIDERS.jar

Drawn here as text, one letter a pixel, '.' clear. The game's own rules are followed: light from the top left,
an outline in a dark shade of the item's own colour (never black all round), three to five shades per material.
The Lethe bucket, way-home bone and carbon glider are repainted from the game's and Reliable Gliders' drawings.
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
    # a mind in a jar: folded, lit from inside, on a copper foot with one lamp still on
    "elysium_gear/thinking_machine": ({
        "a": "1b4650", "t": "1d5560", "w": "c9f4ee", "n": "0d6a74", "k": "1fb0ac", "l": "6cebd8", "m": "e2fff4",
        "D": "431c12", "B": "7d3a22", "C": "a9532f", "O": "d07a48", "L": "f6b27c", "G": "5aa58c"}, """
.....aaaaaa.....
....awttttta....
...awttttttta...
...awtlltlkta...
...atlmlnlmka...
...atmlknllna...
...atlnlnknka...
...atklknlkta...
...attnktkwta...
....attOBtta....
..DDDLOOCCBDDD..
..DLLOOOCCCBBD..
.DDDDDDDDDDDDDD.
.DLOOCmlCCGCBBD.
.DOCCCknCCBGBBD.
..DDDDDDDDDDDD..
"""),
    # a roll of black twill, its end coming apart
    "elysium_gear/carbon_fiber": ({
        "o": "12151c", "a": "20252f", "b": "333b49", "c": "4f5b6e", "d": "7c8da6", "e": "bccbe0"}, """
..........oo....
.........occo...
........oddcdo..
.......obedbdbo.
......occecbcboo
.....oddcdcacaoo
....obedbdbabao.
.oooccecbcbobo..
oddcocdcacaoo...
odoobodbabao....
ocobacobobo.....
.oboacbooo......
..ocbbaoo.......
...oooocd.......
.......bdc......
.........b......
"""),
    # the glider's wing, cut into a plate of the same carbon
    "elysium_gear/glider_upgrade_template": ({
        "o": "171a22", "a": "262b36", "b": "363e4c", "c": "4b5668", "d": "6b7a90",
        "w": "fff3d6", "y": "f7c56e", "z": "c9803a"}, """
...ooooooooo....
..oddccccccbo...
..odbabbabbao...
..ocabbybbaao...
..ocbbwyzbbao...
..obawwyzzabo...
..obwwyayzzao...
..owwybabyzzo...
..owyabbaayzo...
..obbabaabbao...
..ocabbabbabo...
..ocbabbabbao...
..obaabaababo...
...ooooooooo....
................
................
"""),
    # a three-clawed grapnel with its line
    "elysium_gear/grappling_hook": ({
        "D": "262a33", "M": "5f6878", "L": "a3aebd", "H": "e9eff5",
        "R": "4a2c17", "P": "8d5f33", "Q": "c99b5c"}, """
................
....DDDDDDD.....
..DDHHLLLLMDDD..
..DHLDDDDDMHLMD.
.DHLD..DHDHMMLD.
.DLD...DLHMMDLD.
.DD.....DMMLDLD.
.......DLMDDDLD.
......DLMD..DLD.
.....DLMD...DMD.
...RRDMD...DLMD.
..RQPRD...DHLD..
..RP.RR..DHLD...
..RQP.RR.DDD....
...RQPPQR.......
....RRRRPR......
"""),
    # our own companion: the drone's white shell and guns, with the pet's blue eyes
    "elysium_sentry/pet_drone": ({
        "o": "26282f", "W": "f3f1e6", "V": "d3d1c4", "U": "aba99d", "T": "7d7a72",
        "d": "14151a", "e": "50555f", "c": "25b4ea", "C": "d4fbff", "r": "b53a2e"}, """
...........o....
.....oooooeo....
....oWWVVrro....
...oWWVVrrUUo...
.oooWVVrrVUUooo.
oWVoWVVVVUUToVUo
oWVddddUUddddVUo
oVVdCcdTTdCcdUUo
oVVdccdTTdccdUTo
oVUddddTTddddTTo
oooooUUddTTooooo
.eo.oUUcCTTo.eo.
.eo..oUTTTo..eo.
.do...oooo...do.
................
................
"""),
    # the ring overhead makes the bow, the station its bright middle
    "elysium_atlas/orbital_key": ({
        "o": "191e2e", "s": "3f4a68", "m": "6d7b9c", "l": "aebbd4", "h": "eaf1fb",
        "t": "178a92", "c": "4be0d6", "C": "d2fff6"}, """
.....oooooo.....
....ohhllmmo....
...ohloooomso...
...olo.tt.oso...
...olotCctoso...
...omotcctoso...
...omo.tt.oso...
...osmoooosso...
....osmmmsso....
.....ooloo......
......olso......
......ocsooo....
......olshmo....
......ocsooo....
......olshlmo...
......ooooooo...
"""),
    # green cloth, brass corners, a pressed leaf and a marker ribbon
    "elysium_guide/guidebook": ({
        "d": "17291b", "s": "24482a", "g": "31603a", "G": "437c48", "H": "639f5d",
        "v": "8c9c45", "l": "cfd577", "L": "f4f1b4", "p": "f2e6c4", "P": "cdb68a", "r": "bf4431", "R": "8a2a22",
        "y": "b9812f", "Y": "f3cf7a"}, """
................
...dddddddddd...
..dYYHHHHHHYYd..
..dYHGGGGLGGyd..
..dsHGGGLLvGgd..
..dsGGGLLvlggd..
..dsGGLLvllggd..
..dsGGLvllvggd..
..dsGGlvlvgggd..
..dsGGvlvggggd..
..dsGvggggggsd..
..dyygggggsyyd..
..dssssssssssd..
..dPpppprpppPd..
...ddddddrddd...
.........R......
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
    """The river's dark, with its stars; the bucket itself stays as the game draws it."""
    if p[2] <= max(p[0], p[1]) + 20:
        return p
    star = {(5, 3): "f4f0ff", (9, 4): "b9b2f5", (11, 3): "f4f0ff"}.get((x, y))
    return rgb(star) + (255,) if star else ramp(["150e3c", "2c2178", "5a48c0"], (level(p) - 0.25) * 2.6)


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
        draw(colours, rows).save(folder(mod) / f"{item}.png")

    client, gliders = zipfile.ZipFile(sys.argv[1]), zipfile.ZipFile(sys.argv[2])

    def source(jar, space, name):
        return Image.open(io.BytesIO(jar.read(f"assets/{space}/textures/item/{name}.png")))

    atlas = folder("elysium_atlas")
    repaint(source(client, "minecraft", "water_bucket"), lethe).save(atlas / "lethe_bucket.png")
    repaint(source(client, "minecraft", "bone"), bone(True)).save(atlas / "charred_bone.png")
    repaint(source(client, "minecraft", "bone"), bone(False)).save(atlas / "burnt_bone.png")

    # the same glider in carbon and a paler cloth, which dye still tints
    frame, cloth = ["12151c", "2d3441", "5c6a80", "a9bcd2"], ["59666c", "a9b7bb", "eef5f5"]
    gear = folder("elysium_gear")
    repaint(source(gliders, "reliable_gliders", "glider_icon_frame"),
            lambda x, y, p: ramp(frame, (level(p) - 0.1) * 2.2)).save(gear / "carbon_glider_icon_frame.png")
    repaint(source(gliders, "reliable_gliders", "glider_icon_fabric"),
            lambda x, y, p: ramp(cloth, (level(p) - 0.4) * 1.8)).save(gear / "carbon_glider_icon_fabric.png")


if __name__ == "__main__":
    main()
