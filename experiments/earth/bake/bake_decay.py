"""What wears ruins down, place by place, from the real climate: data/decay.gz and data/shore.gz. Read by town/Decay.java.

  decay.gz   one byte (0..255 = 0..1) per force and cell of 1/6 degree, row 0 north, one force after another (FORCES).
  shore.gz   salt air in cells of 1/40 degree, the same way: 255 on the beach, 0 from about 25 km inland.
             Lakes don't count, the Great Lakes included.
  Both cover BOX. Values between cells are blended, so no line shows where one climate passes into the next.

Usage: python3 bake_decay.py [--exp DIR] [--print]     --print lists the forces at the cities in CHECK and writes nothing.
Needs numpy scipy. Climate: WorldClim 2.1 normals for 1970-2000, as worldgen experiments globe/g2_climate.py stores them.
"""
import argparse, gzip, os
import numpy as np
from scipy import ndimage as ndi

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "..", "data")
BOX = (-180, -48, 5, 85)            # west, east, south, north
FORCES = ("plants", "moss", "climbers", "roots", "dust", "frost", "cold", "fire")
CHECK = {"Phoenix": (33.45, -112.07), "Las Vegas": (36.17, -115.14), "Santa Fe": (35.69, -105.94), "Los Angeles": (34.05, -118.24),
         "San Francisco": (37.78, -122.42), "Sacramento": (38.58, -121.49), "Seattle": (47.61, -122.33), "Juneau": (58.30, -134.42), "Fairbanks": (64.84, -147.72),
         "Utqiagvik": (71.29, -156.77), "Denver": (39.74, -104.99), "Omaha": (41.26, -95.94), "Winnipeg": (49.90, -97.14), "Chicago": (41.88, -87.63),
         "New York": (40.71, -74.0), "Montreal": (45.50, -73.57), "Atlanta": (33.75, -84.39), "New Orleans": (29.95, -90.07), "Houston": (29.76, -95.37),
         "Miami": (25.77, -80.19), "Monterrey": (25.67, -100.31), "Mexico City": (19.43, -99.13), "Merida": (20.97, -89.62), "Veracruz": (19.19, -96.13),
         "San Jose CR": (9.93, -84.08), "Havana": (23.13, -82.38), "Honolulu": (21.31, -157.86)}


def ramp(v, low, high):
    """0 at low, 1 at high, smooth between; low may be the greater."""
    t = np.clip((v - low) / (high - low), 0, 1)
    return t * t * (3 - 2 * t)


def forces(T, P, lat):
    """T in C and P in mm by month (12, ...)."""
    warm = np.maximum(T, 0)
    # Thornthwaite's potential evaporation, with day length from the latitude.
    index = np.maximum(np.sum((warm / 5) ** 1.514, 0), 1e-3)
    a = 6.75e-7 * index ** 3 - 7.71e-5 * index ** 2 + 1.792e-2 * index + 0.49239
    tilt = np.radians(-23.44 * np.cos(2 * np.pi * (np.arange(12) + 0.83) / 12)).reshape(12, *[1] * lat.ndim)
    day = 24 / np.pi * np.arccos(np.clip(-np.tan(np.radians(lat))[None] * np.tan(tilt), -1, 1))
    pet = 16 * day / 12 * (10 * warm / index) ** a
    wet = P.sum(0) / np.maximum(pet.sum(0), 150)                    # about 0.1 in deserts, 1 in the eastern woods, 3 in Juneau
    year, coldest, hottest = T.mean(0), T.min(0), T.max(0)
    growing = ramp(hottest, 4, 14)
    summer = np.where(lat >= 0, P[4:9].sum(0), 0) / np.maximum(P.sum(0), 1)      # May to September; 0.42 is even
    damp = P / np.maximum(pet, 20)
    dry_months = (damp < 0.5).sum(0)
    plants = ramp(wet, 0.15, 1.15) * growing
    moss = ramp(wet, 0.85, 1.7) * ramp(dry_months, 6, 2) * ramp(hottest, 30, 19) * growing
    climbers = plants * ramp(coldest, -6, 9) * ramp(wet, 0.45, 1.0)
    roots = ramp(coldest, 13, 20) * ramp(wet, 0.45, 1.1)
    dust = ramp(wet, 0.85, 0.15) * ramp(hottest, 12, 20)
    # Water that freezes and thaws again: months near zero, if there is water.
    frost = np.clip((np.exp(-((T + 1) / 5.5) ** 2) * ramp(P, 4, 45)).sum(0) / 4.2, 0, 1)
    cold = ramp(year, 1.5, -8)
    # Summers with neither rain nor green, but enough growth in spring to burn.
    fire = ramp(summer, 0.3, 0.12) * ramp(hottest, 16, 22) * ramp(wet, 0.18, 0.4) * ramp(wet, 2.2, 1.1)
    return np.stack([plants, moss, climbers, roots, dust, frost, cold, fire]), wet


