#!/usr/bin/env python3
"""Catches a region that comes out the same everywhere.

It reads the generated tree layer of each ecoregion (what the game will actually run), lays its patches and landscape
zones over a few kilometres with the same noise as flora/Clump.java and flora/Landscape.java, and measures how much tree
cover differs between CELL x CELL block squares, about what one view holds.

  variety  spread (standard deviation) of cover between squares, as a share of the most it could be for that mean
  open     share of squares with less than half the mean cover (breaks)
  woods    share of squares with more than twice the mean, or above 60 % cover (groves, woods)
  thin     share of squares with under three quarters of the mean (gaps in closed forest)

Water is left out, so creek woods only add to what is measured here.

  python3 variants/variety.py            # every region; exit code 1 if any is too uniform
  python3 variants/variety.py 401 391    # these regions, with numbers
  python3 variants/variety.py --ref REV 401   # as committed at REV, for before/after
"""
import json, math, os, subprocess, sys
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from biome_variants import mean_crown          # noqa: E402
import db                                       # noqa: E402

RES = os.path.join(HERE, "..", "src", "main", "resources")
CELL, AREA, STEP, SEED = 96, 4608, 8, 12345
MIN_VARIETY = 0.3       # patches of one size everywhere score 0 to 0.25; landscape zones score 0.4 and up
MIN_COVER = 0.02        # below this a region is treeless and there is nothing to measure
EDGE = 0.04
M64 = (1 << 64) - 1


def mix(z):
    z = np.asarray(z, dtype=np.uint64)
    z = (z ^ (z >> np.uint64(30))) * np.uint64(0xBF58476D1CE4E5B9)
    z = (z ^ (z >> np.uint64(27))) * np.uint64(0x94D049BB133111EB)
    return z ^ (z >> np.uint64(31))


def java_hash(s):
    h = 0
    for ch in s: h = (31 * h + ord(ch)) & 0xFFFFFFFF
    return h - (1 << 32) if h >= 1 << 31 else h


def value(seed, x, z):
    x0, z0 = np.floor(x), np.floor(z)
    fade = lambda t: t * t * t * (t * (t * 6 - 15) + 10)
    fx, fz = fade(x - x0), fade(z - z0)

    def corner(i, j):
        h = mix(np.uint64(seed & M64) + i.astype(np.int64).astype(np.uint64) * np.uint64(0x9E3779B97F4A7C15)
                + j.astype(np.int64).astype(np.uint64) * np.uint64(0xC2B2AE3D27D4EB4F))
        return (h >> np.uint64(11)).astype(np.float64) * 2.0 ** -53

    a, b, c, d = corner(x0, z0), corner(x0 + 1, z0), corner(x0, z0 + 1), corner(x0 + 1, z0 + 1)
    return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz


def noise(seed, u, v):
    return 0.65 * value(seed, u, v) + 0.35 * value(seed ^ 0x5DEECE66D, u * 2.2 + 17.3, v * 2.2 - 41.9)


np.seterr(over="ignore")
_rng = np.random.default_rng(1)
_sample = np.concatenate([value(int(s), _rng.random(2000) * 1000, _rng.random(2000) * 1000) * 0.65
                          + value(int(s) ^ 0x5DEECE66D, _rng.random(2000) * 1000, _rng.random(2000) * 1000) * 0.35
                          for s in _rng.integers(0, 2 ** 62, 100)])
QUANTILES = np.quantile(_sample, np.linspace(0, 1, 201))


def quantile(q): return QUANTILES[int(round(max(0.0, min(1.0, q)) * 200))]


def smooth(t):
    t = np.clip(t, 0, 1); return t * t * (3 - 2 * t)


def field(seed, x, z, lo, hi):
    """Clump.field: warped noise with features between lo and hi blocks wide."""
    wx = x + lo * 0.9 * (value(seed ^ 0x1F123BB5, x / (lo * 0.8), z / (lo * 0.8)) - 0.5)
    wz = z + lo * 0.9 * (value(seed ^ 0x6C8E9CF5, x / (lo * 0.8), z / (lo * 0.8)) - 0.5)
    fine = noise(seed, wx / lo, wz / lo)
    if hi <= lo: return fine
    pick = smooth((value(seed ^ 0x2545F491, x / (hi * 4), z / (hi * 4)) - 0.5) / 0.2 + 0.5)
    return fine + (noise(seed ^ 0x4F6CDD1D, wx / hi, wz / hi) - fine) * pick


