#!/usr/bin/env python3
"""Measure the integrated loudness (LUFS) of every music file the Rain World mix plays.

    python3 tools/music_loudness.py <minecraft assets dir> <Rain World Music Pack.zip>

Writes tools/music_loudness.json, which rain_world_mix.py uses to level the two
sets. Needs ffmpeg. Vanilla files are read from <assets dir>/objects, and fetched
from Mojang if missing there. Run again when the mix gains tracks.
"""
import json
import re
import subprocess
import sys
import tempfile
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
MIX = HERE.parent / "elysium-atlas/src/main/resources/resourcepacks/rain_world_mix/assets/minecraft/sounds.json"
OUT = HERE / "music_loudness.json"


def lufs(path):
    log = subprocess.run(["ffmpeg", "-nostdin", "-i", str(path), "-af", "ebur128", "-f", "null", "-"],
                         capture_output=True, text=True, check=True).stderr
    return float(re.findall(r"I:\s+(-?[\d.]+) LUFS", log)[-1])


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    assets = Path(sys.argv[1])
    index = json.loads(max(assets.glob("indexes/*.json")).read_text())["objects"]
    names = set()
    for event in json.loads(MIX.read_text()).values():
        for s in event["sounds"]:
            if isinstance(s, str) or s.get("type") != "event":
                names.add((s if isinstance(s, str) else s["name"]).split(":")[-1])
    out = {}
    with zipfile.ZipFile(sys.argv[2]) as pack, tempfile.TemporaryDirectory() as tmp:
        for name in sorted(names):
            if name.startswith("rainworld/"):
                path = Path(tmp) / "track.ogg"
                path.write_bytes(pack.read(f"assets/minecraft/sounds/{name}.ogg"))
            else:
                entry = index.get(f"minecraft/sounds/{name}.ogg")
                if not entry:  # another mod's track: left out of the comparison
                    continue
                h = entry["hash"]
                path = assets / "objects" / h[:2] / h
                if not path.exists():
                    path = Path(tmp) / "track.ogg"
                    urllib.request.urlretrieve(f"https://resources.download.minecraft.net/{h[:2]}/{h}", path)
            out[name] = lufs(path)
    OUT.write_text(json.dumps(out, indent=1) + "\n")
    print(f"{len(out)} tracks written to {OUT}")


if __name__ == "__main__":
    main()
