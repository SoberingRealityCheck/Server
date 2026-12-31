package dev.elysium.shapes;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Stairs and slabs that act underfoot like the block they are cut from: hot slag burns, spring caps break a fall. Sparks
 * start above a full block, so only shapes with a full top throw them.
 */
final class Shapes {
    private Shapes() {}

    static final class Stairs extends StairBlock {
        private final Block base;

        Stairs(Block base, Properties p) {
            super(base.defaultBlockState(), p);
            this.base = base;
        }

        @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) { base.stepOn(level, pos, state, entity); }
        @Override public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double distance) { base.fallOn(level, state, pos, entity, distance); }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (state.getValue(HALF) == Half.TOP) base.animateTick(state, level, pos, random);
        }
    }

    static final class Slab extends SlabBlock {
        private final Block base;

        Slab(Block base, Properties p) {
            super(p);
            this.base = base;
        }

        @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) { base.stepOn(level, pos, state, entity); }
        @Override public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double distance) { base.fallOn(level, state, pos, entity, distance); }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (state.getValue(TYPE) != SlabType.BOTTOM) base.animateTick(state, level, pos, random);
        }
    }
}
