package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.Water;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.List;
import java.util.Optional;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Picks one species for a spot, weighted by how well the spot suits it (variants/db: a species' "niche").
 * Each entry has a base weight (its share in the ecoregion) and an optional niche:
 *   elevation  [low, high] metres, soft edges of EDGE_M (Atlas.elevationMetres of the ground height, so treelines follow the actual terrain)
 *   water      riparian (near rivers and lakes), wet (riparian or waterlogged ground), dry (away from water)
 *   slope      flat or steep (terrain slope around the spot)
 * Weight at a spot = base weight x suitability. The plant count scales with the best suitability of any entry, so the
 * species that fit share the full density and a spot that suits none gets nothing (treelines, bare ridges).
 * An entry's clump moves its weight into its own patches (aspen groves, bluebonnet fields) without changing its total;
 * the config's patches gather the whole layer into patches with open ground between (Clump), and its landscape varies the
 * layer's density between large zones and along water (Landscape). Without the atlas every niche counts as fully suitable.
 */
public class NicheSelectorFeature extends Feature<NicheSelectorFeature.Config> {
    static final double EDGE_M = 150;

    public record Niche(Optional<List<Double>> elevation, Optional<String> water, Optional<String> slope, Optional<String> valley,
                        Optional<List<Double>> latitude) {
        public static final Codec<Niche> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.DOUBLE.listOf().optionalFieldOf("elevation").forGetter(Niche::elevation),
                Codec.STRING.optionalFieldOf("water").forGetter(Niche::water),
                Codec.STRING.optionalFieldOf("slope").forGetter(Niche::slope),
                Codec.STRING.optionalFieldOf("valley").forGetter(Niche::valley),
                Codec.DOUBLE.listOf().optionalFieldOf("latitude").forGetter(Niche::latitude)).apply(i, Niche::new));
        static final Niche ANY = new Niche(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

        double suit(Spot s) {
            double f = 1;
            if (s.valley && valley.filter("avoid"::equals).isPresent()) f *= 0.02;
            if (latitude.isPresent() && !Double.isNaN(s.latitude)) {     // degrees north, fading over half a degree
                List<Double> l = latitude.get();
                f *= smooth((s.latitude - l.get(0) + 0.25) / 0.5) * (1 - smooth((s.latitude - l.get(1) + 0.25) / 0.5));
            }
            if (elevation.isPresent() && s.elevation >= 0) {
                List<Double> e = elevation.get();
                f *= smooth((s.elevation - e.get(0) + EDGE_M) / (2 * EDGE_M)) * (1 - smooth((s.elevation - e.get(1) + EDGE_M) / (2 * EDGE_M)));
            }
            if (water.isPresent() && s.calm >= 0) {
                double near = 1 - s.calm;                      // 1 at the bank, 0 beyond ~25 blocks
                f *= switch (water.get()) {
                    case "riparian" -> 0.03 + 0.97 * near;
                    case "wet" -> s.wet ? 1 : 0.03 + 0.97 * near;
                    case "dry" -> 0.15 + 0.85 * s.calm;
                    default -> 1;
                };
            }
            if (slope.isPresent()) {
                double st = smooth((s.slope - 0.35) / 0.65);  // 0 below 0.35 blocks per block, 1 above 1
                f *= switch (slope.get()) {
                    case "steep" -> 0.1 + 0.9 * st;
                    case "flat" -> 1 - 0.9 * st;
                    default -> 1;
                };
            }
            return f;
        }
    }

    public record Entry(Holder<PlacedFeature> feature, float weight, Niche niche, Optional<Clump> clump) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                PlacedFeature.CODEC.fieldOf("data").forGetter(Entry::feature),
                Codec.FLOAT.fieldOf("weight").forGetter(Entry::weight),
                Niche.CODEC.optionalFieldOf("niche", Niche.ANY).forGetter(Entry::niche),
                Clump.CODEC.optionalFieldOf("clump").forGetter(Entry::clump)).apply(i, Entry::new));
    }

    /** patches: the whole layer grows in patches (mottes, groves, flower drifts); its placement count is raised to match.
     *  The JSON keeps the shape of vanilla weighted lists ("features": [{"data": placed feature, "weight": w}]) so that
     *  Distant Horizons SeedGen, which models trees from biome features, reads the species and their shares. */
    public record Config(List<Entry> entries, Optional<Clump> patches, Optional<Landscape> landscape) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
                Entry.CODEC.listOf().fieldOf("features").forGetter(Config::entries),
                Clump.CODEC.optionalFieldOf("patches").forGetter(Config::patches),
                Landscape.CODEC.optionalFieldOf("landscape").forGetter(Config::landscape)).apply(i, Config::new));

        @Override
        public Stream<Holder<ConfiguredFeature<?, ?>>> getSubFeatures() {
            return entries.stream().map(e -> e.feature().value().feature());
        }
    }

    /** What the niches look at, for one spot. Negative values mean unknown. */
    record Spot(double elevation, double calm, boolean wet, double slope, boolean valley, double latitude) {}

    public NicheSelectorFeature(Codec<Config> codec) { super(codec); }

    static Spot spot(WorldGenLevel level, BlockPos p) {
        Ground g = Ground.of(level);
        if (g != null) return spot(g, p.getX(), p.getZ());
        int h0 = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX(), p.getZ());
        int hx = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX() + 3, p.getZ()) - level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX() - 3, p.getZ());
        int hz = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX(), p.getZ() + 3) - level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX(), p.getZ() - 3);
        double slope = Math.hypot(hx, hz) / 6.0;
        Atlas a = Atlas.active() ? Atlas.get() : null;
        if (a == null) return new Spot(-1, -1, false, slope, false, Double.NaN);
        Water.Column c = a.column(p.getX(), p.getZ());
        return new Spot(a.elevationMetres(p.getX(), p.getZ(), h0 - (int) a.massifRise(p.getX(), p.getZ())), c.calm(), c.wet() || c.fluid() != Water.NO_FLUID && c.fluid() >= h0 - 1, slope,
                dev.elysium.atlas.geo.Geo.valley(a, p.getX(), p.getZ()),
                a.toLonLat(p.getX(), p.getZ())[1]);
    }

    private static Spot spot(Ground g, int x, int z) {
        return new Spot(g.elevation(x, z), g.calm(x, z), g.wet(x, z), g.slope(x, z), false, g.latitude(x, z));
    }

    /** 1 at the bank of a river, stream or lake, 0 beyond about 25 blocks or without the atlas. */
    private static double nearWater(BlockPos p) {
        Atlas a = Atlas.active() ? Atlas.get() : null;
        return a == null ? 0 : 1 - a.column(p.getX(), p.getZ()).calm();
    }

    private static final int SHELTER_CELL = 4, SHELTER_SLOTS = 64;      // 64 x 64 cells of 4 blocks
    private record Shelter(Atlas atlas, int cx, int cz, double value) {}
    private static final ThreadLocal<Shelter[]> SHELTER = ThreadLocal.withInitial(() -> new Shelter[SHELTER_SLOTS * SHELTER_SLOTS]);

    /**
     * -1 on a rise, +1 in a hollow, from the atlas ground around the spot (the broad shape, not single blocks). It takes
     * five atlas heights and barely changes over a few blocks, and every plant attempt asks: one value per 4-block cell,
     * kept per thread.
     */
    private static double shelter(BlockPos p) {
        Atlas a = Atlas.active() ? Atlas.get() : null;
        if (a == null) return 0;
        int cx = Math.floorDiv(p.getX(), SHELTER_CELL), cz = Math.floorDiv(p.getZ(), SHELTER_CELL);
        Shelter[] cache = SHELTER.get();
        int slot = (cx & (SHELTER_SLOTS - 1)) * SHELTER_SLOTS + (cz & (SHELTER_SLOTS - 1));
        Shelter c = cache[slot];
        if (c != null && c.atlas() == a && c.cx() == cx && c.cz() == cz) return c.value();
        int x = cx * SHELTER_CELL + SHELTER_CELL / 2, z = cz * SHELTER_CELL + SHELTER_CELL / 2, r = 40;
        double around = (a.heightOrOcean(x + r, z) + a.heightOrOcean(x - r, z) + a.heightOrOcean(x, z + r) + a.heightOrOcean(x, z - r)) / 4;
        double value = Math.max(-1, Math.min(1, (around - a.heightOrOcean(x, z)) / 3));
        cache[slot] = new Shelter(a, cx, cz, value);
        return value;
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> ctx) {
        BlockPos o = ctx.origin();
        Ground g = Ground.of(ctx.level());
        Entry e = g != null ? pick(ctx.config(), g, ctx.level().getSeed(), o.getX(), o.getZ(), ctx.random())
                : pick(ctx.config(), ctx.level().getSeed(), o, () -> nearWater(o), () -> shelter(o), () -> spot(ctx.level(), o), ctx.random());
        return e != null && e.feature().value().place(ctx.level(), ctx.chunkGenerator(), ctx.random(), o);
    }

    /** The entry that grows at a spot of a level with its own Ground, or null where nothing does. */
    public static Entry pick(Config config, Ground g, long seed, int x, int z, RandomSource r) {
        return r.nextDouble() > presence(config, g, seed, x, z) ? null : species(config, seed, new BlockPos(x, 0, z), spot(g, x, z), r);
    }

    /** The share of the layer's peak density at a spot, from its patches and landscape alone. */
    public static double presence(Config config, Ground g, long seed, int x, int z) {
        double p = config.patches().isPresent() ? config.patches().get().presence(seed, x, z) : 1;
        return config.landscape().isPresent() ? p * config.landscape().get().presence(seed, x, z, 1 - g.calm(x, z), g.shelter(x, z)) : p;
    }

    /** As {@link #pick} where something is to grow: the species alone, or null where the spot suits none. */
    public static Entry species(Config config, Ground g, long seed, int x, int z, RandomSource r) {
        return species(config, seed, new BlockPos(x, 0, z), spot(g, x, z), r);
    }

    private static Entry pick(Config config, long seed, BlockPos o, DoubleSupplier nearWater, DoubleSupplier shelter,
                              Supplier<Spot> spot, RandomSource r) {
        List<Entry> es = config.entries();
        if (es.isEmpty()) return null;
        Optional<Clump> patches = config.patches();
        if (patches.isPresent() && r.nextDouble() > patches.get().presence(seed, o.getX(), o.getZ())) return null;
        Optional<Landscape> land = config.landscape();
        if (land.isPresent() && r.nextDouble() > land.get().presence(seed, o.getX(), o.getZ(), nearWater.getAsDouble(), shelter.getAsDouble())) return null;
        return species(config, seed, o, spot.get(), r);
    }

    private static Entry species(Config config, long seed, BlockPos o, Spot s, RandomSource r) {
        List<Entry> es = config.entries();
        if (es.isEmpty()) return null;
        Optional<Landscape> land = config.landscape();
        double[] w = new double[es.size()];
        double tot = 0, best = 0;
        for (int i = 0; i < w.length; i++) {
            double f = es.get(i).niche().suit(s);
            Optional<Clump> c = es.get(i).clump();
            double clump = c.isPresent() ? c.get().presence(seed, o.getX(), o.getZ()) / c.get().mean() : 1;
            if (land.isPresent()) clump *= land.get().speciesShift(seed, o.getX(), o.getZ(), i);
            w[i] = es.get(i).weight() * f * clump; tot += w[i]; best = Math.max(best, f);
        }
        // the plant count follows the best-suited species: where any listed species fits fully, density is full
        // (the others give way); where none fits (above the treeline, a bare ridge) it fades to nothing
        if (tot <= 0 || r.nextDouble() > best) return null;
        double pick = r.nextDouble() * tot;
        for (int i = 0; i < w.length; i++) {
            pick -= w[i];
            if (pick <= 0) return es.get(i);
        }
        return es.get(w.length - 1);
    }

    static double smooth(double t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
}
