"""City patches: a local, conformal, grid-aligned map around a city, blended into the Equal Earth globe.

Why: far from the central meridian (11E), Equal Earth shears shapes (New York: north points 22.5 deg off the block
z axis and meets east at 67.5 deg). Buildings are 1:1 and block-aligned, so a street grid has to be block-aligned too.
Inside a patch the map is a rotation + uniform scale of a local tangent plane, oriented so the city's grid bearing
runs along -z (block north). Between inner_m and outer_m the patch blends back into the globe, so nothing changes
beyond outer_m.

Profile key "city_patches": list of
  {"name", "lonlat": [lon, lat], "grid_bearing_deg", "inner_m", "outer_m", "inner_mpb"}
  optional "ring": "lens" (with "anisotropy" A, "ramp"): instead of the Hermite zoom, a log-log lens whose ring
  squashes radially at most A times the tangential scale; outer_m is then derived (inner_m * (k^(A/(A-1))) and a
  little more for the ramps). Needed for strong zooms (k = 6 for 2.5 m per block in a 15 m world).
  optional "blend": "turn" (with "ring": "lens" only): hand the map back to the globe by turning and reshaping it gradually instead of averaging
  the two positions. Averaging folds the map when the ring is tight and the two orientations differ a lot (Dallas,
  whose street grid is 45 degrees off). Worlds baked with the default keep their terrain.
inner_mpb may be finer than the profile scale: the city footprint is interpretive (Clay, 2026-10-28), and 1:1
buildings need room between streets.

Forward map F(lon, lat) -> projection metres (x, y), with blocks = (x / MPB, -y / MPB) as everywhere else.
  inner(lon, lat) = c + (MPB / inner_mpb) * Rot(local ENU metres)
  F = w(r) * inner + (1 - w(r)) * equal_earth,  w = 1 inside inner_m, smoothstep to 0 at outer_m (r = real distance)
The inverse is solved by Newton iteration. check() verifies the map does not fold (Jacobian det > 0).

Several cities: each patch changes nothing beyond its outer_m, so patches whose circles do not overlap are
independent. fit() tightens the lens rings of close pairs (Dallas and Fort Worth, Austin and San Antonio) until the
circles are apart: the cities keep their true positions and full core scale, and the land between them is squashed
harder.
"""
import math
import numpy as np

R_EARTH = 6371008.8


def _enu(lon, lat, lon0, lat0):
    """Azimuthal equidistant (spherical) east/north metres of (lon, lat) about (lon0, lat0)."""
    p0, l0 = math.radians(lat0), math.radians(lon0)
    p, l = np.radians(lat), np.radians(lon)
    cosc = math.sin(p0) * np.sin(p) + math.cos(p0) * np.cos(p) * np.cos(l - l0)
    c = np.arccos(np.clip(cosc, -1, 1))
    k = np.where(c < 1e-12, 1.0, c / np.maximum(np.sin(c), 1e-300))
    e = R_EARTH * k * np.cos(p) * np.sin(l - l0)
    n = R_EARTH * k * (math.cos(p0) * np.sin(p) - math.sin(p0) * np.cos(p) * np.cos(l - l0))
    return e, n


def _enu_inv(e, n, lon0, lat0):
    """Inverse of _enu."""
    p0 = math.radians(lat0)
    rho = np.hypot(e, n); c = rho / R_EARTH
    with np.errstate(invalid="ignore", divide="ignore"):
        lat = np.arcsin(np.clip(np.cos(c) * math.sin(p0) + np.where(rho > 0, n * np.sin(c) * math.cos(p0) / np.maximum(rho, 1e-300), 0), -1, 1))
        lon = lon0 + np.degrees(np.arctan2(e * np.sin(c), rho * math.cos(p0) * np.cos(c) - n * math.sin(p0) * np.sin(c)))
    return lon, np.degrees(lat)


def _zoom(r, r0, r1, k):
    """Monotone radial zoom: k*r inside r0, r beyond r1, cubic Hermite between with matching slopes (k, 1).
    Monotone when (k*L/D)^2 + (L/D)^2 <= 9 (Fritsch-Carlson), L = r1 - r0, D = r1 - k*r0; Patches checks it."""
    L = r1 - r0; t = np.clip((r - r0) / L, 0, 1)
    h00 = 2 * t**3 - 3 * t**2 + 1; h10 = t**3 - 2 * t**2 + t; h01 = -2 * t**3 + 3 * t**2; h11 = t**3 - t**2
    mid = h00 * k * r0 + h10 * L * k + h01 * r1 + h11 * L * 1.0
    return np.where(r <= r0, k * r, np.where(r >= r1, r, mid))


