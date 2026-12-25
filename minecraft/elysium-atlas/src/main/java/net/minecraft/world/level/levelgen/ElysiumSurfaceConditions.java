package net.minecraft.world.level.levelgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.mixin.SurfaceContextAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Surface rule conditions of elysium_atlas. SurfaceRules.Condition is package-private, so the conditions live in its
 * package (Fabric loads the game and mods with one class loader, so this is the same runtime package).
 * <ul>
 * <li>{@code elysium_atlas:rise} {min, max}: the largest height step to the four neighbouring columns
 *     (WORLD_SURFACE_WG, inside the chunk, as vanilla {@code steep}) is within [min, max]. 1..1 finds ledges that
 *     {@code steep} misses.</li>
 * <li>{@code elysium_atlas:latitude} {min, max}: degrees north in [min, max): regions whose rock changes from
 *     south to north.</li>
 * <li>{@code elysium_atlas:y_band} {period, from, to}: (Y mod period) is within [from, to]: rows of bedded rock.</li>
 * <li>{@code elysium_atlas:near_channel} {distance}: within that many blocks of an atlas river or stream channel
 *     (inside it counts): river beds and banks.</li>
 * <li>{@code elysium_atlas:sea_distance} {min, max}: the horizontal distance in blocks to the atlas sea is in [min, max)
 *     (looked up to Atlas.SEA_REACH): coast bands at every atlas level.</li>
 * <li>{@code elysium_atlas:lake_distance} {min, max, min_depth, above}: the distance in blocks outside the shore of a
 *     lake at least min_depth deep is in [min, max), and the block is at most {@code above} blocks over its water:
 *     beaches and dunes on the big lakes.</li>
 * </ul>
 */
public final class ElysiumSurfaceConditions {
    private ElysiumSurfaceConditions() {}

    private static SurfaceContextAccessor at(SurfaceRules.Context c) { return (SurfaceContextAccessor) (Object) c; }

    /** A per-column test, computed once per column (the vanilla lazy conditions are private). */
    private abstract static class PerColumn implements SurfaceRules.Condition {
        final SurfaceContextAccessor a;
        private long last = Long.MIN_VALUE;
        private boolean result;

        PerColumn(SurfaceRules.Context ctx) { a = at(ctx); }

        abstract boolean compute(int x, int z);

        @Override public boolean test() {
            int x = a.elysium$blockX(), z = a.elysium$blockZ();
            long k = (long) x << 32 ^ (z & 0xffffffffL);
            if (k != last) { result = compute(x, z); last = k; }
            return result;
        }
    }