def keyed(key): return SEED ^ int(mix(np.uint64(java_hash(key) & M64)))


def clump(c, x, z):
    v = field(keyed(c["key"]), x, z, c["size"], max(c["size"], c.get("size_max", 0)))
    m = smooth((v - quantile(1 - c["share"])) / EDGE + 0.5)
    return c.get("outside", 0.1) + (1 - c.get("outside", 0.1)) * m


def zones(land, x, z):
    """Landscape.presence on flat ground away from water."""
    s = keyed(land["key"]); hi = max(land["size"], land.get("size_max", 0))
    v = field(s, x, z, land["size"], hi) + 0.22 * (value(s ^ 0x3C6EF372, x / (hi * 7), z / (hi * 7)) - 0.5)
    d = 0; above = 1; cum = 0
    for k, zone in enumerate(land["zones"]):
        cum += zone["share"]
        nxt = 0 if k == len(land["zones"]) - 1 else smooth((v - quantile(cum)) / EDGE + 0.5)
        p = zone["density"]
        if zone.get("density_max", 0) > p:
            t = value(s ^ (0x9E3779B9 * (k + 1)), x / (land["size"] * 0.9), z / (land["size"] * 0.9))
            p = p + (zone["density_max"] - p) * np.clip((t - 0.5) * 1.8 + 0.5, 0, 1)
        if "patch" in zone: p = p * clump(zone["patch"], x, z)
        d = d + (above - nxt) * p; above = nxt
    if "stands" in land: d = stands(land["stands"], s ^ 0x14057B7E, x, z, d)
    return np.minimum(d, 1)


