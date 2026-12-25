"""Tree line for biome placement. Trees stop where the growing season gets too cold, so the height of the line
follows the climate and the latitude. The season's mean temperature comes from a sine year through the cell's mean and
warmest-month temperatures: a warmest month alone puts the line several hundred metres wrong in the tropics, and an
annual mean would strip the continental boreal forest.

The edge is ragged: seeded noise moves it up and down, ridges lose their trees lower and sheltered ground keeps them
higher. Across the band woody cover thins from full to none.

Small mountains that stand well above their surroundings lose their trees far lower where winters are hard (wind and
ice: New England's line is 700 m under what its summers allow). Big massifs and mild-winter volcanoes are not moved."""
import numpy as np
import scipy.ndimage as ndi

from placement import value_noise

DEFAULTS = {
    "season_c": 7.5,       # growing-season mean temperature at the middle of the band
    "grow_above_c": 0.9,   # days warmer than this count as the growing season
    "band_c": 1.4,         # width of the thinning band; 1 C is about 150 m of height
    "noise_c": 0.7,        # most that noise moves the line
    "shelter_c": 0.7,      # most that ridges lower it and hollows raise it
    "shelter_m": 700.0,    # size of the neighbourhood that makes a ridge or a hollow
    "winter_c": -7.0,      # coldest-month temperature below which an exposed summit starts to lose its line
    "winter_drop_c": 3.0,  # season warmth it needs extra, at 5 C colder than that and summit_m above its surroundings
    "summit_m": 800.0,     # height above the surrounding country that counts as fully exposed
    "seed": 9100,
}

def exposure(zr, cell_m, s):
    """-1 (deep hollow) .. 1 (sharp ridge): height above the mean of the neighbourhood."""
    mean = ndi.uniform_filter(zr.astype(np.float64), max(3, int(round(s["shelter_m"] / cell_m)) | 1), mode="nearest")
    return np.clip((zr - mean) / 100.0, -1, 1).astype(np.float32)

def season_mean(MAT, Thot, above):
    """Mean temperature of the days warmer than `above`, for a sine year. Where there are none, the warmest month."""
    amp = np.maximum(Thot - MAT, 0.1)
    half = np.arccos(np.clip((above - MAT) / amp, -1, 1))     # half the season's length, as an angle of the year
    return np.where(half > 0, MAT + amp * np.sin(half) / np.maximum(half, 1e-6), Thot)

def summit_drop(Tcold, height, base, s):
    """Extra season warmth (C) trees need on a cold-winter summit. `height`: the cell, m; `base`: the country around it."""
    stands = np.clip((height - base) / s["summit_m"], 0, 1)
    winter = np.clip((s["winter_c"] - Tcold) / 5.0, 0, 1)
    return s["winter_drop_c"] * stands * winter

def factor(MAT, Thot, expo, xm, ym, s, drop=0.0):
    """Share of the climate's woody cover that survives: 1 below the band, 0 above it."""
    seed = s["seed"]
    n = (value_noise(xm, ym, 2400.0, seed) + 0.5 * value_noise(xm, ym, 600.0, seed + 1)) / 0.75 - 1.0   # -1 .. 1
    t = season_mean(MAT, Thot, s["grow_above_c"]) + s["noise_c"] * n - s["shelter_c"] * expo - drop
    return np.clip((t - s["season_c"]) / s["band_c"] + 0.5, 0, 1).astype(np.float32)
