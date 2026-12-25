package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** One city zoom of the bake, forward only: the Java side of bake/citypatch.py's Patches.fwd. */
record CityPatch(double lon, double lat, double bearing, double inner, double outer, double innerMpb,
                 double x, double y, double[] u, double[] v) {
    private static final double R_EARTH = 6371008.8;

    static CityPatch of(JsonObject o) {
        JsonArray c = o.getAsJsonArray("lonlat");
        return new CityPatch(c.get(0).getAsDouble(), c.get(1).getAsDouble(), Math.toRadians(o.get("grid_bearing_deg").getAsDouble()),
                o.get("inner_m").getAsDouble(), o.get("outer_m").getAsDouble(), o.get("inner_mpb").getAsDouble(),
                o.get("x").getAsDouble(), o.get("y").getAsDouble(), numbers(o, "lens_u"), numbers(o, "lens_v"));
    }

    private static double[] numbers(JsonObject o, String key) {
        if (!o.has(key)) return null;
        JsonArray a = o.getAsJsonArray(key);
        double[] d = new double[a.size()];
        for (int i = 0; i < d.length; i++) d[i] = a.get(i).getAsDouble();
        return d;
    }

    /** Projection metres of (lon2, lat2) after this patch, given where the patches before it put it. */
    double[] apply(Atlas atlas, double lon2, double lat2, double[] at) {
        // azimuthal equidistant east and north metres about the city centre
        double p0 = Math.toRadians(lat), p = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon);
        double c = Math.acos(Math.clamp(Math.sin(p0) * Math.sin(p) + Math.cos(p0) * Math.cos(p) * Math.cos(dl), -1, 1));
        double k = c < 1e-12 ? 1 : c / Math.sin(c);
        double e = R_EARTH * k * Math.cos(p) * Math.sin(dl);
        double n = R_EARTH * k * (Math.cos(p0) * Math.sin(p) - Math.sin(p0) * Math.cos(p) * Math.cos(dl));
        double r = Math.hypot(e, n);
        double t = Math.clamp((r - inner) / (outer - inner), 0, 1);
        double w = 1 - t * t * (3 - 2 * t);
        if (w <= 0) return at;
        double q = zoom(atlas, r) / Math.max(r, 1e-9);
        double e2 = e * q, n2 = n * q;
        // back to lon, lat at the zoomed position, for the blend with the globe
        double rho = Math.hypot(e2, n2), a = rho / R_EARTH;
        double lat3 = rho > 0 ? Math.asin(Math.clamp(Math.cos(a) * Math.sin(p0) + n2 * Math.sin(a) * Math.cos(p0) / rho, -1, 1)) : p0;
        double lon3 = lon + Math.toDegrees(Math.atan2(e2 * Math.sin(a), rho * Math.cos(p0) * Math.cos(a) - n2 * Math.sin(p0) * Math.sin(a)));
        double[] globe = atlas.equalEarth(lon3, Math.toDegrees(lat3));
        double gx = x + e2 * Math.cos(bearing) - n2 * Math.sin(bearing);
        double gy = y + e2 * Math.sin(bearing) + n2 * Math.cos(bearing);
        return new double[]{w * gx + (1 - w) * globe[0], w * gy + (1 - w) * globe[1]};
    }

    /** Zoomed distance from the centre: the log-log lens if the patch has one, else the cubic Hermite zoom. */
    private double zoom(Atlas atlas, double r) {
        if (u != null) {
            double uu = Math.log(Math.max(r, 1e-9) / inner);
            if (uu <= 0) return r * Math.exp(v[0]);
            if (uu >= u[u.length - 1]) return r;
            int i = java.util.Arrays.binarySearch(u, uu);
            if (i < 0) i = -i - 2;
            i = Math.clamp(i, 0, u.length - 2);
            return inner * Math.exp(v[i] + (v[i + 1] - v[i]) * (uu - u[i]) / (u[i + 1] - u[i]));
        }
        double k = atlas.metresPerBlock / innerMpb, len = outer - inner;
        if (r <= inner) return k * r;
        if (r >= outer) return r;
        double t = (r - inner) / len, t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * k * inner + (t3 - 2 * t2 + t) * len * k + (-2 * t3 + 3 * t2) * outer + (t3 - t2) * len;
    }
}