def stands(st, s, x, z, d):
    """Landscape.Stands.apply."""
    sp = st["spacing"]; total = sum(k["weight"] for k in st["kinds"]); d = np.array(d, dtype=float)
    u64 = lambda v: np.uint64(v & M64)
    for i in range(int(x.min() // sp) - 1, int(x.max() // sp) + 2):
        for j in range(int(z.min() // sp) - 1, int(z.max() // sp) + 2):
            h = int(mix(u64(s ^ (i * 0x9E3779B97F4A7C15 + j * 0xC2B2AE3D27D4EB4F))))
            draw = lambda n: (int(mix(u64(h + n * 0x632BE59BD9B4E019))) >> 11) * 2.0 ** -53
            if draw(0) >= st["chance"]: continue
            pick = draw(1) * total; n = 0
            while n < len(st["kinds"]) - 1:
                pick -= st["kinds"][n]["weight"]
                if pick < 0: break
                n += 1
            k = st["kinds"][n]
            px, pz = (i + draw(2)) * sp, (j + draw(3)) * sp
            r = k["radius"] + (k["radius_max"] - k["radius"]) * draw(4)
            e = math.sqrt(k["stretch"] + (k["stretch_max"] - k["stretch"]) * draw(5))
            reach = r * e * 1.6
            near = (np.abs(x - px) < reach) & (np.abs(z - pz) < reach)
            if not near.any(): continue
            dx, dz = x[near] - px, z[near] - pz
            a = 6.3 * float(value(s ^ 0x5851F42D, np.float64(px / 1500), np.float64(pz / 1500))) + 0.7 * (draw(6) - 0.5)
            u, v = dx * math.cos(a) + dz * math.sin(a), dz * math.cos(a) - dx * math.sin(a)
            ragged = 1 + 0.7 * (value(h, x[near] / (r * 0.6), z[near] / (r * 0.6)) - 0.5)
            m = smooth((1 - np.hypot(u / (r * e), v * e / r) / ragged) / 0.25 + 0.5)
            d[near] += m * (k["density"] - d[near])
    return d


def load(path, ref):
    if not ref: return json.load(open(os.path.join(RES, path)))
    rel = os.path.relpath(os.path.join(RES, path), os.path.dirname(HERE))
    return json.loads(subprocess.check_output(["git", "show", f"{ref}:./{rel}"], cwd=os.path.dirname(HERE)))


def mean_count(c):
    return c if isinstance(c, (int, float)) else (sum(d["data"] * d["weight"] for d in c["distribution"])
                                                  / sum(d["weight"] for d in c["distribution"]))


def cover_map(eco, ref=None):
    """Tree cover over an AREA x AREA square, or None for a region without trees."""
    prof = db.ecoregions()[eco]
    if not prof.get("trees"): return None
    try: cfg = load(f"data/elysium/worldgen/configured_feature/flora/{eco}/trees.json", ref)["config"]
    except (OSError, subprocess.CalledProcessError): return None      # a profile with no atlas biome of its own
    # the mean tree placement over the region's variants (atlas biomes vary the count around it)
    variants = load("elysium_atlas/variants.json", ref)["variants"]
    used = [f for v, t in variants.items() if v.startswith(f"elysium:eco/{eco}/")
            for f in t["add_features"].get("vegetal_decoration", []) if f"/{eco}/trees_" in f]
    if not used: return None
    counts = []
    for f in set(used):
        placement = load(f"data/elysium/worldgen/placed_feature/{f.split(':')[1]}.json", ref)["placement"]
        n = mean_count(placement[0]["count"]) * next((p["factor"] for p in placement if p["type"] == "elysium_atlas:scaled_count"), 1.0)
        counts += [n] * used.count(f)
    n = sum(counts) / len(counts)
    x, z = np.meshgrid(np.arange(0, AREA, STEP, dtype=float), np.arange(0, AREA, STEP, dtype=float))
    presence = np.ones_like(x)
    if "patches" in cfg: presence = presence * clump(cfg["patches"], x, z)
    if "landscape" in cfg: presence = presence * zones(cfg["landscape"], x, z)
    return 1 - np.exp(-n * presence * mean_crown(prof["trees"]) / 256)


def uniform(r):
    """Too uniform. Forest (cover over half) only needs some thinner squares (gaps), fewer the more closed it is.
    Anything more open needs a wide spread between squares, or many thinner ones, or plainly both breaks and groves
    (sparse grassland, where the spread is small in absolute terms)."""
    if r["cover"] > 0.5: return r["thin"] < (0.025 if r["cover"] > 0.7 else 0.1)
    return r["variety"] < MIN_VARIETY and r["thin"] < 0.15 and not (r["open"] >= 0.3 and r["woods"] >= 0.1)


def measure(cover):
    k = CELL // STEP
    cells = cover.reshape(cover.shape[0] // k, k, cover.shape[1] // k, k).mean(axis=(1, 3))
    m = float(cells.mean())
    if m < MIN_COVER: return None
    return {"cover": m, "variety": float(cells.std() / math.sqrt(m * (1 - m))),
            "open": float((cells < 0.5 * m).mean()), "thin": float((cells < 0.75 * m).mean()), "woods": float(((cells > 2 * m) | (cells > 0.6)).mean())}


def main(argv):
    np.seterr(over="ignore")     # the noise hash wraps, as in Java
    ref = None
    if "--ref" in argv:
        i = argv.index("--ref"); ref = argv[i + 1]; argv = argv[:i] + argv[i + 2:]
    ecos = [int(a) for a in argv] or sorted(db.ecoregions())
    bad = []; n = 0
    for eco in ecos:
        cover = cover_map(eco, ref); r = measure(cover) if cover is not None else None
        if r is None: continue
        n += 1
        if uniform(r): bad.append(eco)
        if argv or uniform(r):
            print(f"{eco:4d} {db.ecoregions()[eco]['name']:32s} cover {r['cover']:.0%}  variety {r['variety']:.2f}  "
                  f"open {r['open']:.0%}  thin {r['thin']:.0%}  woods {r['woods']:.0%}" + ("  TOO UNIFORM" if uniform(r) else ""))
    print(f"{n} regions with trees measured, {len(bad)} too uniform")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
