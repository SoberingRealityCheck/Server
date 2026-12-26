"""Pack the old highways of North America for the 1:1 generator.

usage: python3 bake_roads.py ROADS.parquet OUT.bin
  ROADS.parquet  Overture Maps transportation segments of class motorway, trunk and primary: columns class, geometry
                 (WKB lines, longitude and latitude) and flags (road_flags)
needs numpy, shapely, pyproj, pyarrow

Bridges and tunnels are cut out: their decks are built elsewhere, and the ground there never was road.

OUT.bin, little endian: b"ENRD", i32 first tile x, z, tiles across, tiles down, then per tile i32 length of its raw
deflate stream (0 = no roads), then the streams in table order. A tile is 32,768 x 32,768 blocks. Its stream holds one line
after another: u8 class (0 motorway, 1 trunk, 2 primary), varint points, then per point zigzag varint dx, dz from the one
before in steps of 2 blocks, the first from the tile's corner. A line may run on past the tile by one step.
"""
import struct, sys, zlib
import numpy as np, pyarrow.parquet as pq, shapely
from pyproj import Transformer

TILE, STEP, TOLERANCE = 32768, 2, 3.5
CLASSES = ["motorway", "trunk", "primary"]
CUT = {"is_bridge", "is_tunnel", "is_under_construction", "is_abandoned"}

def varints(a):
    """Zigzag varints of an int array."""
    a = (a << 1) ^ (a >> 63); out = np.zeros((len(a), 5), np.uint8); n = np.ones(len(a), int)
    for k in range(5):
        more = a >= 128
        out[:, k] = (a & 127) | (more << 7)
        n += more; a = a >> 7
    return out[np.arange(5) < n[:, None]].tobytes()

def main():
    t = pq.read_table(sys.argv[1], columns=["class", "geometry", "flags"])
    g = shapely.from_wkb(t["geometry"].to_numpy()); kind = t["class"].to_pandas().map(CLASSES.index).to_numpy(np.uint8)
    flags = t["flags"].combine_chunks()
    extra_g, extra_k, keep = [], [], np.ones(len(g), bool)
    for i in np.flatnonzero(flags.is_valid().to_numpy(zero_copy_only=False)):
        spans = [(f["between"] or [0, 1]) for f in flags[int(i)].as_py() if f and CUT & set(f["values"] or ())]
        if not spans: continue
        keep[i] = False; at = 0.0
        for a, b in sorted(spans) + [(1.0, 1.0)]:
            if a - at > 1e-3: extra_g.append(shapely.ops.substring(g[i], at, a, normalized=True)); extra_k.append(kind[i])
            at = max(at, b)
    g = np.r_[g[keep], np.array(extra_g, object)]; kind = np.r_[kind[keep], np.array(extra_k, np.uint8)]
    ok = shapely.get_type_id(g) == 1; g, kind = g[ok], kind[ok]
    to_map = Transformer.from_crs("EPSG:4326", "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84", always_xy=True)
    p = shapely.get_coordinates(g); x, y = to_map.transform(p[:, 0], p[:, 1]); g = shapely.set_coordinates(g, np.column_stack([x, -y]))
    print(f"{len(g)} lines, {shapely.length(g).sum() / 1e3:,.0f} km")
    # The map cuts roads at every junction; joined again they take half the room.
    whole = [shapely.get_parts(shapely.line_merge(shapely.multilinestrings(g[kind == c]))) for c in range(3)]
    kind = np.repeat(np.arange(3, dtype=np.uint8), [len(w) for w in whole]); g = shapely.simplify(np.concatenate(whole), TOLERANCE)
    print(len(g), "joined")
    p, own = shapely.get_coordinates(g, return_index=True)
    q = np.round(p / STEP).astype(np.int64)
    a, b = q[:-1], q[1:]; same = (own[:-1] == own[1:]) & (a != b).any(1)
    a, b, k = a[same], b[same], kind[own[:-1][same]]; idx = np.flatnonzero(same)
    # Each piece goes to the tiles its ends are in; one that jumps a corner is also seen from both.
    size = TILE // STEP; tiles = {}
    ta, tb = a // size, b // size
    for ends, only in ((ta, np.ones(len(a), bool)), (tb, (ta != tb).any(1))):
        s = np.flatnonzero(only); order = s[np.lexsort((idx[s], ends[s, 0], ends[s, 1]))]
        cut = np.flatnonzero((np.diff(ends[order], axis=0) != 0).any(1)) + 1
        for part in np.split(order, cut): tiles.setdefault(tuple(ends[part[0]].tolist()), []).append(part)
    tx, tz = zip(*tiles); x0, z0, w, h = min(tx), min(tz), max(tx) - min(tx) + 1, max(tz) - min(tz) + 1
    table, blobs = np.zeros(w * h, "<i4"), []
    for key in sorted(tiles, key=lambda c: (c[1], c[0])):
        part = np.unique(np.concatenate(tiles[key])); corner = np.array(key) * size; out = []
        run = np.flatnonzero((np.diff(idx[part]) != 1) | (own[idx[part][:-1]] != own[idx[part][1:]])) + 1
        for r in np.split(part, run):
            pts = np.vstack([a[r[:1]], b[r]]) - corner
            n = len(pts); head = bytearray([k[r[0]]])
            while n >= 128: head.append(n & 127 | 128); n >>= 7
            head.append(n)
            out.append(bytes(head) + varints(np.diff(pts, axis=0, prepend=0).ravel()))
        c = zlib.compressobj(9, zlib.DEFLATED, -15); s = c.compress(b"".join(out)) + c.flush()
        table[(key[1] - z0) * w + key[0] - x0] = len(s); blobs.append(s)
    with open(sys.argv[2], "wb") as f: f.write(b"ENRD" + struct.pack("<4i", x0, z0, w, h) + table.tobytes() + b"".join(blobs))
    print(f"{len(a)} pieces in {len(blobs)} tiles, {sum(map(len, blobs)) / 1e6:.1f} MB")

if __name__ == "__main__":
    import shapely.ops
    main()
