package dev.elysium.atlas.geo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.Atlas;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Geological places at real coordinates (data/elysium_atlas/geo/): thermal basins, hot pools, geysers, travertine
 * terraces and painted canyons. Everything is a function of the atlas and the world position, so chunks agree in any
 * generation order. Places outside the atlas or under its sea are left out.
 */
public final class Geo {
    public record Ellipse(String id, int x, int z, int rx, int rz, boolean mud) {
        /** 0 at the centre, 1 on the noise-warped edge. */
        public double at(int px, int pz) {
            double dx = (px - x) / (double) rx, dz = (pz - z) / (double) rz;
            return Math.sqrt(dx * dx + dz * dz) + (noise(px, pz, 9, 11) - 0.5) * 0.35;
        }
        boolean near(int bx0, int bz0, int margin) {
            return bx0 + 15 >= x - rx - margin && bx0 <= x + rx + margin && bz0 + 15 >= z - rz - margin && bz0 <= z + rz + margin;
        }
    }
    public record Pool(int x, int z, double r, boolean steams) {}
    public record Geyser(int x, int z, int everySeconds, int height) {}
    /** A polyline in blocks; points[i] = {x, z}. */
    public record Canyon(int[][] points, int half, int x0, int z0, int x1, int z1) {
        public double distance(int px, int pz) {
            double best = Double.MAX_VALUE;
            for (int i = 0; i + 1 < points.length; i++) {
                double ax = points[i][0], az = points[i][1], vx = points[i + 1][0] - ax, vz = points[i + 1][1] - az;
                double t = Math.max(0, Math.min(1, ((px - ax) * vx + (pz - az) * vz) / Math.max(1, vx * vx + vz * vz)));
                best = Math.min(best, Math.hypot(px - ax - t * vx, pz - az - t * vz));
            }
            return best;
        }
    }
    public record Places(List<Ellipse> basins, List<Pool> pools, List<Geyser> geysers, List<Ellipse> terraces, List<Canyon> canyons) {}

    private static volatile Atlas forAtlas;
    private static volatile Places places;

    private Geo() {}

    public static Places of(Atlas atlas) {
        if (forAtlas != atlas) {
            synchronized (Geo.class) {
                if (forAtlas != atlas) {
                    places = resolve(atlas);
                    forAtlas = atlas;
                }
            }
        }
        return places;
    }

    /** True where a thermal basin or terrace has bare mineral ground: no forest grows there. */
    public static boolean barren(Atlas atlas, int x, int z) {
        Places p = of(atlas);
        for (Ellipse e : p.basins()) if (Math.abs(x - e.x()) <= e.rx() * 2 && Math.abs(z - e.z()) <= e.rz() * 2 && e.at(x, z) < 1) return true;
        for (Ellipse e : p.terraces()) if (Math.abs(x - e.x()) <= e.rx() * 2 && Math.abs(z - e.z()) <= e.rz() * 2 && e.at(x, z) < 1) return true;
        return false;
    }

