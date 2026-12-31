package dev.elysium.atlas;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.LightLayer;

/**
 * Daylight by regional weather. The game darkens the whole overworld alike, so monsters came out at noon and didn't burn
 * under a clear regional sky. Here a region the weather passes by is as light as on a clear day, and one with a bad storm
 * of its own, of rain, dust or dry thunder, as dark as in the game's thunderstorms. Server thread only, like the light it
 * corrects.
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

    /** What a thunderstorm takes off the light of noon. */
    private static final int STORM = 6;

    /** How bright a spot is, given how bright it is under the world's weather. */
    public static int brightness(ServerLevel level, BlockPos pos, int worlds) {
        if (!level.isRaining() || !level.getServer().isSameThread()) return worlds;
        int clear = darken(level), storm = Math.max(clear, STORM);
        // The region is asked for last: it takes a biome lookup, and most spots asked about are caves.
        if (level.getBrightness(LightLayer.SKY, pos) - clear <= level.getBrightness(LightLayer.BLOCK, pos)) return worlds;
        RegionRain.Kind kind = RegionRain.at(level, pos);
        if (kind.stormy() && RegionRain.severeAt(level, pos)) return level.getMaxLocalRawBrightness(pos, storm);
        return kind.wet() ? worlds : level.getMaxLocalRawBrightness(pos, clear);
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
