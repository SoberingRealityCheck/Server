#!/usr/bin/env python3
"""Build the superstructure templates that elysium_atlas places at real coordinates.

    ELYSIUM_RUINS=/path/to/ruins/code python3 sites_build.py [--preview DIR]

Writes src/main/resources/data/elysium_atlas/sites/: one gzipped structure .nbt per template and sites.json.
The shapes come from the ruin code's megastructures.py, weathered by decay.py. Air is dropped, so terrain shows
through wherever a template has no block. The ships keep their air (hollow inside) and are written as dense volumes. To move or add a site, edit SITES and rerun.
"""
import argparse, gzip, json, math, os, subprocess, sys, tempfile
import numpy as np
import nbtlib
from nbtlib import ByteArray, Compound, Int, List, String

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "data", "elysium_atlas", "sites")
RUINS = os.environ.get("ELYSIUM_RUINS") or os.path.abspath(os.path.join(HERE, "..", "..", "ruins", "code"))
sys.path.insert(0, RUINS)
from volume import Volume, VOID          # noqa: E402
from decay import hash01                 # noqa: E402

# template name -> (megastructures kind, seed, parameter overrides)
DISH = dict(diameter=36, pedestal_height=13)
TOWER = dict(height=80, base_radius=29, top_radius=20, throat_radius=17, leg_height=7, legs=26)
TEMPLATES = {
    "dam": ("dam", 1, dict(length=200, height=36, crest_width=7, valley_width=50, valley_shape=8, spill_width=40,
                           spill_depth=3, breach_width=34, breach_depth=35, silt=0)),
    "tower_a": ("cooling_tower", 2, TOWER),
    "tower_b": ("cooling_tower", 5, TOWER),
    "dish_a": ("dish", 3, dict(DISH, azimuth=30, elevation=50)),
    "dish_b": ("dish", 4, dict(DISH, azimuth=115, elevation=72)),
    "dish_c": ("dish", 8, dict(DISH, azimuth=300, elevation=35)),
}
# Dead alien ships: interior -> (tilt, floor_up). Sealed, dense (.vox), not decayed.
SHIPS = {"hanging": (0, 30), "reef": (8, 36), "null": (16, 36), "flesh": (35, 36), "mineral": (90, 24)}
# mode "channel": centred on the nearest atlas river or stream, base at its bed. mode "pad": ground levelled under it.
SITES = [
    dict(id="mansfield_dam", lat=30.3925, lon=-97.9075, template="dam", mode="channel"),
    dict(id="fayette_tower_1", lat=29.9170, lon=-96.7510, template="tower_a", mode="pad"),
    dict(id="fayette_tower_2", lat=29.9170, lon=-96.7510, dx=74, dz=22, template="tower_b", mode="pad"),
    dict(id="fort_davis_dish", lat=30.6350, lon=-103.9448, template="dish_a", mode="pad"),
    dict(id="fort_davis_dish_2", lat=30.6350, lon=-103.9448, dx=-90, dz=40, template="dish_b", mode="pad"),
    dict(id="fort_davis_dish_3", lat=30.6350, lon=-103.9448, dx=60, dz=95, template="dish_c", mode="pad"),
    dict(id="ship_hanging", lat=44.7216, lon=-110.5566, template="ship_hanging", mode="pad"),
    dict(id="ship_reef", lat=28.9983, lon=-96.94, template="ship_reef", mode="pad"),
    dict(id="ship_null", lat=34.8159, lon=-100.0308, template="ship_null", mode="pad"),
    dict(id="ship_flesh", lat=31.3222, lon=-94.4385, template="ship_flesh", mode="pad"),
    dict(id="ship_mineral", lat=29.4383, lon=-103.1342, template="ship_mineral", mode="pad"),
]
# The atlas river at Mansfield runs north-west to south-east; the dam crosses it, upstream face to the north-west.
DAM_TURN = -45.0


def run(*args):
    subprocess.run([sys.executable, *args], check=True, cwd=RUINS)


