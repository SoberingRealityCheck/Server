package dev.elysium.atlas.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Explicit season palettes (elysium_atlas/season_palettes.json, written by variants/seasons.py): per region, the colour
 * of grass and of each leaf block in 12 subseasons (or 6 tropical phases), with -1 for a leafless crown. The season
 * comes from Ecliptic Seasons, which has 24 solar terms: two terms make one subseason. In a tropical region early wet
 * starts in its own month (`rains` in db/seasons/region_climate.yaml) and each phase lasts two subseasons. Colours
 * change only at subseason boundaries; Ecliptic re-renders the chunks when its term changes. Ecliptic is read by
 * reflection, so the mod runs without it (everything then stays as in June, mid summer). Client only.
 */
public final class SeasonPalettes {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_atlas");
    static final int GRASS = -2;    // pseudo-block index for the grass palette

    /** wetFrom: the subseason in which a tropical region's rains start (early wet), -1 for the temperate year. */
    record Region(int wetFrom, int[] grass, Map<Block, int[]> leaves) {}

    private static Map<Integer, Region> regions;
    private static int bare;
    private static final Map<Identifier, Optional<Region>> byBiome = new ConcurrentHashMap<>();

    private record Now(ClientLevel level, long tick, int sub) {}
    private static volatile Now now;
    private static Method getSolarTerm;
    private static boolean reflected;

    /** The explicit colour of a block (or GRASS) in the region of this biome now, -1 for bare, or null if none. */
    static Integer colour(Holder<Biome> biome, Block block, ClientLevel level) {
        Region r = region(biome);
        if (r == null) return null;
        int[] p = block == null ? r.grass() : r.leaves().get(block);
        if (p == null) return null;
        Now n = now(level);
        int c = p[r.wetFrom() < 0 ? n.sub() : Math.floorMod(n.sub() - r.wetFrom(), 12) / 2];
        return c == -1 ? bare : c;
    }

    /** How much of a crown that keeps its dead leaves over winter, as white and post oaks do, is off the tree by then. Mostly young trees and low branches hold on. */
    private static final float SHED_EARLY = 0.35F, SHED = 0.7F;

    /** The share of these leaves that is off the tree in the region of this biome now. */
    static float bare(BlockState state, Holder<Biome> biome) {
        ClientLevel level = Minecraft.getInstance().level;
        Region r = level == null ? null : region(biome);
        int[] p = r == null ? null : r.leaves().get(state.getBlock());
        if (p == null) return 0F;
        if (colour(biome, state.getBlock(), level) == bare) return 1F;
        int sub = now(level).sub();
        if (r.wetFrom() >= 0 || sub > 0 && sub < 9 || !brown(p[10]) || brown(p[4])) return 0F; // in leaf now, or no autumn at all
        return sub == 9 ? SHED_EARLY : grey(p[10]) ? 1F : SHED;
    }

    private static boolean brown(int c) { return c != -1 && (c >> 16 & 255) > (c >> 8 & 255); }

    /** Some regions give bare crowns a grey of their own instead of "bare". Dead leaves are a stronger brown: beech is 0.38. */
    private static boolean grey(int c) {
        int r = c >> 16 & 255, b = c & 255;
        return r - b < 0.25F * r;
    }

    private static Region region(Holder<Biome> h) {
        if (regions == null) load();
        Optional<ResourceKey<Biome>> k = h.unwrapKey();
        if (k.isEmpty() || regions.isEmpty()) return null;
        Identifier id = k.get().identifier();
        return byBiome.computeIfAbsent(id, i -> {
            String p = i.getPath();     // elysium:eco/<ecoregion>/<parent>
            if (!i.getNamespace().equals("elysium") || !p.startsWith("eco/")) return Optional.empty();
            int s = p.indexOf('/', 4);
            try { return Optional.ofNullable(regions.get(Integer.parseInt(p.substring(4, s < 0 ? p.length() : s)))); }
            catch (NumberFormatException e) { return Optional.empty(); }
        }).orElse(null);
    }

    private static Now now(ClientLevel level) {
        Now n = now;
        long t = level.getGameTime();
        if (n != null && n.level() == level && n.tick() == t) return n;
        int sub = 4;     // mid summer
        try {
            if (!reflected) reflect();
            if (getSolarTerm != null) {
                int term = ((Enum<?>) getSolarTerm.invoke(null, level)).ordinal();   // 0 = beginning of spring
                if (term < 24) sub = term / 2;     // 24 is NONE: no seasons in this level
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            getSolarTerm = null;
            LOG.warn("Ecliptic Seasons state unavailable; season palettes stay at mid summer", e);
        }
        n = new Now(level, t, sub);
        now = n;
        return n;
    }

    private static synchronized void reflect() {
        if (reflected) return;
        reflected = true;
        try {
            getSolarTerm = Class.forName("com.teamtea.eclipticseasons.api.util.EclipticUtil")
                    .getMethod("getNowSolarTerm", Level.class);
        } catch (ReflectiveOperationException e) {
            getSolarTerm = null;    // no Ecliptic Seasons
        }
    }

    private static synchronized void load() {
        if (regions != null) return;
        Map<Integer, Region> m = new HashMap<>();
        try (InputStream in = SeasonPalettes.class.getResourceAsStream("/elysium_atlas/season_palettes.json")) {
            if (in != null) {
                JsonObject j = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                bare = 0xFF000000 | j.get("bare").getAsInt();
                for (Map.Entry<String, JsonElement> e : j.getAsJsonObject("regions").entrySet()) {
                    JsonObject r = e.getValue().getAsJsonObject();
                    int[] grass = null;
                    Map<Block, int[]> leaves = new HashMap<>();
                    for (Map.Entry<String, JsonElement> b : r.getAsJsonObject("blocks").entrySet()) {
                        int[] p = ints(b.getValue().getAsJsonArray());
                        if (b.getKey().equals("grass")) { grass = p; continue; }
                        Identifier id = Identifier.parse(b.getKey());
                        if (BuiltInRegistries.BLOCK.containsKey(id)) leaves.put(BuiltInRegistries.BLOCK.getValue(id), p);
                    }
                    m.put(Integer.parseInt(e.getKey()), new Region(r.has("wet_from") ? r.get("wet_from").getAsInt() : -1, grass, leaves));
                }
            }
        } catch (Exception ex) {
            LOG.error("Season palettes not loaded", ex);
        }
        LOG.info("Season palettes for {} regions", m.size());
        regions = m;
    }

    private static int[] ints(JsonArray a) {
        int[] o = new int[a.size()];
        for (int i = 0; i < o.length; i++) {
            int v = a.get(i).getAsInt();
            o[i] = v < 0 ? -1 : 0xFF000000 | v;
        }
        return o;
    }

    private SeasonPalettes() {}
}
