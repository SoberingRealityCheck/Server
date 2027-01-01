#!/usr/bin/env python3
"""Paint the grey inventory screens in Matcha's brown.

    make.py MODS_DIR CLIENT_JAR MATCHA_RP_ZIP OUT_PACK
    make.py --create ART_PACK ASSETS_DIR [ASSETS_DIR ...]

Matcha's resource pack repaints most of the game's own screens and leaves the rest, and every mod's, light grey. This
takes each of those pictures, moves its greys onto the browns Matcha uses for the same greys (RAMP, read off its chest,
dispenser and inventory pictures), and leaves every other colour alone.

OUT_PACK   the resource pack folder in client-overrides/global_packs/required_resources
--create   Create's and the airships' screens, whose art we may not publish: create-matcha/build.sh calls this to put them
           in its private pack. ART_PACK is that pack's folder; what it has repainted already is painted further
"""
import argparse, fnmatch, io, json, pathlib, shutil, sys, zipfile

import numpy as np
from PIL import Image

# grey in the game's pictures -> the same place in Matcha's
RAMP = {0: (0, 0, 0), 55: (27, 21, 17), 85: (41, 31, 24), 139: (67, 54, 42), 198: (96, 77, 58), 255: (127, 102, 77)}
STONE = {0: (0, 0, 0), 55: (29, 29, 29), 85: (35, 35, 35), 139: (58, 58, 58), 198: (82, 82, 82), 255: (106, 106, 106)}  # its stonecutter
MARK = (226, 211, 186)   # ticks and arrows that were white on a grey button
WINDOW = (27, 21, 17)    # behind the animal or the player
OUTLINE = (27, 21, 17)   # its empty-slot drawings

GUI = "assets/minecraft/textures/gui/"
VANILLA = [GUI + p for p in (
    "container/horse.png", "container/nautilus.png", "container/beacon.png", "container/enchanting_table.png", "container/crafter.png",
    "sprites/container/slot.png", "sprites/container/horse/chest_slots.png", "sprites/container/crafter/disabled_slot.png",
    "sprites/container/beacon/button*.png", "sprites/container/inventory/effect_background*.png")]
# Mods' pictures: pattern of the jar's name -> patterns of its files. "!" leaves files out.
MODS = {
    "jei-*": ["assets/jei/textures/jei/atlas/gui/*.png", "!*search_background*", "!*brewing_stand_bubbles*", "!*shadow*", "!*debug*", "!*/icons/*", "!*_filled*"],
    "fabric-api-*": ["assets/fabric/textures/gui/creative_buttons.png"],
    "naturalist-*": ["assets/naturalist/textures/gui/container/elephant.png"],
    "crittersandcompanions-*": ["assets/crittersandcompanions/textures/gui/*.png"],
    "voicechat-*": ["assets/voicechat/textures/gui/gui_*.png"],
    "AdvancedLootInfo-*": ["assets/ali/textures/gui/gui.png"],
    "elysium_mail.jar": ["assets/envelope/textures/gui/*.png", "!*/seal/*", "!*/letter*", "!*formatting_toolbar*", "!*spider*", "!*overlay*", "!*mail_icon*", "!*address_*button*"],
}
CREATE = ["assets/create/textures/gui/*.png", "assets/simulated/textures/gui/*.png",
          *("!*" + w + "*" for w in ("/title/", "logo", "platform_icons", "/icons", "clipboard", "advancement", "trainmap", "overlay", "value_settings", "stock_keeper.png", "jei/background",
                                     "greeble", "dither", "altitude", "assembler", "banner", "diagram", "steering_wheel", "lock.png"))]
# Small white drawings on Create's sheets that stay as they are (x0, y0, x1, y1)
KEEP = {
    "create/textures/gui/jei/widgets.png": [(19, 0, 92, 20), (0, 21, 19, 36), (0, 42, 53, 54), (0, 178, 12, 195), (0, 200, 171, 242)],  # arrows, light under a fan, question mark, dashed lines
    "create/textures/gui/assemble.png": [(0, 204, 86, 240)],      # trains
    "create/textures/gui/schedule_2.png": [(14, 236, 92, 254)],   # trains
}


def lut(ramp):
    return np.stack([np.interp(np.arange(256), list(ramp), [c[i] for c in ramp.values()]) for i in range(3)], -1).round().astype(np.uint8)


def runs(m):
    """Length of the unbroken row each marked pixel is in."""
    out = np.zeros(m.shape, int)
    for y, row in enumerate(m):
        x = 0
        while x < len(row):
            if not row[x]: x += 1; continue
            e = x
            while e < len(row) and row[e]: e += 1
            out[y, x:e] = e - x; x = e
    return out


def spots(m):
    """Marked pixels that touch, as lists of (y, x)."""
    left = set(zip(*map(list, np.nonzero(m))))
    while left:
        spot, todo = [], [left.pop()]
        while todo:
            y, x = p = todo.pop(); spot.append(p)
            near = {(y + i, x + j) for i in (-1, 0, 1) for j in (-1, 0, 1)} & left
            left -= near; todo += near
        yield spot


