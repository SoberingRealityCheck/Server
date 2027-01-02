package dev.elysium.atlas.flora;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;

/**
 * What a level that is not made from the atlas tells the flora about its land: the 1:1 world, whose ground comes from
 * elevation tiles. Its generator registers one, and the niches then ask it instead of the atlas. Real block positions.
 */
public interface Ground {
    /** Ground height in metres above the sea. */
    double elevation(int x, int z);
    /** 0 at the bank of a river or lake, 1 well away from water. */
    double calm(int x, int z);
    /** Waterlogged ground, or under water. */
    boolean wet(int x, int z);
    /** Rise per block, over a few blocks. */
    double slope(int x, int z);
    /** Degrees north. */
    double latitude(int x, int z);
    /** -1 on a rise, +1 in a hollow. */
    double shelter(int x, int z);
    /** The ecoregion on the map here, 0 at sea or while the land is still on its way. */
    default int ecoregion(int x, int z) { return 0; }

    /** Share of the ground under trees on the land cover map, 0 to 1, or NaN without a map. */
    default double woods(int x, int z) { return Double.NaN; }
    /** The commonest cover besides trees, by WorldCover's codes (20 shrubs, 30 grass, 60 bare, 90 marsh, 95 mangrove), or 0. */
    default int cover(int x, int z) { return 0; }
    /** Blocks to the nearest bank, positive on land and negative on water, or NaN where that isn't known. */
    default double bank(int x, int z) { return Double.NaN; }

    ConcurrentHashMap<Level, Ground> LEVELS = new ConcurrentHashMap<>();

    /** The ground of a level, or null where the atlas (or nothing) describes it. */
    static Ground of(WorldGenLevel level) { return LEVELS.isEmpty() ? null : of((Level) level.getLevel()); }
    static Ground of(Level level) { return level == null ? null : LEVELS.get(level); }
}