    private static Places resolve(Atlas atlas) {
        JsonObject m;
        try (InputStream in = Geo.class.getResourceAsStream("/data/elysium_atlas/geo/yellowstone.json")) {
            if (in == null) throw new IOException("missing geo/yellowstone.json in the mod jar");
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                m = JsonParser.parseReader(r).getAsJsonObject();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("geo", e);
        }
        List<Ellipse> basins = ellipses(atlas, m.getAsJsonArray("basins"));
        List<Ellipse> terraces = ellipses(atlas, m.getAsJsonArray("terraces"));
        List<Pool> pools = new ArrayList<>();
        for (JsonElement el : m.getAsJsonArray("pools")) {
            JsonObject o = el.getAsJsonObject();
            int[] at = block(atlas, o.get("lat").getAsDouble(), o.get("lon").getAsDouble());
            if (at != null) pools.add(new Pool(at[0], at[1], o.get("r").getAsDouble(), true));
        }
        int big = pools.size();
        // small springs scattered over each basin, one candidate per 15-block cell
        for (Ellipse e : basins) {
            if (e.mud()) continue;
            for (int cz = Math.floorDiv(e.z() - e.rz(), 15); cz <= Math.floorDiv(e.z() + e.rz(), 15); cz++)
                for (int cx = Math.floorDiv(e.x() - e.rx(), 15); cx <= Math.floorDiv(e.x() + e.rx(), 15); cx++) {
                    if (hash(cx, cz, 1) > 0.45) continue;
                    int x = cx * 15 + 3 + (int) (hash(cx, cz, 2) * 9), z = cz * 15 + 3 + (int) (hash(cx, cz, 3) * 9);
                    double r = 1.4 + 2.8 * hash(cx, cz, 4) * hash(cx, cz, 4);
                    if (e.at(x, z) > 0.8 || atlas.channelEdge(x, z) < r + 4) continue;
                    boolean clear = true;
                    for (int i = 0; i < big; i++) if (Math.hypot(x - pools.get(i).x(), z - pools.get(i).z()) < pools.get(i).r() * 1.7 + r + 2) clear = false;
                    if (clear) pools.add(new Pool(x, z, r, hash(cx, cz, 5) < 0.4));
                }
        }
        List<Geyser> geysers = new ArrayList<>();
        for (JsonElement el : m.getAsJsonArray("geysers")) {
            JsonObject o = el.getAsJsonObject();
            int[] at = block(atlas, o.get("lat").getAsDouble(), o.get("lon").getAsDouble());
            if (at != null) geysers.add(new Geyser(at[0], at[1], o.get("every_s").getAsInt(), o.get("height").getAsInt()));
        }
        List<Canyon> canyons = new ArrayList<>();
        for (JsonElement el : m.getAsJsonArray("canyon")) {
            JsonObject o = el.getAsJsonObject();
            JsonArray pts = o.getAsJsonArray("points");
            List<int[]> list = new ArrayList<>();
            for (JsonElement p : pts) {
                int[] at = block(atlas, p.getAsJsonArray().get(0).getAsDouble(), p.getAsJsonArray().get(1).getAsDouble());
                if (at != null) list.add(at);
            }
            if (list.size() < 2) continue;
            int half = o.get("width").getAsInt() / 2;
            canyons.add(new Canyon(list.toArray(int[][]::new), half,
                    list.stream().mapToInt(a -> a[0]).min().getAsInt() - half, list.stream().mapToInt(a -> a[1]).min().getAsInt() - half,
                    list.stream().mapToInt(a -> a[0]).max().getAsInt() + half, list.stream().mapToInt(a -> a[1]).max().getAsInt() + half));
        }
        for (Ellipse e : basins) Atlas.LOG.info("Thermal basin {} at {} {}", e.id(), e.x(), e.z());
        return new Places(basins, List.copyOf(pools), geysers, terraces, canyons);
    }

    private static List<Ellipse> ellipses(Atlas atlas, JsonArray list) {
        List<Ellipse> out = new ArrayList<>();
        for (JsonElement el : list) {
            JsonObject o = el.getAsJsonObject();
            int[] at = block(atlas, o.get("lat").getAsDouble(), o.get("lon").getAsDouble());
            if (at != null) out.add(new Ellipse(o.get("id").getAsString(), at[0], at[1], o.get("rx").getAsInt(), o.get("rz").getAsInt(),
                    o.has("mud") && o.get("mud").getAsBoolean()));
        }
        return List.copyOf(out);
    }

    private static int[] block(Atlas atlas, double lat, double lon) {
        double[] at = atlas.toBlock(lon, lat);
        int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
        double h = atlas.height(x, z);
        return Double.isNaN(h) || h <= atlas.seaLevelY ? null : new int[]{x, z};
    }

    /** A value in [0, 1) fixed by the position and salt. */
    static double hash(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }

    /** Smooth value noise in [0, 1) with features about `size` blocks across. */
    static double noise(int x, int z, int size, int salt) {
        int cx = Math.floorDiv(x, size), cz = Math.floorDiv(z, size);
        double fx = Math.floorMod(x, size) / (double) size, fz = Math.floorMod(z, size) / (double) size;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(cx, cz, salt), b = hash(cx + 1, cz, salt), c = hash(cx, cz + 1, salt), d = hash(cx + 1, cz + 1, salt);
        return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
    }
}
