package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/** The fire under a kiln. The kiln itself is whatever is built above: see {@link Chamber}. */
public final class FireboxBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public FireboxBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false)); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(FireboxBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, LIT); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FireboxEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ElysiumPottery.FIREBOX_ENTITY, FireboxEntity::tick);
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof FireboxEntity fire)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        boolean flame = held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE) || held.is(Items.TORCH);
        if (flame && !state.getValue(LIT)) {
            if (!level.isClientSide()) {
                if (fire.light(player)) {
                    if (held.is(Items.FLINT_AND_STEEL)) held.hurtAndBreak(1, player, hand);
                    else if (held.is(Items.FIRE_CHARGE)) held.consume(1, player);
                    level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1, 1);
                }
            }
            return InteractionResult.SUCCESS;
        }
        int burn = level.fuelValues().burnDuration(held);
        if (burn <= 0) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!level.isClientSide()) {
            if (fire.stoke(player, held, burn)) {
                ItemStack left = held.is(Items.LAVA_BUCKET) ? new ItemStack(Items.BUCKET) : ItemStack.EMPTY;
                held.consume(1, player);
                if (!left.isEmpty() && !player.hasInfiniteMaterials()) Vessel.give(player, left);
            }
            fire.tell(player);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof FireboxEntity fire) { fire.rake(player); fire.tell(player); }
        return InteractionResult.SUCCESS;
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        Direction d = state.getValue(FACING);
        double x = pos.getX() + .5 + d.getStepX() * .4, y = pos.getY() + .25, z = pos.getZ() + .5 + d.getStepZ() * .4, off = (random.nextDouble() - .5) * .4;
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.SMALL_FLAME, x + Math.abs(d.getStepZ()) * off, y + random.nextDouble() * .2, z + Math.abs(d.getStepX()) * off, 0, .01, 0);
        if (random.nextInt(8) == 0) level.playLocalSound(x, y, z, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1, .8f + random.nextFloat() * .3f, false);
    }
}
