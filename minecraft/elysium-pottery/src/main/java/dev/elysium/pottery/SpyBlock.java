package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

/** Bricks with a hole to look through, and a clay plug for it. */
public final class SpyBlock extends BaseEntityBlock {
    public SpyBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FireboxBlock.FACING, Direction.NORTH).setValue(BlockStateProperties.OPEN, false)); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(SpyBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FireboxBlock.FACING, BlockStateProperties.OPEN); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FireboxBlock.FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SpyEntity(pos, state); }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        boolean open = !s.getValue(BlockStateProperties.OPEN);
        if (!level.isClientSide()) level.setBlockAndUpdate(pos, s.setValue(BlockStateProperties.OPEN, open));
        level.playSound(player, pos, open ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, .8f, open ? .8f : .6f);
        return InteractionResult.SUCCESS;
    }
    /** A starved fire reaches for the air outside. */
    @Override public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource random) {
        if (!s.getValue(BlockStateProperties.OPEN) || !(level.getBlockEntity(pos) instanceof SpyEntity e) || e.heat < .25f || random.nextFloat() > .15f + e.smoke * .6f) return;
        Direction d = s.getValue(FireboxBlock.FACING);
        level.addParticle(e.smoke > .6f ? ParticleTypes.FLAME : ParticleTypes.SMOKE, pos.getX() + .5 + d.getStepX() * .55, pos.getY() + .5, pos.getZ() + .5 + d.getStepZ() * .55, d.getStepX() * .03 * e.smoke, .01, d.getStepZ() * .03 * e.smoke);
    }
}