def lens_table(k, A=3.0, ramp=0.25, n=4000):
    """Log-log lens profile: v = ln(rho / r0) against u = ln(r / r0). Slope dv/du is 1 in the core (scale k), drops
    to 1/A across the ring (radial squash at most A times the tangential one: the least ring for that bound) and
    returns to 1 at the outer edge, with cosine ramps of `ramp` in u so the scale has no kinks. Returns (u, v, U)
    with U the u where rho meets r again (outer edge)."""
    s_min = 1.0 / A
    span = math.log(k) / (1 - s_min) + ramp           # the ramps give back half their dip each
    u = np.linspace(0, span, n)
    g = np.full(n, s_min)
    r0 = u < ramp; r1 = u > span - ramp
    g[r0] = 1 - (1 - s_min) * (1 - np.cos(np.pi * u[r0] / ramp)) / 2
    g[r1] = 1 - (1 - s_min) * (1 - np.cos(np.pi * (span - u[r1]) / ramp)) / 2
    v = math.log(k) + np.concatenate([[0], np.cumsum((g[1:] + g[:-1]) / 2 * np.diff(u))])
    # rescale the plateau so v(span) = span exactly (rho = r at the outer edge)
    v = math.log(k) + (v - math.log(k)) * (span - math.log(k)) / (v[-1] - math.log(k))
    return u, v, span


def _lens(r, r0, tab):
    u, v, U = tab
    uu = np.log(np.maximum(r, 1e-9) / r0)
    vv = np.interp(uu, u, v)
    return np.where(uu <= 0, r * math.exp(v[0]), np.where(uu >= U, r, r0 * np.exp(vv)))


def fit(specs, mpb, gap=0.98, max_anisotropy=7.0, min_core_m=500.0):
    """Make room for every lens patch so that no two patches' circles overlap: set each "anisotropy" (in place), and
    where two cores are too close to share the land between them, shrink the larger one ("inner_m"). A patch with no
    close neighbour keeps its own values. Returns {name: outer_m}."""
    span = lambda s, a: math.log(mpb / s["inner_mpb"]) / (1 - 1 / a) + s.get("ramp", 0.25)
    natural = lambda s: s["inner_m"] * math.exp(span(s, s.get("anisotropy", 3.0))) if s.get("ring") == "lens" else s["outer_m"]
    dist = {(i, j): float(np.hypot(*_enu(*b["lonlat"], *a["lonlat"])))
            for i, a in enumerate(specs) for j, b in enumerate(specs) if i != j}
    wanted = [s.get("anisotropy", 3.0) for s in specs]
    while True:
        outer = [natural({**s, "anisotropy": a}) for s, a in zip(specs, wanted)]
        near = [set() for _ in specs]
        for i, j in sorted(((i, j) for i, j in dist if i < j), key=dist.get):   # nearest first; rings only shrink
            if outer[i] + outer[j] > gap * dist[i, j]:
                f = gap * dist[i, j] / (outer[i] + outer[j]); outer[i] *= f; outer[j] *= f
                near[i].add(j); near[j].add(i)
        tight = []
        for i, (s, o) in enumerate(zip(specs, outer)):
            if s.get("ring") != "lens" or o >= natural(s) * (1 - 1e-9): continue
            flat = math.log(o / s["inner_m"]) - s.get("ramp", 0.25); k = math.log(mpb / s["inner_mpb"])
            a = 1 / (1 - k / flat) if flat > k else math.inf
            s["anisotropy"] = a
            if a > max_anisotropy: tight.append(i)
        if not tight: return {s["name"]: o for s, o in zip(specs, outer)}
        for s, a in zip(specs, wanted):
            if s.get("ring") == "lens": s["anisotropy"] = a
        i = tight[0]
        big = max(near[i] | {i}, key=lambda j: (specs[j]["inner_m"], j))
        specs[big]["inner_m"] *= 0.97
        if specs[big]["inner_m"] < min_core_m:
            raise ValueError(f"city patch {specs[big]['name']}: too close to its neighbour even with a {min_core_m:g} m core")


