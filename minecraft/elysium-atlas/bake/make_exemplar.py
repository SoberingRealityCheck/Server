"""Cut a region's "exemplar": its own fine relief, which the mod enlarges and shuffles at run time (Landforms.java).

    python3 make_exemplar.py NAME LON0 LON1 LAT0 LAT1 [TILE_CACHE]

Stored: height above the nearest real channel (Terrarium z12, about 30 m per pixel; channels drain 0.15 km2 or more),
so it is never negative and only ever adds ground, and its own hollows drain. Divided by the median relief in a
1 km window, so that the mod can scale it in blocks. Method: the scale-ladder mock (METHOD.md, ladder.py).
Writes ../src/main/resources/elysium_atlas/exemplar/NAME.bin.gz: "ELEX", u16 w, u16 h, f32 metres per pixel,
i16[w*h] thousandths of that relief, little-endian, row 0 = north.

The Ozarks one: make_exemplar.py ozarks -91.45 -91.13 37.08 37.32
"""
import gzip, heapq, math, os, struct, sys, urllib.request
import numpy as np
from PIL import Image
from scipy import ndimage as ndi

Z = 12
CHANNEL_KM2 = 0.15
RELIEF_WINDOW_M = 1000.0


def height_above_channel(z, mpp):
    """Priority-flood the tile from its border, then measure each cell above the channel it drains to."""
    n, m = z.shape
    filled = z.astype(np.float64).ravel().tolist()
    recv = [-1] * (n * m)
    seen = bytearray(n * m)
    heap = []
    for i in range(n * m):
        a, b = divmod(i, m)
        if a in (0, n - 1) or b in (0, m - 1):
            seen[i] = 1
            heap.append((filled[i], i))
    heapq.heapify(heap)
    order = []
    while heap:
        h, i = heapq.heappop(heap)
        order.append(i)
        a, b = divmod(i, m)
        for c in range(max(a - 1, 0), min(a + 2, n)):
            for e in range(max(b - 1, 0), min(b + 2, m)):
                j = c * m + e
                if not seen[j]:
                    seen[j] = 1
                    filled[j] = max(filled[j], h + 1e-4)
                    recv[j] = i
                    heapq.heappush(heap, (filled[j], j))
    area = [(mpp / 1000) ** 2] * (n * m)
    for i in reversed(order):
        if recv[i] >= 0:
            area[recv[i]] += area[i]
    ref = list(filled)
    for i in order:                      # downstream cells come first
        if area[i] < CHANNEL_KM2 and recv[i] >= 0:
            ref[i] = ref[recv[i]]
    return np.clip(np.array(filled) - np.array(ref), 0, None).reshape(n, m)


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
    # heights jump where neighbouring cells drain to channels at different levels; 30 m of blur turns those into slopes
    hand = ndi.gaussian_filter(height_above_channel(z, mpp), 30.0 / mpp)
    win = max(1, int(RELIEF_WINDOW_M / mpp))
    coarse = hand[::2, ::2]
    relief = float(np.median(ndi.maximum_filter(coarse, win // 2) - ndi.minimum_filter(coarse, win // 2)))
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "elysium_atlas", "exemplar", name + ".bin.gz")
    with open(out, "wb") as f, gzip.GzipFile(fileobj=f, mode="wb", mtime=0) as g:
        g.write(b"ELEX" + struct.pack("<HHf", hand.shape[1], hand.shape[0], mpp))
        g.write(np.clip(np.round(hand / relief * 1000), 0, 32000).astype("<i2").tobytes())
    print(name, hand.shape, f"{mpp:.1f} m/px, median relief {relief:.1f} m, {os.path.getsize(out) // 1024} KB")


if __name__ == "__main__":
    main()
