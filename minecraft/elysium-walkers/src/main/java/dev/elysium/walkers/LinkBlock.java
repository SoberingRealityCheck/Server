package dev.elysium.walkers;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One end of a redstone line that may cross a joint: a wire mount, joined by a cord you can see, or an amethyst link, which needs none.
 * The end that was picked first listens to the redstone around it; every end joined to it gives the same strength out.
 */
public final class LinkBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape[] SHAPES = new VoxelShape[6];
    static {
        for (Direction d : Direction.values()) {
            double[] lo = {4, 4, 4}, hi = {12, 12, 12};
            int axis = d.getAxis().ordinal();
            if (d.getAxisDirection() == Direction.AxisDirection.POSITIVE) { lo[axis] = 0; hi[axis] = 8; } else { lo[axis] = 8; hi[axis] = 16; }
            SHAPES[d.ordinal()] = Shapes.box(lo[0] / 16, lo[1] / 16, lo[2] / 16, hi[0] / 16, hi[1] / 16, hi[2] / 16);
        }
    }

    /** Joined by a cord, or by amethyst. */
    public final boolean corded;

    public LinkBlock(boolean corded, Properties p) {
        super(p);
        this.corded = corded;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(POWERED, false));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new LinkBlock(corded, p)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, POWERED); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPES[s.getValue(FACING).ordinal()]; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getClickedFace()); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new LinkEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ElysiumWalkers.LINK_ENTITY, (l, p, s, e) -> e.tick());
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction from) { return level.getBlockEntity(pos) instanceof LinkEntity e ? e.gives() : 0; }
    /** Also powers through the block it is fixed to. */
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction from) { return from == state.getValue(FACING) ? getSignal(state, level, pos, from) : 0; }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        DyeColor dye = stack.get(DataComponents.DYE);
        if (!corded || dye == null || !player.mayBuild() || !(level.getBlockEntity(pos) instanceof LinkEntity e)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (!level.isClientSide() && e.paint(dye)) stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }

    /** An empty hand lets the cord out or takes it in. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!corded || !player.mayBuild() || !(level.getBlockEntity(pos) instanceof LinkEntity e) || !e.joined()) return InteractionResult.PASS;
        if (!level.isClientSide()) level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LEAD_TIED, net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 0.7F + 0.15F * e.loosen());
        return InteractionResult.SUCCESS;
    }

    @Override public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state, BlockEntity entity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, entity, tool);
        if (corded && entity instanceof LinkEntity e && e.joined()) popResource(level, pos, new ItemStack(ElysiumWalkers.CORD));
    }
}
