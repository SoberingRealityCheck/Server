package dev.elysium.earth.compat;

import com.teamtea.eclipticseasons.api.misc.client.IMapSlice;
import com.teamtea.eclipticseasons.common.core.biome.WeatherManager;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import dev.elysium.earth.gen.Noise;
import dev.elysium.earth.mixin.compat.seasons.ecliptic.BiomeSeedAccess;
import io.github.pirut.chunks3.CubicLevel;
import java.util.function.BiFunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where snow lies when it does not cover everything. Every column has a need, 0 to 99: the snow depth its region must have
 * before snow stays there. Ecliptic Seasons rolls that number for each block, which makes a checkerboard. Here it is low on
 * slopes that face north, in hollows and in shade, high on slopes that face the sun and on steep ground, and between those
 * wanders in drifts. On flat land the needs are spread evenly, so the part covered is still the region's depth.
 */
public final class SnowCover {
    /** The land around a mesh's cube, as its view reads it. */
    public interface Land {
        /** Highest block of ground in a column, without trees, within the view. */
        int elysium$ground(int x, int z);
        /** Highest block of any kind that stops light. */
        int elysium$top(int x, int z);
        /** The need of a column, kept by the view. */
        float elysium$need(int x, int z);
    }

    /** Height of the January sun at noon near 37 N, as a slope. Ground at this slope facing north gets no sun. */
    private static final double SUN = 0.65;
    /** What moves a column's need, in steps of the logistic curve: 1 turns an even chance into about 73 %. */
    private static final double SLOPE = 5, WEST = 0.35, HOLLOW = 0.35, STEEP = 2.5, SHADE = 1.6;
    /** Blocks over which the slope, hollows and shade are measured. A block step is no slope, so not over fewer. */
    private static final int REACH = 7, RING = 10;
    private static final int[] SHADOWS = {4, 8, 11};
    /** Drifts lie along the wind, which here comes mostly from the west. */
    private static final double DRIFT = 1.6;

    private static volatile long seeded;
    private static volatile Noise noise = new Noise(0);

    private SnowCover() {}

    private static Noise noise(Level level) {
        long seed = ((BiomeSeedAccess) level.getBiomeManager()).elysium$seed();
        if (seed != seeded) {
            noise = new Noise(seed);
            seeded = seed;
        }
        return noise;
    }

    /** How the drifts alone move the need, spread like the logistic curve so that {@link #need} comes out even. */
    private static double drift(Noise noise, int x, int z) { return drift(noise, x, z, 1); }

    /** Without the drifts that squares of {@code size} blocks are too wide to show, which would only speckle them. */
    private static double drift(Noise noise, int x, int z, int size) {
        double u = x / DRIFT;
        // the edges of the large patches wander, so they are no ovals
        double du = 6 * noise.at(u, z, 19, 911), dz = 6 * noise.at(u, z, 19, 912);
        double drift = 0.30 * noise.at(u + du, z + dz, 70, 901);
        if (size <= 8) drift += 0.40 * noise.at(u + du, z + dz, 23, 902);
        if (size <= 2) drift += 0.22 * noise.at(u, z, 8, 903);
        if (size <= 1) drift += 0.08 * noise.at(u, z, 2.7, 904);
        return SPREAD * drift;
    }
    private static final double SPREAD = 7;

    /** The need where nothing is known of the land around. */
    public static float need(Level level, int x, int z) { return curve(drift(noise(level), x, z)); }

    /** The need of a column with the land's part in it, from {@link #lean}. */
    public static float need(Level level, int x, int z, double lean) { return curve(drift(noise(level), x, z) + lean); }

    private static float curve(double steps) { return (float) (99.9 / (1 + Math.exp(-steps))); }

