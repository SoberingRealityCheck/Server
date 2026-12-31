#!/usr/bin/env python3
"""Lay the course of the fallen tether as places about 2400 blocks apart: data/tether/course.json.

usage: bake_tether.py [OUT.json]
Between two places the game makes the line itself (gen/Tether.java): its loops, arches, breaks and how it lies on the ground.
So this file holds only where it runs, from the broken station east to the Gulf. Needs numpy.

The course is that of a cable cut 26,000 km up over 35.4 N 108.3 W, falling as the Earth turns under it: COURSE, from a
simulation of the fall, every ~50 km. It is then led round what it must not cross (KEEP_OFF).
"""
import json, math, pathlib, sys
import numpy as np

COURSE = [
    (-108.3, 35.4), (-107.769, 35.287), (-107.231, 35.195), (-106.694, 35.101), (-106.159, 35.006), (-105.625, 34.907),
    (-105.092, 34.806), (-104.561, 34.701), (-104.031, 34.593), (-103.504, 34.482), (-102.977, 34.367), (-102.453, 34.25),
    (-101.93, 34.129), (-101.409, 34.006), (-100.89, 33.879), (-100.373, 33.75), (-99.857, 33.618), (-99.344, 33.483),
    (-98.832, 33.345), (-98.322, 33.204), (-97.814, 33.061), (-97.308, 32.915), (-96.803, 32.767), (-96.301, 32.616),
    (-95.801, 32.462), (-95.302, 32.306), (-94.805, 32.148), (-94.311, 31.987), (-93.818, 31.824), (-93.327, 31.658),
    (-92.838, 31.491), (-92.351, 31.321), (-91.866, 31.148), (-91.383, 30.974), (-90.902, 30.798), (-90.423, 30.619),
    (-89.945, 30.438), (-89.47, 30.255)]
# Mountains and towns that people hold sacred or live in: longitude, latitude, metres to stay away, side to pass on (+1 north).
KEEP_OFF = {
    "Mount Taylor": (-107.6086, 35.2387, 15000, 1),
    "Laguna": (-107.3836, 35.0358, 14000, 1),
    "Acoma": (-107.5820, 34.8964, 16000, 1),
    "Isleta": (-106.6920, 34.9080, 12000, 1),
    "Sandia Pueblo": (-106.5740, 35.2550, 9000, -1),
    "Petroglyph National Monument": (-106.7620, 35.1400, 7000, -1),
}
# Tijeras Canyon, the pass east of Albuquerque: the line lies along its south side, above the old highway.
THROUGH = [(-106.500, 35.054), (-106.470, 35.054), (-106.440, 35.055), (-106.415, 35.062)]
APART = 2400


def to_block(lon, lat):
    """WorldFrame.toBlock: the shared Lambert frame."""
    f = 1 / 298.257223563
    e = math.sqrt(f * (2 - f))
    m = lambda p: math.cos(p) / math.sqrt(1 - (e * math.sin(p)) ** 2)
    t = lambda p: math.tan(math.pi / 4 - p / 2) / ((1 - e * math.sin(p)) / (1 + e * math.sin(p))) ** (e / 2)
    p1, p2 = math.radians(30), math.radians(50)
    n = math.log(m(p1) / m(p2)) / math.log(t(p1) / t(p2))
    c = 6378137 * m(p1) / (n * t(p1) ** n)
    r, a = c * t(math.radians(lat)) ** n, n * math.radians(lon + 100)
    return r * math.sin(a), r * math.cos(a) - c * t(math.radians(40)) ** n


def evenly(line, apart):
    along = np.r_[0, np.cumsum(np.hypot(*np.diff(line, axis=0).T))]
    count = round(along[-1] / apart)
    at = np.linspace(0, along[-1], count + 1)
    return np.c_[np.interp(at, along, line[:, 0]), np.interp(at, along, line[:, 1])]


def smooth(line, reach):
    """Averages over so many places each way; the ends stay."""
    out = line.copy()
    for i in range(len(line)):
        r = min(reach, i, len(line) - 1 - i)
        out[i] = line[i - r:i + r + 1].mean(axis=0)
    return out


def main():
    out = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).parents[1] / "data/tether/course.json"
    line = smooth(evenly(np.array([to_block(lon, lat) for lon, lat in COURSE]), APART), 12)
    keep = {name: (*to_block(lon, lat), r, side) for name, (lon, lat, r, side) in KEEP_OFF.items()}
    # Push out of each circle to its side, then ease the bend; a cable this stiff makes no corners.
    for _ in range(400):
        for x, z, r, side in keep.values():
            dx, dz = line[:, 0] - x, line[:, 1] - z
            inside = np.hypot(dx, dz) < r * 1.12
            line[inside, 1] += 0.35 * (z - side * np.sqrt((1.12 * r) ** 2 - dx[inside] ** 2) - line[inside, 1])
        line = evenly(smooth(line, 3), APART)
    # Then a wide bend, and a narrow one on it, take it through the canyon.
    want = np.array([to_block(lon, lat) for lon, lat in THROUGH])
    for reach in (12000, 6000, 4000, 4000):
        off = want[:, 1] - np.interp(want[:, 0], line[:, 0], line[:, 1])
        line[:, 1] += off.mean() * np.exp(-((line[:, 0] - want[:, 0].mean()) / reach) ** 2)
        line[:, 1] += np.polyfit(want[:, 0], off, 1)[0] * (line[:, 0] - want[:, 0].mean()) * np.exp(-((line[:, 0] - want[:, 0].mean()) / reach) ** 2)
    line = evenly(line, APART)
    for name, (x, z, r, _) in keep.items():
        near = np.hypot(line[:, 0] - x, line[:, 1] - z).min()
        print(f"{name}: {near / 1000:.1f} km away, wanted {r / 1000:.0f}", "" if near > r * 0.9 else "TOO CLOSE")
    for lon, lat in THROUGH:
        x, z = to_block(lon, lat)
        i = np.hypot(line[:, 0] - x, line[:, 1] - z).argmin()
        print(f"Tijeras Canyon at {lon}: place {i}, {np.hypot(line[i, 0] - x, line[i, 1] - z):.0f} blocks off")
    turn = np.abs(np.diff(np.unwrap(np.arctan2(*np.diff(line, axis=0).T[::-1]))))
    print(f"{len(line)} places, sharpest turn {math.degrees(turn.max()):.1f} degrees")
    out.write_text(json.dumps([[round(x), round(z)] for x, z in line], separators=(",", ":")) + "\n")


main()
