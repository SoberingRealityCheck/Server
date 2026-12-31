#!/usr/bin/env python3
"""What weather each ecoregion gets, month by month, read by RegionRain.java.

    python3 bake/region_weather.py PATH/TO/illuminate

Reads the same climate map the Illuminate sky is baked from (data/sky_climate.npz on the texels of
data/ecoregions.bin), so clouds and weather agree. Also copies data/ecoregions.bin next to the table, so the game can
find the region at any position. Writes src/main/resources/elysium_atlas/region_weather.json: ecoregion id -> five
lists of 12 numbers, January first. While weather passes over the world, a region draws from these every 15 minutes:

  rain     chance of rain, or snow in the cold. Follows the month's rain in mm, sharpened by the region's own wet and
           dry season. Snow counts double, since little water makes a long snowfall.
  thunder  share of that rain that comes as a thunderstorm: the warm and wet months, hardly the dry summers of the west
           coast. Never nothing, so once in a while there is thunder in the snow.
  dust     chance of a dust storm when it stays dry: where the ground blows, most in the windy spring
  dry      chance of a thunderstorm whose rain doesn't reach the ground: hot months with little rain
  blows    how readily the ground blows, 0 to 1. It is de Martonne's aridity index, rain in mm / (temperature in C + 10):
           full below 15 a year, none from 25 (the wetter prairies), and less in a region's wet and frozen months.

Every chance has a floor, so that no month is without its surprise. Region -1 is the sea and land without a region.
"""
import json
import os
import shutil
import struct
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "elysium_atlas", "region_weather.json")
# January first: spring gales, then the storms of early summer, whose outflow lifts the dust ahead of the rain.
WIND = np.array([0.25, 0.6, 1.0, 1.0, 1.0, 0.8, 0.6, 0.45, 0.35, 0.3, 0.3, 0.25])


def fade(v, zero, one):
    x = np.clip((v - zero) / (one - zero), 0.0, 1.0)
    return x * x * (3 - 2 * x)


def dust(rain, temp):
    """12 monthly totals in mm and means in C -> 12 numbers, 0 for ground that never blows."""
    year = rain.sum() / max(temp.mean() + 10.0, 1.0)
    month = 12.0 * rain / np.maximum(temp + 10.0, 1.0)
    return fade(year, 25.0, 15.0) * (0.3 + 0.7 * fade(month, 45.0, 20.0)) * fade(temp, -4.0, 2.0)


def weather(rain, temp):
    """12 monthly totals in mm and means in C -> the lists of the table."""
    season = rain / max(rain.mean(), 1.0)
    fall = rain * np.clip(season, 0.2, 2.0) ** 0.6 * (1 + fade(temp, 3.0, -3.0))
    wet = np.clip(0.82 * (1 - np.exp(-fall / 65.0)), 0.06, 0.8)
    thunder = fade(temp, 9.0, 23.0) * (0.45 + 0.3 * fade(rain, 20.0, 90.0)) * fade(season, 0.2, 0.9)
    blows = dust(rain, temp)
    storm = np.where(blows > 0, np.maximum(0.3 * blows * WIND, 0.015), 0)
    bolts = np.where(temp > 5, np.maximum(0.1 * fade(temp, 12.0, 22.0) * (1 - fade(rain, 15.0, 60.0)), 0.008), 0)
    lists = {"rain": wet, "thunder": np.clip(thunder, 0.03, 0.7), "dust": (1 - wet) * storm, "dry": (1 - wet) * bolts, "blows": blows}
    return {k: [round(float(v), 3) for v in a] for k, a in lists.items()}


def write(path, table):
    with open(path, "w") as f:
        f.write("{\n" + ",\n".join(f'"{k}": {json.dumps(v)}' for k, v in sorted(table.items(), key=lambda kv: int(kv[0]))) + "\n}\n")


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    data = os.path.join(sys.argv[1], "data")
    raw = open(os.path.join(data, "ecoregions.bin"), "rb").read()
    _, version, _, _, _, w, h = struct.unpack("<4sHHiiii", raw[:24])
    eco = np.frombuffer(raw[28 if version >= 2 else 24:], "<u2", count=w * h).reshape(h, w)
    d = np.load(os.path.join(data, "sky_climate.npz"))
    land, rain, temp = d["land"], d["rain"].astype(np.float64), d["temp"].astype(np.float64)
    table = {}
    for code in np.unique(eco[land]):
        if code == 0:  # sea
            continue
        mine = land & (eco == code)
        table[str(int(code) - 1)] = weather(rain[:, mine].mean(1), temp[:, mine].mean(1))
    table["-1"] = {k: [round(float(v), 3) for v in np.mean([t[k] for t in table.values()], 0)] for k in ("rain", "thunder")}
    shutil.copyfile(os.path.join(data, "ecoregions.bin"), os.path.join(os.path.dirname(OUT), "ecoregions.bin"))
    write(OUT, table)
    print(f"wrote {len(table) - 1} ecoregions, {sum(max(t.get('blows', [0])) > 0 for t in table.values())} of them dusty")


if __name__ == "__main__":
    main()
