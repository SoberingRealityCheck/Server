package dev.elysium.walkers;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A seat with levers. Whoever sits here drives the walker it is on. */
public final class PilotControlsBlock extends HorizontalDirectionalBlock {
    private static final MapCodec<PilotControlsBlock> CODEC = simpleCodec(PilotControlsBlock::new);
    private static final VoxelShape SEAT = Block.box(1, 0, 1, 15, 7, 15);

    public PilotControlsBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection()); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
        return Shapes.or(SEAT, switch (s.getValue(FACING)) {
            case NORTH -> Block.box(1, 7, 1, 15, 14, 4);
            case SOUTH -> Block.box(1, 7, 12, 15, 14, 15);
            case WEST -> Block.box(1, 7, 1, 4, 14, 15);
            default -> Block.box(12, 7, 1, 15, 14, 15);
        });
    }

    @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SEAT; }

    /** Our tools act on this block themselves. */
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.is(ElysiumWalkers.REMOTE) ? InteractionResult.PASS : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown() || player.isPassenger()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (!server.getEntitiesOfClass(PilotSeat.class, new AABB(pos)).isEmpty()) return InteractionResult.CONSUME;
            PilotSeat.sit(server, pos, player);
        }
        return InteractionResult.SUCCESS;
    }
}
