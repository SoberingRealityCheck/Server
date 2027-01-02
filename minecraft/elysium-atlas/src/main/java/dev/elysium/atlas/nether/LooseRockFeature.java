package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * elysium_atlas:loose_rock. Runs on the bare terrain, before anything is built or grows: takes out rock high in the Nether that
 * has air both over and under it. The biomes dig their roofs to different heights side by side, and a shelf that leaned on its
 * neighbour's rock would be left in the air. What stands on the floor or hangs from the roof stays.
 */
public final class LooseRockFeature extends Feature<NoneFeatureConfiguration> {
    private static final int FROM = 48;

    public LooseRockFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                int roof = NetherRoof.TOP + 1;
                while (roof > FROM && !level.getBlockState(p.set(x, roof - 1, z)).isAir()) roof--;
                int floor = FROM;
                while (floor < roof && !level.getBlockState(p.set(x, floor, z)).isAir()) floor++;
                for (int y = floor; y < roof; y++)
                    if (!level.getBlockState(p.set(x, y, z)).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                HangingSkin.column(level, p, x, z);
            }
        return true;
    }
}
