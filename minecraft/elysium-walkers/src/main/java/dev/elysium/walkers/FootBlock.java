package dev.elysium.walkers;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The end of a leg. A chain of joints without one hangs loose as an arm. */
public final class FootBlock extends Block {
    private static final VoxelShape[] SHAPES = {
            Shapes.or(Block.box(3, 0, 3, 13, 4, 13), Block.box(5, 4, 5, 11, 16, 11)),
            Shapes.or(Block.box(1, 0, 1, 15, 5, 15), Block.box(4, 5, 4, 12, 16, 12)),
            Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(3, 7, 3, 13, 16, 13)),
            Shapes.or(Block.box(1, 0, 1, 15, 3, 15), Block.box(5, 3, 5, 11, 16, 11))};
    public final int size;

    public FootBlock(int size, Properties p) {
        super(p);
        this.size = size;
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPES[size]; }
}
