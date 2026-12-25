"""Landmark ruins from real 3D building data: Overture building parts (OSM 3D buildings) extruded into voxels.

Used by city_assets.py --only landmarks. Nothing is hand-built: every shape comes from a part's footprint, its
min/max height and its roof shape; the city file only picks which buildings, a horizontal scale and block palettes.

  footprint  part polygons projected through the profile (so the patch's grid rotation applies), then scaled to
             `scale` blocks per metre around the building's centroid
  height     1 block per metre (buildings are 1:1 up, like the rest of the city)
  roofs      pyramidal / cone / dome / onion parts shrink toward their centroid as they rise (spires, crowns)
  fabric     shell = footprint edge; floors every 4 blocks; window openings in the shell ("glass": a tint leaves patches of panes in them);
             roofs and ledges closed; parts thinner than 5 blocks, or "solid": true, stay solid (spires, the statue)
  palette    "bands": [[from_m, to_m, [block, ...]], ...]; later bands win; blocks picked by a position hash
"""
import math
import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as ndi
import realbuild as RB


def _hash(*a):
    h = 0x9E3779B9
    for v in a:
        h = (h ^ (int(v) & 0xffffffff)) * 0x01000193 & 0xffffffff
        h ^= h >> 15
    return h / 2**32


def build(L, cfg, blk, mpb):
    """L: landmark record from landmarks.json.gz; cfg: city-file entry; blk(lon, lat) -> block x, z arrays at mpb
    metres per block. Returns (labels uint8 [x, y, z] 0 void / 1 air / 2+ palette index, palette names, anchor
    [lon, lat], ground_y, outline). outline marks the cells that carry the building's shape (corners, roof and ledge
    rims, spires and other thin parts); city_assets puts most of them back after decay."""
    # template blocks per map block: 1 at true scale (lens cities, <= 3 m per block), else the city file's scale
    s = 1.0 if mpb <= 3 else cfg.get("scale", 0.35) * mpb
    parts = L["parts"] or [L["building"]]
    allp = np.array([q for p in parts for r in p["rings"] for q in r])
    bx, bz = blk(allp[:, 0], allp[:, 1])
    cx, cz = bx.mean(), bz.mean()
    anchor = [float(allp[:, 0].mean()), float(allp[:, 1].mean())]
    loc = []
    for p in parts:
        rr = []
        for r in p["rings"]:
            r = np.asarray(r); x, z = blk(r[:, 0], r[:, 1])
            rr.append(np.c_[(x - cx) * s, (z - cz) * s])
        loc.append((p, rr))
    pts = np.vstack([r for _, rr in loc for r in rr])
    pad = 3
    x0, z0 = np.floor(pts.min(0)) - pad
    nx, nz = int(np.ceil(pts[:, 0].max() - x0)) + pad, int(np.ceil(pts[:, 1].max() - z0)) + pad
    top = int(math.ceil(max(p["h"] for p, _ in loc))) + 2
    gy = 1
    solid = np.zeros((nx, top + gy, nz), bool)
    thin = np.zeros_like(solid)
    for p, rr in loc:
        h0, h1 = float(p["min_h"] or 0), float(p["h"])
        roof = (p.get("roof") or "flat").lower()
        # the roof shape applies to the top of the part only: its mapped roof height, else up to 60 m for a spire and
        # half the footprint's width for a dome (a hemisphere; across is in map blocks of mpb metres, height in metres)
        across = min(np.ptp(np.vstack(rr), axis=0))
        rz = float(p.get("roof_h") or min(h1 - h0, across / s * mpb / 2 if roof in ("dome", "onion", "round") else 60.0))
        for y in range(int(h0), int(math.ceil(h1))):
            t = (y + 0.5 - (h1 - rz)) / max(rz, 1e-6)
            f = 1.0
            if t < 0: t = -1.0
            if t >= 0 and roof in ("pyramidal", "spire", "cone"): f = max(1 - t, 0.0)
            elif t >= 0 and roof in ("dome", "onion", "round"): f = math.sqrt(max(1 - t * t, 0.0))
            if f <= 0.02: continue
            im = Image.new("1", (nx, nz), 0); dr = ImageDraw.Draw(im)
            for r in rr:
                c = r.mean(0)
                q = (r - c) * f + c - (x0, z0)
                dr.polygon([tuple(v) for v in q], fill=1)
            m = np.asarray(im, bool).T                      # [x, z]
            if not m.any():                                  # thinner than a block: keep a 1-block core
                c = np.mean([r.mean(0) for r in rr], 0) - (x0, z0)
                m = np.zeros((nx, nz), bool); m[int(c[0]), int(c[1])] = True
            solid[:, y + gy, :] |= m
            if cfg.get("solid") or ndi.binary_erosion(m, iterations=2).sum() == 0: thin[:, y + gy, :] |= m
    solid[:, 0, :] = ndi.binary_dilation(solid[:, gy, :], iterations=1)   # foundation pad
    thin[:, 0, :] = True
    # fabric
    lab = np.zeros(solid.shape, np.uint8)
    lab[solid.any(axis=1)[:, None, :].repeat(solid.shape[1], 1)] = 1   # air inside the footprint column, void outside
    names = []
    outline = np.zeros(solid.shape, bool)
    def pid(n):
        if n not in names: names.append(n)
        return names.index(n) + 2
    bands = cfg.get("bands") or [[0, 9999, ["stone_bricks", "andesite"]]]
    for y in range(solid.shape[1]):
        m = solid[:, y, :]
        if not m.any(): continue
        shell = m & ~ndi.binary_erosion(m, iterations=1)
        ym = y - gy
        cap = m & ~solid[:, y + 1, :] if y + 1 < solid.shape[1] else m      # open sky above: a roof or a ledge
        floor = ym % 4 == 0
        pal = next((b[2] for b in reversed(bands) if b[0] <= ym < b[1]), bands[0][2])
        xs, zs = np.nonzero(m)
        for x, z in zip(xs, zs):
            corner = shell[x, z] and (shell[x - 1, z] or shell[x + 1, z]) and (shell[x, z - 1] or shell[x, z + 1])
            outline[x, y, z] = thin[x, y, z] or corner or (shell[x, z] and cap[x, z])
            if thin[x, y, z] or cap[x, z] or y == 0:
                build_it = True
            elif shell[x, z]:
                # window openings: two blocks of every four, skip every third column; corners stay solid
                # a corner is a wall cell that carries on along both axes (the foundation pad keeps a margin, so +-1 is safe)
                build_it = corner or ym % 4 in (0, 3) or (x + z) % 3 == 0
            else:
                build_it = floor
            if build_it:
                lab[x, y, z] = pid(pal[int(_hash(x, y, z, 7) * len(pal))])
            elif shell[x, z] and cfg.get("glass") and RB.pane(x, y, z, 7):
                lab[x, y, z] = pid(RB.GLASS[cfg["glass"]][1])
    # what rises above the general roofline (a drum and dome, a clock tower) carries the shape too, and only stands if
    # something under it does: ribs of its skin join the outline, and a ring of piers is stood under its edge inside the building
    built = lab > 1
    top = built.shape[1] - 1 - np.argmax(built[:, ::-1, :], axis=1)
    roof = int(np.median(top[built.any(axis=1)]))
    high = built.any(axis=1) & (top > roof + 8)
    if 0 < high.sum() <= 0.25 * built.any(axis=1).sum():          # a crown on a wider body, not the body itself
        inner = ndi.binary_erosion(built, structure=ndi.generate_binary_structure(3, 1))
        ix, iy, iz = np.ogrid[:built.shape[0], :built.shape[1], :built.shape[2]]
        ribs = ((iy - gy) % 4 == 0) | ((ix + iz) % 3 == 0)         # a skeleton of it, so it still breaks open
        outline |= built & ~inner & (iy > roof) & ribs
        for x, z in zip(*np.nonzero(high & ~ndi.binary_erosion(high, iterations=1))):
            for y in range(gy, roof + 1):
                if lab[x, y, z] == 1: lab[x, y, z] = pid(bands[0][2][int(_hash(x, y, z, 7) * len(bands[0][2]))])
                outline[x, y, z] = True
    return lab, names, anchor, gy, [float(-x0), float(-z0)], outline
