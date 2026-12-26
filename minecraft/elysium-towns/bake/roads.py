"""The main roads of the continent as plain lines, for whoever lays the roads between towns.

    python3 roads.py --raw RAW --out DIR

Writes DIR/{motorway,trunk,primary}.npz with xz (n x 2 int32, half metres of the map frame), count (points per line) and
flag (0 road, 1 bridge, 2 tunnel). Lines are cut where they leave a 32,768 m cell and at bridges and tunnels.
"""
import argparse, glob, os, pickle, struct, time, zlib
from concurrent.futures import ProcessPoolExecutor
import numpy as np

CLASSES = ["motorway", "trunk", "primary"]          # the first of gather.py's STREETS


def one(path):
    out = [[], [], []]
    with open(path, "rb") as f: data = f.read()
    at = 0
    while at < len(data):
        n, = struct.unpack_from("<I", data, at)
        for a, points, counts in pickle.loads(zlib.decompress(data[at + 4:at + 4 + n])):
            for c in range(3):
                keep = a["cls"] == c
                if keep.any(): out[c].append((points[np.repeat(keep, counts)], counts[keep], a["flag"][keep]))
        at += 4 + n
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--raw", required=True); ap.add_argument("--out", required=True)
    a = ap.parse_args()
    begin, all_ = time.time(), [[], [], []]
    with ProcessPoolExecutor(2) as pool:
        for got in pool.map(one, sorted(glob.glob(f"{a.raw}/segment/*")), chunksize=200):
            for c in range(3): all_[c] += got[c]
    os.makedirs(a.out, exist_ok=True)
    for c, name in enumerate(CLASSES):
        xz, count, flag = (np.concatenate([g[k] for g in all_[c]]) for k in range(3))
        np.savez_compressed(f"{a.out}/{name}.npz", xz=xz.astype(np.int32), count=count.astype(np.int32), flag=flag.astype(np.uint8))
        print(name, len(count), "lines", len(xz), "points", os.path.getsize(f"{a.out}/{name}.npz") / 1e6, "MB", f"{time.time() - begin:.0f} s", flush=True)


if __name__ == "__main__":
    main()
