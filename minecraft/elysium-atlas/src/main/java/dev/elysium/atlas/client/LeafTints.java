package dev.elysium.atlas.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.server.packs.PackType;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Regional colours for spruce, birch, mangrove and the flora mods' green leaves (elysium_atlas/leaf_tints.json,
 * written by variants/leaf_tints.py). Each species is the biome's foliage colour moved by the species' own offset
 * (hue shift, saturation ratio, value ratio, measured against vanilla's default foliage colour), so species stay
 * distinct and all of them follow the region and the season. A regional variant can set its own colour per leaf
 * type (elysium_atlas/leaf_palettes.json, from the flora profiles' "leaves"), stored the same way against the
 * variant's foliage colour; it replaces the species offset there and is averaged over 5 points 6 blocks apart so
 * biome borders do not step. Evergreen leaves (a palette entry's fourth value, or the "evergreen" leaf blocks outside
 * palettes) take the biome's own foliage colour instead of the seasonal one, so the season mod does not turn conifers
 * and live oaks red in autumn; the share of evergreen stencil points blends the two at borders. Client only.
 */
public final class LeafTints {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_atlas");
    private static Map<Block, List<BlockTintSource>> sources;
    private static Map<Identifier, Map<Block, float[]>> palettes = Map.of();
    private static final int[][] STENCIL = {{0, 0}, {6, 0}, {-6, 0}, {0, 6}, {0, -6}};

    /** Our tint sources for a block, or null to leave it to vanilla and the other mods. */
    public static List<BlockTintSource> of(Block b) {
        if (sources == null) load();
        return sources.get(b);
    }

    private static synchronized void load() {
        if (sources != null) return;
        Map<Block, List<BlockTintSource>> m = new HashMap<>();
        try (InputStream in = LeafTints.class.getResourceAsStream("/elysium_atlas/leaf_tints.json")) {
            JsonObject j = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            int base = j.get("foliage_default").getAsInt();
            java.util.Set<String> evergreen = new java.util.HashSet<>();
            if (j.has("evergreen")) j.getAsJsonArray("evergreen").forEach(x -> evergreen.add(x.getAsString()));
            for (Map.Entry<String, JsonElement> e : j.getAsJsonObject("leaves").entrySet()) {
                Identifier id = Identifier.parse(e.getKey());
                if (!BuiltInRegistries.BLOCK.containsKey(id)) continue;
                Block b = BuiltInRegistries.BLOCK.getValue(id);
                float[] o = vec(e.getValue());
                if (evergreen.contains(e.getKey())) o = new float[]{o[0], o[1], o[2], 1};
                m.put(b, List.of(new Species(b, o, base)));
            }
        } catch (Exception ex) {
            LOG.error("Leaf tints not loaded", ex);
        }
        Map<Identifier, Map<Block, float[]>> p = new HashMap<>();
        try (InputStream in = LeafTints.class.getResourceAsStream("/elysium_atlas/leaf_palettes.json")) {
            if (in != null) {
                JsonObject j = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> v : j.getAsJsonObject("palettes").entrySet()) {
                    Map<Block, float[]> pal = new HashMap<>();
                    for (Map.Entry<String, JsonElement> e : v.getValue().getAsJsonObject().entrySet()) {
                        Identifier id = Identifier.parse(e.getKey());
                        if (BuiltInRegistries.BLOCK.containsKey(id)) pal.put(BuiltInRegistries.BLOCK.getValue(id), vec(e.getValue()));
                    }
                    p.put(Identifier.parse(v.getKey()), pal);
                }
            }
        } catch (Exception ex) {
            LOG.error("Leaf palettes not loaded", ex);
        }
        LOG.info("Regional leaf tints for {} leaf blocks, palettes for {} biomes", m.size(), p.size());
        palettes = p;
        sources = m;
    }

    private static float[] vec(JsonElement e) {
        JsonArray o = e.getAsJsonArray();
        return new float[]{o.get(0).getAsFloat(), o.get(1).getAsFloat(), o.get(2).getAsFloat(), o.size() > 3 ? o.get(3).getAsFloat() : 0};
    }

    /**
     * Chunks3's block views when level is one of them, else null. Its worlds keep biomes in cubes, which the client level
     * can't be asked for from here (far terrain has no position at all), so the view is asked instead. Other renderers'
     * views only reach a block or two past their section, less than the stencil does.
     */
    private static FabricBlockGetter cubes(BlockAndTintGetter level) {
        return level.getClass().getPackageName().startsWith("io.github.pirut.chunks3") && (Object) level instanceof FabricBlockGetter view
                && view.hasBiomes() ? view : null;
    }
    private static Holder<Biome> biome(FabricBlockGetter cubes, ClientLevel level, BlockPos pos) {
        Holder<Biome> h = cubes == null ? null : cubes.getBiomeFabric(pos);
        return h != null ? h : level.getBiome(pos);
    }

    private static final float[] NO_GAIN = {1, 1, 1};
    private static final Map<Block, float[]> GAINS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * How much stronger than vanilla's a leaf's tint must be, by channel, to look the same on the texture in use. Tints
     * are chosen for vanilla's grey leaves; Matcha's spruce is brown and its dark oak a third darker.
     */
    private static float[] gain(Block block) {
        Identifier leaves = BuiltInRegistries.BLOCK.getKey(block);
        if (!leaves.getNamespace().equals("minecraft")) return NO_GAIN;
        Minecraft mc = Minecraft.getInstance();
        // The texture the model shows: a pack may give the block a model with a picture of another name.
        Identifier texture = mc.getModelManager().getBlockStateModelSet().getParticleMaterial(block.defaultBlockState())
                .sprite().contents().name().withPath(name -> "textures/" + name + ".png");
        var vanilla = mc.getVanillaPackResources().getResource(PackType.CLIENT_RESOURCES,
                Identifier.withDefaultNamespace("textures/block/" + leaves.getPath() + ".png"));
        var used = mc.getResourceManager().getResource(texture);
        if (vanilla == null || used.isEmpty()) return NO_GAIN;
        try (InputStream a = vanilla.get(); InputStream b = used.get().open()) {
            float[] want = mean(a), have = mean(b), out = new float[3];
            for (int k = 0; k < 3; k++) out[k] = Math.clamp(want[k] / Math.max(1, have[k]), 0.5F, 2.5F);
            LOG.info("{} are drawn with {}, tints times {}", leaves, texture, java.util.Arrays.toString(out));
            return out;
        } catch (IOException unreadable) {
            LOG.warn("No colour correction for {}", texture, unreadable);
            return NO_GAIN;
        }
    }

    /** The mean red, green and blue of a picture's opaque pixels. */
    private static float[] mean(InputStream png) throws IOException {
        try (NativeImage image = NativeImage.read(png)) {
            float[] sum = new float[3];
            int n = 0;
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int c = image.getPixel(x, y);
                if (c >>> 24 < 128) continue;
                n++;
                for (int k = 0; k < 3; k++) sum[k] += c >> 16 - 8 * k & 255;
            }
            for (int k = 0; k < 3; k++) sum[k] /= Math.max(1, n);
            return sum;
        }
    }

    record Species(Block block, float[] offset, int base) implements BlockTintSource {
        @Override public int color(BlockState state) { return shift(base, offset[0], offset[1], offset[2]); }
        @Override public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) { return onTexture(wanted(level, pos)); }
        private int onTexture(int c) {
            // Asked for only once a world is drawn: the textures are not loaded yet when the tints are registered.
            float[] gain = GAINS.computeIfAbsent(block, b -> gain(b));
            if (gain == NO_GAIN) return c;
            int out = 0xFF000000;
            for (int k = 0; k < 3; k++) out |= Math.min(255, Math.round((c >> 16 - 8 * k & 255) * gain[k])) << 16 - 8 * k;
            return out;
        }
        private int wanted(BlockAndTintGetter level, BlockPos pos) {
            int foliage = BiomeColors.getAverageFoliageColor(level, pos);
            ClientLevel cl = Minecraft.getInstance().level;
            if (cl == null) return shift(foliage, offset[0], offset[1], offset[2]);
            float dh = 0, ds = 0, dv = 0, ev = 0, r = 0, g = 0, b = 0;
            int ex = 0, er = 0, eg = 0, eb = 0;     // explicit season palette colours on the stencil
            FabricBlockGetter cubes = cubes(level);
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int[] p : STENCIL) {
                Holder<Biome> h = biome(cubes, cl, q.set(pos.getX() + p[0], pos.getY(), pos.getZ() + p[1]));
                Integer c0 = SeasonPalettes.colour(h, block, cl);
                if (c0 != null) { ex++; er += (c0 >> 16) & 255; eg += (c0 >> 8) & 255; eb += c0 & 255; continue; }
                Optional<ResourceKey<Biome>> k = h.unwrapKey();
                Map<Block, float[]> pal = k.isPresent() && !palettes.isEmpty() ? palettes.get(k.get().identifier()) : null;
                float[] o = pal != null ? pal.getOrDefault(block, offset) : offset;
                dh += o[0]; ds += o[1]; dv += o[2];
                if (o[3] > 0) {       // evergreen here: the biome's own (unseasoned) foliage colour
                    int c = h.value().getFoliageColor();
                    ev += 1; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255;
                }
            }
            int n = STENCIL.length - ex;
            if (n == 0) return 0xFF000000 | (er / ex) << 16 | (eg / ex) << 8 | eb / ex;
            if (ev > 0) {
                float w = ev / n;     // evergreen share of the stencil; the rest keeps the seasonal colour
                int fr = Math.round(((foliage >> 16) & 255) * (1 - w) + r / ev * w), fg = Math.round(((foliage >> 8) & 255) * (1 - w) + g / ev * w),
                    fb = Math.round((foliage & 255) * (1 - w) + b / ev * w);
                foliage = fr << 16 | fg << 8 | fb;
            }
            int c = shift(foliage, dh / n, ds / n, dv / n);
            return ex == 0 ? c : blend(c, er / ex, eg / ex, eb / ex, ex / (float) STENCIL.length);
        }
        static int blend(int c, int r, int g, int b, float w) {
            return 0xFF000000 | Math.round(((c >> 16) & 255) * (1 - w) + r * w) << 16 | Math.round(((c >> 8) & 255) * (1 - w) + g * w) << 8
                    | Math.round((c & 255) * (1 - w) + b * w);
        }
        static int shift(int rgb, float dh, float ds, float dv) {
            // HSV by hand: no java.awt on the client (it fights GLFW on macOS)
            float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
            float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min, h;
            if (d == 0) h = 0;
            else if (max == r) h = ((g - b) / d) / 6f;
            else if (max == g) h = ((b - r) / d + 2) / 6f;
            else h = ((r - g) / d + 4) / 6f;
            h += dh; h -= (float) Math.floor(h);
            float s = Math.min(1f, (max == 0 ? 0 : d / max) * ds), v = Math.min(1f, max * dv);
            float c = v * s, x = c * (1 - Math.abs((h * 6) % 2 - 1)), m = v - c, rr, gg, bb;
            switch ((int) (h * 6) % 6) {
                case 0 -> { rr = c; gg = x; bb = 0; }
                case 1 -> { rr = x; gg = c; bb = 0; }
                case 2 -> { rr = 0; gg = c; bb = x; }
                case 3 -> { rr = 0; gg = x; bb = c; }
                case 4 -> { rr = x; gg = 0; bb = c; }
                default -> { rr = c; gg = 0; bb = x; }
            }
            return 0xFF000000 | Math.round((rr + m) * 255) << 16 | Math.round((gg + m) * 255) << 8 | Math.round((bb + m) * 255);
        }
    }

    /** Low evergreen shrubs (creosote, sage, salal) are olive and follow the grass's seasons only in part. */
    private static final int SHRUB = 0xFF6F8048;
    private static final float SHRUB_SHARE = 0.55F;

    /** Grass, ferns, tall grass and bushes: a region's explicit season palette where it has one, else the source underneath. */
    public record Grass(BlockTintSource under) implements BlockTintSource {
        @Override public int color(BlockState state) { return under.color(state); }
        @Override public java.util.Set<net.minecraft.world.level.block.state.properties.Property<?>> relevantProperties() { return under.relevantProperties(); }
        @Override public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            ClientLevel cl = Minecraft.getInstance().level;
            if (cl == null) return under.colorInWorld(state, level, pos);
            int ex = 0, r = 0, g = 0, b = 0;
            FabricBlockGetter cubes = cubes(level);
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int[] p : STENCIL) {
                Integer c = SeasonPalettes.colour(biome(cubes, cl, q.set(pos.getX() + p[0], pos.getY(), pos.getZ() + p[1])), null, cl);
                if (c != null && state.is(net.minecraft.world.level.block.Blocks.BUSH)) c = mix(c, SHRUB, SHRUB_SHARE);
                if (c != null) { ex++; r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; }
            }
            if (ex == 0) return under.colorInWorld(state, level, pos);
            if (ex == STENCIL.length) return 0xFF000000 | (r / ex) << 16 | (g / ex) << 8 | b / ex;
            return Species.blend(under.colorInWorld(state, level, pos), r / ex, g / ex, b / ex, ex / (float) STENCIL.length);
        }
    }

    private static final java.util.Set<Block> GRASSES = java.util.Set.of(net.minecraft.world.level.block.Blocks.GRASS_BLOCK,
            net.minecraft.world.level.block.Blocks.SHORT_GRASS, net.minecraft.world.level.block.Blocks.TALL_GRASS,
            net.minecraft.world.level.block.Blocks.FERN, net.minecraft.world.level.block.Blocks.LARGE_FERN,
            net.minecraft.world.level.block.Blocks.BUSH);
    /** The grass block of The Roads More Travelled, which takes the place of one that is walked on. Asked for by name: that mod may not be there. */
    private static final Identifier WORN = Identifier.fromNamespaceAndPath("trmt", "eroded_grass_block");
    private static volatile Block worn;

    private static boolean grassy(Block b) {
        if (GRASSES.contains(b)) return true;
        Block w = worn;
        if (w == null) worn = w = BuiltInRegistries.BLOCK.getOptional(WORN).orElse(net.minecraft.world.level.block.Blocks.AIR);
        return b == w;
    }

    private static int mix(int a, int b, float share) {
        int o = 0xFF000000;
        for (int k = 0; k < 24; k += 8) o |= Math.round((a >> k & 255) * (1 - share) + (b >> k & 255) * share) << k;
        return o;
    }

    /** Vanilla's tint sources for a grass block with the first (the grass colour) wrapped in Grass, or null if not grass. */
    public static List<BlockTintSource> grass(Block b, List<BlockTintSource> vanilla) {
        if (!grassy(b) || vanilla == null || vanilla.isEmpty() || vanilla.get(0) instanceof Grass) return null;
        return WRAPPED.computeIfAbsent(vanilla, v -> {
            List<BlockTintSource> o = new java.util.ArrayList<>(v);
            o.set(0, new Grass(v.get(0)));
            return List.copyOf(o);
        });
    }

    private static final Map<List<BlockTintSource>, List<BlockTintSource>> WRAPPED = new java.util.concurrent.ConcurrentHashMap<>();

    private LeafTints() {}
}
