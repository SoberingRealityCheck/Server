package dev.elysium.atlas;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.LightLayer;

/**
 * Daylight where a region sits out the world's rain. The game darkens the whole overworld in a storm, so monsters came
 * out at noon and didn't burn under a clear regional sky. A dust storm is no clear sky: it is dark and they are out. Server thread only, like the light it corrects.
 */
public final class DrySky {
    /** True while a level's attributes are built without the weather's. */
    public static boolean leaveOutWeather;

    private static final Map<ServerLevel, DrySky> LEVELS = new WeakHashMap<>();

    private final EnvironmentAttributeSystem clear;
    private long tick = Long.MIN_VALUE;
    private int darken;

    private DrySky(ServerLevel level) {
        leaveOutWeather = true;
        try { clear = EnvironmentAttributeSystem.builder().addDefaultLayers(level).build(); }
        finally { leaveOutWeather = false; }
    }

    /** Whether the storm over the world leaves this spot a clear sky: neither its rain nor a dust storm. */
    public static boolean over(ServerLevel level, BlockPos pos) {
        return level.isRaining() && !RegionRain.reaches(level, pos) && RegionRain.dust(level, pos) == 0;
    }

    /** How bright a spot is, given how bright it is under the world's weather. */
    public static int brightness(ServerLevel level, BlockPos pos, int stormy) {
        if (!level.isRaining() || !level.getServer().isSameThread()) return stormy;
        int darken = darken(level);
        // The region is asked for last: it takes a biome lookup, and most spots asked about are caves.
        if (darken >= level.getSkyDarken() || level.getBrightness(LightLayer.SKY, pos) - darken <= stormy || !over(level, pos)) return stormy;
        return level.getMaxLocalRawBrightness(pos, darken);
    }

    /** What the level's sky takes off its light by the hour alone, as Level.updateSkyBrightness works it out. */
    private static int darken(ServerLevel level) {
        DrySky sky = LEVELS.computeIfAbsent(level, DrySky::new);
        if (sky.tick != level.getGameTime()) {
            sky.tick = level.getGameTime();
            sky.clear.invalidateTickCache();
            sky.darken = (int) (15 - sky.clear.getDimensionValue(EnvironmentAttributes.SKY_LIGHT_LEVEL));
        }
        return sky.darken;
    }
}
