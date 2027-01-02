package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What tells land from sea on the roof from far below: snow on the mountains that hang lowest, bare stone about it, and dark
 * rock where the sea is above. The rest stays as the biome has it.
 */
final class HangingSkin {
    private HangingSkin() {}

    /** Snow and stone, where the biomes leave the roof alone. */
    static boolean bare(int x, int z) { return rise(x, z) > 0; }

    /** Above 0 is bare stone, above 1 snow. */
    private static double rise(int x, int z) {
        double down = (HangingRoof.COAST - HangingRoof.at(x, z)) / (double) HangingRoof.ROOM;
        double line = 0.42 + 0.14 * (NetherLand.noise(x / 60.0, z / 60.0, 320) - 0.5) + 0.05 * (NetherLand.noise(x / 7.0, z / 7.0, 321) - 0.5);
        return (down - line) / 0.1;
    }

    static void column(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        int roof = HangingRoof.at(x, z);
        boolean sea = HangingRoof.sea(x, z);
        double rise = sea ? 0 : rise(x, z);
        if (!sea && rise <= 0 || HangingCities.get().at(x, z) != null) return;
        // deep enough to face the step up to the next column
        int next = Math.max(Math.max(HangingRoof.at(x - 1, z), HangingRoof.at(x + 1, z)), Math.max(HangingRoof.at(x, z - 1), HangingRoof.at(x, z + 1)));
        double patch = NetherLand.noise(x / 19.0, z / 19.0, 322), r = NetherLand.hash(x, z, 323);
        for (int y = roof; y <= Math.min(HangingRoof.TOP, Math.max(roof + 2, next)); y++) {
            Block b = sea ? patch > 0.64 ? Blocks.SMOOTH_BASALT : patch < 0.3 && r < 0.6 ? Blocks.BASALT : Blocks.BLACKSTONE
                    : rise > 1 && y - roof < 6 ? r < 0.8 ? Blocks.SNOW_BLOCK : Blocks.CALCITE
                    : patch + 0.3 * NetherLand.hash(x + y, z - y, 324) > 0.8 ? Blocks.TUFF : r < 0.3 ? Blocks.ANDESITE : Blocks.STONE;
            BlockState there = level.getBlockState(p.set(x, y, z));
            if (!there.isAir()) NetherRoof.set(level, p, b.defaultBlockState());
        }
    }
}
