"""Bake the river centrelines the Nether's frozen transit line follows (same rivers as bake_nether.py).

usage: python3 bake_nether_lines.py NE_DIR [OUT]

Wiggles under two Nether blocks are dropped and corners cut twice (Chaikin), so a boat can follow the bends.

File (gzip), big endian: b"ENTL", u32 names, each as u16 length + UTF-8, u32 count, then per segment
f32 x0, z0, x1, z1, s0 and u32 name index: Equal Earth metres with z pointing south, and the arc length
in metres from the start of the line to (x0, z0).
"""
import gzip, json, math, os, struct, sys
import numpy as np
from bake_nether import fwd

TOLERANCE = 6000.0       # metres: two Nether blocks

def simplify(p, tol):
    """Douglas-Peucker: drop points that lie within tol of the line through their neighbours."""
    if len(p) < 3: return p
    a, b = p[0], p[-1]; ab = b - a; L2 = float(ab @ ab)
    t = np.clip((p - a) @ ab / L2, 0, 1) if L2 else np.zeros(len(p))
    d = np.hypot(*(p - a - t[:, None] * ab).T); i = int(np.argmax(d))
    if d[i] <= tol: return np.array([a, b])
    return np.vstack([simplify(p[:i + 1], tol)[:-1], simplify(p[i:], tol)])

def smooth(p):
    """One round of Chaikin corner cutting; the ends stay where they are."""
    if len(p) < 3: return p
    q = 0.75 * p[:-1] + 0.25 * p[1:]; r = 0.25 * p[:-1] + 0.75 * p[1:]
    return np.vstack([p[:1], np.stack([q, r], 1).reshape(-1, 2)[1:-1], p[-1:]])

def main():
    ne = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "data", "elysium_atlas", "nether", "lines.bin.gz")
    rivers = [(f, 5) for f in json.load(open(os.path.join(ne, "ne_10m_rivers_lake_centerlines.geojson")))["features"]]
    rivers += [(f, 10) for f in json.load(open(os.path.join(ne, "ne_10m_rivers_north_america.geojson")))["features"]]
    names, recs = [""], []
    for f, limit in rivers:
        g = f["geometry"]
        if f["properties"].get("scalerank", 99) > limit or not g: continue
        name = (f["properties"].get("name") or "")[:40]
        if name not in names: names.append(name)
        for c in ([g["coordinates"]] if g["type"] == "LineString" else g["coordinates"]):
            if len(c) < 2 or max(p[0] for p in c) - min(p[0] for p in c) >= 180: continue
            x, y = fwd([p[0] for p in c], [p[1] for p in c])
            pts = smooth(smooth(simplify(np.column_stack([x, -y]), TOLERANCE))); s = 0.0
            for (x0, z0), (x1, z1) in zip(pts[:-1], pts[1:]):
                recs.append(struct.pack(">5fI", x0, z0, x1, z1, s, names.index(name)))
                s += math.hypot(x1 - x0, z1 - z0)
    table = b"".join(struct.pack(">H", len(n.encode())) + n.encode() for n in names)
    with gzip.open(out, "wb", 9) as f:
        f.write(b"ENTL" + struct.pack(">I", len(names)) + table + struct.pack(">I", len(recs)) + b"".join(recs))
    print(f"{len(recs)} segments, {os.path.getsize(out) / 1e6:.2f} MB -> {out}")

if __name__ == "__main__":
    main()