def shore():
    """Salt air on a 1/40 degree grid, from the sea of the ecoregion raster."""
    west, east, south, north = BOX
    land = np.zeros(((north - south) * 40, (east - west) * 40), bool)
    for iy in range(0, 9):
        for ix in range(0, 14):
            path = os.path.join(DATA, "ecoregions", f"{ix}_{iy}.gz")
            if not os.path.exists(path): continue
            tile = np.frombuffer(gzip.decompress(open(path, "rb").read()), "<u2").reshape(1200, 1200) != 0
            small = tile.reshape(400, 3, 400, 3).mean((1, 3)) >= 0.5
            r0, c0 = (north - (90 - 10 * iy)) * 40, (-180 + 10 * ix - west) * 40
            r1, c1 = max(r0, 0), max(c0, 0); r2, c2 = min(r0 + 400, land.shape[0]), min(c0 + 400, land.shape[1])
            if r2 > r1 and c2 > c1: land[r1:r2, c1:c2] = small[r1 - r0:r2 - r0, c1 - c0:c2 - c0]
    lakes, n = ndi.label(~land)
    sizes = np.bincount(lakes.ravel()); sizes[0] = 0
    sea = lakes == sizes.argmax()
    out = np.zeros(land.shape, np.float32)
    # The raster's land reaches about 4.6 km out to sea (GROW in bake_regions.py). Cells narrow towards the pole: distances by bands of latitude.
    for r in range(0, land.shape[0], 200):
        a, b = max(0, r - 60), min(land.shape[0], r + 260)
        km = 111.2 / 40; lat = north - (r + 100) / 40
        far = ndi.distance_transform_edt(~sea[a:b], sampling=(km, km * np.cos(np.radians(lat))))
        out[r:r + 200] = np.exp(-np.maximum(far - 4.6, 0) / 7)[r - a:r - a + 200]
    out[out < 0.03] = 0
    return out


def main():
    p = argparse.ArgumentParser(); p.add_argument("--exp", default="/mnt/project-files/worldgen-experiments"); p.add_argument("--print", action="store_true")
    o = p.parse_args(); west, east, south, north = BOX
    d = np.load(os.path.join(o.exp, "globe", "climate_globe_10m.npz") if os.path.isdir(o.exp) else o.exp)
    rows, cols = slice((90 - north) * 6, (90 - south) * 6), slice((west + 180) * 6, (east + 180) * 6)
    land = d["land"][rows, cols]
    T = d["T0_now"][:, rows, cols].astype(np.float32) - 6.5e-3 * d["elev_wc"][rows, cols].astype(np.float32); P = d["P_now"][:, rows, cols]
    # The sea has no climate here: every cell without one takes its nearest neighbour's.
    near = ndi.distance_transform_edt(~land, return_distances=False, return_indices=True)
    T, P = T[:, near[0], near[1]], np.nan_to_num(P[:, near[0], near[1]])
    lat = np.repeat((north - (np.arange(T.shape[1]) + 0.5) / 6)[:, None], T.shape[2], 1)
    f, wet = forces(T, P, lat)
    salt = shore()
    print(f"{'':15}" + "".join(f"{n:>9}" for n in FORCES) + "     salt   P/PET")
    for name, (la, lo) in CHECK.items():
        r, c = int((north - la) * 6), int((lo - west) * 6)
        print(f"{name:15}" + "".join(f"{v:9.2f}" for v in f[:, r, c]) + f"{salt[int((north - la) * 40), int((lo - west) * 40)]:9.2f}{wet[r, c]:8.2f}")
    if o.print: return
    for name, a in (("decay", f), ("shore", salt)):
        raw = np.rint(np.clip(a, 0, 1) * 255).astype(np.uint8).tobytes()
        with open(os.path.join(DATA, name + ".gz"), "wb") as out: out.write(gzip.compress(raw, 9, mtime=0))
        print(name, len(raw), "bytes,", os.path.getsize(os.path.join(DATA, name + ".gz")), "packed")


if __name__ == "__main__": main()
