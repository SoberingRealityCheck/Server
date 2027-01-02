package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Three cones of clays that soften one after another. Each bows over when the kiln has been hot enough for it, and stays so. */
public final class ConeBlock extends HorizontalDirectionalBlock {
    /** Two steps to each cone: bowing, and down. */
    public static final IntegerProperty BENT = IntegerProperty.create("bent", 0, 6);
    private static final float[] SOFT = {.3f, .36f, .5f, .56f, .7f, .78f};
    private static final VoxelShape SHAPE = Block.box(3, 0, 5, 13, 6, 11);

    public ConeBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(BENT, 0)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return simpleCodec(ConeBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, BENT); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPE; }

    static BlockState at(BlockState s, float heat) { int n = 0; for (float t : SOFT) if (heat >= t) n++; return n > s.getValue(BENT) ? s.setValue(BENT, n) : s; }
}
