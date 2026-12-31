package dev.elysium.radio;

import com.zurrtum.create.content.kinetics.base.HorizontalKineticBlock;
import com.zurrtum.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** The set at the foot of a mast. A shaft in its back drives it; what it still lacks is told by using it. */
public final class Transmitter extends HorizontalKineticBlock implements IBE<TransmitterEntity> {
    /** On the air. */
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    /** Whether its tubes are whole. Those of old towers have burnt out. */
    public static final BooleanProperty TUBES = BooleanProperty.create("tubes");

    Transmitter(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIT, false).setValue(TUBES, true));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT, TUBES);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction shaft = getPreferredHorizontalFacing(context);
        return shaft == null || context.getPlayer() != null && context.getPlayer().isSecondaryUseActive() ? super.getStateForPlacement(context)
                : defaultBlockState().setValue(HORIZONTAL_FACING, shaft.getOpposite());
    }

    @Override public Direction.Axis getRotationAxis(BlockState state) { return state.getValue(HORIZONTAL_FACING).getAxis(); }
    @Override public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) { return face == state.getValue(HORIZONTAL_FACING).getOpposite(); }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (state.getValue(TUBES) || !stack.is(ElysiumRadio.TUBE)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (!level.isClientSide()) {
            level.setBlockAndUpdate(pos, state.setValue(TUBES, true));
            level.playSound(null, pos, SoundEvents.COPPER_BULB_PLACE, SoundSource.BLOCKS, 1, 1.2f);
            stack.consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel && getBlockEntity(level, pos) instanceof TransmitterEntity set) player.sendOverlayMessage(set.report());
        return InteractionResult.SUCCESS;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        Towers.of(level).set(pos, 0);
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT) || random.nextInt(5) != 0) return;
        Direction front = state.getValue(HORIZONTAL_FACING);
        double side = random.nextBoolean() ? 0.53 : -0.53;
        level.addParticle(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5 + front.getStepZ() * side, pos.getY() + 0.3 + 0.4 * random.nextDouble(), pos.getZ() + 0.5 + front.getStepX() * side, 0, 0.02, 0);
        if (random.nextInt(4) == 0) level.playLocalSound(pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.12f, 0.5f + 0.2f * random.nextFloat(), false);
    }

    @Override public Class<TransmitterEntity> getBlockEntityClass() { return TransmitterEntity.class; }
    @Override public BlockEntityType<? extends TransmitterEntity> getBlockEntityType() { return ElysiumRadio.TRANSMITTER_ENTITY; }
}
