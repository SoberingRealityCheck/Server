#!/usr/bin/env python3
"""Real roof colours for a city from public aerial photos (US only).

    python3 city_aerial.py OVERTURE_DIR --city CITY_JSON

Source: USGS NAIP through The National Map's image service (public domain; red, green, blue, near infrared). For every
building within the city's core it takes the lit, leafless pixels inside the footprint, after removing the haze of
that stretch of photo. Writes OVERTURE_DIR/roofs.json (building id -> "#rrggbb") and aerial.json (the report).
A roof that is mostly shade or tree crown gets no colour. Walls are not measured: the photos look straight down.
"""
import argparse, io, json, math, os, time, urllib.request
from concurrent.futures import ThreadPoolExecutor
import numpy as np

SERVICE = "https://imagery.nationalmap.gov/arcgis/rest/services/USGSNAIPImagery/ImageServer/exportImage"
RES = 1.2           # pixel size, Web Mercator units (about 1 m on the ground, the coarsest NAIP)
SIZE = 2048         # pixels per requested square


def get(url):
    for attempt in range(5):
        try:
            data = urllib.request.urlopen(url, timeout=180).read()
            if data[:2] in (b"II", b"MM"): return data
            raise OSError(f"the image service answered {data[:200]!r}")
        except OSError:
            if attempt == 4: raise
            time.sleep(3 * 2 ** attempt)


def mercator(q):
    r = 6378137.0
    return np.c_[r * np.radians(q[:, 0]), r * np.log(np.tan(np.pi / 4 + np.radians(q[:, 1]) / 2))]


def square(key):
    """(red, green, blue, nir) of one square, or None where the service has no photo."""
    import rasterio
    i, j = key; s = SIZE * RES
    url = (f"{SERVICE}?bbox={i * s},{j * s},{(i + 1) * s},{(j + 1) * s}&bboxSR=3857&imageSR=3857&size={SIZE},{SIZE}"
           "&format=tiff&pixelType=U8&interpolation=RSP_BilinearInterpolation&f=image")
    with rasterio.open(io.BytesIO(get(url))) as r: a = r.read()
    return a if a.shape[0] >= 4 and a[:3].any() else None


def roof_colour(rgb, nir):
    """Colour of the pixels [3, n] of one roof, or (None, why)."""
    leaf = (nir - rgb[0]) / (nir + rgb[0] + 1) > 0.2
    if leaf.mean() > 0.5: return None, "trees"
    v = rgb[:, ~leaf]
    if v.shape[1] < 12: return None, "too_small"
    light = v.mean(0)
    if np.percentile(light, 75) < 60: return None, "shade"
    return np.median(v[:, light >= np.percentile(light, 40)], 1), None      # the darkest 40% are shadow and fittings


def sample(buildings, centre, radius):
    """buildings: [(id, footprint in lon, lat)]. Returns ({id: "#rrggbb"}, counts)."""
    import shapely
    from rasterio import features
    from affine import Affine
    scale = 1 / math.cos(math.radians(centre[1]))
    c = mercator(np.array([centre]))[0]
    g = shapely.transform(np.array([p for _, p in buildings], dtype=object), mercator)
    mid = shapely.get_coordinates(shapely.centroid(g))
    near = np.flatnonzero(np.hypot(*(mid - c).T) < radius * scale)
    s = SIZE * RES
    squares = {}
    for k in near: squares.setdefault((int(mid[k, 0] // s), int(mid[k, 1] // s)), []).append(k)
    out, n = {}, {"buildings": int(len(near)), "coloured": 0, "shade": 0, "trees": 0, "too_small": 0, "no_photo": 0, "squares": len(squares)}

    def one(item):
        key, members = item
        a = square(key)
        if a is None: return members, None
        x0, y1 = key[0] * s, (key[1] + 1) * s
        # haze adds a floor of light to every pixel, most in blue: take each band's darkest level as that floor
        dark = np.minimum(np.percentile(a[:3, ::4, ::4].reshape(3, -1), 0.5, axis=1), 60)
        found = []
        for k in members:
            px = shapely.transform(g[k], lambda q: np.c_[(q[:, 0] - x0) / RES, (y1 - q[:, 1]) / RES])
            bx0, by0, bx1, by1 = px.bounds
            bx0, by0 = max(int(bx0), 0), max(int(by0), 0); bx1, by1 = min(int(bx1) + 1, SIZE), min(int(by1) + 1, SIZE)
            if bx1 - bx0 < 2 or by1 - by0 < 2: found.append((k, None, "too_small")); continue
            inner = px.buffer(-1.0)                 # keep off the edges, where roof meets ground
            if inner.is_empty or inner.area < 12: inner = px
            m = features.rasterize([(inner, 1)], out_shape=(by1 - by0, bx1 - bx0), transform=Affine(1, 0, bx0, 0, 1, by0), dtype="uint8").astype(bool)
            part = a[:, by0:by1, bx0:bx1][:, m].astype(np.float32)
            col, why = roof_colour(part[:3], part[3]) if part.shape[1] else (None, "too_small")
            if col is not None: col = np.clip((col - dark) * 255 / (255 - dark), 0, 255)
            found.append((k, col, why))
        return members, found

    with ThreadPoolExecutor(6) as pool:
        for done, (members, found) in enumerate(pool.map(one, squares.items())):
            if found is None: n["no_photo"] += len(members); continue
            for k, col, why in found:
                if col is None: n[why] += 1
                else: out[buildings[k][0]] = "#%02x%02x%02x" % tuple(int(v) for v in col); n["coloured"] += 1
            if done % 20 == 0: print(f"  {done + 1}/{len(squares)} squares", flush=True)
    return out, n


def main():
    import pyarrow.parquet as pq, shapely
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("overture"); ap.add_argument("--city", required=True)
    ap.add_argument("--radius", type=float, help="metres round the centre (default: the city's core_m)")
    a = ap.parse_args()
    C = json.load(open(a.city)); t0 = time.time()
    path = os.path.join(a.overture, "roofs.json")
    if os.path.exists(path): os.remove(path)
    t = pq.read_table(os.path.join(a.overture, "footprints.parquet"), columns=["id", "geometry", "class"])
    geo = shapely.from_wkb(t["geometry"].to_numpy(zero_copy_only=False))
    buildings = [(i, g) for i, g, c in zip(t["id"].to_pylist(), geo, t["class"].to_pylist()) if c != "roof" and g is not None and not g.is_empty]
    try:
        roofs, rep = sample(buildings, C["centre"], a.radius or C["core_m"])
        json.dump(roofs, open(path, "w"))
    except OSError as e: rep = {"why": f"{type(e).__name__}: {e}"}      # no photos: the bake keeps its own roofs
    rep.update(source="USGS NAIP (The National Map)", seconds=round(time.time() - t0))
    json.dump(rep, open(os.path.join(a.overture, "aerial.json"), "w"), indent=1)
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
