package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * An animal trail: a 1-block worn line that wanders from the origin in a slowly turning direction, replacing grass
 * or dirt at the surface with the trail block and clearing short plants on it. It stays within 15 blocks of the
 * origin. With "raise" it instead stacks the block on the ground in a near-straight line: an old field wall (a feature may only write to its 3x3 chunk neighbourhood), stops at water and at steps over 1 block.
 */
public class TrailFeature extends Feature<TrailFeature.Config> {
    public record Config(BlockState state, int length, boolean raise) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("state").forGetter(Config::state),
                Codec.intRange(4, 30).fieldOf("length").forGetter(Config::length),
                Codec.BOOL.optionalFieldOf("raise", false).forGetter(Config::raise)).apply(i, Config::new));
    }

    public TrailFeature(Codec<Config> codec) { super(codec); }

    @Override
    public boolean place(FeaturePlaceContext<Config> ctx) {
        WorldGenLevel level = ctx.level(); RandomSource rnd = ctx.random(); Config c = ctx.config();
        BlockPos o = ctx.origin();
        double heading = rnd.nextDouble() * Math.PI * 2, x = o.getX() + 0.5, z = o.getZ() + 0.5;
        int lastY = Integer.MIN_VALUE, laid = 0;
        for (int i = 0; i < c.length(); i++) {
            int bx = Mth.floor(x), bz = Mth.floor(z);
            if (Math.abs(bx - o.getX()) > 15 || Math.abs(bz - o.getZ()) > 15) break;
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz) - 1;
            BlockPos ground = new BlockPos(bx, top, bz);
            BlockState g = level.getBlockState(ground);
            // walk down through short plants to the ground block
            // walls pass under the canopy, not over it
            while (top > level.getMinY() && (!g.isAir() && g.canBeReplaced()
                    || c.raise() && (g.isAir() || g.is(BlockTags.LEAVES)))) { ground = ground.below(); g = level.getBlockState(ground); top--; }
            if (!g.getFluidState().isEmpty()) break;
            if (lastY != Integer.MIN_VALUE && Math.abs(top - lastY) > 1) break;
            if (g.is(Blocks.GRASS_BLOCK) || g.is(Blocks.DIRT) || g.is(Blocks.PODZOL) || g.is(Blocks.COARSE_DIRT) || g.is(Blocks.ROOTED_DIRT)) {
                BlockState above = level.getBlockState(ground.above());
                if (!above.isAir() && above.canBeReplaced() && !above.is(BlockTags.LEAVES)) {
                    level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), 2);
                    if (above.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF))
                        level.setBlock(ground.above(2), Blocks.AIR.defaultBlockState(), 2);   // the upper half of a tall plant
                }
                if (!c.raise()) { level.setBlock(ground, c.state(), 2); laid++; }
                else if (rnd.nextFloat() < 0.82f && level.getBlockState(ground.above()).canBeReplaced()) {   // gaps: fallen stretches
                    level.setBlock(ground.above(), c.state(), 2); laid++;
                }
            }
            lastY = top;
            heading += (rnd.nextDouble() - 0.5) * (c.raise() ? 0.08 : 0.7);
            x += Math.cos(heading); z += Math.sin(heading);
        }
        return laid > 0;
    }
}
