"""Pack the places where one old highway went over another for the 1:1 generator (gen/EarthCrossings.java).

usage: python3 bake_crossings.py ROADS.parquet OUT.gz
  ROADS.parquet  as bake_roads.py takes it, with the bridges in it (its flags in a column flags or road_flags)

A crossing is a place where motorways or trunk roads went over motorways or trunk roads on a straight bridge. Its frame is
the upper road: s along it, n to the right of it. The survey holds no bridges, only the banks they stood on.

OUT.gz, gzip, big endian: i32 crossings, and for each i32 x, z of its middle, f32 the angle the upper road runs at, u8 decks
and per deck f32 n, half width, first s, last s; u8 lower roads and per road f32 s where it passes n = 0, angle against the
upper road, half width.

Data: OpenStreetMap contributors (ODbL), via the Overture Maps Foundation.
"""
import gzip, struct, sys
import numpy as np, pyarrow.parquet as pq, pyproj, shapely, shapely.ops
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
from bake_power import FRAME

HALF = {"motorway": 6.2, "trunk": 4.8}      # as gen/OldRoads.java draws them
SHORT, LONG, NEAR = 28, 190, 70


def main():
    t = pq.read_table(sys.argv[1]); t = t.filter(np.isin(t["class"].to_numpy(), list(HALF)))
    kind = t["class"].to_numpy(); g = shapely.from_wkb(t["geometry"].to_numpy())
    p = shapely.get_coordinates(g); x, y = pyproj.Transformer.from_crs("EPSG:4326", FRAME, always_xy=True).transform(p[:, 0], p[:, 1])
    g = shapely.set_coordinates(g, np.column_stack([x, -y]))
    flags = t["flags" if "flags" in t.column_names else "road_flags"].combine_chunks()
    up, low = [], []
    marked = flags.is_valid().to_numpy(zero_copy_only=False)
    for i in range(len(g)):
        f = flags[i].as_py() if marked[i] else ()
        spans = sorted(tuple(r["between"] or (0, 1)) for r in f if r and "is_bridge" in (r["values"] or ()))
        if any("is_tunnel" in (r["values"] or ()) for r in f if r): continue
        at = 0.0
        for a, b in spans + [(1.0, 1.0)]:
            if a - at > 1e-6: low.append((shapely.ops.substring(g[i], at, a, normalized=True) if spans else g[i], kind[i]))
            if b > a: up.append((shapely.ops.substring(g[i], a, b, normalized=True), kind[i]))
            at = max(at, b)
    # The map cuts bridges at every change of a tag.
    whole = [(l, k) for k in HALF for l in shapely.get_parts(shapely.line_merge(shapely.multilinestrings([l for l, c in up if c == k])))]
    lows = np.array([l for l, _ in low], object); tree = shapely.STRtree(lows)
    ups = np.array([l for l, _ in whole], object); long = shapely.length(ups)
    print(len(ups), "bridges", len(lows), "roads")
    over, under = tree.query(ups, predicate="crosses"); ok = (long[over] > SHORT) & (long[over] < LONG); over, under = over[ok], under[ok]
    ends = shapely.get_point(ups, 0), shapely.get_point(ups, -1)
    run = np.column_stack([shapely.get_x(ends[1]) - shapely.get_x(ends[0]), shapely.get_y(ends[1]) - shapely.get_y(ends[0])]); chord = np.hypot(*run.T)
    straight = shapely.hausdorff_distance(ups, shapely.linestrings(np.stack([shapely.get_coordinates(e) for e in ends], 1))) < 2.5
    ok = straight[over] & (chord[over] > SHORT); over, under = over[ok], under[ok]
    ids = np.unique(over); mid = shapely.get_coordinates(shapely.line_interpolate_point(ups[ids], 0.5, normalized=True)); turn = np.arctan2(run[ids, 1], run[ids, 0]) % np.pi
    a, b = shapely.STRtree(shapely.points(mid)).query(shapely.points(mid), predicate="dwithin", distance=NEAR)
    d = np.abs(turn[a] - turn[b]); ok = np.minimum(d, np.pi - d) < 0.17
    _, label = connected_components(coo_matrix((np.ones(ok.sum()), (a[ok], b[ok])), (len(ids), len(ids))), directed=False)
    out = []
    for c in range(label.max() + 1):
        mine = np.flatnonzero(label == c); w = turn[mine]; w = np.where(w - w[0] > np.pi / 2, w - np.pi, np.where(w - w[0] < -np.pi / 2, w + np.pi, w)).mean()
        o = mid[mine].mean(0); u = np.array([np.cos(w), np.sin(w)]); v = np.array([-u[1], u[0]]); decks, roads = [], {}
        for m in mine:
            q = shapely.get_coordinates(ups[ids[m]]) - o; decks.append([q @ v @ np.ones(len(q)) / len(q), HALF[whole[ids[m]][1]], (q @ u).min(), (q @ u).max()])
            for l in under[over == ids[m]]:
                hit = shapely.get_coordinates(shapely.intersection(ups[ids[m]], lows[l]))[0]; s = shapely.line_locate_point(lows[l], shapely.Point(hit))
                e = [shapely.get_coordinates(shapely.line_interpolate_point(lows[l], max(0, s + k)))[0] for k in (-15, 15)]
                r = e[1] - e[0]; angle = np.arctan2(r @ v, r @ u) % np.pi; q = hit - o
                if 0.6 < angle < np.pi - 0.6: roads.setdefault(round((q @ u - (q @ v) / np.tan(angle)) / 6), (q @ u - (q @ v) / np.tan(angle), angle, HALF[low[l][1]]))
        if roads and len(decks) <= 6: out.append((o, w, sorted(decks), sorted(roads.values())))
    blob = bytearray(struct.pack(">i", len(out)))
    for o, w, decks, roads in out:
        blob += struct.pack(">iif", round(o[0]), round(o[1]), w) + bytes([len(decks)]) + b"".join(struct.pack(">4f", *d) for d in decks) + bytes([len(roads)]) + b"".join(struct.pack(">3f", *r) for r in roads)
    with open(sys.argv[2], "wb") as f: f.write(gzip.compress(bytes(blob), 9, mtime=0))
    print(len(out), "crossings", np.bincount([len(d[2]) for d in out]))


if __name__ == "__main__": main()
