#!/usr/bin/env python3
"""Write res/elysium_seasonal_spawns/climate.txt: each ecoregion's coldest month, and which seasons are wet there. Read by Seasons.java.

usage: dev/climate.py PATH/TO/illuminate      (the climate map its sky and the regional weather are made from)

A line is: ecoregion, mean of the coldest month in C, then spring summer autumn winter as 1 (wet) or 0 (dry). Spring begins in
February, as in Ecliptic Seasons. A season is wet when it has at least 0.6 of the year's average rain.
"""
import struct, sys
from pathlib import Path
import numpy as np

data = Path(sys.argv[1]) / "data"
raw = (data / "ecoregions.bin").read_bytes()
_, version, _, _, _, w, h = struct.unpack("<4sHHiiii", raw[:24])
eco = np.frombuffer(raw[28 if version >= 2 else 24:], "<u2", count=w * h).reshape(h, w)
d = np.load(data / "sky_climate.npz")
land, rain, temp = d["land"], d["rain"].astype(float), d["temp"].astype(float)
lines = []
for code in np.unique(eco[land]):
    if code == 0: continue  # the sea
    mine = land & (eco == code)
    month = rain[:, mine].mean(1)
    seasons = [month[[(1 + 3 * s + k) % 12 for k in range(3)]].mean() for s in range(4)]
    lines.append(f"{int(code) - 1} {temp[:, mine].mean(1).min():.1f} " + "".join("01"[bool(s >= 0.6 * month.mean())] for s in seasons))
out = Path(__file__).resolve().parents[1] / "res/elysium_seasonal_spawns/climate.txt"
out.write_text("\n".join(lines) + "\n")
print(len(lines), "regions in", out)
