#!/usr/bin/env python3
"""Writes the elysium-glyphs resource pack: icons any text of ours can hold, as characters of the game's own font.

usage: glyphs.py

Fonts of one name are joined across packs, so the characters below work in every lang file, tooltip and message. Art that
exists (the game's, Matcha's, our items') is only pointed at; the rest is drawn here, one letter a pixel, '.' clear.

TIP icons hang down from their line: put them in a tooltip line and leave the next line empty.
BAR icons stand up from it, for the line above the hotbar. SMALL ones are as tall as a letter.
Start the line with §f, or the text's colour tints them.
"""
import json
from pathlib import Path

from PIL import Image

PACK = Path(__file__).resolve().parents[1] / "client-overrides/global_packs/required_resources/elysium-glyphs"
TIP, BAR, SMALL = 7, 13, 7

# character: (what it shows, file, height in pixels, how far it stands above the foot of the line)
ICONS = {
    0xEF00: ("breath underwater", "minecraft:mob_effect/water_breathing.png", 18, TIP),
    0xEF01: ("swift in water", "minecraft:mob_effect/dolphins_grace.png", 18, TIP),
    0xEF02: ("speed", "minecraft:mob_effect/speed.png", 18, TIP),
    0xEF03: ("higher jumps", "minecraft:mob_effect/jump_boost.png", 18, TIP),
    0xEF04: ("soft landing", "minecraft:mob_effect/slow_falling.png", 18, TIP),
    0xEF05: ("unseen", "minecraft:mob_effect/invisibility.png", 18, TIP),
    0xEF06: ("mending", "minecraft:mob_effect/regeneration.png", 18, TIP),
    0xEF07: ("hover", "minecraft:mob_effect/levitation.png", 18, TIP),
    0xEF08: ("stops a hit", "minecraft:mob_effect/resistance.png", 18, TIP),
    0xEF09: ("campfire", "campfire", 16, TIP),
    0xEF0A: ("goes on a chestplate", "minecraft:item/iron_chestplate.png", 16, TIP),
    0xEF0B: ("goes on a crossbow", "minecraft:item/crossbow_standby.png", 16, TIP),
    0xEF0C: ("mend with carbon fiber", "elysium_gear:item/carbon_fiber.png", 16, TIP),
    0xEF0D: ("knocks out machines", "spark", 16, TIP),
    0xEF10: ("grip a wall", "grip", 18, TIP),
    0xEF11: ("run along a wall", "run", 18, TIP),
    0xEF12: ("kick off a wall", "kick", 18, TIP),
    0xEF13: ("sweep all round", "sweep", 18, TIP),
    0xEF20: ("kindled fire", "kindled", 16, BAR),
    0xEF21: ("charred bone", "elysium_atlas:item/charred_bone.png", 16, BAR),
    0xEF22: ("Estus Ash", "minecraft:item/glowstone_dust.png", 16, BAR),
    0xEF23: ("Stabilized Estus", "minecraft:item/blaze_rod.png", 16, BAR),
    0xEF24: ("electron tube", "create:item/electron_tube.png", 16, BAR),
    0xEF25: ("antenna mast", "elysium_radio:block/antenna_mast.png", 16, BAR),
    0xEF26: ("turning shaft", "cog", 16, BAR),
    0xEF27: ("no sleep", "moon", 16, BAR),
    0xEF28: ("atlas", "elysium_map:item/atlas.png", 16, BAR),
    0xEF30: ("lamp, dark", "dark", 7, SMALL),
    0xEF31: ("lamp, lit", "lit", 7, SMALL),
    0xEF32: ("somebody", "person", 8, SMALL),
    0xEF33: ("nobody", "minecraft:gui/sprites/icon/ping_unknown.png", 8, SMALL),
    **{0xEF33 + n: (f"signal, {n} of 5", f"minecraft:gui/sprites/icon/ping_{n}.png", 8, SMALL) for n in range(1, 6)},
}