    public record Rise(int min, int max) implements SurfaceRules.ConditionSource {
        public static final MapCodec<Rise> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.INT.fieldOf("min").forGetter(Rise::min), Codec.INT.fieldOf("max").forGetter(Rise::max)).apply(i, Rise::new));

        @Override public MapCodec<Rise> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            return new PerColumn(ctx) {
                @Override boolean compute(int x, int z) {
                    ChunkAccess ch = a.elysium$chunk();
                    int x0 = ch.getPos().getMinBlockX(), z0 = ch.getPos().getMinBlockZ();
                    Heightmap.Types t = Heightmap.Types.WORLD_SURFACE_WG;
                    int h = ch.getHeight(t, x & 15, z & 15);
                    int step = 0;
                    if (x > x0) step = Math.max(step, Math.abs(ch.getHeight(t, (x - 1) & 15, z & 15) - h));
                    if (x < x0 + 15) step = Math.max(step, Math.abs(ch.getHeight(t, (x + 1) & 15, z & 15) - h));
                    if (z > z0) step = Math.max(step, Math.abs(ch.getHeight(t, x & 15, (z - 1) & 15) - h));
                    if (z < z0 + 15) step = Math.max(step, Math.abs(ch.getHeight(t, x & 15, (z + 1) & 15) - h));
                    return step >= min && step <= max;
                }
            };
        }
    }

    public record Latitude(double min, double max) implements SurfaceRules.ConditionSource {
        public static final MapCodec<Latitude> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.DOUBLE.fieldOf("min").forGetter(Latitude::min), Codec.DOUBLE.fieldOf("max").forGetter(Latitude::max)).apply(i, Latitude::new));

        @Override public MapCodec<Latitude> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            return new PerColumn(ctx) {
                @Override boolean compute(int x, int z) {
                    if (!Atlas.active()) return true;
                    // the line wanders by a few hundredths of a degree so it is not ruler straight
                    double lat = Atlas.get().toLonLat(x, z)[1] + 0.05 * Math.sin(x / 97.0) + 0.03 * Math.sin(x / 31.0);
                    return lat >= min && lat < max;
                }
            };
        }
    }

    public record YBand(int period, int from, int to) implements SurfaceRules.ConditionSource {
        public static final MapCodec<YBand> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(1, 256).fieldOf("period").forGetter(YBand::period), Codec.INT.fieldOf("from").forGetter(YBand::from),
                Codec.INT.fieldOf("to").forGetter(YBand::to)).apply(i, YBand::new));

        @Override public MapCodec<YBand> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            SurfaceContextAccessor a = at(ctx);
            return () -> {
                int r = Math.floorMod(a.elysium$blockY(), period);
                return r >= from && r <= to;
            };
        }
    }

    public record NearChannel(double distance) implements SurfaceRules.ConditionSource {
        public static final MapCodec<NearChannel> CODEC = Codec.DOUBLE.fieldOf("distance").xmap(NearChannel::new, NearChannel::distance);

        @Override public MapCodec<NearChannel> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            return new PerColumn(ctx) {
                @Override boolean compute(int x, int z) {
                    return Atlas.active() && Atlas.get().channelEdge(x, z) <= distance;
                }
            };
        }
    }

    public record SeaDistance(double min, double max) implements SurfaceRules.ConditionSource {
        public static final MapCodec<SeaDistance> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.DOUBLE.fieldOf("min").forGetter(SeaDistance::min), Codec.DOUBLE.fieldOf("max").forGetter(SeaDistance::max)).apply(i, SeaDistance::new));

        @Override public MapCodec<SeaDistance> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            return new PerColumn(ctx) {
                @Override boolean compute(int x, int z) {
                    if (!Atlas.active()) return false;
                    float d = Atlas.get().seaDistance(x, z, a.elysium$randomState());
                    return d >= min && d < max;
                }
            };
        }
    }

    public record LakeDistance(double min, double max, double minDepth, int above) implements SurfaceRules.ConditionSource {
        public static final MapCodec<LakeDistance> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.DOUBLE.fieldOf("min").forGetter(LakeDistance::min), Codec.DOUBLE.fieldOf("max").forGetter(LakeDistance::max),
                Codec.DOUBLE.fieldOf("min_depth").forGetter(LakeDistance::minDepth), Codec.INT.fieldOf("above").forGetter(LakeDistance::above)).apply(i, LakeDistance::new));

        @Override public MapCodec<LakeDistance> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            SurfaceContextAccessor a = at(ctx);
            return new SurfaceRules.Condition() {
                private long last = Long.MIN_VALUE;
                private double top = Double.NEGATIVE_INFINITY;

                @Override public boolean test() {
                    int x = a.elysium$blockX(), z = a.elysium$blockZ();
                    long k = (long) x << 32 ^ (z & 0xffffffffL);
                    if (k != last) {
                        last = k;
                        double[] s = Atlas.active() ? Atlas.get().lakeShore(x, z, minDepth) : null;
                        top = s != null && s[0] >= min && s[0] < max ? s[1] + above : Double.NEGATIVE_INFINITY;
                    }
                    return a.elysium$blockY() <= top;
                }
            };
        }
    }

    /** True in one unit of the atlas region layer. For rules on biomes no region owns, such as the river along a lake. */
    public record Region(String name) implements SurfaceRules.ConditionSource {
        public static final MapCodec<Region> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Region::name)).apply(i, Region::new));

        @Override public MapCodec<Region> codec() { return CODEC; }

        @Override public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
            return new PerColumn(ctx) {
                @Override boolean compute(int x, int z) {
                    if (!Atlas.active() || Atlas.get().regions == null) return false;
                    var regions = Atlas.get().regions;
                    return name.equals(regions.name(regions.at(x + 0.5, z + 0.5)));
                }
            };
        }
    }
}
