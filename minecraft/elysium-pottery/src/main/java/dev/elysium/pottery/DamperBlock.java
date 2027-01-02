package dev.elysium.pottery;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** A flue with an iron plate across it. Each touch slides the plate a step, out and then back in. */
public final class DamperBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty OPEN = IntegerProperty.create("open", 0, 3);
    /** Which way the next touch goes. */
    public static final BooleanProperty OUT = BooleanProperty.create("out");

    public DamperBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(OPEN, 0).setValue(OUT, true)); }
    @Override protected com.mojang.serialization.MapCodec<? extends HorizontalDirectionalBlock> codec() { return simpleCodec(DamperBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, OPEN, OUT); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        int to = s.getValue(OPEN) + (s.getValue(OUT) ? 1 : -1);
        if (!level.isClientSide()) level.setBlockAndUpdate(pos, s.setValue(OPEN, to).setValue(OUT, to == 0 || to < 3 && s.getValue(OUT)));
        level.playSound(player, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, .5f, .6f + .12f * to);
        return InteractionResult.SUCCESS;
    }
}