    /** How the land moves the need at a place: below 0 keeps snow, above 0 loses it. */
    public static double lean(Land land, int x, int z) {
        int e = ground(land, x, z, 1, 0), w = ground(land, x, z, -1, 0), s = ground(land, x, z, 0, 1), n = ground(land, x, z, 0, -1);
        // both are above 0 where the ground falls towards the south, and towards the west and the warmer afternoon
        double south = (n - s) / (4.0 * REACH), west = (e - w) / (4.0 * REACH);
        int middle = 0, ring = 0, count = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            middle += land.elysium$ground(x + dx * 2, z + dz * 2);
            if (dx == 0 && dz == 0) continue;
            ring += land.elysium$ground(x + dx * RING, z + dz * RING);
            count++;
        }
        double here = middle / 9.0, hollow = Math.clamp((double) ring / count - here, -4, 4);
        double steep = Math.max(0, Math.hypot(south, west) - 0.9), shade = 0;
        for (int far : SHADOWS) shade = Math.max(shade, Math.min(1, ((land.elysium$top(x, z + far) - here) / far - SUN) * 2));
        return SLOPE * Math.clamp(south + WEST * west, -0.7, 0.7) + STEEP * Math.min(1, steep) - HOLLOW * hollow - SHADE * shade;
    }

    /** The same from a slope alone, for far terrain. {@code dx} and {@code dz} are its rise towards the east and the south. */
    public static double lean(double dx, double dz) {
        return SLOPE * Math.clamp(WEST * dx - dz, -0.7, 0.7) + STEEP * Math.clamp(Math.hypot(dx, dz) - 0.9, 0, 1);
    }

    /** The drifts at the middle of a square of far terrain, as steps like {@link #lean}, or 0 where it is wider than they are. */
    public static double drift(Level level, int x, int z, int size) { return size > 16 ? 0 : drift(noise(level), x, z, size); }

    /**
     * The part of a square of far terrain under snow, 0 to 1, where the region has {@code supply} of 0 to 1. With the drifts
     * in {@code steps} only what is finer than the square is left to blend.
     */
    public static float part(float supply, double steps) {
        if (supply <= 0 || supply >= 0.999F) return supply;
        return (float) (1 / (1 + Math.exp(-SHARP * (Math.log(supply / (1 - supply)) - steps))));
    }
    private static final double SHARP = 1.8;

    /** Two columns' heights, about {@link #REACH} blocks off to a side. */
    private static int ground(Land land, int x, int z, int dx, int dz) {
        return land.elysium$ground(x + dx * REACH + dz * 3, z + dz * REACH + dx * 3) + land.elysium$ground(x + dx * REACH - dz * 3, z + dz * REACH - dx * 3);
    }

    /** The region's snow at a height, 0 to 100, with the snow line's share in it: half covered at the line. */
    private static float supply(Level level, Biome biome, BlockPos pos) {
        float depth = WeatherManager.getSnowDepthAtBiome(level, biome);
        return biome.hasPrecipitation() ? Math.max(depth, SnowLine.share(pos, !level.isClientSide())) : depth;
    }

    /**
     * How deep snow lies on a block, for whatever draws it: 0 or less is bare, just above 0 is the edge of a patch, and it
     * goes up to 100. Not a number where this has no say, which is outside a level of cubes. For any mesher thread.
     */
    public static float depth(Level level, BlockGetter view, BlockPos pos) {
        if (level == null || !(view instanceof Land land) || !(view instanceof IMapSlice slice) || CubicLevel.of(level) == null) return Float.NaN;
        return depth(level, MapChecker.idToBiome(level, slice.getSurfaceFaceBiomeId(pos)).value(), land, pos);
    }

    /** The share of the leaves here that is off the tree, as the atlas mod has it. */
    public static float leafless(Level level, IMapSlice slice, BlockState state, BlockPos pos) {
        return leafless(state, MapChecker.idToBiome(level, slice.getSurfaceFaceBiomeId(pos)));
    }

    @SuppressWarnings("unchecked")
    public static float leafless(BlockState state, Holder<Biome> biome) {
        if (!(state.getBlock() instanceof LeavesBlock)) return 0;
        var bare = (BiFunction<BlockState, Holder<Biome>, Float>) FabricLoader.getInstance().getObjectShare().get("elysium_atlas:bare");
        return bare == null || biome == null ? 0 : bare.apply(state, biome);
    }

    private static float depth(Level level, Biome biome, Land land, BlockPos pos) {
        float supply = supply(level, biome, pos);
        return supply <= 0 ? -100 : supply - land.elysium$need(pos.getX(), pos.getZ());
    }
}
