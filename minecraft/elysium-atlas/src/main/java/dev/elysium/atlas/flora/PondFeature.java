package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * A shallow pond with a soft shore: a rounded outline with lobes, 1 block of water at the height of the ground at the
 * origin. A column becomes water only when the ground is at that height and all four sides hold water, so banks stay
 * natural slopes and nothing spills. The bed is the given block, and patches of it show as beach along the edge.
 */
public class PondFeature extends Feature<PondFeature.Config> {
    public record Config(BlockState bed, int minRadius, int maxRadius) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("bed").forGetter(Config::bed),
                Codec.intRange(2, 13).fieldOf("min_radius").forGetter(Config::minRadius),
                Codec.intRange(2, 13).fieldOf("max_radius").forGetter(Config::maxRadius)).apply(i, Config::new));
    }

    public PondFeature(Codec<Config> codec) { super(codec); }

    @Override
    public boolean place(FeaturePlaceContext<Config> ctx) {
        WorldGenLevel level = ctx.level(); RandomSource rnd = ctx.random(); Config c = ctx.config();
        BlockPos o = ctx.origin();
        int y = ground(level, o.getX(), o.getZ()).getY();
        int r = Mth.randomBetweenInclusive(rnd, c.minRadius(), c.maxRadius());
        double a = rnd.nextDouble() * Math.PI * 2, b = rnd.nextDouble() * Math.PI * 2;
        int placed = 0;
        for (int dx = -15; dx <= 15; dx++) {
            for (int dz = -15; dz <= 15; dz++) {
                double t = Math.atan2(dz, dx);
                double edge = r * (1 + 0.22 * Math.sin(2 * t + a) + 0.13 * Math.sin(5 * t + b));
                double d = Math.sqrt(dx * dx + dz * dz) / edge;
                if (d > 1.3) continue;
                BlockPos p = ground(level, o.getX() + dx, o.getZ() + dz);
                if (p.getY() != y || !soil(level.getBlockState(p))) continue;
                if (d <= 1 && holds(level, p)) {
                    clear(level, p);
                    level.setBlock(p.below(), c.bed(), 2);
                    level.setBlock(p, Blocks.WATER.defaultBlockState(), 2);
                    placed++;
                } else if (rnd.nextFloat() < 0.45F * (1.3 - d) / 0.3) {   // beach, thinning outwards
                    clear(level, p);
                    level.setBlock(p, c.bed(), 2);
                }
            }
        }
        return placed > 0;
    }

    private static BlockPos ground(WorldGenLevel level, int x, int z) {
        BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1, z);
        BlockState s = level.getBlockState(p);
        while (p.getY() > level.getMinY() && s.getFluidState().isEmpty() && (s.isAir() || s.canBeReplaced())) {
            p = p.below();
            s = level.getBlockState(p);
        }
        return p;
    }

    private static boolean soil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.SAND);
    }

    private static boolean holds(WorldGenLevel level, BlockPos p) {
        for (BlockPos n : new BlockPos[] {p.north(), p.south(), p.east(), p.west(), p.below()}) {
            BlockState s = level.getBlockState(n);
            if (!s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && (s.isAir() || s.canBeReplaced() || !s.blocksMotion())) return false;
        }
        return true;
    }

    /** removes the plant standing on a ground block */
    private static void clear(WorldGenLevel level, BlockPos p) {
        BlockState above = level.getBlockState(p.above());
        if (above.isAir() || !above.canBeReplaced() || !above.getFluidState().isEmpty()) return;
        level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 2);
        if (above.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) level.setBlock(p.above(2), Blocks.AIR.defaultBlockState(), 2);
    }
}
