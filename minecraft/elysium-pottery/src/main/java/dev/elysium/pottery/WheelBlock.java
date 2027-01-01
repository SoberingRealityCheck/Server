package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A kick wheel. Clay goes on with the hand that holds it; an empty hand starts throwing. */
public final class WheelBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 11, 16);
    /** Set by the client: sits the player down at the wheel. */
    public static BiConsumer<Level, BlockPos> sit = (l, p) -> { };

    public WheelBlock(Properties p) { super(p); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(WheelBlock::new); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new WheelEntity(pos, state); }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof WheelEntity w && w.wedge(held, level.isClientSide())) {
            if (!level.isClientSide()) held.consume(1, player);
            level.playSound(player, pos, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 1, 1);
            return InteractionResult.SUCCESS;
        }
        if (!held.is(Items.CLAY_BALL) || !(level.getBlockEntity(pos) instanceof WheelEntity wheel) || wheel.balls() >= WheelEntity.MOST) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!level.isClientSide()) { wheel.add(); held.consume(1, player); }
        level.playSound(player, pos, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 1, .8f + .1f * level.getRandom().nextFloat());
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof WheelEntity wheel) || wheel.balls() == 0) return InteractionResult.PASS;
        if (level.isClientSide()) sit.accept(level, pos);
        return InteractionResult.SUCCESS;
    }
}
