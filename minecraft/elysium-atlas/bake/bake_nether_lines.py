"""Bake the river centrelines the Nether's frozen transit line follows (same rivers as bake_nether.py).

usage: python3 bake_nether_lines.py NE_DIR [OUT]

File (gzip): b"ENTL", u32 count, then per segment f32 x0, z0, x1, z1, s0 (little endian): Equal Earth
metres with z pointing south, and the arc length in metres from the start of the line to (x0, z0).
"""
import gzip, json, math, os, struct, sys
import numpy as np
from bake_nether import fwd

def main():
    ne = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "data", "elysium_atlas", "nether", "lines.bin.gz")
    rivers = [(f, 5) for f in json.load(open(os.path.join(ne, "ne_10m_rivers_lake_centerlines.geojson")))["features"]]
    rivers += [(f, 10) for f in json.load(open(os.path.join(ne, "ne_10m_rivers_north_america.geojson")))["features"]]
    recs = []
    for f, limit in rivers:
        g = f["geometry"]
        if f["properties"].get("scalerank", 99) > limit or not g: continue
        for c in ([g["coordinates"]] if g["type"] == "LineString" else g["coordinates"]):
            if len(c) < 2 or max(p[0] for p in c) - min(p[0] for p in c) >= 180: continue
            x, y = fwd([p[0] for p in c], [p[1] for p in c]); s = 0.0
            for i in range(len(c) - 1):
                recs.append(struct.pack("<5f", x[i], -y[i], x[i + 1], -y[i + 1], s))
                s += math.hypot(x[i + 1] - x[i], y[i + 1] - y[i])
    with gzip.open(out, "wb", 9) as f:
        f.write(b"ENTL" + struct.pack("<I", len(recs)) + b"".join(recs))
    print(f"{len(recs)} segments, {os.path.getsize(out) / 1e6:.2f} MB -> {out}")

if __name__ == "__main__":
    main()
