package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;

/** The one roof our biomes share. They dig it out to a height and give it a skin, but never hang a ceiling of their own under it. */
final class NetherRoof {
    private NetherRoof() {}

    static final int TOP = HangingRoof.TOP;
    static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    /**
     * Clears a column from {@code from} up to {@code want} and returns the first block of the roof. Rock with a cave over it
     * goes too: what is left of a column is whole up to the bedrock, so digging never leaves a slab in the air. Lava that
     * would pour out of the cut is turned to rock.
     */
    static int open(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int from, int want) {
        int roof = TOP + 1;
        while (roof > want && !level.getBlockState(p.set(x, roof - 1, z)).isAir()) roof--;
        for (int y = from; y < roof; y++)
            if (!level.getBlockState(p.set(x, y, z)).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        for (int up = roof; up <= roof + 1 && up <= TOP; up++)
            if (!level.getFluidState(p.set(x, up, z)).isEmpty()) level.setBlock(p, Blocks.NETHERRACK.defaultBlockState(), 2);
        return roof;
    }

    /**
     * Skins the roof {@code thick} deep from its first block, and the sides of any step down to it, so no bare rock shows
     * between neighbouring columns of different height.
     */
    static void skin(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int first, int thick, BlockState skin) {
        for (int y = first; y < first + thick && y <= TOP; y++)
            if (!level.getBlockState(p.set(x, y, z)).isAir()) set(level, p, skin);
    }

    static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        if (!KEEP.contains(level.getBlockState(p).getBlock())) level.setBlock(p, s, 2);
    }
}