CREAM = {"o": "2b2420", "s": "e9d9b4", "h": "c8ae7e", "c": "8a5a3c", "d": "643c28", "w": "6f6d6a", "W": "8f8d88", "x": "4d4b49", "a": "f4f1e6", "b": "b9b4a6"}
FIRE = {"d": "4a2f1b", "l": "7d5532", "L": "a87b4a", "r": "d9531e", "y": "f59a23", "w": "ffe08a"}
GOLD = FIRE | {"r": "c98a10", "y": "ffcf3a", "w": "fffbd0"}
FLAMES = """
................
.......r........
.......rr.......
......ryr...r...
....r.ryyr.rr...
....rrryyyrr....
....ryyywyyr....
...rryywwyyrr...
...ryywwwwyyr...
...ryywwwwyyr...
....ryywwyyr....
..lLLLrwwrLLLl..
.lLddLLLLLLddLl.
.dlllddllddllld.
..dddlLLLLlddd..
....dddddddd....
"""
DRAWN = {
    "campfire": (FIRE, FLAMES),
    "kindled": (GOLD, FLAMES),
    "grip": (CREAM, """
xwwWww............
xWwwwwoooo........
xwwwwoccccoo......
xxxxxocccccco.....
xwwWoocsssccdo....
xwwwwoosossodo....
xWwwossosssddo....
xxxxossccddddoo...
xwwWoocccccddddo..
xwwwwwocccccdddo..
xWwwwwoccccccddo..
xxxxxoccccccddo...
xwwWohhoocccddo...
xwwwohho.ohhdo....
xWwwwoo..ohho.....
xxxxxx..ohho......
xwwWww..ooo.......
xwwwww............
"""),
    "run": (CREAM, """
..................
........oooo......
wwwxwWwoccccoowwww
wwwxwwocccccdowwww
wwwxwwocsssdddowww
xxxxxxossosdddoxxx
wWwwwwoossssdooowW
wwwwoosccccddddoww
wwwosscccccddoddow
xxxooocccccdoxooox
wwwxwocccccdoowwww
wwwxohhcccdhhhowww
wwwohhoooodhhhhoww
xxohhoxxxxooohhoxx
wWooowwxwWwwwooxwW
..................
..................
..................
"""),
    "kick": (CREAM, """
xwwWww............
xWwwww......oooo..
xwwwww.....occccoo
xxxxxx....occcccdo
xwwWww....ocsssddo
xwwwww....ossosddo
xWwwww...oosssssoo
xxxxxx.oosscccddo.
xwwWwwooocccccddo.
xwwwooo.occccddoo.
xWwohhhoocccddoddo
xxxohhhhhhcddo.ooo
xwwWoohhhhhdo.....
xwwwwwoo.ohho.a...
xWwwww...ohho..a..
xxxxxx..ohho.a..a.
xwwWww..ooo...a...
xwwwww.........a..
"""),
    "sweep": (CREAM, """
..................
......aaaaaa......
...aaabbbbbbaaa...
..aabb......bbaa..
.aab...oooo...baa.
.ab...occccoo..ba.
aab..occcccdo..baa
ab...ocsssddo...ba
ab...ossosddo...ba
ab..oosssssddo..ba
ab.osccccccddso.ba
aab.ooccccccdo.baa
.ab.ohhcccdhho.ba.
.aabohhoooohho....
..aabboo..oo......
...aaabbbb........
......aaaaa.......
..................
"""),
    "cog": ({"o": "3a3a3a", "g": "a8a8a8", "G": "dcdcdc", "k": "6f6f6f"}, """
................
......oooo......
..oo..oGgo..oo..
.oGgooGGggoogko.
.oggGGGGggggkko.
..oGGgggggggko..
..oGggkookggko..
ooGGgko..okggkoo
oGGggo....oggkko
oGgggo....oggkko
ooggggo..okggkoo
..ogggkookggko..
..ogggggggkkko..
.oggkgggkkkkkko.
.okkoogkkkooko..
..oo..okko..oo..
"""),
    "spark": ({"o": "0a5060", "c": "29dfeb", "w": "c8fbf7", "k": "3a3a3a", "K": "6f6f6f", "r": "b02a20"}, """
.........oooo...
........owco....
.......owco..o..
..o...owco..oco.
.oco.owco....o..
..o.owco........
...owcoooo......
...owwwwco......
...oooowco......
.....owco...o...
.o..owco...oco..
oco.oco.....o...
.o.owo..........
...oo......o....
...o......oco...
...........o....
"""),
    "moon": ({"m": "e8e6d0", "n": "c3c0a6", "k": "8e8b78", "r": "b02a20", "R": "e0483a"}, """
................
.............RR.
......mmm...RRr.
....mmmn...RRr..
...mmmn...RRr...
..mmmn...RRr....
..mmn...RRr.....
.mmmn..RRr......
.mmmn.RRr.......
.mmmnRRr........
.nmmRRrn.....k..
..nRRrnnnnnnnk..
..RRrnnnnnnnk...
.RRr.kknnkkk....
RRr....kk.......
.r..............
"""),
    "dark": ({"o": "3a352f", "g": "5d574e", "G": "857d70"}, """
.......
..ooo..
.oGggo.
.oggg o
.ogggo.
..ooo..
.......
""".replace(" o", "o.")),
    "lit": ({"o": "7a3c0c", "g": "ffb52e", "G": "fff3b8"}, """
..ooo..
.ogggo.
ogGGggo
ogGGggo
ogggggo
.ogggo.
..ooo..
"""),
    "person": ({"o": "2b2420", "s": "e9d9b4", "h": "c8ae7e"}, """
..oooo..
.ossho..
.osshho.
.oshho..
.ooooo..
osssshho
osssshho
oooooooo
"""),
}