def build(name, work):
    """Generate and decay one template; returns (volume, ground y)."""
    kind, seed, params = TEMPLATES[name]
    raw, dec = os.path.join(work, name + ".nbt"), os.path.join(work, name + "_ruin.nbt")
    run("megastructures.py", kind, raw, "--seed", str(seed), "--set", *[f"{k}={v}" for k, v in params.items()])
    gy = json.load(open(os.path.splitext(raw)[0] + ".sockets.json"))["ground_y"]
    run("decay.py", raw, dec, "--seed", str(seed), "--ground-y", str(gy))
    v = Volume.load(dec)
    v.idx[v.table(lambda n, p: n in ("minecraft:air", "minecraft:cave_air"))[v.idx]] = VOID
    return v, gy


def build_ship(kind, work):
    """One ship as a dense volume file; returns its sites.json entry. The anchor is the ground under the entrance."""
    tilt, floor_up = SHIPS[kind]
    raw = os.path.join(work, "ship_" + kind + ".nbt")
    run("megastructures.py", "ship", raw, "--seed", str(tilt), "--set", f"interior={kind}", f"tilt={tilt}", f"floor_up={floor_up}")
    m = json.load(open(os.path.splitext(raw)[0] + ".sockets.json"))
    v = Volume.load(raw)
    pal = List[Compound]([Compound({"Name": String(n), **({"Properties": Compound({k: String(q) for k, q in pr})} if pr else {})})
                          for n, pr in v.palette])
    tag = nbtlib.File({"size": List[Int]([Int(s) for s in v.shape]), "palette": pal,
                       "data": ByteArray(np.frombuffer(v.idx.astype(">u2").tobytes(), np.int8))}, gzipped=True)
    with open(os.path.join(OUT, f"ship_{kind}.vox"), "wb") as fh:
        with gzip.GzipFile(fileobj=fh, mode="wb", mtime=0) as z:        # fixed time: rebuilds are byte-identical
            tag.write(z)
    ex = m["sockets"][0]["pos"][0]
    return dict(size=[int(s) for s in v.shape], anchor=[int(ex), int(m["ground_y"]) - 1, v.shape[2] // 2])


def abutments(v, seed):
    """Put the dam's ends into grassed rock shoulders, pile silt behind it and open a gap for the river.
    The atlas plain is far flatter than a real dam valley, so the valley sides travel with the dam."""
    p = TEMPLATES["dam"][2]
    L, H = p["length"], p["height"]
    ox, oz = 60, 34                                             # margin added around the generator's box
    X, Y, Z = L + 2 * ox, v.shape[1], v.shape[2] + 2 * oz
    out = Volume((X, Y, Z), v.data_version)
    for n, pr in v.palette:
        out.pid(n, pr)
    out.idx[ox:ox + L, :, oz:oz + v.shape[2]] = v.idx
    x, z = np.arange(X) + 0.5, np.arange(Z) + 0.5
    xx, zz = x[:, None], z[None, :]
    cx = X / 2
    # the dam's centre line in z, from the concrete itself
    solid = (out.idx != VOID).any(axis=1)
    mid = np.array([np.nonzero(solid[i])[0].mean() if solid[i].any() else np.nan for i in range(X)])
    mid = np.interp(x, x[~np.isnan(mid)], mid[~np.isnan(mid)])
    zc = mid[:, None]
    d = np.abs(xx - cx)
    rise = np.clip((d - (L / 2 - 46)) / 40, 0, 1) * np.clip(1 - (d - L / 2) / ox, 0, 1)
    fall = np.clip(1 - np.maximum(np.abs(zz - zc) - 8, 0) / oz, 0, 1)
    noise = hash01(x.astype(int)[:, None] // 6, 0, z.astype(int)[None, :] // 6, seed, 900)
    hill = (H - 1) * rise * fall ** 1.4 + 2.5 * (noise - 0.5) * np.sign(rise * fall)
    silt = 9 * np.clip((zc - zz) / 6, 0, 1) * np.clip(1 - (zc - zz - 14) / 24, 0, 1) * np.clip((L / 2 - 30 - d) / 16 + 1, 0, 1)
    silt = np.where(zz < zc - 2, silt, 0) + 1.5 * (noise - 0.5) * (silt > 1)
    y = np.arange(Y)[None, :, None]
    top = np.round(np.maximum(hill, silt)).astype(int)[:, None, :]
    fill = (y <= top) & (top > 3) & (out.idx == VOID)
    r = hash01(x.astype(int)[:, None, None], y, z.astype(int)[None, None, :], seed, 901)
    hi = (hill >= silt)[:, None, :]
    for mask, block in ((fill & hi, "stone"), (fill & hi & (r < 0.25), "andesite"), (fill & hi & (y > top - 3), "dirt"),
                        (fill & ~hi, "mud"), (fill & ~hi & (r < 0.3), "clay"), (fill & ~hi & (r > 0.8), "gravel")):
        out.idx[mask] = out.pid("minecraft:" + block)
    out.idx[fill & (y == top) & (hi | (r < 0.5))] = out.pid("minecraft:grass_block", (("snowy", "false"),))
    # river gap, the full depth of the template along the flow
    gap = (np.abs(xx - cx)[:, None, :] <= 6 + 1.5 * r) & (y <= H + 8)
    out.idx[gap] = VOID
    anchor = (int(cx), 0, int(mid[int(cx)]))
    return out, anchor


def turn(v, anchor, degrees):
    """Rotate about the vertical through `anchor`, sampling backwards so no holes open."""
    a = math.radians(degrees)
    c, s = math.cos(a), math.sin(a)
    X, Y, Z = v.shape
    corners = np.array([(i - anchor[0], k - anchor[2]) for i in (0, X) for k in (0, Z)], float)
    w = np.stack([c * corners[:, 0] - s * corners[:, 1], s * corners[:, 0] + c * corners[:, 1]], 1)
    lo, hi = np.floor(w.min(0)).astype(int), np.ceil(w.max(0)).astype(int)
    out = Volume((hi[0] - lo[0], Y, hi[1] - lo[1]), v.data_version)
    for n, pr in v.palette:
        out.pid(n, pr)
    wx = np.arange(out.shape[0])[:, None] + lo[0] + 0.5
    wz = np.arange(out.shape[2])[None, :] + lo[1] + 0.5
    i = np.floor(c * wx + s * wz + anchor[0]).astype(int)
    k = np.floor(-s * wx + c * wz + anchor[2]).astype(int)
    ok = (i >= 0) & (i < X) & (k >= 0) & (k < Z)
    for y in range(Y):
        layer = out.idx[:, y, :]
        layer[ok] = v.idx[i[ok], y, k[ok]]
    return out, (int(-lo[0]), anchor[1], int(-lo[1]))


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--preview", help="also write a top-down height picture of each template here")
    a = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)
    meta = {}
    with tempfile.TemporaryDirectory() as work:
        for name in TEMPLATES:
            v, gy = build(name, work)
            if name == "dam":
                v, anchor = abutments(v, TEMPLATES[name][1])
                v, anchor = turn(v, anchor, DAM_TURN)
            else:
                anchor = (v.shape[0] // 2, gy - 1, v.shape[2] // 2)
            # trim empty air above, so the template stays small
            used = np.nonzero((v.idx != VOID).any(axis=(0, 2)))[0]
            top = int(used.max()) + 1
            v.idx = v.idx[:, :top, :]
            v.save_nbt(os.path.join(OUT, name + ".nbt"))          # save_nbt gzips
            meta[name] = dict(size=[int(s) for s in v.shape], anchor=[int(q) for q in anchor])
            if a.preview:
                from PIL import Image
                os.makedirs(a.preview, exist_ok=True)
                h = np.where((v.idx != VOID).any(axis=1), v.shape[1] - np.argmax((v.idx != VOID)[:, ::-1, :], axis=1), 0)
                Image.fromarray((h * 255 // max(1, h.max())).astype(np.uint8).T).save(os.path.join(a.preview, name + ".png"))
            print(name, meta[name])
    with tempfile.TemporaryDirectory() as work:
        for kind in SHIPS:
            meta["ship_" + kind] = build_ship(kind, work)
            print("ship_" + kind, meta["ship_" + kind])
    with open(os.path.join(OUT, "sites.json"), "w") as fh:
        json.dump(dict(templates=meta, sites=SITES), fh, indent=1)
        fh.write("\n")


if __name__ == "__main__":
    main()
