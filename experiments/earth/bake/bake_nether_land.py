"""Bake what lies above each part of the Nether, so its biomes take the shape of the real land and sea over them.

usage: python3 bake_nether_land.py [--preview PNG]          reads and writes experiments/earth/data
needs numpy, scipy, pyproj, and pillow for the preview; run bake_nether.py and bake_regions.py first

Forest gives great roots, grassland folded ground, desert soul sand, the ground around cities slag; the open sea gives star
caverns far out and spore fields nearer the coast, with plain Nether between all of them. Broad noise breaks up what would
otherwise be one biome for hundreds of blocks.

nether/land.gz: b"ENLD", i32 first cell x, z, cells across, cells down (little endian), then a byte a cell, rows from the
north. A cell is 16 Nether blocks. Low 3 bits: 0 plain, 1 star cavern, 2 spore field, 3 great roots, 4 folded ground,
5 slag, 6 soul sand. High 5 bits: cells to the nearest cell of another kind, at most 31.
"""
import argparse, gzip, json, re, struct, zlib
from pathlib import Path
import numpy as np
from pyproj import Transformer
from scipy import ndimage as nd

DATA = Path(__file__).resolve().parent.parent / "data"
CELL, SCALE, SEED = 16, 200, 20261231
PLAIN, STAR, SPORE, ROOTS, FOLD, SLAG, SAND = range(7)
LEAST = 40          # cells: a smaller patch is swallowed by what surrounds it

def ground():
    """Share of ground in each cell."""
    b = (DATA / "nether/ground.bin").read_bytes()
    tx, tz, across, down = struct.unpack_from("<4i", b, 4); n = across * down
    length = struct.unpack_from(f"<{n}i", b, 20); at, k = 20 + 4 * n, 512 // CELL
    out = np.empty((down * k, across * k), np.float32)
    for i, l in enumerate(length):
        z, x = divmod(i, across); s = np.s_[z * k:(z + 1) * k, x * k:(x + 1) * k]
        if l <= 0: out[s] = l < 0; continue
        bits = np.unpackbits(np.frombuffer(zlib.decompress(b[at:at + l], -15), np.uint8), bitorder="little")
        out[s] = bits.reshape(k, CELL, k, CELL).mean((1, 3)); at += l
    return out, tx * k, tz * k

def kinds():
    """Ecoregion id -> what most of its biomes are."""
    names = json.loads((DATA / "regions.json").read_text())["biomes"]
    votes = {}
    for name in names:
        m = re.match(r"elysium:eco/(\d+)/(.*)", name)
        if not m: continue
        word = m[2].split("_from_")[0]
        for kind, words in ((SAND, "desert|badland|mesa|dune|scrub|shrubland|brushland"), (FOLD, "plains|prairie|steppe|savanna|grass|meadow|field|clearing"),
                            (ROOTS, "forest|taiga|jungle|grove|wood|swamp|bayou|tropic|highlands")):
            if re.search(words, word): votes.setdefault(int(m[1]), []).append(kind); break
    return {k: max(sorted(set(v)), key=v.count) for k, v in votes.items()}

def ecoregions(xs, zs):
    out = np.zeros(xs.shape, np.int32)
    to = Transformer.from_crs("+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84", "EPSG:4326", always_xy=True)
    lon, lat = to.transform(xs * SCALE, -zs * SCALE)
    col, row = np.floor((lon + 180) * 120).astype(int) % 43200, np.clip(np.floor((90 - lat) * 120).astype(int), 0, 21599)
    tile = row // 1200 * 36 + col // 1200
    for t in np.unique(tile):
        f = DATA / f"ecoregions/{t % 36}_{t // 36}.gz"
        if not f.exists(): continue
        r = np.frombuffer(gzip.decompress(f.read_bytes()), "<u2").reshape(1200, 1200); m = tile == t
        out[m] = r[row[m] % 1200, col[m] % 1200]
    return out

def noise(shape, blocks, seed):
    """Smooth noise with features of about this many blocks, spread evenly over 0..1."""
    rng = np.random.default_rng(seed); out = np.zeros(shape, np.float32); amp = 1.0
    for _ in range(4):
        s = blocks / CELL
        out += amp * nd.map_coordinates(rng.random((int(shape[0] / s) + 5, int(shape[1] / s) + 5), np.float32),
                                       np.meshgrid(np.arange(shape[0]) / s + 1, np.arange(shape[1]) / s + 1, indexing="ij"), order=3, output=np.float32)
        blocks, amp = blocks / 2.1, amp * 0.5
    sample = np.sort(out[::7, ::7].ravel())
    return np.searchsorted(sample, out).astype(np.float32) / len(sample)

