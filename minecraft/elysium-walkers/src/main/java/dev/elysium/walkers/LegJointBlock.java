package dev.elysium.walkers;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Where a limb bends. The first one after the body is the hip, the ones after it knees and ankle. */
public final class LegJointBlock extends Block {
    public enum Mode implements StringRepresentable {
        /** Bends in the leg's own plane, swings about the upright axis, or does both. */
        COMBINED, HINGE, SWIVEL;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        boolean bends() { return this != SWIVEL; }
        boolean swings() { return this != HINGE; }
    }

    public static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);

    public LegJointBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(MODE, Mode.COMBINED));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(MODE); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPE; }

    /** Our tools act on this block themselves. */
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.is(ElysiumWalkers.POSITIONER) ? InteractionResult.PASS : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            BlockState next = state.cycle(MODE);
            level.setBlockAndUpdate(pos, next);
            level.playSound(null, pos, SoundType.COPPER.getHitSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.4F);
            player.sendOverlayMessage(Component.translatable("block.elysium_walkers.leg_joint." + next.getValue(MODE).getSerializedName()));
        }
        return InteractionResult.SUCCESS;
    }
}
