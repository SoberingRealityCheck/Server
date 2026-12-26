package dev.elysium.earth.town;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the ecoregion around a town grows and what its earth is, so that ruins wear the plants and soils of the country
 * they stand in. Streets and yards do not ask: there the land's own ground shows.
 *
 * @param turf   what covers good soil: turf, or the bare earth of a desert
 * @param earth  its bare earth
 * @param leaves crowns of its broadleaved trees, commoner ones more than once; empty where only needles grow
 */
public record Flora(BlockState turf, BlockState earth, BlockState[] leaves) {
    boolean grassy() { return turf.is(Blocks.GRASS_BLOCK); }

    /** The leaves that climb one building, or null. */
    BlockState leaf(Building b) { return leaves.length == 0 ? null : leaves[(int) (b.roll(42) * leaves.length)]; }
}
