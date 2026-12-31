#!/usr/bin/env python3
"""Add Better Night's night sky to a local copy of Luster Shaders.

Usage:
    python3 patch_luster.py LUSTER_ZIP BETTER_NIGHT_ZIP [OUT_ZIP]

Reads the two zips the player already has, and writes a new shaderpack zip
next to the Luster one (default: <Luster name>_BetterNight.zip). The original
zips are not changed. Nothing from either pack is shipped with this script:
it only carries the glue code in bn_luster_main.glsl.

Tested against Luster v1.1b and Better Night v1.8. Other versions are refused
unless --force is given, because the patch anchors on exact lines.
"""
import argparse
import hashlib
import re
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent

LUSTER_SHA512 = (
    "df9b0e3b14a30ba44f3b9ea4788edfcdd89dd4a81f5a47e62141670a4ccc1ed8"
    "536a385ae644fcfcb65b45d4bc47e472e4be51b27df845f55e1431e3dd6ac731"
)

SKY = "shaders/lib/atmos/sky.glsl"
SETTINGS = "shaders/settings.glsl"
PROPS = "shaders/shaders.properties"
LANG = "shaders/lang/en_US.lang"
BN_OUT = "shaders/lib/betternight/better_night.glsl"

STAR_LINE = "    sky += draw_stars(celestial_dir, galaxy_luminance) * stars_visibility;\n"
STAR_REPLACEMENT = """#ifdef BETTER_NIGHT
    // Better Night sky (aurora, stars, constellations, shooting stars).
    // Its colours are display sRGB; bring them into Luster's linear working space.
    {
        float bn_night = smoothstep(0.10, 0.23, -sun_dir.y);
        if (bn_night > 0.0) {
            vec3 bn = srgb_eotf_inv(bn_night_sky(ray_dir)) * rec709_to_working_color;
            sky += bn * (BN_BRIGHTNESS * bn_night * stars_visibility);
        }
    }
#else
""" + STAR_LINE + "#endif\n"

DRAW_SKY_ANCHOR = "vec3 draw_sky(\n    vec3 ray_dir,\n    vec3 atmosphere,"
BN_INCLUDE = (
    "#if defined BETTER_NIGHT && defined PROGRAM_DEFERRED4\n"
    '#include "/lib/betternight/better_night.glsl"\n'
    "#endif\n\n"
)

SETTINGS_BLOCK = """
// Better Night sky (added by patch_luster.py)
#define BETTER_NIGHT // Replace Luster's stars with Better Night's stars, constellations, aurora and shooting stars
#define BN_BRIGHTNESS 1.00 // [0.10 0.25 0.50 0.75 1.00 1.50 2.00 3.00 4.00 6.00 8.00]
//#define BN_SKY_ROTATION // Stars turn with the sun and moon. Off matches Better Night without shaders, where the sky stays still
"""

LANG_BLOCK = """
option.BETTER_NIGHT=Better Night Sky
option.BETTER_NIGHT.comment=Replace Luster's stars with Better Night's stars, constellations, aurora and shooting stars. Settings for those are in lib/betternight/better_night.glsl.
option.BN_BRIGHTNESS=Better Night Brightness
option.BN_BRIGHTNESS.comment=Scales the Better Night sky after it is converted to Luster's lighting.
option.BN_SKY_ROTATION=Better Night Sky Rotation
option.BN_SKY_ROTATION.comment=Stars turn with the sun and moon. Off keeps them still, as Better Night does without shaders.
"""

# Better Night files, in the order its core/sky.fsh pulls them in.
BN_ROOTS = [
    "minecraft:yuzu/noise.glsl",
    "minecraft:yuzu/aurora.glsl",
    "minecraft:yuzu/stars.glsl",
    "minecraft:yuzu/shooting_stars.glsl",
]
# Vanilla includes the shim already covers.
BN_SKIP = {"minecraft:projection.glsl", "minecraft:matrix.glsl"}
INCLUDE_RE = re.compile(r"^\s*#include\s*<([a-z0-9_]+):([^>]+)>.*$", re.M)


def die(msg):
    sys.exit(f"error: {msg}")


def bn_path(ref):
    ns, path = ref.split(":", 1)
    return f"assets/{ns}/shaders/include/{path}"