class Patches:
    def __init__(self, specs, ee_fwd, ee_inv, mpb):
        self.specs = list(specs or []); self.ee_fwd0 = ee_fwd; self.ee_inv0 = ee_inv; self.mpb = mpb
        for s in self.specs:
            cx, cy = ee_fwd(np.array(s["lonlat"][0], np.float64), np.array(s["lonlat"][1], np.float64))
            s["_c"] = (float(cx), float(cy))
            k = mpb / s["inner_mpb"]
            if s.get("blend") == "turn":
                # the globe's own local map at the centre, split into a turn and a stretch: J = Rot(phi) V diag(l) V^T
                (lo, la), d = s["lonlat"], 1.0
                lon_, lat_ = _enu_inv(np.array([d, -d, 0, 0]), np.array([0, 0, d, -d]), lo, la)
                px, py = ee_fwd(lon_, lat_)
                J = np.array([[px[0] - px[1], px[2] - px[3]], [py[0] - py[1], py[2] - py[3]]]) / (2 * d)
                U, l, Vt = np.linalg.svd(J); R = U @ Vt
                b = math.radians(s["grid_bearing_deg"]); phi = math.atan2(R[1, 0], R[0, 0])
                s["_turn"] = (J, phi, (b - phi + math.pi) % (2 * math.pi) - math.pi, l, Vt.T)
            if s.get("ring") == "lens":
                s["_lens"] = lens_table(k, s.get("anisotropy", 3.0), s.get("ramp", 0.25))
                s["outer_m"] = s["inner_m"] * math.exp(s["_lens"][2])
                continue
            L = s["outer_m"] - s["inner_m"]; D = s["outer_m"] - k * s["inner_m"]
            if D <= 0 or (k * L / D) ** 2 + (L / D) ** 2 > 9:
                raise SystemExit(f"city patch {s['name']}: zoom not monotone; widen outer_m or reduce the zoom")

    def __bool__(self):
        return bool(self.specs)

    def manifest(self):
        """atlas.json "patches": what the mod needs to put a longitude and latitude where fwd puts it."""
        out = []
        for s in self.specs:
            d = {k: s[k] for k in ("lonlat", "grid_bearing_deg", "inner_m", "outer_m", "inner_mpb")}
            d["x"], d["y"] = s["_c"]
            if "_lens" in s:
                u, v, U = s["_lens"]; i = np.unique(np.r_[np.arange(0, len(u), 10), len(u) - 1])
                d["lens_u"], d["lens_v"] = u[i].round(7).tolist(), v[i].round(7).tolist()
            out.append(d)
        return out

    # ---- forward
    def fwd(self, lon, lat):
        """Two smooth, injective steps per patch: (1) a radial zoom rho(r) (k = MPB / inner_mpb inside inner_m, 1 beyond
        outer_m, monotone between), (2) a blend of the zoomed point's grid-aligned position (rotation only) with its
        Equal Earth position. Blending positions with different scales folds the map; this split does not."""
        lon = np.asarray(lon, np.float64); lat = np.asarray(lat, np.float64)
        x, y = self.ee_fwd0(lon, lat); x = np.array(x, np.float64); y = np.array(y, np.float64)
        for s in self.specs:
            e, n = _enu(lon, lat, *s["lonlat"])
            r = np.hypot(e, n)
            t = np.clip((r - s["inner_m"]) / (s["outer_m"] - s["inner_m"]), 0, 1)
            S = 1 - t * t * (3 - 2 * t)
            m = S > 0
            if not np.any(m): continue
            k = self.mpb / s["inner_mpb"]
            zr = np.zeros(r.shape)
            zr[m] = _lens(r[m], s["inner_m"], s["_lens"]) if "_lens" in s else _zoom(r[m], s["inner_m"], s["outer_m"], k)
            q = zr[m] / np.maximum(r[m], 1e-9)
            e2, n2 = e[m] * q, n[m] * q
            if "_turn" in s:
                x[m], y[m] = self._turned(s, e2, n2)
                continue
            lo2, la2 = _enu_inv(e2, n2, *s["lonlat"])
            ox, oy = self.ee_fwd0(lo2, la2)
            b = math.radians(s["grid_bearing_deg"])
            u = e2 * math.cos(b) - n2 * math.sin(b)
            v = e2 * math.sin(b) + n2 * math.cos(b)
            w = S[m]
            x[m] = w * (s["_c"][0] + u) + (1 - w) * ox; y[m] = w * (s["_c"][1] + v) + (1 - w) * oy
        return x, y

    def _turned(self, s, e, n):
        """The "turn" blend: zoomed city metres (e, n) -> projection metres. It depends only on the zoomed point, so
        the whole patch is this gentle map after the radial zoom, and however hard the ring squashes it cannot fold the
        map through the zoom. Weighted by the log of the zoomed radius, from the core's rim (all turn) to outer_m (none)."""
        lo = math.log(self.mpb / s["inner_mpb"] * s["inner_m"])
        t = np.clip((np.log(np.maximum(np.hypot(e, n), 1e-9)) - lo) / (math.log(s["outer_m"]) - lo), 0, 1)
        w = 1 - t * t * (3 - 2 * t)
        J, phi, turn, l, V = s["_turn"]
        a, b = V[0, 0] * e + V[1, 0] * n, V[0, 1] * e + V[1, 1] * n      # along the stretch axes
        a, b = a * l[0] ** (1 - w), b * l[1] ** (1 - w)
        sx, sy = V[0, 0] * a + V[0, 1] * b, V[1, 0] * a + V[1, 1] * b
        th = phi + w * turn
        ox, oy = self.ee_fwd0(*_enu_inv(e, n, *s["lonlat"]))
        x = s["_c"][0] + np.cos(th) * sx - np.sin(th) * sy + (1 - w) * (ox - s["_c"][0] - J[0, 0] * e - J[0, 1] * n)
        y = s["_c"][1] + np.sin(th) * sx + np.cos(th) * sy + (1 - w) * (oy - s["_c"][1] - J[1, 0] * e - J[1, 1] * n)
        return x, y

    def _turned_inv(self, s, tx, ty):
        """lon, lat of projection points inside a "turn" patch: Newton on the gentle part, then the radial zoom undone
        from its table (Newton through a hard squash does not converge)."""
        dx, dy = tx - s["_c"][0], ty - s["_c"][1]; b = math.radians(s["grid_bearing_deg"])
        e, n = dx * math.cos(b) + dy * math.sin(b), -dx * math.sin(b) + dy * math.cos(b)
        for _ in range(60):
            fx, fy = self._turned(s, e, n)
            rx, ry = fx - tx, fy - ty
            if np.max(np.hypot(rx, ry)) < 1e-3: break
            d = 1.0
            ax, ay = self._turned(s, e + d, n); bx, by = self._turned(s, e, n + d)
            j11, j21, j12, j22 = (ax - fx) / d, (ay - fy) / d, (bx - fx) / d, (by - fy) / d
            det = j11 * j22 - j12 * j21
            de, dn = (j22 * rx - j12 * ry) / det, (-j21 * rx + j11 * ry) / det
            f = np.minimum(1, 0.2 * (np.hypot(e, n) + 1000) / np.maximum(np.hypot(de, dn), 1e-12))
            e, n = e - f * de, n - f * dn
        rho = np.hypot(e, n)
        rs = np.r_[0.0, np.geomspace(1.0, s["outer_m"], 200000)]
        r = np.where(rho < s["outer_m"], np.interp(rho, _lens(rs, s["inner_m"], s["_lens"]), rs), rho)
        q = r / np.maximum(rho, 1e-9)
        return _enu_inv(e * q, n * q, *s["lonlat"])

    # ---- inverse (projection metres -> lon, lat, ok)
    def inv(self, x, y):
        x = np.asarray(x, np.float64); y = np.asarray(y, np.float64)
        # Regular grids (every bake level): solve on every 8th row and column and interpolate bilinearly. The map is
        # smooth at that spacing (error well under a metre), and the Newton solve is the bake's slowest step otherwise.
        if x.ndim == 2 and x.shape[0] > 32 and x.shape[1] > 32 and np.allclose(x, x[:1, :]) and np.allclose(y, y[:, :1]):
            H, W = x.shape; S = 8
            ri = np.unique(np.r_[np.arange(0, H, S), H - 1]); ci = np.unique(np.r_[np.arange(0, W, S), W - 1])
            lo, la, ok = self._inv(x[np.ix_(ri, ci)], y[np.ix_(ri, ci)])
            from scipy.interpolate import RegularGridInterpolator as RGI
            pts = np.stack(np.meshgrid(np.arange(H), np.arange(W), indexing="ij"), -1).reshape(-1, 2)
            lon = RGI((ri, ci), lo)(pts).reshape(H, W); lat = RGI((ri, ci), la)(pts).reshape(H, W)
            okf = RGI((ri, ci), ok.astype(np.float64), method="nearest")(pts).reshape(H, W) > 0.5
            return lon, lat, okf
        return self._inv(x, y)

    def _inv(self, x, y):
        lon, lat, ok = self.ee_inv0(x.copy(), y.copy())
        lon = np.array(lon, np.float64); lat = np.array(lat, np.float64); ok = np.array(ok)
        globe = lon.copy(), lat.copy()
        for s in self.specs:
            # A patch maps its circle onto the globe's image of that circle (identity on the rim), so a point is this
            # patch's exactly when its plain Equal Earth inverse lies inside outer_m. No neighbour is ever touched.
            m = np.hypot(*_enu(*globe, *s["lonlat"])) < s["outer_m"]
            if not np.any(m): continue
            tx, ty = x[m], y[m]
            if "_turn" in s:
                lon[m], lat[m] = self._turned_inv(s, tx, ty); ok[m] = True
                continue
            # initial guess: inner inverse (exact inside the inner disc), else the globe inverse
            k = self.mpb / s["inner_mpb"]; b = math.radians(s["grid_bearing_deg"])
            u = (tx - s["_c"][0]) / k; v = (ty - s["_c"][1]) / k
            e = u * math.cos(b) + v * math.sin(b); n = -u * math.sin(b) + v * math.cos(b)
            lo = s["lonlat"][0] + np.degrees(e / (R_EARTH * math.cos(math.radians(s["lonlat"][1]))))
            la = s["lonlat"][1] + np.degrees(n / R_EARTH)
            far = np.hypot(e, n) > s["inner_m"]
            lo = np.where(far, lon[m], lo); la = np.where(far, lat[m], la)
            if "_lens" in s:   # undo the radial zoom itself: the globe inverse is tens of km off inside the ring, and
                du, dv = tx - s["_c"][0], ty - s["_c"][1]          # from there Newton can settle nowhere near the answer
                rho = np.hypot(du, dv)
                rs = np.r_[0.0, np.geomspace(1.0, s["outer_m"], 4000)]
                r = np.interp(rho, _lens(rs, s["inner_m"], s["_lens"]), rs)
                q = r / np.maximum(rho, 1e-9)
                lo3, la3 = _enu_inv((du * math.cos(b) + dv * math.sin(b)) * q, (-du * math.sin(b) + dv * math.cos(b)) * q, *s["lonlat"])
                near = rho < s["outer_m"]
                lo = np.where(near, lo3, lo); la = np.where(near, la3, la)
            for _ in range(30):
                fx, fy = self.fwd(lo, la)
                rx, ry = fx - tx, fy - ty
                if np.max(np.abs(rx)) < 1e-3 and np.max(np.abs(ry)) < 1e-3: break
                d = 1e-5
                ax, ay = self.fwd(lo + d, la); bx, by = self.fwd(lo, la + d)
                j11, j21 = (ax - fx) / d, (ay - fy) / d; j12, j22 = (bx - fx) / d, (by - fy) / d
                det = j11 * j22 - j12 * j21
                dlo = (j22 * rx - j12 * ry) / det; dla = (-j21 * rx + j11 * ry) / det
                step = np.clip(np.hypot(dlo, dla), 0, 0.2) / np.maximum(np.hypot(dlo, dla), 1e-15)
                lo = lo - dlo * step; la = la - dla * step
            lon[m] = lo; lat[m] = la; ok[m] = True
        return lon, lat, ok

    def weight(self, lon, lat):
        """Per-point (weight, spec index) of the strongest patch; weight 0 outside every patch."""
        lon = np.asarray(lon, np.float64); lat = np.asarray(lat, np.float64)
        w = np.zeros(lon.shape); idx = np.full(lon.shape, -1)
        for i, s in enumerate(self.specs):
            e, n = _enu(lon, lat, *s["lonlat"])
            t = np.clip((np.hypot(e, n) - s["inner_m"]) / (s["outer_m"] - s["inner_m"]), 0, 1)
            wi = 1 - t * t * (3 - 2 * t)
            better = wi > w; w = np.where(better, wi, w); idx = np.where(better, i, idx)
        return w, idx

    def vertical_weight(self, s, lon, lat):
        """How much of the city's vertical scale applies at each point, 0..1. Inside a lens the map is magnified, so
        taller relief keeps real slopes; the ring is squeezed one way (radially), and the same vertical scale there turns
        gentle hills into stripes of cliffs. So the vertical scale follows the radial horizontal scale, "ring_relief"
        times steeper than true to keep the land from going flat, never below the globe's 1 / MPB. Core: 1."""
        e, n = _enu(lon, lat, *s["lonlat"])
        r = np.maximum(np.hypot(e, n), 1.0)
        kl, k = s.get("vertical_land", 0.5), self.mpb / s["inner_mpb"]
        drho = (_lens(r + 1.0, s["inner_m"], s["_lens"]) - _lens(r - 1.0, s["inner_m"], s["_lens"])) / 2.0   # radial zoom
        kg = 1.0 / self.mpb
        kv = np.clip(s.get("ring_relief", 2.0) * kl * drho / k, kg, max(kl, kg))
        return (kv - kg) / max(kl - kg, 1e-9)

    def vertical(self, y, zr, lon, lat, sea_y):
        """City vertical scale: buildings are 1:1, so inside a patch land rises at vertical_land blocks per metre and
        water deepens at vertical_sea blocks per metre (soft cap sea_cap_blocks). Drowned streets then hold enough
        water to submerge ground floors. Blended with the globe's own Y by the patch weight."""
        w, idx = self.weight(lon, lat)
        if not np.any(w > 0): return y
        out = y.copy()
        for i, s in enumerate(self.specs):
            m = idx == i
            if not np.any(m): continue
            kl, ks, cap = s.get("vertical_land", 0.5), s.get("vertical_sea", 1.0), s.get("sea_cap_blocks", 24.0)
            z = zr[m]
            # inland cities: "datum_m" (city level, metres after the rise) sits at "datum_y", the globe's own Y there, so
            # only the relief around it is stretched. Without it Mexico City (2,240 m) would land at Y 1180.
            d = s.get("datum_m", 0.0)
            land = np.maximum(s["datum_y"] + (z - d) * kl, sea_y + 0.5) if d else sea_y + 0.5 + z * kl
            sea = sea_y - 0.5 - cap * np.tanh(np.maximum(-z, 0) * ks / cap)
            wm = w[m]
            if "_lens" in s:    # only the relief about the datum flattens in the ring; the datum level itself still
                v = self.vertical_weight(s, lon[m], lat[m])                # blends by w, or a high city would get a cliff
                kv = 1.0 / self.mpb + v * (kl - 1.0 / self.mpb)
                land = np.maximum(s["datum_y"] + (z - d) * kv, sea_y + 0.5) if d else sea_y + 0.5 + z * kv
                wm = np.where(z > 0, wm, wm * v)
            out[m] = wm * np.where(z > 0, land, sea) + (1 - wm) * y[m]
        return out

    def check(self, n=400):
        """Smallest Jacobian determinant ratio (patched / Equal Earth) over each patch's disc; must stay > 0."""
        out = {}
        for s in self.specs:
            lo0, la0 = s["lonlat"]; R = s["outer_m"] * 1.1
            dl = np.degrees(R / R_EARTH); g = np.linspace(-1, 1, n)
            LA = la0 + dl * g[:, None] + 0 * g[None, :]; LO = lo0 + dl / math.cos(math.radians(la0)) * g[None, :] + 0 * g[:, None]
            d = 1e-5
            fx, fy = self.fwd(LO, LA); ax, ay = self.fwd(LO + d, LA); bx, by = self.fwd(LO, LA + d)
            det = ((ax - fx) * (by - fy) - (bx - fx) * (ay - fy)) / d / d
            ex, ey = self.ee_fwd0(LO, LA); eax, eay = self.ee_fwd0(LO + d, LA); ebx, eby = self.ee_fwd0(LO, LA + d)
            det0 = ((eax - ex) * (eby - ey) - (ebx - ex) * (eay - ey)) / d / d
            q = det / det0
            out[s["name"]] = (float(q.min()), float(q.max()))
        return out
