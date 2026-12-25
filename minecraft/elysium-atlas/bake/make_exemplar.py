"""Cut a region's "exemplar": its own fine relief, which the mod enlarges and shuffles at run time (Landforms.java).

    python3 make_exemplar.py NAME LON0 LON1 LAT0 LAT1 [TILE_CACHE]

Fine relief = real elevation (Terrarium z12, about 30 m per pixel) minus its 1.5 km Gaussian average.
Writes ../src/main/resources/elysium_atlas/exemplar/NAME.bin.gz: "ELEX", u16 w, u16 h, f32 metres per pixel,
i16[w*h] decimetres, little-endian, row 0 = north.

The Ozarks one: make_exemplar.py ozarks -91.45 -91.13 37.08 37.32
"""
import gzip, math, os, struct, sys, urllib.request
import numpy as np
from PIL import Image
from scipy import ndimage as ndi

Z = 12
SMOOTH_M = 1500.0


def main():
    name, lon0, lon1, lat0, lat1 = sys.argv[1], *map(float, sys.argv[2:6])
    cache = sys.argv[6] if len(sys.argv) > 6 else "/tmp/terrarium"
    os.makedirs(cache, exist_ok=True)
    n = 2 ** Z
    px = lambda lon: (lon + 180) / 360 * n * 256
    py = lambda lat: (1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n * 256
    x0, x1, y0, y1 = int(px(lon0)), int(px(lon1)), int(py(lat1)), int(py(lat0))
    z = np.zeros((y1 - y0, x1 - x0), np.float32)
    for ty in range(y0 // 256, (y1 - 1) // 256 + 1):
        for tx in range(x0 // 256, (x1 - 1) // 256 + 1):
            p = os.path.join(cache, f"{Z}_{tx}_{ty}.png")
            if not os.path.exists(p):
                urllib.request.urlretrieve(f"https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{Z}/{tx}/{ty}.png", p)
            a = np.asarray(Image.open(p).convert("RGB"), np.float32)
            t = a[..., 0] * 256 + a[..., 1] + a[..., 2] / 256 - 32768
            ax, ay = max(x0, tx * 256), max(y0, ty * 256); bx, by = min(x1, tx * 256 + 256), min(y1, ty * 256 + 256)
            z[ay - y0:by - y0, ax - x0:bx - x0] = t[ay - ty * 256:by - ty * 256, ax - tx * 256:bx - tx * 256]
    mpp = 40075016.686 * math.cos(math.radians((lat0 + lat1) / 2)) / (n * 256)
    fine = z - ndi.gaussian_filter(z, SMOOTH_M / mpp)
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "elysium_atlas", "exemplar", name + ".bin.gz")
    with open(out, "wb") as f, gzip.GzipFile(fileobj=f, mode="wb", mtime=0) as g:
        g.write(b"ELEX" + struct.pack("<HHf", fine.shape[1], fine.shape[0], mpp))
        g.write(np.clip(np.round(fine * 10), -32000, 32000).astype("<i2").tobytes())
    print(name, fine.shape, f"{mpp:.1f} m/px, relief std {fine.std():.1f} m, {os.path.getsize(out) // 1024} KB")


if __name__ == "__main__":
    main()
