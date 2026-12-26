package dev.elysium.atlas.nether;

import dev.elysium.atlas.Atlas;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** The cities that hang from the Nether's roof under the overworld's big cities (bake/bake_nether_cities.py). */
public final class HangingCities {
    private static final int BUCKET = 256, MARGIN = 12;

    public record City(String name, int x, int z, int radius) {}

    private static volatile HangingCities instance;
    private final Map<Long, List<City>> buckets = new HashMap<>();

    private HangingCities() {
        NetherMap.Overworld world = NetherMap.overworld();
        double m = world != null ? 1 : NetherMap.SCALE * Atlas.get().metresPerBlock;
        try (InputStream in = world != null ? world.cities() : HangingCities.class.getResourceAsStream("/data/elysium_atlas/nether/cities.tsv.gz");
             BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] f = l.split("\t");
                City c = new City(f[0], (int) Math.floor(Double.parseDouble(f[1]) / m), (int) Math.floor(Double.parseDouble(f[2]) / m), Integer.parseInt(f[3]));
                int reach = c.radius() + MARGIN;
                for (int bz = Math.floorDiv(c.z() - reach, BUCKET); bz <= Math.floorDiv(c.z() + reach, BUCKET); bz++)
                    for (int bx = Math.floorDiv(c.x() - reach, BUCKET); bx <= Math.floorDiv(c.x() + reach, BUCKET); bx++)
                        buckets.computeIfAbsent(key(bx, bz), k -> new ArrayList<>()).add(c);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void clear() { instance = null; }

    public static HangingCities get() {
        HangingCities h = instance;
        if (h == null) {
            synchronized (HangingCities.class) {
                h = instance;
                if (h == null) instance = h = new HangingCities();
            }
        }
        return h;
    }

    private static long key(int bx, int bz) { return (long) bx << 32 ^ (bz & 0xffffffffL); }

    /** The city whose outline (ragged by a few blocks) covers this Nether block, or null. */
    public City at(int x, int z) {
        for (City c : buckets.getOrDefault(key(Math.floorDiv(x, BUCKET), Math.floorDiv(z, BUCKET)), List.of())) {
            double dx = x - c.x(), dz = z - c.z(), a = Math.atan2(dz, dx);
            double edge = c.radius() + 6 * Math.sin(a * 5 + c.x()) + 4 * Math.sin(a * 11 + c.z());
            if (dx * dx + dz * dz <= edge * edge) return c;
        }
        return null;
    }
}
