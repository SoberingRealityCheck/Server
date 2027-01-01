package dev.elysium.atlas.mixin;

import dev.elysium.atlas.bonfire.Bonfire;
import dev.elysium.atlas.bonfire.Rest;
import dev.elysium.atlas.bonfire.ReturnBone;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Offering the kindling to a lit campfire kindles it. */
@Mixin(CampfireBlock.class)
public abstract class CampfireBlockMixin {
    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void elysium$kindle(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                BlockHitResult hit, CallbackInfoReturnable<InteractionResult> result) {
        if (Rest.burning(state) && ReturnBone.chars(stack, player)) {
            if (player instanceof net.minecraft.server.level.ServerPlayer server && level instanceof net.minecraft.server.level.ServerLevel world
                    && world.dimension() == Level.OVERWORLD) ReturnBone.chr(world, pos, stack, server);
            result.setReturnValue(InteractionResult.SUCCESS);
            return;
        }
        if (stack.is(net.minecraft.world.item.Items.BONE) && state.getValue(CampfireBlock.LIT)
                && player instanceof net.minecraft.server.level.ServerPlayer server) ReturnBone.refused(server, state);
        // The hearths of a sleeping gate have gone cold, and take the offering as they are.
        if (stack.is(Bonfire.KINDLING) && state.is(net.minecraft.world.level.block.Blocks.CAMPFIRE) && !state.getValue(CampfireBlock.LIT)
                && level instanceof net.minecraft.server.level.ServerLevel server && dev.elysium.atlas.gate.Gates.offer(server, pos)) {
            stack.consume(1, player);
            result.setReturnValue(InteractionResult.SUCCESS_SERVER);
            return;
        }
        if (!Bonfire.takes(state, stack) || Bonfire.aboard(level, pos)) return;
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            Bonfire.kindle(server, pos, state);
            if (player instanceof net.minecraft.server.level.ServerPlayer kindler) dev.elysium.atlas.bonfire.Travel.add(kindler, server, pos);
            stack.consume(1, player);
            result.setReturnValue(InteractionResult.SUCCESS_SERVER);
        } else {
            result.setReturnValue(InteractionResult.SUCCESS);
        }
    }
}
