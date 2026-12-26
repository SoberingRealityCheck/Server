package dev.elysium.earth.gen;

/**
 * One column of ground, as rules see it. Lengths are metres, which are blocks; angles are degrees.
 *
 * @param slope over about 8 m, so that single block steps do not count
 * @param facing downhill, clockwise from true north
 * @param waterDistance to the nearest bank; large where no water is near
 * @param aboveWater height above that water
 * @param voxel width of the blocks being drawn: 1 up close, more in the far view, where fine patterns would only flicker
 */
public record Site(int x, int z, double lon, double lat, int ecoregion, double height, double slope, double facing,
                   double waterDistance, double aboveWater, int voxel, long seed) {}
