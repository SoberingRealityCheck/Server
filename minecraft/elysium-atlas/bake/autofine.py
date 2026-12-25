"""Fine cells wherever the coarse grid would blunt the land (profile key "auto_fine").

The base level is coarse (480 m in the server profiles), which cuts summits off and fills gorges. Boxes of fine cells
used to be placed by hand. This picks fine tiles itself: every tile-sized square of the profile is checked with a
cheap z9 elevation sample for how far a coarse grid would miss the real ground, and kept if that is at least
min_loss_blocks. On the Wind River range the check tracks the true loss at 60 m with correlation 0.91.

  "auto_fine": {"min_loss_blocks": 6, "cell_m": 60, "zoom": 12, "feather_cells": 32}

min_loss_blocks is the one setting to move: 6 took the steepest 5% of land between 125W and 102W, 4 took 17%.
Optional "within": [lon0, lon1, lat0, lat1] limits where it looks.
"""
import math
import numpy as np
from scipy import ndimage as ndi

PROBE_ZOOM = 9      # elevation pixels of about 220 m
NAME = "auto"


def level(profile):
    """The level these tiles make, or None if the profile does not ask for them."""
    s = profile.get("auto_fine")
    if not s:
        return None
    c = s["cell_m"] / profile["metres_per_block"]
    if abs(c - round(c)) > 1e-9:
        raise SystemExit(f"auto_fine: cell_m {s['cell_m']} is not whole blocks")
    return {"name": NAME, "cell_m": s["cell_m"], "cell": int(round(c)), "zoom": s["zoom"],
            "feather_cells": s.get("feather_cells", 32)}


def loss_blocks(z, pixel_m, coarse_m, metres_per_block, e_high, margin):
    """98th percentile, over land, of what a coarse grid loses from an elevation sample, in blocks."""
    k = coarse_m / pixel_m
    mean = ndi.uniform_filter(z, max(1, int(round(k))))
    small = ndi.zoom(mean, 1 / k, order=1)
    back = ndi.zoom(small, (z.shape[0] / small.shape[0], z.shape[1] / small.shape[1]), order=3)
    core = (slice(margin, -margin), slice(margin, -margin))
    land = z[core] > 0                       # the sea floor is squashed flat by the bake, so its roughness is not seen
    if land.mean() < 0.02:
        return 0.0
    # relief this small is scaled by e_high in the bake
    return float(np.percentile(np.abs(z - back)[core][land], 98)) * e_high / metres_per_block


def clusters(tiles):
    """Group tiles that touch (corners count) into [(set of (tx, tz)), ...], each baked as one rectangle."""
    left, out = set(tiles), []
    while left:
        group, todo = set(), [left.pop()]
        while todo:
            x, z = todo.pop()
            group.add((x, z))
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    if (x + dx, z + dz) in left:
                        left.remove((x + dx, z + dz))
                        todo.append((x + dx, z + dz))
        out.append(group)
    return sorted(out, key=lambda g: (-len(g), min(g)))


def split(group, most):
    """Cut a group into pieces whose bounding rectangles hold at most `most` tiles, to bound bake memory."""
    xs = [t[0] for t in group]; zs = [t[1] for t in group]
    w, h = max(xs) - min(xs) + 1, max(zs) - min(zs) + 1
    if w * h <= most:
        return [group]
    axis = 0 if w >= h else 1
    mid = (min(t[axis] for t in group) + max(t[axis] for t in group) + 1) // 2
    return [p for part in ({t for t in group if t[axis] < mid}, {t for t in group if t[axis] >= mid}) if part for p in split(part, most)]


def weights(group, tiles_all, tile, feather):
    """1 inside the chosen land, falling smoothly to 0 at its outline, over the bounding rectangle of `group`.

    Returns (tx0, tz0, weight array). Tiles of other pieces of the same cluster count as chosen, so no groove runs
    along a cut made by split().
    """
    tx0 = min(t[0] for t in group); tz0 = min(t[1] for t in group)
    w = max(t[0] for t in group) - tx0 + 1; h = max(t[1] for t in group) - tz0 + 1
    mask = np.zeros(((h + 2) * tile, (w + 2) * tile), bool)          # one tile of margin, to see the neighbours
    for j in range(h + 2):
        for i in range(w + 2):
            if (tx0 - 1 + i, tz0 - 1 + j) in tiles_all:
                mask[j * tile:(j + 1) * tile, i * tile:(i + 1) * tile] = True
    # two cells short of the outline is already 0: a Catmull-Rom sample reaches that far
    d = ndi.distance_transform_edt(mask)[tile:-tile, tile:-tile] - 2
    t = np.clip(d / feather, 0, 1)
    return tx0, tz0, t * t * (3 - 2 * t)