def draw(name):
    colours, rows = DRAWN[name]
    lines = rows.split()
    wide = len(lines[0])
    if any(len(line) != wide for line in lines):
        raise SystemExit(f"{name}: uneven rows {[len(line) for line in lines]}")
    img = Image.new("RGBA", (wide, len(lines)))
    for y, line in enumerate(lines):
        for x, dot in enumerate(line):
            if dot != ".":
                img.putpixel((x, y), tuple(bytes.fromhex(colours[dot])) + (255,))
    return img


def main():
    art = PACK / "assets/elysium_glyphs/textures/font"
    art.mkdir(parents=True, exist_ok=True)
    for name in DRAWN:
        draw(name).save(art / f"{name}.png")
    providers = []
    for code, (_, file, height, ascent) in ICONS.items():
        providers.append({"type": "bitmap", "file": file if ":" in file else f"elysium_glyphs:font/{file}.png",
                          "height": height, "ascent": ascent, "chars": [chr(code)]})
    font = PACK / "assets/minecraft/font/default.json"
    font.parent.mkdir(parents=True, exist_ok=True)
    font.write_text(json.dumps({"providers": providers}, indent=1) + "\n")
    (PACK / "pack.mcmeta").write_text('{"pack":{"description":"Elysium icons for text","min_format":88,"max_format":88}}\n')
    kinds = {TIP: "tooltip", BAR: "above the hotbar"}
    rows = [f"| `\\u{code:04X}` | {what} | {'letter height' if h < 10 else kinds[a]} |" for code, (what, _, h, a) in ICONS.items()]
    (PACK / "README.md").write_text("# elysium-glyphs\n\nIcons as characters of the game's own font, for any text of ours. Written by `minecraft/tools/glyphs.py`; "
        "change that, not these files.\n\nBegin the text with `§f`, or its colour tints the icon. After a tooltip icon leave the next line empty.\n\n"
        "| character | shows | made for |\n|---|---|---|\n" + "\n".join(rows) + "\n")


if __name__ == "__main__":
    main()