def paint(im, ramp=RAMP, marks=False, keep=()):
    a = np.array(im.convert("RGBA")); rgb = a[..., :3].astype(int)
    grey = (rgb.max(-1) - rgb.min(-1) <= 10) & (a[..., 3] > 0)
    out = a.copy()
    out[grey, :3] = lut(ramp)[rgb.mean(-1).round().astype(int)[grey]]
    black = (a[..., 3] > 0) & (rgb.max(-1) == 0)
    out[np.minimum(runs(black), runs(black.T).T) > 20, :3] = WINDOW
    if marks:
        white = grey & (rgb.min(-1) >= 225)
        long = np.maximum(runs(white), runs(white.T).T) >= 6
        rim = np.pad(a[..., 3] == 0, 3, constant_values=True)
        rim = np.any([np.roll(rim, (i, j), (0, 1)) for i in range(-3, 4) for j in range(-3, 4)], 0)[3:-3, 3:-3]
        for spot in spots(white):
            if len(spot) < 3 or any(long[p] for p in spot) or len(spot) < 20 and any(rim[p] for p in spot): continue   # the lit edge of a slot or a panel
            for p in spot: out[p][:3] = MARK
    for x0, y0, x1, y1 in keep: out[y0:y1, x0:x1] = a[y0:y1, x0:x1]
    return Image.fromarray(out)


def chosen(names, patterns):
    yes, no = [p for p in patterns if p[0] != "!"], [p[1:] for p in patterns if p[0] == "!"]
    return sorted(n for n in names if any(fnmatch.fnmatch(n, p) for p in yes) and not any(fnmatch.fnmatch(n, p) for p in no))


def create(pack, *sources):
    done = 0
    for assets in sources:
        files = {"assets/" + p.relative_to(assets).as_posix(): p for p in assets.rglob("*.png")}
        for n in chosen(files, CREATE):
            out = pack / n
            im = Image.open(out if out.exists() else files[n]).convert("RGBA")
            out.parent.mkdir(parents=True, exist_ok=True)
            paint(im, marks=True, keep=KEEP.get(n.removeprefix("assets/"), ())).save(out, optimize=True); done += 1
    if not done: raise SystemExit("none of Create's screens found")
    print(done, "of Create's screens painted")


def main():
    if sys.argv[1:2] == ["--create"]: return create(*map(pathlib.Path, sys.argv[2:]))
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for n in ("mods", "client", "matcha", "out"): ap.add_argument(n, type=pathlib.Path)
    a = ap.parse_args()
    game, matcha = zipfile.ZipFile(a.client), zipfile.ZipFile(a.matcha)
    read = lambda z, n: Image.open(io.BytesIO(z.read(n))).convert("RGBA")
    shutil.rmtree(a.out, ignore_errors=True)
    done = 0

    def save(root, name, im, z=None):
        nonlocal done
        p = root / name; p.parent.mkdir(parents=True, exist_ok=True); im.save(p, optimize=True); done += 1
        if z and name + ".mcmeta" in z.namelist(): (root / (name + ".mcmeta")).write_bytes(z.read(name + ".mcmeta"))

    for n in chosen(game.namelist(), VANILLA):
        if n in matcha.namelist(): print("Matcha has its own now, left:", n); continue
        save(a.out, n, paint(read(game, n)), game)
    for n in ("scroller", "scroller_disabled"):
        save(a.out, f"{GUI}sprites/container/stonecutter/{n}.png", paint(read(game, f"{GUI}sprites/container/stonecutter/{n}.png"), STONE), game)
    # The crossed-out arrow carries a piece of the panel behind it: put Matcha's there.
    for screen, at in (("grindstone", (92, 31)), ("cartography_table", (35, 31))):
        n = f"{GUI}sprites/container/{screen}/error.png"
        cross = np.array(read(game, n)); rgb = cross[..., :3].astype(int)
        cross[rgb.max(-1) - rgb.min(-1) <= 10] = 0
        cross = Image.fromarray(cross)
        under = read(matcha, f"{GUI}container/{screen}.png").crop((*at, at[0] + cross.width, at[1] + cross.height))
        under.alpha_composite(cross)
        save(a.out, n, under, game)
    for n in ("nautilus_armor", "nautilus_armor_inventory", "spear"):
        n = f"{GUI}sprites/container/slot/{n}.png"
        im = np.array(read(game, n)); im[im[..., 3] > 0] = (*OUTLINE, 255)
        save(a.out, n, Image.fromarray(im), game)
    for jar, patterns in MODS.items():
        found = list(a.mods.glob(jar))
        if not found: raise SystemExit(f"no {jar} in {a.mods}")
        z = zipfile.ZipFile(found[0])
        inner = [zipfile.ZipFile(io.BytesIO(z.read(n))) for n in z.namelist() if n.endswith(".jar")]
        names = 0
        for s in (z, *inner):
            for n in chosen(s.namelist(), patterns): save(a.out, n, paint(read(s, n)), s); names += 1
        if not names: raise SystemExit(f"{found[0].name}: nothing matches")
        print(f"{found[0].name}: {names}")
    (a.out / "pack.mcmeta").write_text(json.dumps({"pack": {"description": "The screens Matcha left grey, in its brown", "min_format": [88, 0], "max_format": [88, 0]}}, indent=1) + "\n")
    print(done, "pictures")


if __name__ == "__main__":
    main()
