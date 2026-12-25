package dev.elysium.atlas;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Per-region terrain controls (elysium_atlas/terrain.json, from the profiles' "terrain" key).
 * roughness: a factor on Tectonic's roughness and the atlas hills in that region (1 = unchanged).
 * cliffs: a factor on Tectonic's jaggedness (sharp peaks and steep faces) in that region (1 = unchanged).
 * gullies: height in blocks of badland relief cut into that region (Gullies; 0 = none).
 * buttes: how thickly flat-topped buttes and mesas stand on open ground there (0, the default, is none).
 * Each is averaged over a 3x3 grid of region lookups 32 blocks apart, so it ramps over about 64 blocks at a
 * region border instead of stepping.
 */
public final class Terrain {
    private Terrain() {}

    private static final int STEP = 32;
    private static final Map<String, double[]> TABLES = new HashMap<>();   // key -> factor by Regions index (1-based; 0 = no region)

    static synchronized void reload() { TABLES.clear(); }

    private static synchronized double[] table(Atlas a, String key) {
        double[] cached = TABLES.get(key);
        if (cached != null) return cached;
        Map<String, Double> byEco = new HashMap<>();
        // dunes: every region named a desert; the other settings are listed region by region in terrain.json
        boolean dunes = key.equals("dunes");
        try (InputStream in = Terrain.class.getResourceAsStream(dunes ? "/elysium_atlas/ecoregions.json" : "/elysium_atlas/terrain.json")) {
            if (in != null) {
                JsonObject e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("ecoregions");
                for (var en : e.entrySet())
                    if (dunes) {
                        if (en.getValue().getAsJsonObject().get("name").getAsString().endsWith("Desert")) byEco.put(en.getKey(), 1.0);
                    } else if (en.getValue().getAsJsonObject().has(key)) byEco.put(en.getKey(), en.getValue().getAsJsonObject().get(key).getAsDouble());
            }
        } catch (Exception ex) {
            Atlas.LOG.warn("cannot read terrain.json; regional terrain controls off", ex);
        }
        int n = a.regions == null ? 0 : a.regions.names.size();
        double[] t = new double[n + 1];
        double none = zeroByDefault(key);
        java.util.Arrays.fill(t, none);
        for (int r = 1; r <= n; r++) {
            String unit = a.regions.name(r);
            if (unit != null && unit.startsWith("eco:")) t[r] = byEco.getOrDefault(unit.substring(4).split(":")[0], none);
        }
        if (!byEco.isEmpty()) Atlas.LOG.info("Regional terrain: {} set for {} ecoregions", key, byEco.size());
        TABLES.put(key, t);
        return t;
    }

    private static double zeroByDefault(String key) {
        return key.equals("gullies") || key.equals("buttes") || key.equals("dunes") ? 0.0 : 1.0;
    }

    public static double dunes(Atlas a, int x, int z) { return factor(a, "dunes", x, z); }
    public static double roughness(Atlas a, int x, int z) { return factor(a, "roughness", x, z); }
    public static double cliffs(Atlas a, int x, int z) { return factor(a, "cliffs", x, z); }

    public static double gullies(Atlas a, int x, int z) { return factor(a, "gullies", x, z); }
    public static double buttes(Atlas a, int x, int z) { return factor(a, "buttes", x, z); }

    private static double factor(Atlas a, String key, int x, int z) {
        double none = zeroByDefault(key);
        if (a.regions == null) return none;
        double[] t = table(a, key);
        double sum = 0;
        for (int dx = -STEP; dx <= STEP; dx += STEP)
            for (int dz = -STEP; dz <= STEP; dz += STEP) {
                int r = a.regions.at(x + dx, z + dz);
                sum += r > 0 && r < t.length ? t[r] : none;
            }
        return sum / 9.0;
    }
}
