#!/usr/bin/env python3
"""Write the grey end stone texture into local-mods/elysium-hull: vanilla's, made monochrome. Needs Pillow.

    python3 tools/hull_texture.py path/to/minecraft-client.jar
"""
import io
import sys
import zipfile
from pathlib import Path

from PIL import Image

PATH = "assets/minecraft/textures/block/end_stone.png"
OUT = Path(__file__).resolve().parent.parent / "local-mods" / "elysium-hull" / PATH
BRIGHTNESS = 0.65                                            # of vanilla's luminance


def main() -> None:
    with zipfile.ZipFile(sys.argv[1]) as jar:
        vanilla = Image.open(io.BytesIO(jar.read(PATH))).convert("RGB")
    vanilla.convert("L").point(lambda v: round(v * BRIGHTNESS)).convert("RGB").save(OUT)


if __name__ == "__main__":
    main()