def flatten_better_night(bn_zip):
    names = set(bn_zip.namelist())
    # Better Night zips may sit under a top folder.
    prefix = ""
    if bn_path("minecraft:yuzu/stars.glsl") not in names:
        hits = [n for n in names if n.endswith(bn_path("minecraft:yuzu/stars.glsl"))]
        if not hits:
            die("this does not look like Better Night (no yuzu/stars.glsl)")
        prefix = hits[0][: -len(bn_path("minecraft:yuzu/stars.glsl"))]

    seen = set()
    out = []

    def emit(ref):
        if ref in seen or ref in BN_SKIP:
            return
        seen.add(ref)
        name = prefix + bn_path(ref)
        if name not in names:
            die(f"Better Night file missing: {name}")
        text = bn_zip.read(name).decode("utf-8")

        def repl(m):
            inner = f"{m.group(1)}:{m.group(2)}"
            if inner in BN_SKIP or inner in seen:
                return f"// (include {inner} handled above)"
            sub = []
            out_len = len(out)
            emit(inner)
            sub = out[out_len:]
            del out[out_len:]
            return "".join(sub)

        text = INCLUDE_RE.sub(repl, text)
        out.append(f"\n// ===== Better Night: {ref} =====\n{text}\n")

    for root in BN_ROOTS:
        emit(root)
    return "".join(out)


def patch_text(text, old, new, what):
    if text.count(old) != 1:
        die(f"could not find the {what} anchor exactly once; Luster version differs (use --force at your own risk)")
    return text.replace(old, new)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("luster_zip", type=Path)
    ap.add_argument("better_night_zip", type=Path)
    ap.add_argument("out_zip", type=Path, nargs="?")
    ap.add_argument("--force", action="store_true", help="skip the Luster version check")
    args = ap.parse_args()

    raw = args.luster_zip.read_bytes()
    if hashlib.sha512(raw).hexdigest() != LUSTER_SHA512 and not args.force:
        die("this is not the Luster_v1.1b.zip the patch was written for (sha512 differs). Use --force to try anyway.")

    out_path = args.out_zip or args.luster_zip.with_name(args.luster_zip.stem + "_BetterNight.zip")
    if out_path.resolve() == args.luster_zip.resolve():
        die("output would overwrite the Luster zip")

    with zipfile.ZipFile(args.better_night_zip) as bz:
        bn_src = flatten_better_night(bz)
    main_src = (HERE / "bn_luster_main.glsl").read_text()
    bn_file = (
        "#if !defined INCLUDE_BETTER_NIGHT\n#define INCLUDE_BETTER_NIGHT\n\n"
        + main_src.replace("//@BETTER_NIGHT_SOURCES@", bn_src)
        + "\n#endif // INCLUDE_BETTER_NIGHT\n"
    )

    with zipfile.ZipFile(args.luster_zip) as lz:
        files = {i.filename: lz.read(i.filename) for i in lz.infolist()}

    sky = files[SKY].decode("utf-8")
    sky = patch_text(sky, STAR_LINE, STAR_REPLACEMENT, "star line")
    sky = patch_text(sky, DRAW_SKY_ANCHOR, BN_INCLUDE + DRAW_SKY_ANCHOR, "draw_sky")
    files[SKY] = sky.encode("utf-8")

    settings = files[SETTINGS].decode("utf-8")
    files[SETTINGS] = (settings.rstrip("\n") + "\n" + SETTINGS_BLOCK).encode("utf-8")

    props = files[PROPS].decode("utf-8")
    old_screen = "screen.atmosphere = GALAXY sunPathRotation RAINBOWS <empty> <empty> <empty>"
    new_screen = "screen.atmosphere = GALAXY sunPathRotation RAINBOWS BETTER_NIGHT BN_BRIGHTNESS BN_SKY_ROTATION"
    props = patch_text(props, old_screen, new_screen, "atmosphere screen")
    props = patch_text(props, "\nsliders = ", "\nsliders = BN_BRIGHTNESS ", "sliders")
    files[PROPS] = props.encode("utf-8")

    if LANG in files:
        files[LANG] = (files[LANG].decode("utf-8").rstrip("\n") + "\n" + LANG_BLOCK).encode("utf-8")

    files[BN_OUT] = bn_file.encode("utf-8")

    with zipfile.ZipFile(out_path, "w", zipfile.ZIP_DEFLATED) as oz:
        for name, data in files.items():
            oz.writestr(name, data)
    print(f"wrote {out_path}")
    print("Select it in Video Settings > Shader Packs. Keep the Better Night resource pack on as well:")
    print("it still supplies the moon texture and is what you see with shaders off.")


if __name__ == "__main__":
    main()
