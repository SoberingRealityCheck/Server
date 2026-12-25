#!/usr/bin/env python3
"""Monthly rain shares per ecoregion, read by RegionRain.java.

    python3 bake/region_rain.py PATH/TO/illuminate

Reads the same climate map the Illuminate sky is baked from (data/sky_climate.npz
on the texels of data/ecoregions.bin), so clouds and rain agree. Writes
src/main/resources/elysium_atlas/region_rain.json: ecoregion id -> 12 numbers
(January first), the chance that the region takes part in one of the world's
rains. A number above 1 counts as 1, so no place gets rain more often than
without this. Also copies data/ecoregions.bin next to it, so the game can find
the region at any position.

The rule: a region's yearly level is sqrt(yearly rain / 1000 mm), never above 1.
The months then follow the region's own wet and dry season around that level, never below FLOOR (0.35).
"""
import json
import os
import shutil
import struct
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
# Dry months still storm sometimes: New Mexico in January gets real snow.
FLOOR = 0.35
OUT = os.path.join(HERE, "..", "src", "main", "resources", "elysium_atlas", "region_rain.json")


def factors(rain):
    """rain: 12 monthly totals in mm -> 12 shares, none below FLOOR."""
    level = np.clip(np.sqrt(rain.sum() / 1000.0), 0.35, 1.0)
    shape = np.clip(rain / max(rain.mean(), 1.0), 0.25, 2.0)
    return np.maximum(level * shape / shape.mean(), FLOOR)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    data = os.path.join(sys.argv[1], "data")
    raw = open(os.path.join(data, "ecoregions.bin"), "rb").read()
    _, version, _, _, _, w, h = struct.unpack("<4sHHiiii", raw[:24])
    eco = np.frombuffer(raw[28 if version >= 2 else 24:], "<u2", count=w * h).reshape(h, w)
    d = np.load(os.path.join(data, "sky_climate.npz"))
    land, rain = d["land"], d["rain"].astype(np.float64)
    table = {}
    for code in np.unique(eco[land]):
        if code == 0:  # sea
            continue
        mine = land & (eco == code)
        table[str(int(code) - 1)] = [round(float(v), 3) for v in factors(rain[:, mine].mean(1))]
    shutil.copyfile(os.path.join(data, "ecoregions.bin"), os.path.join(os.path.dirname(OUT), "ecoregions.bin"))
    with open(OUT, "w") as f:
        f.write("{\n" + ",\n".join(f'"{k}": {json.dumps(v)}' for k, v in sorted(table.items(), key=lambda kv: int(kv[0]))) + "\n}\n")
    print(f"wrote {len(table)} ecoregions")


if __name__ == "__main__":
    main()
