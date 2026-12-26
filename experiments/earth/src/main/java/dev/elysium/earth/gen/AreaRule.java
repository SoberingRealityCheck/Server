package dev.elysium.earth.gen;

import net.minecraft.world.level.block.state.BlockState;

/**
 * What the ground is made of in one area, on top of what its ecoregion says: the red mesas of the Jemez, a lava field.
 * Register one with {@link EarthGenerator#addRule} before a level loads. The first rule that answers wins, then the
 * ecoregion's ground rules and soil. The real elevation supplies the shape, and plants belong in the ecoregion database.
 *
 * <p>Called from many threads for every column, so it must depend on nothing but its arguments, and be quick. Blocks and
 * patterns should come from seeded noise over ranges, not fixed values.
 */
public interface AreaRule {
    /** Whether the rule has any say about a place; asked first, so keep it cheap (a box or an ecoregion id). */
    boolean covers(double lon, double lat, int ecoregion);

    /** The ground of a column, or null to leave it to the next rule. */
    Cover at(Site site);

    /** The rock at a block, in cliff faces and under the soil, or null to leave it to the next rule. */
    default BlockState rock(double lon, double lat, int x, int y, int z, long seed) { return null; }

    /** Whether {@link #height} does anything, so that areas without it cost nothing. */
    default boolean shapes() { return false; }

    /**
     * The height of a column after the rule has worked on it: ledges and cracks too fine for the survey. Move it by a few
     * blocks at most, and only near voxels.
     *
     * @param slope rise per block
     */
    default double height(double lon, double lat, double x, double z, double height, double slope, int voxel, long seed) { return height; }

    /**
     * @param top the surface block, or null for the ecoregion's soil
     * @param under the three blocks below it, or null likewise
     * @param trees multiplies the ecoregion's trees: 1 leaves them, 0 clears them
     */
    record Cover(BlockState top, BlockState under, double trees) {}
}
