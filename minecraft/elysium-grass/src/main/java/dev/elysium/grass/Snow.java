package dev.elysium.grass;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where Ecliptic Seasons draws snow on the ground. It only paints it on, there is no snow block, and our own ground would
 * cover it. In the 1:1 world elysium_earth says where snow lies (SnowCover). Elsewhere this follows MapChecker.shouldSnowAt:
 * the region's snow depth against the block's own number, or the snow line.
 */
final class Snow {
    /** Least sky light under which snow gets to the ground. */
    private static final int OPEN = 12;
    /** Nowhere near snow. */
    private static final float BARE = -100F;
    private static final Method DEPTH, LINE, COVER;

    static {
        Method depth = null, line = null, cover = null;
        if (FabricLoader.getInstance().isModLoaded("eclipticseasons")) {
            try {
                depth = Class.forName("com.teamtea.eclipticseasons.common.core.biome.WeatherManager").getMethod("getSnowDepthAtBiome", Level.class, Biome.class);
                line = Class.forName("com.teamtea.eclipticseasons.common.core.map.MapChecker").getMethod("isAboveSnowLine", Level.class, Biome.class, BlockPos.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                ElysiumGrass.LOG.warn("Ecliptic Seasons' snow could not be read; tall grass stays bare in winter", e);
                depth = line = null;
            }
        }
        if (depth != null && FabricLoader.getInstance().isModLoaded("elysium_earth")) {
            try {
                cover = Class.forName("dev.elysium.earth.compat.SnowCover").getMethod("depth", Level.class, BlockGetter.class, BlockPos.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                ElysiumGrass.LOG.warn("elysium_earth's snow cover could not be read; snow on grass will not match the ground", e);
            }
        }
        COVER = cover;
        DEPTH = depth;
        LINE = line;
    }

    private Snow() {}

    /** Whether snow lies on a block of ground. */
    static boolean lies(BlockGetter view, BlockState state, BlockPos pos, Holder<Biome> biome, int sky) {
        return depth(view, state, pos, biome, sky) > 0F;
    }

    /**
     * How deep snow lies on a block of ground: 0 for none, a little at the edge of a patch, up to 100. {@code sky} is the
     * light above the block. Runs on the chunk building threads, as Ecliptic's own test does.
     */
    static float depth(BlockGetter view, BlockState state, BlockPos pos, Holder<Biome> biome, int sky) {
        return Math.max(0F, raw(view, state, pos, biome, sky));
    }

    /** The same going on below 0 where snow falls short of lying, so that an edge can be found between two blocks. */
    static float raw(BlockGetter view, BlockState state, BlockPos pos, Holder<Biome> biome, int sky) {
        ClientLevel level = Minecraft.getInstance().level;
        if (DEPTH == null || LINE == null || level == null || biome == null || sky < OPEN) return BARE;
        try {
            float cover = COVER == null ? Float.NaN : (float) COVER.invoke(null, level, view, pos);
            if (!Float.isNaN(cover)) return cover;
            if ((boolean) LINE.invoke(null, level, biome.value(), pos)) return 100F;
            return (int) DEPTH.invoke(null, level, biome.value()) - Math.abs(state.getSeed(pos) % 100);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return BARE;
        }
    }
}
