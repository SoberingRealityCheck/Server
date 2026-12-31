package dev.elysium.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A segment of lattice mast. A column of them is an aerial, climbed on the inside like scaffolding. Using a segment on a
 * mast adds it at the top. The highest one carries the head.
 */
public final class Mast extends Block {
    public static final BooleanProperty TIP = BooleanProperty.create("tip");
    /** The tallest mast that counts. */
    public static final int TALLEST = 192;
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 16, 13), TOP = box(3, 14, 3, 13, 16, 13);

    Mast(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TIP, true));
    }

    static boolean is(BlockState state) { return state.getBlock() instanceof Mast; }

    /** The first place above {@code from} that is not mast, going up through a mast from there. */
    static BlockPos above(BlockGetter level, BlockPos from) {
        BlockPos.MutableBlockPos at = from.mutable();
        for (int n = 0; n <= TALLEST && is(level.getBlockState(at)); n++) at.move(Direction.UP);
        return at.immutable();
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(TIP); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(TIP, !is(context.getLevel().getBlockState(context.getClickedPos().above())));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos other, BlockState there, RandomSource random) {
        return side == Direction.UP ? state.setValue(TIP, !is(there)) : state;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    /** Climbed on the inside: only the top of a segment holds whoever stands on it. */
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return context.isAbove(Shapes.block(), pos, true) && !context.isDescending() ? TOP : Shapes.empty();
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        Block block = Block.byItem(stack.getItem());
        if (!(block instanceof Mast) || player.isSecondaryUseActive()) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        BlockPos top = above(level, pos);
        if (top.getY() - pos.getY() > TALLEST || !level.isLoaded(top) || !level.getBlockState(top).canBeReplaced() || !level.getFluidState(top).isEmpty() || level instanceof ServerLevel here && !player.mayInteract(here, top)) return InteractionResult.FAIL;
        if (!level.isClientSide()) {
            level.setBlockAndUpdate(top, block.defaultBlockState());
            level.playSound(null, player.getX(), player.getY(), player.getZ(), soundType.getPlaceSound(), SoundSource.BLOCKS, 0.8f, 0.9f);
            stack.consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }
}
