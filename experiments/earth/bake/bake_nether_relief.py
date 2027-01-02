"""Bake the land that hangs from the Nether's roof: North America's mountains, plains and sea beds upside down, at 200:1.

usage: python3 bake_nether_relief.py GROUND_BIN OUT/relief.bin [--cache DIR] [--preview PNG]
  GROUND_BIN  data/nether/ground.bin, for the box and its tiles
needs numpy, scipy, pyproj, pillow, and the public Terrain Tiles (terrarium, zoom 7, about 900 m a pixel)

One byte per CELL x CELL Nether blocks. 0..63 is sea, 63 at the shore and 0 at 6,000 m. 64..255 is land: how far it hangs,
as a share of the room there is, in steps of 2 (about a block) that keep the file small. Heights alone would say little from below, since the Great Plains lie higher than the tops
of the Appalachians: most of the share is how far a place stands above the valleys about it, the rest its real height. In low country the small
hills and river valleys are exaggerated on top of that.

OUT, little endian: b"ENRL", i32 first tile x, z, tiles across, tiles down, blocks to a cell, then per tile i32 length, then
the tiles, each a raw deflate stream of (512 / CELL)^2 bytes, each byte less the one before it in its row.
"""
import argparse, http.client, math, os, struct, urllib.request, zlib
from concurrent.futures import ThreadPoolExecutor
from io import BytesIO
import numpy as np
from PIL import Image
from pyproj import Transformer
from scipy import ndimage

SCALE, CELL, ZOOM = 200, 8, 7
URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{}/{}/{}.png"
to_geo = Transformer.from_crs("+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84", "EPSG:4326", always_xy=True)

def pixels(x0, z0, w, h):
    """Zoom 7 pixel of each cell's middle."""
    x, z = np.meshgrid((x0 + (np.arange(w) + 0.5) * CELL) * SCALE, (z0 + (np.arange(h) + 0.5) * CELL) * SCALE)
    lon, lat = to_geo.transform(x, -z)
    n = 256 << ZOOM
    lat = np.radians(np.clip(lat, -84.9, 84.9))
    u = ((lon + 180) / 360 % 1) * n
    v = (1 - np.arcsinh(np.tan(lat)) / math.pi) / 2 * n
    return u.astype(np.float32), v.astype(np.float32)

def fetch(job):
    (i, j), cache = job
    path = os.path.join(cache, f"{ZOOM}_{i}_{j}.png")
    if not os.path.exists(path):
        for go in range(6):
            try:
                with urllib.request.urlopen(URL.format(ZOOM, i, j), timeout=60) as r: data = r.read()
                break
            except (OSError, http.client.HTTPException):
                if go == 5: raise
        with open(path, "wb") as f: f.write(data)
    p = np.asarray(Image.open(path).convert("RGB")).astype(np.float32)
    return (i, j), p[..., 0] * 256 + p[..., 1] + p[..., 2] / 256 - 32768

def main():
    a = argparse.ArgumentParser(); a.add_argument("ground"); a.add_argument("out"); a.add_argument("--cache", default="/tmp/terrarium"); a.add_argument("--preview")
    a = a.parse_args(); os.makedirs(a.cache, exist_ok=True)
    tx, tz, across, down = struct.unpack("<4i", open(a.ground, "rb").read(20)[4:])
    N = 512 // CELL; W, H = across * N, down * N
    elev = np.zeros((H, W), np.float32)
    BAND = 16 * N
    need = set()
    for top in range(0, H, BAND):
        u, v = pixels(tx * 512, tz * 512 + top * CELL, W, min(BAND, H - top))
        need |= set(np.unique((u[::4, ::4] // 256).astype(np.int64) % 128 * 1000 + (v[::4, ::4] // 256).astype(np.int64)).tolist())
    print(len(need), "tiles")
    n = 256 << ZOOM
    world = np.memmap(os.path.join(a.cache, "mosaic.f32"), np.float32, "w+", shape=(n, n))
    with ThreadPoolExecutor(32) as pool:
        for (i, j), p in pool.map(fetch, [((k // 1000, k % 1000), a.cache) for k in need]):
            world[j * 256:j * 256 + 256, i * 256:i * 256 + 256] = p
    for top in range(0, H, BAND):
        h = min(BAND, H - top)
        u, v = pixels(tx * 512, tz * 512 + top * CELL, W, h)
        # mean of four points in the cell, so narrow ridges neither vanish nor alias
        s = 0
        for du, dv in ((-.3, -.3), (.3, -.3), (-.3, .3), (.3, .3)):
            s = s + world[np.clip((v + dv).astype(int), 0, n - 1), (u + du).astype(int) % n]
        elev[top:top + h] = s / 4
    land = np.clip(elev, 0, None)
    km = lambda k: k * 1000 / (SCALE * CELL)
    valley = ndimage.gaussian_filter(ndimage.minimum_filter(land, size=int(km(34)) | 1), km(11))
    local = np.clip(land - valley, 0, None)
    share = 0.24 * np.clip(land / 3200, 0, 1) ** 0.8 + 0.76 * (1 - np.exp(-(local / 1500) ** 0.85 * 1.5)) / (1 - math.exp(-1.5))
    # Low country would be a flat ceiling: there its small hills and river valleys are drawn larger, measured against how
    # hilly the land about them is, fading out where that is real mountain country.
    smooth = ndimage.gaussian_filter(land, km(1.6))
    fine = smooth - ndimage.gaussian_filter(land, km(8))
    about = np.sqrt(ndimage.gaussian_filter(fine * fine, km(30)))
    low = np.clip((90 - about) / 65, 0, 1)
    low = low * low * (3 - 2 * low) * np.clip(ndimage.minimum_filter(elev, size=int(km(8)) | 1) / 20, 0.25, 1)
    low *= np.clip(ndimage.gaussian_filter(np.abs(land - smooth), km(3)) / 0.8, 0, 1)     # a lake stays a smooth hollow
    share += 0.085 * low * np.clip(fine / np.maximum(about, 5) + 1.2, 0, 4.2)
    share = np.clip(share, 0, 1)
    for name, x, z in (("Teton", -856468, -461707), ("Denver", -430000, 30000), ("Kansas", 0, 150000)):
        i, j = int(x / SCALE / CELL - tx * N), int(z / SCALE / CELL - tz * N)
        print(name, elev[j, i], share[j - 4:j + 5, i - 4:i + 5].max().round(2), share[j, i].round(2))
    out = np.where(elev > 0, 64 + 2 * np.round(share * 95), 63 - 3 * np.round(21 * np.sqrt(np.clip(-elev / 6000, 0, 1)))).astype(np.uint8)
    table, blobs = [], []
    for j in range(down):
        for i in range(across):
            t = out[j * N:j * N + N, i * N:i * N + N]
            d = np.diff(t, axis=1, prepend=np.uint8(0)).astype(np.uint8)
            c = zlib.compressobj(9, zlib.DEFLATED, -15); b = c.compress(d.tobytes()) + c.flush()
            table.append(len(b)); blobs.append(b)
    with open(a.out, "wb") as f:
        f.write(b"ENRL" + struct.pack("<5i", tx, tz, across, down, CELL) + struct.pack(f"<{len(table)}i", *table) + b"".join(blobs))
    print(f"{sum(map(len, blobs)) / 1e6:.1f} MB, share percentiles on land", np.percentile(share[elev > 0][::50], [10, 50, 75, 90, 99]).round(2))
    if a.preview: Image.fromarray(out[::4, ::4]).save(a.preview)

if __name__ == "__main__":
    main()
