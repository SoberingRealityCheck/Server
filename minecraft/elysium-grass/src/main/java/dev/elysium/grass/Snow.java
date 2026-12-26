package dev.elysium.grass;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where Ecliptic Seasons draws snow on the ground. It only paints it on, there is no snow block, and our own ground would
 * cover it. This follows MapChecker.shouldSnowAt: the region's snow depth against the block's own number, or the snow line.
 */
final class Snow {
    /** Least sky light under which snow gets to the ground. */
    private static final int OPEN = 12;
    private static final Method DEPTH, LINE;

    static {
        Method depth = null, line = null;
        if (FabricLoader.getInstance().isModLoaded("eclipticseasons")) {
            try {
                depth = Class.forName("com.teamtea.eclipticseasons.common.core.biome.WeatherManager").getMethod("getSnowDepthAtBiome", Level.class, Biome.class);
                line = Class.forName("com.teamtea.eclipticseasons.common.core.map.MapChecker").getMethod("isAboveSnowLine", Level.class, Biome.class, BlockPos.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                ElysiumGrass.LOG.warn("Ecliptic Seasons' snow could not be read; tall grass stays bare in winter", e);
                depth = line = null;
            }
        }
        DEPTH = depth;
        LINE = line;
    }

    private Snow() {}

    /** Runs on the chunk building threads, as Ecliptic's own test does. */
    static boolean lies(BlockState state, BlockPos pos, Holder<Biome> biome, int sky) {
        ClientLevel level = Minecraft.getInstance().level;
        if (DEPTH == null || LINE == null || level == null || biome == null || sky < OPEN) return false;
        try {
            return (int) DEPTH.invoke(null, level, biome.value()) > Math.abs(state.getSeed(pos) % 100) || (boolean) LINE.invoke(null, level, biome.value(), pos);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