def main():
    a = argparse.ArgumentParser(); a.add_argument("--preview"); a = a.parse_args()
    g, x0, z0 = ground(); H, W = g.shape
    xs, zs = np.meshgrid((np.arange(W) + x0 + 0.5) * CELL, (np.arange(H) + z0 + 0.5) * CELL)
    eco = ecoregions(xs, zs); kind = kinds()
    # rivers are ground too: the sea is what stays once anything narrow is taken away
    sea = nd.binary_opening(g > 0.5, iterations=6)
    sea = nd.binary_dilation(sea, iterations=6) & (g > 0.5) & (nd.uniform_filter((eco == 0).astype(np.float32), 9) > 0.3)
    out = np.zeros((H, W), np.uint8)
    # on land: whichever kind of country is most of what lies about, so small islands of one in another melt away
    # and the border wanders; a share of every country stays plain
    share = np.stack([nd.gaussian_filter(np.isin(eco, [k for k, v in kind.items() if v == want]).astype(np.float32), 4) + 0.35 * noise((H, W), 900, SEED + want)
                      for want in (ROOTS, FOLD, SAND)])
    land = np.array([ROOTS, FOLD, SAND], np.uint8)[share.argmax(0)]
    out = np.where(~sea & (share.max(0) > 0.45) & (noise((H, W), 1100, SEED + 20) > 0.22), land, out)
    # cities leave slag about them, in no even ring
    rough = noise((H, W), 260, SEED + 30); near = np.zeros((H, W), np.float32)
    for row in gzip.open(DATA / "nether/cities.tsv.gz", "rt").read().strip().split("\n"):
        _, x, z, r = row.split("\t"); r = int(r) * 4.2; i, j = int((int(x) - x0 * CELL) / CELL), int((int(z) - z0 * CELL) / CELL); n = int(r * 1.8 / CELL) + 2
        s = np.s_[max(0, j - n):j + n, max(0, i - n):i + n]
        near[s] = np.maximum(near[s], 1 - np.hypot(xs[s] - int(x), zs[s] - int(z)) / r)
    out[(near > 0) & (near + 0.9 * (rough - 0.5) > 0.4)] = SLAG
    # at sea: how far from the lava, bent by noise, so the bands along the coast are broken and of no even width
    off = nd.distance_transform_edt(sea) * CELL
    far = off + 900 * (noise((H, W), 1500, SEED + 40) - 0.5)
    pick = noise((H, W), 850, SEED + 41); clear = off > 5 * CELL          # their floors are cut deep: no lava beside them
    out[sea & clear & (far > 260) & (pick > 0.38)] = STAR
    out[sea & clear & (far <= 1500) & (pick < 0.30)] = SPORE
    out[sea & ~clear & (out != SLAG)] = PLAIN
    # crumbs join their surroundings, then every border is smoothed a little
    for _ in range(2):
        for k in range(7):
            parts, n = nd.label(out == k)
            if n: out[(np.bincount(parts.ravel(), minlength=n + 1) < LEAST)[parts] & (parts > 0)] = PLAIN
        votes = np.stack([nd.uniform_filter((out == k).astype(np.float32), 3) for k in range(7)]); out = votes.argmax(0).astype(np.uint8)
    out[~nd.binary_erosion(g > 0.97, iterations=2) & ((out == STAR) | (out == SPORE))] = PLAIN
    deep = np.zeros((H, W), np.uint8)
    for k in range(7):
        m = out == k
        if m.any(): deep = np.where(m, np.minimum(31, np.ceil(nd.distance_transform_cdt(np.pad(m, 1, constant_values=True), "chessboard")[1:-1, 1:-1])).astype(np.uint8), deep)
    with gzip.GzipFile(DATA / "nether/land.gz", "wb", 9, mtime=0) as f: f.write(b"ENLD" + struct.pack("<4i", x0, z0, W, H) + (out | deep << 3).astype(np.uint8).tobytes())
    names = "plain star spore roots fold slag sand".split()
    print(W, H, (DATA / "nether/land.gz").stat().st_size, {n: round(float((out == i).mean()), 3) for i, n in enumerate(names)}, "of the sea:", {n: round(float((out[sea] == i).mean()), 3) for i, n in enumerate(names)})
    if a.preview:
        from PIL import Image
        colours = np.uint8([(92, 42, 46), (34, 36, 92), (150, 92, 168), (44, 116, 84), (126, 160, 74), (150, 150, 158), (196, 160, 104)])[out]
        colours[(g < 0.5)] = (colours[g < 0.5] * 0.6 + np.array((226, 98, 24)) * 0.4).astype(np.uint8)
        Image.fromarray(colours).save(a.preview)

if __name__ == "__main__": main()
