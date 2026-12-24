package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.Set;

/**
 * elysium_atlas:ice_line. A frozen transit channel along each river: a blue ice boat lane five wide at a
 * constant height, packed ice kerbs, snow banks with powder snow drifts, and a lamp gantry every twenty
 * blocks, some of them fallen. Every block is a function of world position, so chunks join in any order.
 */
public final class IceLineFeature extends Feature<NoneFeatureConfiguration> {
    public IceLineFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    /** Lane surface: the ice sits one above the lava. */
    private static final int DECK = NetherMap.LAVA_Y;
    private static final double LANE = 2.6, KERB = 3.8;
    private static final int GANTRY_SPACING = 20, BEAM = DECK + 8;

    /** Structures the channel must not cut: fortresses, bastions, stations and player-like blocks. */
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.NETHER_BRICK_SLAB, Blocks.POLISHED_BLACKSTONE_BRICKS,
            Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.GILDED_BLACKSTONE, Blocks.CHEST, Blocks.SPAWNER,
            Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        IceLine line = IceLine.get();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++) {
            for (int x = x0; x < x0 + 16; x++) {
                IceLine.Hit hit = line.nearest(x, z);
                if (hit == null || NetherMap.get().ground(x, z) < 0) continue;
                any = true;
                column(level, p, x, z, hit);
            }
        }
        return any;
    }

    private void column(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, IceLine.Hit hit) {
        double d = hit.distance();
        double r = hash(x, z, 1);
        int top;                        // highest solid block of the channel floor
        BlockState surface;
        if (d <= LANE) {
            top = DECK;
            surface = Blocks.BLUE_ICE.defaultBlockState();
            if (hash(x >> 1, z >> 1, 2) < 0.04) surface = Blocks.PACKED_ICE.defaultBlockState();   // old repairs
        } else if (d <= KERB) {
            top = DECK + 1;
            surface = Blocks.PACKED_ICE.defaultBlockState();
        } else {
            double drift = hash(x >> 2, z >> 2, 3);
            top = DECK + (drift < 0.35 ? 1 : 0);
            surface = drift < 0.6 ? Blocks.SNOW_BLOCK.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState();
            if (drift > 0.93 && d < 6) surface = Blocks.POWDER_SNOW.defaultBlockState();
        }
        // causeway: solid ice down to the bed, so the lane also crosses open lava
        for (int y = DECK - 1; y >= DECK - 4; y--) {
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty() || y >= DECK - 1) set(level, p, Blocks.PACKED_ICE.defaultBlockState());
        }
        set(level, p.set(x, DECK, z), top > DECK ? Blocks.PACKED_ICE.defaultBlockState() : surface);
        if (top > DECK) set(level, p.set(x, top, z), surface);
        for (int y = top + 1; y <= BEAM + 4; y++) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
        gantry(level, p, x, z, hit, top, r);
        // marker lamps on the kerbs, halfway between gantries, alternating sides
        double mid = (hit.along() + GANTRY_SPACING / 2.0) % GANTRY_SPACING;
        long n = (long) ((hit.along() + GANTRY_SPACING / 2.0) / GANTRY_SPACING);
        if (d > LANE && d <= LANE + 0.9 && mid < 1.0 && hit.side() == ((n & 1) == 0 ? 1 : -1))
            set(level, p.set(x, top + 1, z), Blocks.SOUL_LANTERN.defaultBlockState());
    }

    private void gantry(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, IceLine.Hit hit, int top, double r) {
        double along = hit.along() % GANTRY_SPACING;
        if (along >= 0.9) return;
        long n = (long) (hit.along() / GANTRY_SPACING);
        double wear = hash((int) n, (int) Math.round(hit.dirX() * 8), 4);
        if (wear < 0.08) return;                                   // fallen
        boolean broken = wear < 0.32;
        double d = hit.distance();
        boolean lostSide = broken && hit.side() > 0;
        if (d >= 4.7 && d <= 5.6 && !lostSide) {                   // posts
            for (int y = top + 1; y <= BEAM; y++) set(level, p.set(x, y, z), Blocks.POLISHED_BASALT.defaultBlockState());
        } else if (d > 4.7 && d <= 5.6) {                          // the stump of the lost one
            for (int y = top + 1; y <= top + 2; y++) set(level, p.set(x, y, z), Blocks.BASALT.defaultBlockState());
        }
        if (d < 4.7 && !(lostSide && d > 1.5 + r)) {
            set(level, p.set(x, BEAM, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
            if (d < 0.8) {
                set(level, p.set(x, BEAM - 1, z), Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
                set(level, p.set(x, BEAM - 2, z), Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
            } else if (d > 1.6 && r < 0.4) {                        // icicles
                set(level, p.set(x, BEAM - 1, z), Blocks.PACKED_ICE.defaultBlockState());
                if (r < 0.15) set(level, p.set(x, BEAM - 2, z), Blocks.BLUE_ICE.defaultBlockState());
            }
        }
    }

    private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        if (!KEEP.contains(level.getBlockState(p).getBlock())) level.setBlock(p, s, 2);
    }

    private static double hash(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 32)) >>> 11) * 0x1.0p-53;
    }
}
