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
 * roughness: a factor on Tectonic's roughness in that region (1 = unchanged). It is averaged over a 3x3 grid of
 * region lookups 32 blocks apart, so it ramps over about 64 blocks at a region border instead of stepping.
 */
public final class Terrain {
    private Terrain() {}

    private static final int STEP = 32;
    private static double[] roughnessByRegion;   // index = Regions index (1-based; 0 = no region)

    private static synchronized double[] table(Atlas a) {
        if (roughnessByRegion != null) return roughnessByRegion;
        Map<String, Double> byEco = new HashMap<>();
        try (InputStream in = Terrain.class.getResourceAsStream("/elysium_atlas/terrain.json")) {
            if (in != null) {
                JsonObject e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("ecoregions");
                for (var en : e.entrySet())
                    if (en.getValue().getAsJsonObject().has("roughness")) byEco.put(en.getKey(), en.getValue().getAsJsonObject().get("roughness").getAsDouble());
            }
        } catch (Exception ex) {
            Atlas.LOG.warn("cannot read terrain.json; regional terrain controls off", ex);
        }
        int n = a.regions == null ? 0 : a.regions.names.size();
        double[] t = new double[n + 1];
        java.util.Arrays.fill(t, 1.0);
        for (int r = 1; r <= n; r++) {
            String unit = a.regions.name(r);
            if (unit != null && unit.startsWith("eco:")) t[r] = byEco.getOrDefault(unit.substring(4).split(":")[0], 1.0);
        }
        if (!byEco.isEmpty()) Atlas.LOG.info("Regional terrain: roughness set for {} ecoregions", byEco.size());
        return roughnessByRegion = t;
    }

    public static double roughness(Atlas a, int x, int z) {
        if (a.regions == null) return 1.0;
        double[] t = table(a);
        double sum = 0;
        for (int dx = -STEP; dx <= STEP; dx += STEP)
            for (int dz = -STEP; dz <= STEP; dz += STEP) {
                int r = a.regions.at(x + dx, z + dz);
                sum += r > 0 && r < t.length ? t[r] : 1.0;
            }
        return sum / 9.0;
    }
}
